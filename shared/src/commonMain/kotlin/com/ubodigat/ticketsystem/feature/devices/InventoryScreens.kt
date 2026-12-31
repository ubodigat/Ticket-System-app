package com.ubodigat.ticketsystem.feature.devices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.formatDate
import com.ubodigat.ticketsystem.core.model.AssetCategory
import com.ubodigat.ticketsystem.core.model.InventoryAudit
import com.ubodigat.ticketsystem.core.model.InventoryAuditDetailResponse
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.core.network.CloseInventoryAuditRequest
import com.ubodigat.ticketsystem.core.network.CreateInventoryAuditRequest
import com.ubodigat.ticketsystem.core.network.InventoryScanRequest
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.InventoryAuditKey
import com.ubodigat.ticketsystem.navigation.InventoryScanKey
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class InventoryAuditsData(
    val audits: List<InventoryAudit>,
    val canWrite: Boolean,
    val locations: List<Location>,
    val categories: List<AssetCategory>,
)

class InventoryAuditsViewModel(
    private val devices: DeviceRepository,
    private val tickets: TicketRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<InventoryAuditsData>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _created = Channel<String>(Channel.BUFFERED)
    val created = _created.receiveAsFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()

    init {
        load()
        viewModelScope.launch { devices.auditsChanged.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        val rights = devices.rights()
        val audits = devices.audits()
        val error = rights.exceptionOrNull() ?: audits.exceptionOrNull()
        if (error != null) {
            _state.value = LoadState.Failure(error)
            return@launch
        }
        // Filteroptionen sind nur Zusatzdaten. Die Inventurliste bleibt auch bei deren Ausfall lesbar.
        _state.value = LoadState.Success(
            InventoryAuditsData(
                audits = audits.getOrThrow(),
                canWrite = rights.getOrThrow().audits,
                locations = tickets.locations().getOrDefault(emptyList()),
                categories = devices.categories().getOrDefault(emptyList()),
            ),
        )
    }

    fun create(title: String, locationId: String?, categoryId: String?) = viewModelScope.launch {
        if (_busy.value || title.isBlank()) return@launch
        _busy.value = true
        devices.createAudit(CreateInventoryAuditRequest(title.trim(), locationId, categoryId)).fold(
            onSuccess = { _created.send(it.id); load() },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }
}

@Composable
fun InventoryAuditsScreen(navigator: Navigator, viewModel: InventoryAuditsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) {
        viewModel.created.collect { id -> creating = false; navigator.open(InventoryAuditKey(id)) }
    }
    LaunchedEffect(viewModel) { viewModel.errors.collect { error = it } }
    error?.let { failure ->
        val message = errorMessage(failure)
        LaunchedEffect(failure) { snackbar.showSnackbar(message); creating = false; error = null }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(Res.string.inventory_title), navigator) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(current.error, onRetry = viewModel::load)
                is LoadState.Success -> {
                    if (current.data.canWrite) Button(
                        onClick = { creating = true },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    ) { Text(stringResource(Res.string.inventory_new)) }
                    if (current.data.audits.isEmpty()) EmptyState(stringResource(Res.string.inventory_empty))
                    else LazyColumn {
                        items(current.data.audits, key = { it.id }) { audit ->
                            ListItem(
                                modifier = Modifier.clickable { navigator.open(InventoryAuditKey(audit.id)) },
                                headlineContent = { Text(audit.title) },
                                supportingContent = {
                                    Text(stringResource(
                                        Res.string.inventory_progress, audit.found, audit.expected,
                                        audit.missing, audit.unexpected,
                                    ))
                                },
                                trailingContent = {
                                    Text(stringResource(if (audit.status == "open") Res.string.inventory_open else Res.string.inventory_closed))
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                    if (creating) CreateInventoryDialog(
                        data = current.data,
                        busy = busy,
                        onDismiss = { creating = false },
                        onCreate = viewModel::create,
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateInventoryDialog(
    data: InventoryAuditsData,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String?, String?) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var locationId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.inventory_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.inventory_name), required = true) {
                    FormTextField(title, { title = it.take(160) }, placeholder = stringResource(Res.string.inventory_name))
                }
                FormSection(stringResource(Res.string.inventory_location)) {
                    FormDropdown(
                        value = data.locations.firstOrNull { it.id == locationId }?.name,
                        placeholder = stringResource(Res.string.inventory_all),
                        options = data.locations,
                        optionLabel = { it.name },
                        onSelect = { locationId = it.id },
                    )
                    if (locationId != null) TextButton(onClick = { locationId = null }) { Text(stringResource(Res.string.inventory_all)) }
                }
                FormSection(stringResource(Res.string.inventory_category)) {
                    FormDropdown(
                        value = data.categories.firstOrNull { it.id == categoryId }?.name,
                        placeholder = stringResource(Res.string.inventory_all),
                        options = data.categories,
                        optionLabel = { it.name },
                        onSelect = { categoryId = it.id },
                    )
                    if (categoryId != null) TextButton(onClick = { categoryId = null }) { Text(stringResource(Res.string.inventory_all)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(title, locationId, categoryId) }, enabled = title.isNotBlank() && !busy) {
                Text(stringResource(Res.string.inventory_new))
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

class InventoryAuditViewModel(
    private val auditId: String,
    private val devices: DeviceRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<InventoryAuditDetailResponse>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _rights = MutableStateFlow(false)
    val canWrite = _rights.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _closed = Channel<Unit>(Channel.BUFFERED)
    val closed = _closed.receiveAsFlow()
    private val _results = Channel<String>(Channel.BUFFERED)
    val results = _results.receiveAsFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()

    init {
        load()
        viewModelScope.launch { devices.rights().onSuccess { _rights.value = it.audits } }
        viewModelScope.launch { devices.auditsChanged.collect { load() } }
    }

    fun load() = viewModelScope.launch {
        devices.audit(auditId).fold(
            onSuccess = { _state.value = LoadState.Success(it) },
            onFailure = { _state.value = LoadState.Failure(it) },
        )
    }

    fun scan(code: String) = viewModelScope.launch {
        if (_busy.value || code.isBlank()) return@launch
        _busy.value = true
        devices.scanAudit(auditId, InventoryScanRequest(code.trim())).fold(
            onSuccess = { _results.send(it.result); load() },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }

    fun mark(itemId: String, found: Boolean) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        devices.markAuditItem(auditId, itemId, found).fold(
            onSuccess = { load() },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }

    fun close() = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        // Keine Bestandsänderung ohne explizite Auswahl: nur Inventur abschließen.
        devices.closeAudit(auditId, CloseInventoryAuditRequest()).fold(
            onSuccess = { _closed.send(Unit) },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }
}

@Composable
fun InventoryAuditScreen(auditId: String, navigator: Navigator) {
    val viewModel = koinViewModel<InventoryAuditViewModel>(key = "audit:$auditId") { parametersOf(auditId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val canWrite by viewModel.canWrite.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var code by rememberSaveable { mutableStateOf("") }
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(viewModel) { viewModel.closed.collect { navigator.back() } }
    LaunchedEffect(viewModel) { viewModel.results.collect { result = it; code = "" } }
    LaunchedEffect(viewModel) { viewModel.errors.collect { error = it } }
    error?.let { failure ->
        val message = errorMessage(failure)
        LaunchedEffect(failure) { snackbar.showSnackbar(message); error = null }
    }
    result?.let { value ->
        val label = when (value) {
            "found" -> stringResource(Res.string.inventory_found)
            "unexpected" -> stringResource(Res.string.inventory_unexpected)
            "again" -> stringResource(Res.string.inventory_again)
            else -> stringResource(Res.string.inventory_unknown)
        }
        LaunchedEffect(value, label) { snackbar.showSnackbar(label); result = null }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(Res.string.inventory_title), navigator) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            LoadState.Loading -> SkeletonList()
            is LoadState.Failure -> ErrorState(current.error, onRetry = viewModel::load)
            is LoadState.Success -> {
                val audit = current.data.audit
                val isOpen = audit.status == "open"
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Text(audit.title, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
                    val found = current.data.items.count { it.expected && it.foundAt != null }
                    val expected = current.data.items.count { it.expected }
                    val unexpected = current.data.items.count { !it.expected }
                    Text(
                        stringResource(Res.string.inventory_progress, found, expected, expected - found, unexpected),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    if (isOpen && canWrite) {
                        TextButton(onClick = { navigator.open(InventoryScanKey(auditId)) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(stringResource(Res.string.inventory_camera))
                        }
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = code, onValueChange = { code = it.take(500) },
                                label = { Text(stringResource(Res.string.inventory_code)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { viewModel.scan(code) }),
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = { viewModel.scan(code) }, enabled = code.isNotBlank() && !busy) {
                                Text(stringResource(Res.string.inventory_scan))
                            }
                        }
                    }
                    LazyColumn(Modifier.weight(1f)) {
                        items(current.data.items, key = { it.id }) { item ->
                            ListItem(
                                headlineContent = { Text(item.name ?: item.scannedCode ?: item.inventoryNumber.orEmpty()) },
                                supportingContent = { Text(item.inventoryNumber ?: item.scannedCode ?: "") },
                                leadingContent = if (isOpen && canWrite) {
                                    { Checkbox(checked = item.foundAt != null, onCheckedChange = { viewModel.mark(item.id, it) }, enabled = !busy) }
                                } else null,
                                trailingContent = {
                                    Text(stringResource(
                                        if (!item.expected) Res.string.inventory_unexpected
                                        else if (item.foundAt != null) Res.string.inventory_found
                                        else Res.string.inventory_missing,
                                    ))
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                    if (isOpen && canWrite) TextButton(
                        onClick = { confirmClose = true },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    ) { Text(stringResource(Res.string.inventory_close)) }
                }
            }
        }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(stringResource(Res.string.inventory_close)) },
        text = { Text(stringResource(Res.string.inventory_close_confirm)) },
        confirmButton = {
            TextButton(onClick = { confirmClose = false; viewModel.close() }, enabled = !busy) {
                Text(stringResource(Res.string.inventory_close))
            }
        },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
