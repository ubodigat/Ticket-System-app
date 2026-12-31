package com.ubodigat.ticketsystem.feature.scanner

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.designsystem.MessageState
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.core.network.InventoryScanRequest
import com.ubodigat.ticketsystem.navigation.DeviceDetailKey
import com.ubodigat.ticketsystem.navigation.EditDeviceKey
import com.ubodigat.ticketsystem.shared.icons.outlined.Add
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.platform.BarcodeScannerView
import com.ubodigat.ticketsystem.platform.ScannerStatus
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.platform.platformBackIcon
import com.ubodigat.ticketsystem.shared.icons.outlined.FlashlightOff
import com.ubodigat.ticketsystem.shared.icons.outlined.FlashlightOn
import com.ubodigat.ticketsystem.shared.icons.outlined.NoPhotography
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

data class ScanUiState(
    val looking: Boolean = false,
    val lastCode: String? = null,
    val error: Throwable? = null,
    /** Unbekannter Code und Recht "edit": "Geraet mit diesem Code anlegen" anbieten. */
    val canCreate: Boolean = false,
) {
    val notFound get() = (error as? ApiError.Server)?.status == 404
}

class ScannerViewModel(private val devices: DeviceRepository) : ViewModel() {
    private val _state = MutableStateFlow(ScanUiState())
    val state = _state.asStateFlow()
    private val _found = Channel<Device>(Channel.CONFLATED)
    val found = _found.receiveAsFlow()
    private val _inventoryRecorded = Channel<Unit>(Channel.CONFLATED)
    val inventoryRecorded = _inventoryRecorded.receiveAsFlow()

    /** Ein Code wird nur einmal nachgeschlagen, bis ein anderer erkannt wird (sonst Anfrage-Flut je Kamerabild). */
    fun onCode(raw: String, manual: Boolean = false) {
        val code = raw.trim()
        val s = _state.value
        if (code.isEmpty() || s.looking || (!manual && code == s.lastCode)) return
        _state.value = s.copy(looking = true, lastCode = code, error = null, canCreate = false)
        viewModelScope.launch {
            devices.lookup(code).fold(
                onSuccess = { _found.send(it); _state.value = _state.value.copy(looking = false) },
                onFailure = { e ->
                    val canCreate = (e as? ApiError.Server)?.status == 404 && devices.canEdit()
                    _state.value = _state.value.copy(looking = false, error = e, canCreate = canCreate)
                },
            )
        }
    }

    /** Inventurcode serverseitig buchen; erneute Scans liefern 'again' statt eines zweiten Eintrags. */
    fun onInventoryCode(auditId: String, raw: String, manual: Boolean = false) {
        val code = raw.trim()
        val s = _state.value
        if (code.isEmpty() || s.looking || (!manual && code == s.lastCode)) return
        _state.value = s.copy(looking = true, lastCode = code, error = null, canCreate = false)
        viewModelScope.launch {
            devices.scanAudit(auditId, InventoryScanRequest(code)).fold(
                onSuccess = { _state.value = _state.value.copy(looking = false); _inventoryRecorded.send(Unit) },
                onFailure = { _state.value = _state.value.copy(looking = false, error = it) },
            )
        }
    }

    /** Auswahlmodus (Ticket erstellen): Ergebnis an das Formular zurueckgeben statt Geraet zu oeffnen. */
    fun offerPicked(device: Device) = devices.offerPicked(device)
}

/** [pickMode]: Geraet fuer "Ticket erstellen" scannen und danach zurueck zum Formular. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(navigator: Navigator, pickMode: Boolean = false, inventoryAuditId: String? = null, viewModel: ScannerViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var status by remember { mutableStateOf(ScannerStatus.STARTING) }
    // Erneuter Versuch (z. B. Berechtigung doch erteilen) startet die Kamera-Komponente neu.
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(viewModel, pickMode) {
        viewModel.found.collect { device ->
            if (pickMode) { viewModel.offerPicked(device); navigator.back() } else navigator.replace(DeviceDetailKey(device.id))
        }
    }
    LaunchedEffect(viewModel, inventoryAuditId) {
        if (inventoryAuditId != null) viewModel.inventoryRecorded.collect { navigator.back() }
    }
    var torch by remember { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf("") }
    val cameraUsable = status == ScannerStatus.STARTING || status == ScannerStatus.RUNNING

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = navigator::back) {
                        Icon(platformBackIcon, contentDescription = stringResource(Res.string.action_back))
                    }
                },
                actions = {
                    if (status == ScannerStatus.RUNNING) IconButton(onClick = { torch = !torch }) {
                        Icon(
                            if (torch) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn,
                            contentDescription = stringResource(Res.string.scan_torch),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (cameraUsable) {
                    key(attempt) {
                        BarcodeScannerView(
                            torchOn = torch,
                            onCode = { raw ->
                                if (inventoryAuditId != null) viewModel.onInventoryCode(inventoryAuditId, raw)
                                else viewModel.onCode(raw)
                            },
                            onStatus = { status = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (status == ScannerStatus.RUNNING) {
                        Box(Modifier.size(240.dp).border(3.dp, Color.White.copy(alpha = 0.85f), MaterialTheme.shapes.large))
                    }
                    if (state.looking) CircularProgressIndicator()
                } else if (status == ScannerStatus.PERMISSION_DENIED) {
                    MessageState(
                        icon = Icons.Outlined.NoPhotography,
                        title = stringResource(Res.string.scan_permission_title),
                        body = stringResource(Res.string.scan_permission_body),
                        action = {
                            FilledTonalButton(onClick = { status = ScannerStatus.STARTING; attempt++ }) {
                                Text(stringResource(Res.string.scan_permission_grant))
                            }
                        },
                    )
                } else {
                    MessageState(
                        icon = Icons.Outlined.NoPhotography,
                        title = stringResource(Res.string.scan_unavailable_title),
                        body = stringResource(Res.string.scan_unavailable_body),
                    )
                }
            }
            Surface(tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.error?.let { error ->
                        val text = if (state.notFound) stringResource(Res.string.scan_not_found, state.lastCode.orEmpty())
                        else errorMessage(error)
                        Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        // Nicht im Auswahlmodus: dort wird ein vorhandenes Geraet fuer ein Ticket gesucht.
                        if (state.notFound && state.canCreate && !pickMode && inventoryAuditId == null) {
                            FilledTonalButton(onClick = { navigator.replace(EditDeviceKey(code = state.lastCode)) }) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Text(stringResource(Res.string.scan_create_device), Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    Text(stringResource(Res.string.scan_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manual,
                            onValueChange = { manual = it },
                            label = { Text(stringResource(Res.string.scan_manual)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (inventoryAuditId != null) viewModel.onInventoryCode(inventoryAuditId, manual, manual = true)
                                else viewModel.onCode(manual, manual = true)
                            }),
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = {
                            if (inventoryAuditId != null) viewModel.onInventoryCode(inventoryAuditId, manual, manual = true)
                            else viewModel.onCode(manual, manual = true)
                        }, enabled = manual.isNotBlank() && !state.looking) {
                            Text(stringResource(Res.string.scan_lookup))
                        }
                    }
                }
            }
        }
    }
}
