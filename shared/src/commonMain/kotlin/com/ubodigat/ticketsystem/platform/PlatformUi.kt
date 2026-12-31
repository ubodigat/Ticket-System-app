package com.ubodigat.ticketsystem.platform

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.window.DialogProperties
import com.ubodigat.ticketsystem.core.platform.PickedFile
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Plattformteile der Oberflaeche. Die Bildschirme in commonMain kennen nur diese Vertraege;
// umgesetzt werden sie in androidMain (Activity-Result-APIs, CameraX, java.time) und iosMain (UIKit, AVFoundation).

/** iOS-Konventionen (zentrierter Titel, Chevron statt Pfeil) statt Material-Standard. */
expect val isIosPlatform: Boolean

/** Material You aus dem Hintergrundbild (nur Android 12+); sonst null. */
@Composable
expect fun dynamicColorScheme(dark: Boolean): ColorScheme?

/** Ob [dynamicColorScheme] auf diesem Geraet etwas liefert (Schalter im Profil nur dann zeigen). */
expect val supportsDynamicColor: Boolean

enum class DateStyle { MEDIUM, FULL }

/** Datum im Format des Geraets (Sprache und Region), z. B. "21.12.2026" bzw. "Montag, 21. Dezember 2026". */
expect fun formatLocalDate(date: LocalDate, style: DateStyle = DateStyle.MEDIUM): String

/** Uhrzeit im Format des Geraets (12/24 h), z. B. "14:05". */
expect fun formatLocalTime(time: LocalTime): String

/** Monat und Jahr, z. B. "Dezember 2026". */
expect fun formatMonthYear(year: Int, month: Int): String

/** Anzeigename der App-Sprache, z. B. "Deutsch". */
expect fun currentLanguageName(): String

/**
 * Dekodiert ein Bild (PNG/JPEG) und verkleinert es so, dass die laengste Kante hoechstens [maxDimension] ist.
 * null bei unlesbaren Daten. Rechenintensiv: nicht im Hauptthread aufrufen.
 */
expect fun decodeImage(bytes: ByteArray, maxDimension: Int): ImageBitmap?

/** Breiter Dialog, der nicht durch Tippen daneben schliesst und die Tastatur selbst beruecksichtigt (imePadding). */
expect fun fullWidthDialogProperties(): DialogProperties

/** Oeffnet Systemeinstellungen der App bzw. der App-Sprache. */
interface SystemSettings {
    fun openAppSettings()
    /** null, wenn das System keine App-eigene Sprachauswahl hat. */
    val openLanguageSettings: (() -> Unit)?
}

@Composable
expect fun rememberSystemSettings(): SystemSettings

/** Ob Biometrie oder Geraetesperre (PIN/Code) fuer die App-Sperre zur Verfuegung steht. */
@Composable
expect fun rememberDeviceAuthAvailable(): Boolean

/** Laufzeitberechtigung (z. B. Zugriff aufs lokale Netz ab Android 17). Ohne solche Berechtigung immer erteilt. */
interface PermissionGate {
    fun isGranted(): Boolean
    /** Das System empfiehlt vor der Anfrage eine Erklaerung (Person hat schon einmal abgelehnt). */
    fun shouldShowRationale(): Boolean
    fun request()
}

@Composable
expect fun rememberLocalNetworkPermission(onResult: (granted: Boolean) -> Unit): PermissionGate

/**
 * Startet die Dateiauswahl des Systems (Dokumente und Fotos, Mehrfachauswahl). Gleiche Dateien sind gleich
 * (equals), damit doppelt gewaehlte Anhaenge erkannt werden.
 */
@Composable
expect fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit

/** Ergebnis der Kameravorschau fuer den Scanner. */
enum class ScannerStatus { STARTING, RUNNING, PERMISSION_DENIED, UNAVAILABLE }

/**
 * Kameravorschau mit Barcode-/QR-Erkennung. Fragt die Kameraberechtigung selbst an.
 * Android: CameraX + ML Kit (gebuendeltes Modell, ohne Play-Dienste). iOS: AVFoundation.
 */
@Composable
expect fun BarcodeScannerView(
    torchOn: Boolean,
    onCode: (String) -> Unit,
    onStatus: (ScannerStatus) -> Unit,
    modifier: Modifier = Modifier,
)
