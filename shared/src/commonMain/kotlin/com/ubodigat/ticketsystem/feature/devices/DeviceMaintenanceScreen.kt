package com.ubodigat.ticketsystem.feature.devices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FormDateTimeField
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.SectionTitle
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.now
import com.ubodigat.ticketsystem.core.designsystem.toLocal
import com.ubodigat.ticketsystem.core.model.DeviceMaintenanceResponse
import com.ubodigat.ticketsystem.core.model.MaintenanceChecklistItem
import com.ubodigat.ticketsystem.core.model.MaintenancePlan
import com.ubodigat.ticketsystem.core.model.MaintenanceRecord
import com.ubodigat.ticketsystem.core.network.CreateMaintenancePlanRequest
import com.ubodigat.ticketsystem.core.network.CreateMaintenanceRecordRequest
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Edit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

data class DeviceMaintenanceData(val value: DeviceMaintenanceResponse, val canWrite: Boolean)

class DeviceMaintenanceViewModel(private val deviceId: String, private val devices: DeviceRepository) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<DeviceMaintenanceData>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()

    init {
        load()
        viewModelScope.launch { devices.maintenanceChanged.collect { if (it == deviceId) load() } }
    }

    fun load() = viewModelScope.launch {
        val rights = devices.deviceWithRights(deviceId)
        val data = devices.maintenance(deviceId)
        val failure = rights.exceptionOrNull() ?: data.exceptionOrNull()
        if (failure != null) _state.value = LoadState.Failure(failure)
        else _state.value = LoadState.Success(DeviceMaintenanceData(data.getOrThrow(), rights.getOrThrow().can.maintenance))
    }

    fun createPlan(request: CreateMaintenancePlanRequest) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        devices.createPlan(deviceId, request).onFailure { _errors.send(it); load() }
        _busy.value = false
    }

    fun updatePlan(plan: MaintenancePlan, request: CreateMaintenancePlanRequest) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        devices.updatePlan(deviceId, plan.id, request).onFailure { _errors.send(it); load() }
        _busy.value = false
    }

    fun setActive(plan: MaintenancePlan, active: Boolean) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        devices.setPlanActive(deviceId, plan.id, active).onFailure { _errors.send(it); load() }
        _busy.value = false
    }

    fun record(request: CreateMaintenanceRecordRequest) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        devices.recordMaintenance(deviceId, request).onFailure { _errors.send(it); load() }
        _busy.value = false
    }
}

@Composable
fun DeviceMaintenanceScreen(deviceId: String, navigator: Navigator) {
    val viewModel = koinViewModel<DeviceMaintenanceViewModel>(key = "maintenance:" + deviceId) { parametersOf(deviceId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var addingPlan by rememberSaveable { mutableStateOf(false) }
    var editingPlan by remember { mutableStateOf<MaintenancePlan?>(null) }
    var selectedRecord by remember { mutableStateOf<MaintenanceRecord?>(null) }
    var addingRecord by rememberSaveable { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) { viewModel.errors.collect { failure = it } }
    failure?.let { error ->
        val message = errorMessage(error)
        LaunchedEffect(error) { snackbar.showSnackbar(message); failure = null }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(Res.string.maintenance_title), navigator) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when (val current = state) {
            LoadState.Loading -> SkeletonList()
            is LoadState.Failure -> ErrorState(current.error, onRetry = viewModel::load)
            is LoadState.Success -> {
                val data = current.data
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (data.canWrite) Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { addingPlan = true }, enabled = !busy) {
                            Text(stringResource(Res.string.maintenance_new_plan))
                        }
                        OutlinedButton(onClick = { addingRecord = true }, enabled = !busy) {
                            Text(stringResource(Res.string.maintenance_new_record))
                        }
                    }
                    if (data.value.plans.isEmpty() && data.value.records.isEmpty()) EmptyState(stringResource(Res.string.maintenance_empty))
                    else LazyColumn {
                        item { SectionTitle(stringResource(Res.string.maintenance_plans)) }
                        items(data.value.plans, key = { "p:" + it.id }) { plan ->
                            ListItem(
                                headlineContent = { Text(plan.title) },
                                supportingContent = { Text(maintenanceKindLabel(plan.kind) + " · " + plan.nextDue) },
                                trailingContent = {
                                    if (data.canWrite) Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { editingPlan = plan }, enabled = !busy) {
                                            Icon(Icons.Outlined.Edit, contentDescription = stringResource(Res.string.maintenance_edit_plan))
                                        }
                                        Switch(checked = plan.active, onCheckedChange = { viewModel.setActive(plan, it) }, enabled = !busy)
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                        item { SectionTitle(stringResource(Res.string.maintenance_records)) }
                        items(data.value.records, key = { "r:" + it.id }) { record ->
                            ListItem(
                                modifier = Modifier.clickable { selectedRecord = record },
                                headlineContent = { Text(record.title) },
                                supportingContent = { Text(record.performedOn + record.performedBy?.let { " · $it" }.orEmpty()) },
                                trailingContent = { Text(maintenanceResultLabel(record.result)) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                if (addingPlan) PlanDialog(null, busy, { addingPlan = false }) {
                    addingPlan = false
                    viewModel.createPlan(it)
                }
                editingPlan?.let { plan -> PlanDialog(plan, busy, { editingPlan = null }) {
                    editingPlan = null
                    viewModel.updatePlan(plan, it)
                } }
                if (addingRecord) RecordDialog(data.value.plans, busy, { addingRecord = false }) {
                    addingRecord = false
                    viewModel.record(it)
                }
                selectedRecord?.let { record -> MaintenanceRecordDialog(record) { selectedRecord = null } }
            }
        }
    }
}

@Composable
private fun MaintenanceRecordDialog(record: MaintenanceRecord, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(record.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(record.performedOn + " · " + maintenanceResultLabel(record.result))
                record.performedBy?.takeIf(String::isNotBlank)?.let {
                    Text(stringResource(Res.string.maintenance_performed_by) + ": " + it)
                }
                record.cost?.let { Text(stringResource(Res.string.maintenance_cost) + ": " + it.toString()) }
                record.notes?.takeIf(String::isNotBlank)?.let { Text(it) }
                record.checklist.forEach { item ->
                    Text((if (item.ok == true) "✓ " else "○ ") + item.label)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_close)) } },
    )
}

@Composable
private fun maintenanceKindLabel(kind: String): String = stringResource(when (kind) {
    "inspection" -> Res.string.maintenance_kind_inspection
    "calibration" -> Res.string.maintenance_kind_calibration
    "cleaning" -> Res.string.maintenance_kind_cleaning
    "update" -> Res.string.maintenance_kind_update
    "other" -> Res.string.maintenance_kind_other
    else -> Res.string.maintenance_kind_maintenance
})

@Composable
private fun maintenanceResultLabel(result: String): String = stringResource(when (result) {
    "passed" -> Res.string.maintenance_result_passed
    "failed" -> Res.string.maintenance_result_failed
    "partial" -> Res.string.maintenance_result_partial
    else -> Res.string.maintenance_result_done
})

@Composable
private fun MaintenanceKindSelector(value: String, onChange: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("maintenance", "inspection", "calibration", "cleaning", "update", "other").forEach { kind ->
            FilterChip(selected = kind == value, onClick = { onChange(kind) }, label = { Text(maintenanceKindLabel(kind)) })
        }
    }
}

@Composable
private fun PlanDialog(plan: MaintenancePlan?, busy: Boolean, onDismiss: () -> Unit, onSave: (CreateMaintenancePlanRequest) -> Unit) {
    var kind by rememberSaveable(plan?.id) { mutableStateOf(plan?.kind ?: "maintenance") }
    var title by rememberSaveable(plan?.id) { mutableStateOf(plan?.title.orEmpty()) }
    var months by rememberSaveable(plan?.id) { mutableStateOf(plan?.intervalMonths?.toString() ?: "12") }
    var due by remember(plan?.id) { mutableStateOf<Instant?>(plan?.nextDue?.let { LocalDate.parse(it).atStartOfDayIn(TimeZone.currentSystemDefault()) }) }
    var checklistText by rememberSaveable(plan?.id) { mutableStateOf(plan?.checklist?.joinToString("\n") { it.label }.orEmpty()) }
    val interval = months.toIntOrNull()
    val valid = title.isNotBlank() && interval != null && interval in 1..240 && due != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (plan == null) Res.string.maintenance_new_plan else Res.string.maintenance_edit_plan)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.maintenance_kind), required = true) { MaintenanceKindSelector(kind) { kind = it } }
                FormSection(stringResource(Res.string.maintenance_name), required = true) {
                    FormTextField(title, { title = it.take(160) }, placeholder = stringResource(Res.string.maintenance_name))
                }
                OutlinedTextField(
                    value = months, onValueChange = { months = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(Res.string.maintenance_interval)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                )
                FormSection(stringResource(Res.string.maintenance_next_due), required = true) {
                    FormDateTimeField(due, { due = it }, stringResource(Res.string.maintenance_next_due), withTime = false)
                }
                FormSection(stringResource(Res.string.maintenance_checklist)) {
                    FormTextField(checklistText, { checklistText = it.take(4000) },
                        placeholder = stringResource(Res.string.maintenance_checklist), singleLine = false, minLines = 2)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(CreateMaintenancePlanRequest(
                        kind = kind, title = title.trim(), intervalMonths = interval ?: 12,
                        nextDue = due!!.toLocal().date.toString(),
                        responsibleUserId = plan?.responsibleUserId, reminderDays = plan?.reminderDays,
                        active = plan?.active ?: true,
                        checklist = checklistText.lines().map(String::trim).filter(String::isNotEmpty).take(50)
                            .map { MaintenanceChecklistItem(it.take(200)) },
                    ))
                }, enabled = valid && !busy,
            ) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

@Composable
private fun RecordDialog(
    plans: List<MaintenancePlan>, busy: Boolean, onDismiss: () -> Unit,
    onSave: (CreateMaintenanceRecordRequest) -> Unit,
) {
    var planId by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf("maintenance") }
    var title by rememberSaveable { mutableStateOf("") }
    var performed by remember { mutableStateOf<Instant?>(now()) }
    var result by rememberSaveable { mutableStateOf("done") }
    var notes by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var performedBy by rememberSaveable { mutableStateOf("") }
    var checklist by remember { mutableStateOf<List<MaintenanceChecklistItem>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.maintenance_new_record)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.maintenance_plan_optional)) {
                    FormDropdown(
                        value = plans.firstOrNull { it.id == planId }?.title,
                        placeholder = stringResource(Res.string.maintenance_plan_optional),
                        options = plans, optionLabel = { it.title },
                        onSelect = { plan ->
                            planId = plan.id
                            kind = plan.kind
                            title = plan.title
                            checklist = plan.checklist
                        },
                    )
                    if (planId != null) TextButton(onClick = { planId = null; checklist = emptyList() }) {
                        Text(stringResource(Res.string.action_remove))
                    }
                }
                FormSection(stringResource(Res.string.maintenance_kind), required = true) { MaintenanceKindSelector(kind) { kind = it } }
                FormSection(stringResource(Res.string.maintenance_name), required = true) {
                    FormTextField(title, { title = it.take(160) }, placeholder = stringResource(Res.string.maintenance_name))
                }
                FormSection(stringResource(Res.string.maintenance_performed_on), required = true) {
                    FormDateTimeField(performed, { performed = it }, stringResource(Res.string.maintenance_performed_on), withTime = false)
                }
                FormSection(stringResource(Res.string.maintenance_result), required = true) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("done", "passed", "failed", "partial").forEach { option ->
                            FilterChip(selected = option == result, onClick = { result = option }, label = { Text(maintenanceResultLabel(option)) })
                        }
                    }
                }
                if (checklist.isNotEmpty()) FormSection(stringResource(Res.string.maintenance_checklist)) {
                    checklist.forEachIndexed { index, item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.ok == true, onCheckedChange = { checked ->
                                checklist = checklist.mapIndexed { i, value -> if (i == index) value.copy(ok = checked) else value }
                            })
                            Text(item.label)
                        }
                    }
                }
                OutlinedTextField(
                    value = cost, onValueChange = { input ->
                        val normalized = input.replace(',', '.')
                        if (normalized.length <= 18 && normalized.all { it.isDigit() || it == '.' } && normalized.count { it == '.' } <= 1) cost = normalized
                    },
                    label = { Text(stringResource(Res.string.maintenance_cost)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                )
                FormSection(stringResource(Res.string.maintenance_performed_by)) {
                    FormTextField(performedBy, { performedBy = it.take(160) },
                        placeholder = stringResource(Res.string.maintenance_performed_by))
                }
                FormSection(stringResource(Res.string.maintenance_notes)) {
                    FormTextField(notes, { notes = it.take(5000) },
                        placeholder = stringResource(Res.string.maintenance_notes), singleLine = false, minLines = 3)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(CreateMaintenanceRecordRequest(
                        planId = planId, kind = kind, title = title.trim(),
                        performedOn = performed!!.toLocal().date.toString(), result = result,
                        cost = cost.toDoubleOrNull(), performedBy = performedBy.trim().ifBlank { null },
                        checklist = checklist, notes = notes.trim().ifBlank { null },
                    ))
                }, enabled = title.isNotBlank() && performed != null &&
                    (cost.isBlank() || (cost.toDoubleOrNull()?.let { it in 0.0..9_999_999_999.0 } == true)) && !busy,
            ) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
