package com.ubodigat.ticketsystem.feature.tickets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FormDateTimeField
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalShowMessage
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.priorityLabel
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.Category
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.core.model.TicketDetail
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.TicketEdit
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class EditTicketData(
    val original: TicketDetail,
    val categories: List<Category>,
    val locations: List<Location>,
    val staff: List<AuthUser>,
)

data class EditTicketForm(val edit: TicketEdit, val saving: Boolean = false, val error: Throwable? = null)

/**
 * "Ticket bearbeiten" (nur Support-Konten, wie im Web). Der Server prueft Rechte und Werte verbindlich;
 * gesendet werden nur geaenderte Felder, damit Verlauf und Benachrichtigungen stimmen.
 */
class EditTicketViewModel(
    private val ticketId: String,
    private val tickets: TicketRepository,
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<EditTicketData>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _form = MutableStateFlow<EditTicketForm?>(null)
    val form = _form.asStateFlow()
    private val _saved = Channel<Unit>(Channel.BUFFERED)
    val saved = _saved.receiveAsFlow()

    /** Frist nur mit Modul "Loesungsfristen" (sonst ignoriert der Server custom_due_at). */
    val dueEnabled get() = (session.state.value as? SessionState.SignedIn)?.settings?.config?.modules?.sla == true

    init { load() }

    fun load() {
        _state.value = LoadState.Loading
        viewModelScope.launch {
            val ticket = async { tickets.ticket(ticketId) }
            val categories = async { tickets.categories() }
            val locations = async { tickets.locations() }
            val staff = async { tickets.staff() }
            ticket.await().fold(
                onSuccess = { t ->
                    _state.value = LoadState.Success(
                        EditTicketData(
                            original = t,
                            categories = categories.await().getOrDefault(emptyList()),
                            locations = locations.await().getOrDefault(emptyList()),
                            staff = staff.await().getOrDefault(emptyList()),
                        ),
                    )
                    if (_form.value == null) _form.value = EditTicketForm(TicketEdit.from(t))
                },
                onFailure = { _state.value = LoadState.Failure(it) },
            )
        }
    }

    fun update(transform: (TicketEdit) -> TicketEdit) = _form.update { it?.copy(edit = transform(it.edit), error = null) }

    fun save() {
        val data = (_state.value as? LoadState.Success)?.data ?: return
        val f = _form.value ?: return
        if (f.saving || f.edit.title.isBlank() || f.edit.description.isBlank()) return
        _form.update { it?.copy(saving = true, error = null) }
        viewModelScope.launch {
            tickets.update(ticketId, f.edit.changesFrom(data.original, includeDue = dueEnabled)).fold(
                onSuccess = { _form.update { it?.copy(saving = false) }; _saved.send(Unit) },
                onFailure = { e -> _form.update { it?.copy(saving = false, error = e) } },
            )
        }
    }
}

@Composable
fun EditTicketScreen(ticketId: String, navigator: Navigator) {
    val viewModel = koinViewModel<EditTicketViewModel>(key = "edit-ticket:$ticketId") { parametersOf(ticketId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val showMessage = LocalShowMessage.current
    val savedText = stringResource(Res.string.saved)
    LaunchedEffect(viewModel) {
        viewModel.saved.collect { showMessage(savedText); navigator.back() }
    }

    Scaffold(topBar = { AppTopBar(stringResource(Res.string.ticket_edit_title), navigator) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            val s = state
            val f = form
            when {
                s is LoadState.Failure -> ErrorState(s.error, onRetry = viewModel::load)
                s !is LoadState.Success || f == null -> SkeletonList(rows = 4)
                else -> EditTicketForm(s.data, f, viewModel)
            }
        }
    }
}

@Composable
private fun EditTicketForm(data: EditTicketData, form: EditTicketForm, viewModel: EditTicketViewModel) {
    val edit = form.edit
    val none = stringResource(Res.string.ticket_category_none)
    Column(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("#${data.original.ticketNumber}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FormSection(stringResource(Res.string.ticket_title), required = true) {
            FormTextField(
                value = edit.title,
                onValueChange = { v -> viewModel.update { it.copy(title = v.take(255)) } },
                placeholder = stringResource(Res.string.ticket_subject_hint),
                isError = edit.title.isBlank(),
            )
        }
        FormSection(stringResource(Res.string.ticket_description), required = true) {
            FormTextField(
                value = edit.description,
                onValueChange = { v -> viewModel.update { it.copy(description = v) } },
                placeholder = stringResource(Res.string.ticket_description_hint),
                singleLine = false,
                minLines = 4,
                isError = edit.description.isBlank(),
            )
        }
        FormSection(stringResource(Res.string.ticket_priority)) {
            FormDropdown(
                value = priorityLabel(edit.priority),
                placeholder = "",
                options = TicketPriority.ALL,
                optionLabel = { priorityLabel(it) },
                onSelect = { p -> viewModel.update { it.copy(priority = p) } },
            )
        }
        // Archivierte Kategorie des Tickets bleibt waehlbar, damit sie beim Speichern nicht verloren geht.
        val categoryNames = (data.categories.map { it.name } + listOfNotNull(data.original.category)).distinct()
        if (categoryNames.isNotEmpty()) FormSection(stringResource(Res.string.ticket_category)) {
            FormDropdown(
                value = edit.category ?: none,
                placeholder = stringResource(Res.string.ticket_category_hint),
                options = listOf<String?>(null) + categoryNames,
                optionLabel = { it ?: none },
                onSelect = { c -> viewModel.update { it.copy(category = c) } },
            )
        }
        FormSection(stringResource(Res.string.ticket_detail_assignee)) {
            val unassigned = stringResource(Res.string.ticket_unassigned)
            val current = data.staff.firstOrNull { it.id == edit.assigneeId }?.displayName
                ?: data.original.assignedToUsername.takeIf { edit.assigneeId == data.original.assignedToUserId }
            FormDropdown(
                value = if (edit.assigneeId == null) unassigned else current ?: edit.assigneeId,
                placeholder = unassigned,
                options = listOf<AuthUser?>(null) + data.staff.sortedBy { it.displayName.lowercase() },
                optionLabel = { it?.displayName ?: unassigned },
                onSelect = { u -> viewModel.update { it.copy(assigneeId = u?.id) } },
            )
        }
        if (viewModel.dueEnabled) FormSection(stringResource(Res.string.ticket_detail_due)) {
            FormDateTimeField(
                value = edit.dueAt,
                onValueChange = { d -> viewModel.update { it.copy(dueAt = d) } },
                placeholder = stringResource(Res.string.ticket_due_sla_hint),
            )
        }
        if (data.locations.isNotEmpty()) FormSection(stringResource(Res.string.ticket_location)) {
            FormDropdown(
                value = data.locations.firstOrNull { it.id == edit.locationId }?.name ?: none,
                placeholder = stringResource(Res.string.ticket_location_hint),
                options = listOf<Location?>(null) + data.locations,
                optionLabel = { it?.name ?: none },
                onSelect = { l -> viewModel.update { it.copy(locationId = l?.id) } },
            )
        }
        form.error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Button(
            onClick = viewModel::save,
            enabled = !form.saving && edit.title.isNotBlank() && edit.description.isNotBlank(),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            if (form.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(stringResource(Res.string.action_save), style = MaterialTheme.typography.titleSmall)
        }
    }
}
