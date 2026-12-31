@file:OptIn(ExperimentalForeignApi::class)

package com.ubodigat.ticketsystem.platform

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVMetadataObjectTypeDataMatrixCode
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.hasTorch
import platform.AVFoundation.requestAccessForMediaType
import platform.AVFoundation.torchMode
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/** Gleiche Codearten wie der ML-Kit-Scanner auf Android (Etiketten: QR, DataMatrix, gaengige Strichcodes). */
private val SUPPORTED_TYPES = listOf(
    AVMetadataObjectTypeQRCode, AVMetadataObjectTypeDataMatrixCode, AVMetadataObjectTypeCode128Code,
    AVMetadataObjectTypeCode39Code, AVMetadataObjectTypeCode93Code, AVMetadataObjectTypeEAN13Code,
    AVMetadataObjectTypeEAN8Code, AVMetadataObjectTypeUPCECode, AVMetadataObjectTypeITF14Code,
)

/** Vorschau, deren Kameraebene immer die ganze Flaeche fuellt (auch nach Drehen/Groessenaenderung). */
private class PreviewView(val previewLayer: AVCaptureVideoPreviewLayer) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        backgroundColor = UIColor.blackColor
        previewLayer.videoGravity = AVLayerVideoGravityResizeAspectFill
        layer.addSublayer(previewLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        previewLayer.frame = bounds
        CATransaction.commit()
    }
}

private class MetadataDelegate(private val onCode: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue }
            ?.takeIf { it.isNotBlank() }
            ?.let(onCode)
    }
}

/** Kamera-Sitzung: Start/Stopp laufen im Hintergrund (Apple-Vorgabe), Treffer kommen auf dem Hauptthread an. */
private class ScannerController(private val device: AVCaptureDevice, onCode: (String) -> Unit) {
    private val session = AVCaptureSession()
    private val delegate = MetadataDelegate(onCode)
    val view = PreviewView(AVCaptureVideoPreviewLayer(session = session))

    /** false: Kamera konnte nicht eingebunden werden (z. B. von einer anderen App belegt). */
    fun configure(): Boolean {
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, error = null) as? AVCaptureDeviceInput ?: return false
        if (!session.canAddInput(input)) return false
        session.addInput(input)
        val output = AVCaptureMetadataOutput()
        if (!session.canAddOutput(output)) return false
        session.addOutput(output)
        output.setMetadataObjectsDelegate(delegate, queue = dispatch_get_main_queue())
        val available = output.availableMetadataObjectTypes.toSet()
        output.metadataObjectTypes = SUPPORTED_TYPES.filter { it in available }
        return true
    }

    fun start() = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
    fun stop() = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.stopRunning() }

    fun setTorch(on: Boolean) {
        if (!device.hasTorch) return
        if (device.lockForConfiguration(null)) {
            device.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff
            device.unlockForConfiguration()
        }
    }
}

private suspend fun cameraPermission(): Boolean = when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
    AVAuthorizationStatusAuthorized -> true
    AVAuthorizationStatusNotDetermined -> suspendCancellableCoroutine { cont ->
        AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
            dispatch_async(dispatch_get_main_queue()) { if (cont.isActive) cont.resume(granted) }
        }
    }
    else -> false // abgelehnt oder per Bildschirmzeit/MDM eingeschraenkt
}

@Composable
actual fun BarcodeScannerView(
    torchOn: Boolean,
    onCode: (String) -> Unit,
    onStatus: (ScannerStatus) -> Unit,
    modifier: Modifier,
) {
    val currentOnCode by rememberUpdatedState(onCode)
    val currentOnStatus by rememberUpdatedState(onStatus)
    var controller by remember { mutableStateOf<ScannerController?>(null) }

    LaunchedEffect(Unit) {
        currentOnStatus(ScannerStatus.STARTING)
        if (!cameraPermission()) {
            currentOnStatus(ScannerStatus.PERMISSION_DENIED)
            return@LaunchedEffect
        }
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        val created = device?.let { ScannerController(it) { code -> currentOnCode(code) } }
        if (created == null || !created.configure()) {
            currentOnStatus(ScannerStatus.UNAVAILABLE)
            return@LaunchedEffect
        }
        controller = created
    }

    val active = controller
    if (active == null) {
        Box(modifier)
        return
    }
    DisposableEffect(active) {
        active.start()
        currentOnStatus(ScannerStatus.RUNNING)
        onDispose {
            active.setTorch(false)
            active.stop()
        }
    }
    LaunchedEffect(active, torchOn) { active.setTorch(torchOn) }
    UIKitView(factory = { active.view }, modifier = modifier)
}
