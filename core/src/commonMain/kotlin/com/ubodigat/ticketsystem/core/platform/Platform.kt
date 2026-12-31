package com.ubodigat.ticketsystem.core.platform

import com.ubodigat.ticketsystem.core.model.WorkTimer
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.flow.Flow
import okio.FileSystem
import okio.Path
import okio.Source

// Schnittstellen zu Betriebssystemfunktionen. Die gemeinsame Logik kennt nur diese Vertraege; umgesetzt werden sie
// in androidMain (Android Keystore, OkHttp, RestrictionsManager ...) bzw. iosMain (Keychain, NSURLSession, ...).

/**
 * Verschluesselter Speicher fuer Geheimnisse (Sitzungs-Cookies, Geraeteschluessel) JE SERVERPROFIL.
 * Android: AES-GCM mit Android-Keystore-Schluessel. iOS: Keychain (kSecAttrAccessibleWhenUnlockedThisDeviceOnly).
 * Nie in Backups, nie im Klartext, beim Abmelden/Entfernen vollstaendig loeschbar.
 */
interface SecretStore {
    fun put(profileId: String, key: String, value: String?)
    fun get(profileId: String, key: String): String?
    /** Loescht alle Geheimnisse (und ggf. Schluessel) eines Profils. */
    fun wipe(profileId: String)
}

/** Ergebnis der Zertifikatspruefung eines Servers, fuer die Anzeige beim Hinzufuegen (Fingerabdruck-Abgleich). */
data class ServerCertificate(val sha256Fingerprint: String, val subject: String)

/**
 * Erzeugt die HTTP-Engine je Serverprofil: nur TLS 1.3, Systemvertrauen (inkl. per MDM installierter Firmen-CAs) und
 * – nur wenn bestaetigt – zusaetzlich genau ein per SHA-256 gepinntes Zertifikat. Es gibt keinen Weg, die Pruefung
 * abzuschalten. [onCertificate] liefert das Serverzertifikat (auch bei Fehlschlag) fuer den Fingerabdruck-Dialog.
 */
interface HttpEngineFactory {
    fun create(pin: String?, onCertificate: ((ServerCertificate) -> Unit)? = null): HttpClientEngine
}

/** Vom MDM vorgegebene Werte. Ohne MDM sind alle Werte leer bzw. Standard. */
data class ManagedValues(
    val serverUrl: String? = null,
    val serverName: String? = null,
    val certPin: String? = null,
    val requireAppLock: Boolean = false,
    val blockScreenshots: Boolean = false,
    val allowAdditionalServers: Boolean = true,
)

/** Android: RestrictionsManager. iOS: UserDefaults "com.apple.configuration.managed". */
fun interface ManagedConfig {
    fun read(): ManagedValues
}

/** App-eigene Verzeichnisse (nicht in Backups). */
data class AppDirs(val fileSystem: FileSystem, val files: Path, val cache: Path)

/** Vom Benutzer ausgewaehlte Datei (Anhang) – plattformneutral lesbar. */
interface PickedFile {
    val name: String
    val mimeType: String
    /** Groesse in Byte; muss vor dem Upload bekannt sein (Server prueft die Gesamtgroesse). */
    val size: Long
    fun open(): Source
}

/** Laufende Zeiterfassung im System anzeigen (Android: laufende Benachrichtigung; iOS: lokale Mitteilung). */
fun interface TimerNotifier {
    fun update(timer: WorkTimer?)
}

/** Netzverfuegbarkeit des Geraets (true = irgendein Netz vorhanden). */
fun interface Connectivity {
    fun isOnline(): Flow<Boolean>
}
