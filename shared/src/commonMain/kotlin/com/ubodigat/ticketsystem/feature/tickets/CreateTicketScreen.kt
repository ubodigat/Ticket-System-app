package com.ubodigat.ticketsystem.feature.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.AttachFile
import com.ubodigat.ticketsystem.shared.icons.outlined.Close
import com.ubodigat.ticketsystem.shared.icons.outlined.Person
import com.ubodigat.ticketsystem.shared.icons.outlined.QrCodeScanner
import com.ubodigat.ticketsystem.shared.icons.outlined.Search
import com.ubodigat.ticketsystem.shared.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FieldShape
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.priorityLabel
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.Category
import com.ubodigat.ticketsystem.core.model.DeviceTicket
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.core.model.MyDevice
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.network.CreateTicketRequest
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.UploadRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.ScanDeviceForTicketKey
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import com.ubodigat.ticketsystem.core.platform.PickedFile
import com.ubodigat.ticketsystem.platform.rememberFilePicker
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateTicketForm(
    val categories: List<Category> = emptyList(),
    val locations: List<Location> = emptyList(),
    val myDevices: List<MyDevice> = emptyList(),
    val people: List<AuthUser> = emptyList(),
    /** Personenverzeichnis nicht ladbar: Formular bleibt nutzbar, nur "Erstellt fuer" zeigt den Fehler. */
    val peopleError: Throwable? = null,
    val onBehalfOfUserId: String? = null,
    val category: Category? = null,
    val categoryRequired: Boolean = false,
    val customValues: Map<String, String> = emptyMap(),
    val title: String = "",
    val description: String = "",
    val priority: String = TicketPriority.NORMAL,
    val locationId: String? = null,
    val deviceId: String? = null,
    val deviceLabel: String? = null,
    /** Offene Tickets zum gewaehlten Geraet: Hinweis gegen Doppelmeldungen (Plan v2 §4). */
    val openDeviceTickets: List<DeviceTicket> = emptyList(),
    val photos: List<PickedFile> = emptyList(),
    val submitting: Boolean = false,
) {
    /** Bei mehreren zugeordneten Standorten verlangt der Server eine Auswahl (location_required). */
    val needsLocation get() = if (onBehalfOfUserId == null) {
        locations.count { it.assigned } > 1
    } else {
        people.firstOrNull { it.id == onBehalfOfUserId }?.locationIds.orEmpty().size > 1
    }
    val missingCustom get() = category?.customFields.orEmpty().any { it.required && customValues[it.id].isNullOrBlank() }
    val canSubmit get() = !submitting && title.isNotBlank() && description.isNotBlank() &&
        (!needsLocation || locationId != null) && (!categoryRequired || category != null) && !missingCustom
}

sealed interface CreateEvent {
    data class Created(val ticketId: String, val uploadFailed: Boolean) : CreateEvent
    data class Failed(val error: Throwable) : CreateEvent
}

class CreateTicketViewModel(
    initialDeviceId: String?,
    initialDeviceLabel: String?,
    private val tickets: TicketRepository,
    private val devices: DeviceRepository,
    private val uploads: UploadRepository,
    private val session: SessionManager,
) : ViewModel() {

    private val _form = MutableStateFlow(CreateTicketForm(deviceId = initialDeviceId, deviceLabel = initialDeviceLabel))
    val form = _form.asStateFlow()
    private val _loadError = MutableStateFlow<Throwable?>(null)
    val loadError = _loadError.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _events = Channel<CreateEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val currentUserId get() = (session.state.value as? SessionState.SignedIn)?.user?.id

    private val canCreateForOthers get() = (session.state.value as? SessionState.SignedIn)?.user?.roleEnum?.isStaff == true

    /** Geraete-Scan nur fuer Mitarbeitende mit aktivem Geraetemodul (Server: /devices/lookup). */
    val devicesEnabled get() = (session.state.value as? SessionState.SignedIn)?.let {
        it.user.roleEnum.isStaff && it.settings.config.modules.devices
    } == true

    init {
        load()
        // Im Scanner-Auswahlmodus gescanntes Geraet uebernehmen.
        viewModelScope.launch {
            devices.picked.collect { device ->
                if (device == null) return@collect
                devices.consumePicked()
                selectDevice(device.id, listOf(device.inventoryNumber, device.name).filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
    }

    fun load() {
        _loading.value = true
        _loadError.value = null
        viewModelScope.launch {
            val categories = async { tickets.categories() }
            val locations = async { tickets.locations() }
            val mine = async { devices.mine() }
            val people = if (canCreateForOthers) async { tickets.people() } else null
            val c = categories.await()
            val l = locations.await()
            val peopleResult = people?.await()
            val error = c.exceptionOrNull() ?: l.exceptionOrNull()
            if (error != null) {
                _loadError.value = error
            } else {
                val locs = l.getOrDefault(emptyList())
                _form.update { f ->
                    f.copy(
                        categories = c.getOrDefault(emptyList()),
                        categoryRequired = !canCreateForOthers,
                        locations = locs,
                        myDevices = mine.await().getOrDefault(emptyList()),
                        people = peopleResult?.getOrDefault(emptyList()).orEmpty(),
                        peopleError = peopleResult?.exceptionOrNull(),
                        locationId = f.locationId ?: locs.singleOrNull { it.assigned }?.id,
                    )
                }
                _form.value.deviceId?.let(::checkDeviceTickets)
            }
            _loading.value = false
        }
    }

    fun update(transform: (CreateTicketForm) -> CreateTicketForm) = _form.update(transform)

    fun selectPerson(person: AuthUser?) = _form.update { form ->
        val locationId = if (person == null) {
            form.locations.singleOrNull { it.assigned }?.id
        } else {
            person.locationIds.singleOrNull()
        }
        form.copy(onBehalfOfUserId = person?.id, locationId = locationId)
    }

    fun selectCategory(category: Category?) = _form.update { it.copy(category = category, customValues = emptyMap()) }
    fun setCustom(id: String, value: String) = _form.update { it.copy(customValues = it.customValues + (id to value)) }

    fun selectDevice(id: String?, label: String?) {
        _form.update { it.copy(deviceId = id, deviceLabel = label, openDeviceTickets = emptyList()) }
        if (id != null) checkDeviceTickets(id)
    }

    private fun checkDeviceTickets(id: String) {
        if (!devicesEnabled) return
        viewModelScope.launch {
            devices.tickets(id).onSuccess { list -> _form.update { it.copy(openDeviceTickets = list.filter { t -> t.isOpen }) } }
        }
    }

    fun addPhotos(files: List<PickedFile>) = _form.update { it.copy(photos = (it.photos + files).distinct().take(MAX_PHOTOS)) }
    fun removePhoto(file: PickedFile) = _form.update { it.copy(photos = it.photos - file) }

    fun submit() {
        val f = _form.value
        if (!f.canSubmit) return
        _form.update { it.copy(submitting = true) }
        viewModelScope.launch {
            val request = CreateTicketRequest(
                title = f.title.trim(),
                description = f.description.trim(),
                priority = f.priority,
                category = f.category?.name,
                customFields = f.customValues.filterValues { it.isNotBlank() }.takeIf { it.isNotEmpty() },
                locationId = f.locationId,
                deviceId = f.deviceId,
                onBehalfOfUserId = f.onBehalfOfUserId,
            )
            tickets.create(request).fold(
                onSuccess = { ticket ->
                    // Anhaenge erst nach dem Anlegen: Uploads brauchen die Ticket-ID.
                    var uploadFailed = false
                    for (file in f.photos) {
                        if (uploads.uploadToTicket(ticket.id, file).isFailure) uploadFailed = true
                    }
                    _events.send(CreateEvent.Created(ticket.id, uploadFailed))
                },
                onFailure = { _events.send(CreateEvent.Failed(it)) },
            )
            _form.update { it.copy(submitting = false) }
        }
    }

    companion object { const val MAX_PHOTOS = 5 }
}

private val FOLDED: Map<Char, Char> = mapOf(
    "àáâãäåāăą" to 'a', "çćč" to 'c', "ď" to 'd', "èéêëēėęě" to 'e', "ìíîïīį" to 'i',
    "ł" to 'l', "ñńň" to 'n', "òóôõöøōő" to 'o', "ř" to 'r', "śšş" to 's', "ť" to 't',
    "ùúûüūůű" to 'u', "ýÿ" to 'y', "źżž" to 'z',
).flatMap { (accented, plain) -> accented.map { it to plain } }.toMap()

/** Entfernt gaengige Akzente (wie Unicode-NFD ohne Kombinationszeichen) aus Kleinbuchstaben; ß bleibt erhalten. */
internal fun foldDiacritics(text: String): String = buildString(text.length) {
    for (c in text) append(FOLDED[c] ?: c)
}

/** Suche ohne Gross-/Kleinschreibung und Akzente; alle Woerter muessen in Name, Benutzername oder E-Mail vorkommen. */
internal fun AuthUser.matchesQuery(query: String): Boolean {
    fun norm(s: String) = foldDiacritics(s.lowercase())
    val haystack = norm(listOfNotNull(name, username, email).joinToString(" "))
    return norm(query).split(Regex("\\s+")).filter { it.isNotEmpty() }.all { haystack.contains(it) }
}

@Composable
fun CreateTicketScreen(deviceId: String?, deviceLabel: String?, navigator: Navigator) {
    val viewModel = koinViewModel<CreateTicketViewModel>(key = "create:$deviceId") { parametersOf(deviceId, deviceLabel) }
    val form by viewModel.form.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    var submitError by remember { mutableStateOf<Throwable?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CreateEvent.Created -> navigator.replace(TicketDetailKey(event.ticketId))
                is CreateEvent.Failed -> submitError = event.error
            }
        }
    }
    val pickAttachments = rememberFilePicker(viewModel::addPhotos)

    Scaffold(topBar = { AppTopBar(stringResource(Res.string.ticket_submit), navigator) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            when {
                loading -> SkeletonList(rows = 4)
                loadError != null -> ErrorState(loadError!!, onRetry = viewModel::load)
                else -> Column(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (form.people.isNotEmpty() || form.peopleError != null) {
                        FormSection(stringResource(Res.string.ticket_created_for)) {
                            PersonPicker(
                                people = form.people.filter { it.id != viewModel.currentUserId },
                                selectedId = form.onBehalfOfUserId,
                                error = form.peopleError,
                                onSelect = viewModel::selectPerson,
                            )
                        }
                    }
                    FormSection(stringResource(Res.string.ticket_title), required = true) {
                        FormTextField(
                            value = form.title,
                            onValueChange = { v -> viewModel.update { it.copy(title = v.take(255)) } },
                            placeholder = stringResource(Res.string.ticket_subject_hint),
                        )
                    }
                    if (form.categories.isNotEmpty()) {
                        FormSection(stringResource(Res.string.ticket_category), required = form.categoryRequired) {
                            FormDropdown(
                                value = form.category?.name,
                                placeholder = stringResource(Res.string.ticket_category_hint),
                                options = (if (form.categoryRequired) emptyList() else listOf(null)) + form.categories,
                                optionLabel = { it?.name ?: stringResource(Res.string.ticket_category_none) },
                                onSelect = viewModel::selectCategory,
                            )
                        }
                    }
                    form.category?.customFields?.forEach { field ->
                        val value = form.customValues[field.id].orEmpty()
                        FormSection(field.label, required = field.required) {
                            if (field.type == "select" && field.options.isNotEmpty()) {
                                FormDropdown(value.ifEmpty { null }, "–", field.options, { it }, { viewModel.setCustom(field.id, it) })
                            } else {
                                FormTextField(
                                    value = value,
                                    onValueChange = { viewModel.setCustom(field.id, it) },
                                    placeholder = field.label,
                                    keyboardOptions = KeyboardOptions(keyboardType = if (field.type == "number") KeyboardType.Number else KeyboardType.Text),
                                )
                            }
                        }
                    }
                    FormSection(stringResource(Res.string.ticket_description), required = true) {
                        FormTextField(
                            value = form.description,
                            onValueChange = { v -> viewModel.update { it.copy(description = v) } },
                            placeholder = stringResource(Res.string.ticket_description_hint),
                            singleLine = false,
                            minLines = 4,
                        )
                    }
                    FormSection(stringResource(Res.string.ticket_priority)) {
                        FormDropdown(
                            value = priorityLabel(form.priority),
                            placeholder = "",
                            options = TicketPriority.ALL,
                            optionLabel = { priorityLabel(it) },
                            onSelect = { p -> viewModel.update { it.copy(priority = p) } },
                        )
                    }
                    if (form.needsLocation || form.onBehalfOfUserId != null) {
                        val available = if (form.onBehalfOfUserId == null) form.locations.filter { it.assigned } else form.locations
                        FormSection(stringResource(Res.string.ticket_location), required = form.needsLocation) {
                            FormDropdown(
                                value = available.firstOrNull { it.id == form.locationId }?.name,
                                placeholder = stringResource(Res.string.ticket_location_hint),
                                options = available,
                                optionLabel = { it.name },
                                onSelect = { loc -> viewModel.update { it.copy(locationId = loc.id) } },
                            )
                        }
                    }
                    DeviceSection(form, viewModel, onScan = { navigator.open(ScanDeviceForTicketKey) })
                    AttachmentSection(form.photos, onAdd = pickAttachments, onRemove = viewModel::removePhoto)
                    submitError?.let {
                        Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    Button(
                        onClick = { submitError = null; viewModel.submit() },
                        enabled = form.canSubmit,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        if (form.submitting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(stringResource(Res.string.ticket_submit), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

/**
 * "Erstellt fuer": Suchfeld mit Live-Trefferliste. Vorher filterte das Suchfeld nur ein zugeklapptes
 * Auswahlmenue, Treffer waren beim Tippen also nie sichtbar.
 */
@Composable
private fun PersonPicker(people: List<AuthUser>, selectedId: String?, error: Throwable?, onSelect: (AuthUser?) -> Unit) {
    val selected = people.firstOrNull { it.id == selectedId }
    var query by rememberSaveable { mutableStateOf("") }
    if (error != null) {
        Text(errorMessage(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        return
    }
    if (selected != null) {
        Surface(shape = FieldShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(selected.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(listOfNotNull(selected.username, selected.email).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onSelect(null) }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.ticket_person_clear))
                }
            }
        }
        return
    }
    FormTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = stringResource(Res.string.ticket_person_search_hint),
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.action_remove)) } }
        } else null,
        supportingText = if (query.isBlank()) stringResource(Res.string.ticket_for_me) else null,
    )
    if (query.isNotBlank()) {
        val matches = remember(query, people) { people.filter { it.matchesQuery(query) }.take(8) }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), shape = FieldShape) {
            if (matches.isEmpty()) {
                Text(stringResource(Res.string.ticket_person_none_found), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else matches.forEachIndexed { index, person ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ListItem(
                    modifier = Modifier.clickable { onSelect(person); query = "" },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    leadingContent = { Icon(Icons.Outlined.Person, null) },
                    headlineContent = { Text(person.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(listOfNotNull(person.username, person.email).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
        }
    }
}

@Composable
private fun DeviceSection(form: CreateTicketForm, viewModel: CreateTicketViewModel, onScan: () -> Unit) {
    val canScan = viewModel.devicesEnabled
    if (!canScan && form.deviceId == null && form.myDevices.isEmpty()) return
    FormSection(stringResource(Res.string.ticket_linked_device)) {
        val scanIcon: @Composable () -> Unit = {
            if (form.deviceId != null) {
                IconButton(onClick = { viewModel.selectDevice(null, null) }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.action_remove))
                }
            } else if (canScan) {
                IconButton(onClick = onScan) { Icon(Icons.Outlined.QrCodeScanner, contentDescription = stringResource(Res.string.scan_title)) }
            }
        }
        FormDropdown(
            value = form.deviceLabel ?: form.deviceId,
            placeholder = stringResource(Res.string.ticket_device_hint),
            options = form.myDevices,
            optionLabel = { d -> "${d.inventoryNumber} · ${d.name}" },
            onSelect = { d -> viewModel.selectDevice(d.id, "${d.inventoryNumber} · ${d.name}") },
            trailingIcon = if (form.deviceId != null || canScan) scanIcon else null,
            trailingClickable = form.deviceId != null || canScan,
        )
        if (form.openDeviceTickets.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = LocalSemanticColors.current.warning.copy(alpha = 0.12f))) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Warning, null, tint = LocalSemanticColors.current.warning)
                    Column {
                        Text(pluralStringResource(Res.plurals.device_open_tickets_warning, form.openDeviceTickets.size, form.openDeviceTickets.size), style = MaterialTheme.typography.bodyMedium)
                        form.openDeviceTickets.take(3).forEach {
                            Text("#${it.ticketNumber} ${it.title}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

/** "Anhaenge hinzufuegen" als flache Flaeche wie in der Vorlage, darunter die gewaehlten Dateien. */
@Composable
private fun AttachmentSection(photos: List<PickedFile>, onAdd: () -> Unit, onRemove: (PickedFile) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (photos.size < CreateTicketViewModel.MAX_PHOTOS) {
            Button(
                onClick = onAdd,
                shape = FieldShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.AttachFile, null, Modifier.size(18.dp))
                Text(stringResource(Res.string.ticket_add_attachments), Modifier.weight(1f).padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
            }
        }
        if (photos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            photos.forEachIndexed { index, uri ->
                InputChip(
                    selected = false,
                    onClick = { onRemove(uri) },
                    label = { Text(stringResource(Res.string.ticket_attachment_n, index + 1)) },
                    trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.action_remove), Modifier.size(16.dp)) },
                )
            }
        }
    }
}
