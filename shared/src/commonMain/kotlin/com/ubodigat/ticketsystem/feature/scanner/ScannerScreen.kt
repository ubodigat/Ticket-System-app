package com.ubodigat.ticketsystem.feature.scanner

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.NoPhotography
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.MessageState
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.navigation.DeviceDetailKey
import com.ubodigat.ticketsystem.navigation.Navigator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject

data class ScanUiState(val looking: Boolean = false, val lastCode: String? = null, val error: Throwable? = null)

@HiltViewModel
class ScannerViewModel @Inject constructor(private val devices: DeviceRepository) : ViewModel() {
    private val _state = MutableStateFlow(ScanUiState())
    val state = _state.asStateFlow()
    private val _found = Channel<com.ubodigat.ticketsystem.core.model.Device>(Channel.CONFLATED)
    val found = _found.receiveAsFlow()

    /** Ein Code wird nur einmal nachgeschlagen, bis ein anderer erkannt wird (sonst Anfrage-Flut je Kamerabild). */
    fun onCode(raw: String, manual: Boolean = false) {
        val code = raw.trim()
        val s = _state.value
        if (code.isEmpty() || s.looking || (!manual && code == s.lastCode)) return
        _state.value = s.copy(looking = true, lastCode = code, error = null)
        viewModelScope.launch {
            devices.lookup(code).fold(
                onSuccess = { _found.send(it); _state.value = _state.value.copy(looking = false) },
                onFailure = { _state.value = _state.value.copy(looking = false, error = it) },
            )
        }
    }

    /** Auswahlmodus (Ticket erstellen): Ergebnis an das Formular zurueckgeben statt Geraet zu oeffnen. */
    fun offerPicked(device: com.ubodigat.ticketsystem.core.model.Device) = devices.offerPicked(device)
}

/** [pickMode]: Geraet fuer "Ticket erstellen" scannen und danach zurueck zum Formular. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(navigator: Navigator, pickMode: Boolean = false, viewModel: ScannerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted && !asked) permission.launch(Manifest.permission.CAMERA) }
    LaunchedEffect(viewModel, pickMode) {
        viewModel.found.collect { device ->
            if (pickMode) { viewModel.offerPicked(device); navigator.back() } else navigator.replace(DeviceDetailKey(device.id))
        }
    }
    var torch by remember { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = navigator::back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (granted) IconButton(onClick = { torch = !torch }) {
                        Icon(
                            if (torch) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn,
                            contentDescription = stringResource(R.string.scan_torch),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (granted) {
                    CameraPreview(torch = torch, onCode = viewModel::onCode)
                    Box(Modifier.size(240.dp).border(3.dp, Color.White.copy(alpha = 0.85f), MaterialTheme.shapes.large))
                    if (state.looking) CircularProgressIndicator()
                } else {
                    MessageState(
                        icon = Icons.Outlined.NoPhotography,
                        title = stringResource(R.string.scan_permission_title),
                        body = stringResource(R.string.scan_permission_body),
                        action = { FilledTonalButton(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.scan_permission_grant)) } },
                    )
                }
            }
            Surface(tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.error?.let { error ->
                        val text = if (error is ApiError.Server && error.status == 404) stringResource(R.string.scan_not_found, state.lastCode.orEmpty())
                        else errorMessage(error)
                        Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(stringResource(R.string.scan_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manual,
                            onValueChange = { manual = it },
                            label = { Text(stringResource(R.string.scan_manual)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { viewModel.onCode(manual, manual = true) }),
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = { viewModel.onCode(manual, manual = true) }, enabled = manual.isNotBlank() && !state.looking) {
                            Text(stringResource(R.string.scan_lookup))
                        }
                    }
                }
            }
        }
    }
}

/** CameraX-Vorschau mit ML-Kit-Analyse. Erkennt QR, Data Matrix und gaengige 1D-Codes (Inventaretiketten). */
@Composable
private fun CameraPreview(torch: Boolean, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { LifecycleCameraController(context) }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
            ).build(),
        )
    }
    val executor = remember { Executors.newSingleThreadExecutor() }

    val currentOnCode by rememberUpdatedState(onCode)
    DisposableEffect(lifecycleOwner) {
        controller.setImageAnalysisAnalyzer(executor) { proxy -> analyze(proxy, scanner) { currentOnCode(it) } }
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            scanner.close()
            executor.shutdown()
        }
    }
    LaunchedEffect(torch) { controller.enableTorch(torch) }

    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                this.controller = controller
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun analyze(proxy: ImageProxy, scanner: com.google.mlkit.vision.barcode.BarcodeScanner, onCode: (String) -> Unit) {
    val media = proxy.image
    if (media == null) {
        proxy.close()
        return
    }
    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
    scanner.process(image)
        .addOnSuccessListener { codes -> codes.firstNotNullOfOrNull { it.rawValue }?.let(onCode) }
        .addOnCompleteListener { proxy.close() }
}
