package com.ubodigat.ticketsystem.core.branding

import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.platform.AppDirs
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okio.Path
import okio.buffer
import okio.use

/**
 * Firmenlogo aus den Systemeinstellungen (Unternehmen > Logo, `GET /api/v2/branding/logo`).
 *
 * Der Endpunkt verlangt eine Sitzung. Das Logo wird deshalb je Serverprofil auf dem Geraet abgelegt (nicht im
 * Backup), damit auch die Anmeldeseite (ohne Sitzung) und der Offline-Start es zeigen koennen.
 * Dateiname = logoUploadId; ein neues Logo im Web ersetzt das alte beim naechsten Laden der Einstellungen.
 * Dekodiert wird in der UI (verkleinert, siehe [MAX_DIMENSION]).
 */
class CompanyLogoRepository(
    private val session: SessionManager,
    private val clients: ApiClientFactory,
    private val preferences: AppPreferences,
    dirs: AppDirs,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    data class Logo(val profileId: String, val logoId: String, val file: Path)

    private data class Target(val profile: ServerProfile?, val logoId: String?, val online: Boolean)

    private val fs = dirs.fileSystem
    private val root = dirs.files / "branding"
    private val _logo = MutableStateFlow<Logo?>(null)
    val logo: StateFlow<Logo?> = _logo.asStateFlow()

    init {
        scope.launch {
            session.state.map { it.target() }.distinctUntilChanged().collectLatest { sync(it) }
        }
    }

    private fun SessionState.target(): Target = when (this) {
        is SessionState.SignedIn -> Target(profile, logoIdOf(this), online = !offline)
        is SessionState.SignedOut -> Target(profile, null, online = false)
        else -> Target(null, null, online = false)
    }

    private suspend fun sync(target: Target) {
        quietly { pruneRemovedProfiles() }
        val profile = target.profile ?: return run { _logo.value = null }
        val dir = root / profile.id
        if (!target.online) {
            // Ohne Sitzung/Verbindung: zuletzt geladenes Logo dieses Servers zeigen.
            val file = target.logoId?.let { dir / it }?.takeIf { isFile(it) } ?: newestLogo(dir)
            _logo.value = file?.let { Logo(profile.id, it.name, it) }
            return
        }
        val logoId = target.logoId
        if (logoId == null) {
            // Logo wurde im Web entfernt.
            quietly { fs.deleteRecursively(dir) }
            _logo.value = null
            return
        }
        val file = dir / logoId
        if (!isFile(file) && !download(profile, logoId, file)) {
            _logo.value = newestLogo(dir)?.let { Logo(profile.id, it.name, it) }
            return
        }
        list(dir).filter { it.name != logoId }.forEach { quietly { fs.delete(it) } }
        _logo.value = Logo(profile.id, logoId, file)
    }

    /** Aufraeumen ist Nebensache: Dateisystemfehler duerfen die Anzeige nicht verhindern. */
    private inline fun quietly(block: () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private fun isFile(path: Path) = fs.metadataOrNull(path)?.isRegularFile == true
    private fun list(dir: Path): List<Path> = fs.listOrNull(dir).orEmpty()

    private fun newestLogo(dir: Path): Path? = list(dir)
        .filter { isFile(it) && LOGO_ID.matches(it.name) }
        .maxByOrNull { fs.metadataOrNull(it)?.lastModifiedAtMillis ?: 0L }

    private suspend fun pruneRemovedProfiles() {
        val known = preferences.currentProfiles().map { it.id }.toSet()
        list(root).filter { it.name !in known }.forEach { fs.deleteRecursively(it) }
    }

    /** Begrenzter Download (der Server erlaubt sehr grosse Logos; fuer die App reichen wenige MB). */
    private suspend fun download(profile: ServerProfile, logoId: String, target: Path): Boolean {
        val dir = target.parent ?: return false
        val part = dir / "$logoId.part"
        return try {
            fs.createDirectories(dir)
            clients.clientFor(profile).api.companyLogo(logoId, MAX_BYTES) { channel ->
                fs.sink(part).buffer().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = channel.readAvailable(buffer)
                        if (read < 0) break
                        if (read == 0) { if (channel.isClosedForRead) break else continue }
                        total += read
                        if (total > MAX_BYTES) throw IOException("logo_too_large")
                        output.write(buffer, 0, read)
                    }
                }
            }
            fs.atomicMove(part, target)
            true
        } catch (e: CancellationException) {
            quietly { fs.delete(part) }
            throw e
        } catch (_: Exception) {
            // 404 (kein Logo), Netzwerkfehler, zu gross -> Rueckfall auf das vorhandene/gebuendelte Logo.
            quietly { fs.delete(part) }
            false
        }
    }

    companion object {
        /** 25 MB: deutlich ueber normalen Logos, schuetzt aber vor dem 200-MB-Serverlimit. */
        const val MAX_BYTES = 25L * 1024 * 1024
        /** Groesste Kante nach dem Dekodieren; reicht fuer Kopfzeile und Anmeldeseite auf Tablets. */
        const val MAX_DIMENSION = 1024
        private val LOGO_ID = Regex("^[0-9a-fA-F-]{36}$")

        /** logoUploadId aus companyBrandingConfig; nur UUIDs (wird als Dateiname verwendet). */
        fun logoIdOf(session: SessionState.SignedIn): String? =
            runCatching { session.settings.config.companyBrandingConfig?.get("logoUploadId")?.jsonPrimitive?.contentOrNull }
                .getOrNull()?.takeIf { LOGO_ID.matches(it) }

        /** Zweierpotenz-Verkleinerung, bis die laengste Kante hoechstens [maxDimension] ist. */
        fun sampleSize(width: Int, height: Int, maxDimension: Int = MAX_DIMENSION): Int {
            var sample = 1
            while (maxOf(width, height) / sample > maxDimension) sample *= 2
            return sample
        }
    }
}
