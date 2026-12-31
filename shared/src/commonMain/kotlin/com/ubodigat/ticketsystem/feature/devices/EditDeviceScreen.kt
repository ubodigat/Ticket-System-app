package com.ubodigat.ticketsystem.feature.devices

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
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalShowMessage
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.model.AssetCategory
import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.data.DeviceDraft
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.DeviceDetailKey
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

data class EditDeviceData(val original: Device?, val categories: List<AssetCategory>, val locations: List<Location>)

data class EditDeviceForm(val draft: DeviceDraft, val saving: Boolean = false, val error: Throwable? = null)

/** Ergebnis: neu angelegt -> Detail oeffnen (statt Formular), geaendert -> zurueck. */
sealed interface DeviceSaveEvent {
    data class Created(val id: String) : DeviceSaveEvent
    data object Updated : DeviceSaveEvent
}

/**
 * Geraet anlegen ([deviceId] = null, optional mit gescanntem [scannedCode]) oder bearbeiten.
 * Nur Grunddaten wie im Web-Formular; Lebenszyklus, Wartung und Vertraege bleiben im Web.
 */
class EditDeviceViewModel(
    private val deviceId: String?,
    private val scannedCode: String?,
    private val devices: DeviceRepository,
    private val tickets: TicketRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<EditDeviceData>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _form = MutableStateFlow<EditDeviceForm?>(null)
    val form = _form.asStateFlow()
    private val _events = Channel<DeviceSaveEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val isNew get() = deviceId == null

    init { load() }

    fun load() {
        _state.value = LoadState.Loading
        viewModelScope.launch {
            val categories = async { devices.categories() }
            val locations = async { tickets.locations() }
            val original = deviceId?.let { devices.device(it) }
            val error = original?.exceptionOrNull() ?: categories.await().exceptionOrNull()
            if (error != null) {
                _state.value = LoadState.Failure(error)
                return@launch
            }
            val device = original?.getOrNull()
            val cats = categories.await().getOrDefault(emptyList())
            _state.value = LoadState.Success(EditDeviceData(device, cats, locations.await().getOrDefault(emptyList())))
            if (_form.value == null) {
                val draft = when {
                    device != null -> DeviceDraft.from(device)
                    scannedCode != null -> DeviceDraft.fromScannedCode(scannedCode)
                    else -> DeviceDraft()
                }
                _form.value = EditDeviceForm(if (draft.categoryId == null) draft.copy(categoryId = cats.singleOrNull()?.id) else draft)
            }
        }
    }

    fun update(transform: (DeviceDraft) -> DeviceDraft) = _form.update { it?.copy(draft = transform(it.draft), error = null) }

    fun save() {
        val data = (_state.value as? LoadState.Success)?.data ?: return
        val f = _form.value ?: return
        if (f.saving || !f.draft.canSave) return
        _form.update { it?.copy(saving = true, error = null) }
        viewModelScope.launch {
            val original = data.original
            val result = if (original == null) devices.create(f.draft) else devices.update(original, f.draft)
            result.fold(
                onSuccess = { saved ->
                    _form.update { it?.copy(saving = false) }
                    _events.send(if (original == null) DeviceSaveEvent.Created(saved.id) else DeviceSaveEvent.Updated)
                },
                onFailure = { e -> _form.update { it?.copy(saving = false, error = e) } },
            )
        }
    }
}

@Composable
fun EditDeviceScreen(deviceId: String?, scannedCode: String?, navigator: Navigator) {
    val viewModel = koinViewModel<EditDeviceViewModel>(key = "edit-device:$deviceId:$scannedCode") { parametersOf(deviceId, scannedCode) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val showMessage = LocalShowMessage.current
    val savedText = stringResource(Res.string.saved)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            showMessage(savedText)
            when (event) {
                is DeviceSaveEvent.Created -> navigator.replace(DeviceDetailKey(event.id))
                DeviceSaveEvent.Updated -> navigator.back()
            }
        }
    }
    val title = stringResource(if (viewModel.isNew) Res.string.device_new else Res.string.device_edit_title)

    Scaffold(topBar = { AppTopBar(title, navigator) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            val s = state
            val f = form
            when {
                s is LoadState.Failure -> ErrorState(s.error, onRetry = viewModel::load)
                s !is LoadState.Success || f == null -> SkeletonList(rows = 4)
                else -> DeviceForm(s.data, f, viewModel)
            }
        }
    }
}

@Composable
private fun DeviceForm(data: EditDeviceData, form: EditDeviceForm, viewModel: EditDeviceViewModel) {
    val draft = form.draft
    val none = stringResource(Res.string.ticket_category_none)
    Column(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FormSection(stringResource(Res.string.device_name), required = true) {
            FormTextField(
                value = draft.name,
                onValueChange = { v -> viewModel.update { it.copy(name = v.take(255)) } },
                placeholder = stringResource(Res.string.device_name_hint),
            )
        }
        FormSection(stringResource(Res.string.ticket_category), required = true) {
            if (data.categories.isEmpty()) {
                Text(stringResource(Res.string.device_categories_missing), color = MaterialTheme.colorScheme.error)
            } else {
                FormDropdown(
                    value = data.categories.firstOrNull { it.id == draft.categoryId }?.name,
                    placeholder = stringResource(Res.string.ticket_category_hint),
                    options = data.categories,
                    optionLabel = { it.name },
                    onSelect = { c -> viewModel.update { it.copy(categoryId = c.id) } },
                )
            }
        }
        FormSection(stringResource(Res.string.device_inventory_number)) {
            val prefix = data.categories.firstOrNull { it.id == draft.categoryId }?.inventoryPrefix
            FormTextField(
                value = draft.inventoryNumber,
                onValueChange = { v -> viewModel.update { it.copy(inventoryNumber = v.take(64)) } },
                placeholder = prefix?.let { "$it…" } ?: stringResource(Res.string.device_inventory_auto),
                isError = !draft.inventoryNumberValid,
                supportingText = stringResource(if (draft.inventoryNumberValid) Res.string.device_inventory_hint else Res.string.device_inventory_invalid),
            )
        }
        DeviceTextField(Res.string.device_manufacturer, draft.manufacturer, 255) { v -> viewModel.update { it.copy(manufacturer = v) } }
        DeviceTextField(Res.string.device_model, draft.model, 255) { v -> viewModel.update { it.copy(model = v) } }
        DeviceTextField(Res.string.device_serial, draft.serialNumber, 128) { v -> viewModel.update { it.copy(serialNumber = v) } }
        if (data.locations.isNotEmpty()) FormSection(stringResource(Res.string.ticket_location)) {
            FormDropdown(
                value = data.locations.firstOrNull { it.id == draft.locationId }?.name ?: none,
                placeholder = stringResource(Res.string.ticket_location_hint),
                options = listOf<Location?>(null) + data.locations,
                optionLabel = { it?.name ?: none },
                onSelect = { l -> viewModel.update { it.copy(locationId = l?.id) } },
            )
        }
        DeviceTextField(Res.string.device_location_detail, draft.locationDetail, 255) { v -> viewModel.update { it.copy(locationDetail = v) } }
        DeviceTextField(Res.string.device_cost_center, draft.costCenter, 64) { v -> viewModel.update { it.copy(costCenter = v) } }
        FormSection(stringResource(Res.string.device_notes)) {
            FormTextField(
                value = draft.notes,
                onValueChange = { v -> viewModel.update { it.copy(notes = v.take(5000)) } },
                placeholder = stringResource(Res.string.device_notes),
                singleLine = false,
                minLines = 3,
            )
        }
        form.error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Button(
            onClick = viewModel::save,
            enabled = !form.saving && draft.canSave,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            if (form.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(stringResource(Res.string.action_save), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun DeviceTextField(label: org.jetbrains.compose.resources.StringResource, value: String, maxLength: Int, onChange: (String) -> Unit) {
    val text = stringResource(label)
    FormSection(text) {
        FormTextField(value = value, onValueChange = { onChange(it.take(maxLength)) }, placeholder = text)
    }
}
