package com.ubodigat.ticketsystem.platform

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.DialogProperties
import com.ubodigat.ticketsystem.core.platform.PickedFile
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toNSDateComponents
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForLanguageCode
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

actual val isIosPlatform: Boolean get() = true

@Composable
actual fun dynamicColorScheme(dark: Boolean): ColorScheme? = null

actual val supportsDynamicColor: Boolean get() = false

private fun formatter(date: Int, time: Int) = NSDateFormatter().apply {
    locale = NSLocale.currentLocale
    dateStyle = date.toULong()
    timeStyle = time.toULong()
}

private fun NSDateComponents.toDate(): NSDate? = NSCalendar.currentCalendar.dateFromComponents(this)

actual fun formatLocalDate(date: LocalDate, style: DateStyle): String {
    val dateStyle = if (style == DateStyle.FULL) NSDateFormatterFullStyle else NSDateFormatterMediumStyle
    val nsDate = date.toNSDateComponents().toDate() ?: return date.toString()
    return formatter(dateStyle.toInt(), NSDateFormatterNoStyle.toInt()).stringFromDate(nsDate)
}

actual fun formatLocalTime(time: LocalTime): String {
    val components = NSDateComponents().apply {
        year = 2000
        month = 1
        day = 1
        hour = time.hour.toLong()
        minute = time.minute.toLong()
    }
    val nsDate = components.toDate() ?: return time.toString()
    return formatter(NSDateFormatterNoStyle.toInt(), NSDateFormatterShortStyle.toInt()).stringFromDate(nsDate)
}

actual fun formatMonthYear(year: Int, month: Int): String {
    val components = NSDateComponents().apply {
        this.year = year.toLong()
        this.month = month.toLong()
        day = 1
    }
    val nsDate = components.toDate() ?: return "$month/$year"
    return NSDateFormatter().apply {
        locale = NSLocale.currentLocale
        setLocalizedDateFormatFromTemplate("MMMMyyyy")
    }.stringFromDate(nsDate)
}

actual fun currentLanguageName(): String {
    val locale = NSLocale.currentLocale
    val code = locale.languageCode
    return (locale.localizedStringForLanguageCode(code) ?: code).replaceFirstChar { it.titlecase() }
}

actual fun decodeImage(bytes: ByteArray, maxDimension: Int): ImageBitmap? = runCatching {
    val image = Image.makeFromEncoded(bytes)
    val largest = maxOf(image.width, image.height)
    if (largest <= maxDimension) return@runCatching image.toComposeImageBitmap()
    // Grosse Bilder vor der Anzeige verkleinern (Speichergrenze wie auf Android).
    val scale = maxDimension.toFloat() / largest
    val width = (image.width * scale).toInt().coerceAtLeast(1)
    val height = (image.height * scale).toInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImageRect(image, Rect.makeWH(width.toFloat(), height.toFloat()))
    surface.makeImageSnapshot().toComposeImageBitmap()
}.getOrNull()

actual fun fullWidthDialogProperties() = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)

private fun openSettingsUrl() {
    val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
}

@Composable
actual fun rememberSystemSettings(): SystemSettings = remember {
    object : SystemSettings {
        override fun openAppSettings() = openSettingsUrl()
        // Die Sprache je App stellt iOS in den App-Einstellungen ein.
        override val openLanguageSettings: (() -> Unit)? = ::openSettingsUrl
    }
}

@Composable
actual fun rememberDeviceAuthAvailable(): Boolean = remember {
    LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error = null)
}

/** iOS fragt die Berechtigung fuer das lokale Netzwerk beim ersten Zugriff selbst ab (NSLocalNetworkUsageDescription). */
@Composable
actual fun rememberLocalNetworkPermission(onResult: (granted: Boolean) -> Unit): PermissionGate {
    val currentOnResult by rememberUpdatedState(onResult)
    return remember {
        object : PermissionGate {
            override fun isGranted() = true
            override fun shouldShowRationale() = false
            override fun request() = currentOnResult(true)
        }
    }
}

/** Kopie einer ausgewaehlten Datei im temporaeren Verzeichnis der App. */
private class IosPickedFile(private val path: Path) : PickedFile {
    override val name: String = path.name
    override val mimeType: String =
        UTType.typeWithFilenameExtension(path.name.substringAfterLast('.', ""))?.preferredMIMEType
            ?: "application/octet-stream"
    override val size: Long = FileSystem.SYSTEM.metadataOrNull(path)?.size ?: 0L
    override fun open(): Source = FileSystem.SYSTEM.source(path)
    override fun equals(other: Any?) = other is IosPickedFile && other.path == path
    override fun hashCode() = path.hashCode()
}

private class PickerDelegate(private val onPicked: (List<PickedFile>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        val files = didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path?.toPath() }.map(::IosPickedFile)
        if (files.isNotEmpty()) onPicked(files)
    }
}

private fun topViewController(): UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}

@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val currentOnPicked by rememberUpdatedState(onPicked)
    // Der Delegate ist in UIKit nur schwach referenziert und muss hier gehalten werden.
    val delegate = remember { PickerDelegate { currentOnPicked(it) } }
    return remember(delegate) {
        {
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
            picker.allowsMultipleSelection = true
            picker.delegate = delegate
            topViewController()?.presentViewController(picker, animated = true, completion = null)
        }
    }
}

