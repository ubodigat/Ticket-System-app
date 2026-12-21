package com.ubodigat.ticketsystem.core.branding

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firmenlogo aus den Systemeinstellungen (Unternehmen > Logo, `GET /api/v2/branding/logo`).
 *
 * Der Endpunkt verlangt eine Sitzung. Das Logo wird deshalb je Serverprofil auf dem Geraet abgelegt, damit auch die
 * Anmeldeseite (ohne Sitzung) und der Offline-Start es zeigen koennen. Dateiname = logoUploadId; ein neues Logo im
 * Web ersetzt das alte beim naechsten Laden der Einstellungen.
 */
@Singleton
class CompanyLogoRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val session: SessionManager,
    private val clients: ApiClientFactory,
    private val preferences: AppPreferences,
) {
    data class Logo(val profileId: String, val logoId: String, val bitmap: ImageBitmap)

    private data class Target(val profile: ServerProfile?, val logoId: String?, val online: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(context.noBackupFilesDir, "branding")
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
        pruneRemovedProfiles()
        val profile = target.profile ?: return run { _logo.value = null }
        val dir = File(root, profile.id)
        if (!target.online) {
            // Ohne Sitzung/Verbindung: zuletzt geladenes Logo dieses Servers zeigen.
            val file = target.logoId?.let { File(dir, it) }?.takeIf { it.isFile } ?: newestLogo(dir)
            _logo.value = file?.let { show(profile, it) }
            return
        }
        val logoId = target.logoId
        if (logoId == null) {
            // Logo wurde im Web entfernt.
            dir.deleteRecursively()
            _logo.value = null
            return
        }
        val file = File(dir, logoId)
        if (!file.isFile && !download(profile, logoId, file)) {
            _logo.value = newestLogo(dir)?.let { show(profile, it) }
            return
        }
        dir.listFiles()?.filter { it.name != logoId }?.forEach { it.delete() }
        _logo.value = show(profile, file)
    }

    private fun show(profile: ServerProfile, file: File): Logo? =
        decodeLogo(file)?.let { Logo(profile.id, file.name, it) }

    private fun newestLogo(dir: File): File? =
        dir.listFiles()?.filter { it.isFile && LOGO_ID.matches(it.name) }?.maxByOrNull { it.lastModified() }

    private suspend fun pruneRemovedProfiles() {
        val known = preferences.currentProfiles().map { it.id }.toSet()
        root.listFiles()?.filter { it.name !in known }?.forEach { it.deleteRecursively() }
    }

    /** Begrenzter Download (der Server erlaubt sehr grosse Logos; fuer die App reichen wenige MB). */
    private suspend fun download(profile: ServerProfile, logoId: String, target: File): Boolean {
        val dir = target.parentFile ?: return false
        val part = File(dir, "$logoId.part")
        return try {
            dir.mkdirs()
            clients.clientFor(profile).api.companyLogo(logoId).use { body ->
                if (body.contentLength() > MAX_BYTES) throw IOException("logo_too_large")
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) throw IOException("logo_too_large")
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            part.renameTo(target)
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (_: Exception) {
            // 404 (kein Logo), Netzwerkfehler, zu gross -> Rueckfall auf das vorhandene/gebuendelte Logo.
            part.delete()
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

        /** Dekodiert verkleinert (inSampleSize), damit auch sehr grosse Logos keinen Speicherengpass ausloesen. */
        fun decodeLogo(file: File): ImageBitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
            return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
        }

        internal fun sampleSize(width: Int, height: Int, maxDimension: Int = MAX_DIMENSION): Int {
            var sample = 1
            while (maxOf(width, height) / sample > maxDimension) sample *= 2
            return sample
        }
    }
}

@HiltViewModel
class CompanyLogoViewModel @Inject constructor(repository: CompanyLogoRepository) : ViewModel() {
    val logo = repository.logo
}

/**
 * Zeigt das im System hinterlegte Firmenlogo des Serverprofils [profileId]; ohne Logo [fallback]
 * (z. B. Firmenname oder das mitgelieferte ubodigat-Logo).
 */
@Composable
fun CompanyLogo(
    profileId: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    fallback: @Composable () -> Unit,
) {
    val viewModel: CompanyLogoViewModel = hiltViewModel(key = "company-logo")
    val logo by viewModel.logo.collectAsStateWithLifecycle()
    val current = logo?.takeIf { it.profileId == profileId }
    if (current != null) {
        Image(current.bitmap, contentDescription, modifier, alignment = alignment, contentScale = ContentScale.Fit)
    } else {
        fallback()
    }
}
