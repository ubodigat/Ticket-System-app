package com.ubodigat.ticketsystem.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.ubodigat.ticketsystem.core.platform.AndroidPickedFile
import com.ubodigat.ticketsystem.core.platform.PickedFile
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.Executors

actual val isIosPlatform: Boolean get() = false

@Composable
actual fun dynamicColorScheme(dark: Boolean): ColorScheme? {
    if (!supportsDynamicColor) return null
    val context = LocalContext.current
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}

actual val supportsDynamicColor: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

actual fun formatLocalDate(date: LocalDate, style: DateStyle): String {
    val format = if (style == DateStyle.FULL) FormatStyle.FULL else FormatStyle.MEDIUM
    return date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(format).withLocale(Locale.getDefault()))
}

actual fun formatLocalTime(time: LocalTime): String =
    time.toJavaLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()))

actual fun formatMonthYear(year: Int, month: Int): String =
    YearMonth.of(year, month).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault()))

actual fun currentLanguageName(): String {
    val locale = Locale.getDefault()
    return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

actual fun decodeImage(bytes: ByteArray, maxDimension: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

actual fun fullWidthDialogProperties() =
    DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun rememberSystemSettings(): SystemSettings {
    val context = LocalContext.current
    return remember(context) {
        object : SystemSettings {
            override fun openAppSettings() {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }

            override val openLanguageSettings: (() -> Unit)? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                } else null
        }
    }
}

@Composable
actual fun rememberDeviceAuthAvailable(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
}

/** Ab Android 17 (API 37) braucht der Zugriff auf Server im lokalen Netz eine Laufzeitberechtigung. */
private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
actual fun rememberLocalNetworkPermission(onResult: (granted: Boolean) -> Unit): PermissionGate {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { currentOnResult(it) }
    return remember(context, launcher) {
        object : PermissionGate {
            override fun isGranted() = Build.VERSION.SDK_INT < 37 ||
                ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED

            override fun shouldShowRationale() =
                context.findActivity()?.shouldShowRequestPermissionRationale(LOCAL_NETWORK_PERMISSION) == true

            override fun request() = launcher.launch(LOCAL_NETWORK_PERMISSION)
        }
    }
}

@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnPicked by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) currentOnPicked(uris.map { AndroidPickedFile(context.contentResolver, it) })
    }
    return remember(launcher) { { launcher.launch(arrayOf("*/*")) } }
}

/** CameraX-Vorschau mit ML-Kit-Analyse. Erkennt QR, Data Matrix und gaengige 1D-Codes (Inventaretiketten). */
@Composable
actual fun BarcodeScannerView(
    torchOn: Boolean,
    onCode: (String) -> Unit,
    onStatus: (ScannerStatus) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val currentOnStatus by rememberUpdatedState(onStatus)
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        if (!it) currentOnStatus(ScannerStatus.PERMISSION_DENIED)
    }
    LaunchedEffect(Unit) {
        if (granted) currentOnStatus(ScannerStatus.STARTING) else permission.launch(Manifest.permission.CAMERA)
    }
    if (granted) CameraPreview(torchOn, onCode, onStatus, modifier)
}

@Composable
private fun CameraPreview(torch: Boolean, onCode: (String) -> Unit, onStatus: (ScannerStatus) -> Unit, modifier: Modifier) {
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
    val currentOnStatus by rememberUpdatedState(onStatus)

    DisposableEffect(lifecycleOwner) {
        controller.setImageAnalysisAnalyzer(executor) { proxy -> analyze(proxy, scanner) { currentOnCode(it) } }
        runCatching { controller.bindToLifecycle(lifecycleOwner) }
            .onSuccess { currentOnStatus(ScannerStatus.RUNNING) }
            .onFailure { currentOnStatus(ScannerStatus.UNAVAILABLE) }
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
        modifier = modifier.fillMaxSize(),
    )
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun analyze(proxy: ImageProxy, scanner: BarcodeScanner, onCode: (String) -> Unit) {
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
