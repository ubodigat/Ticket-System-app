package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.PublicSettings
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.platform.AppInfo
import com.ubodigat.ticketsystem.core.platform.HttpEngineFactory
import com.ubodigat.ticketsystem.core.platform.SecretStore
import com.ubodigat.ticketsystem.core.platform.ServerCertificate
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Alles, was zu einem Serverprofil gehoert: eigener HTTP-Client, eigener Cookie-Speicher, eigener Pin. */
class ApiClient(
    val profile: ServerProfile,
    val api: TicketApi,
    val cookies: SecureCookiesStorage,
    internal val http: HttpClient,
) {
    val baseUrl: Url get() = Url(profile.baseUrl)
}

/** Ergebnis des Verbindungstests beim Hinzufuegen eines Servers. */
sealed interface ProbeResult {
    data class Ok(val baseUrl: String, val settings: PublicSettings) : ProbeResult
    /** Systemvertrauen fehlgeschlagen; Fingerabdruck nur zur Diagnose, niemals als Vertrauensersatz. */
    data class UntrustedCertificate(val baseUrl: String, val fingerprint: String, val subject: String) : ProbeResult
    data class Failed(val error: ApiError) : ProbeResult
    data object InvalidUrl : ProbeResult
    /** Antwortet, ist aber kein ubodigat Ticket-System. */
    data object NotTicketSystem : ProbeResult
}

/**
 * Erzeugt und verwaltet die API-Clients je Serverprofil. Ein Profil = eigener Cookie-Speicher (verschluesselt),
 * eigener Pin, eigene Verbindung. Plattformspezifisch ist nur die [HttpEngineFactory] (TLS/Pinning).
 */
class ApiClientFactory(
    private val store: SecretStore,
    private val engines: HttpEngineFactory,
    private val appInfo: AppInfo,
) {
    private val lock = Mutex()
    private val clients = mutableMapOf<String, ApiClient>()

    suspend fun clientFor(profile: ServerProfile): ApiClient = lock.withLock {
        clients[profile.id]?.takeIf { it.profile == profile }?.let { return it }
        clients.remove(profile.id)?.http?.close()
        val cookies = SecureCookiesStorage(profile.id, store)
        val http = createHttpClient(engines.create(profile.certPin), appInfo, cookies)
        ApiClient(profile, TicketApi(http, profile.baseUrl), cookies, http).also { clients[profile.id] = it }
    }

    suspend fun forget(profileId: String) = lock.withLock {
        clients.remove(profileId)?.http?.close()
    }

    /** Verbindungstest: Erreichbarkeit -> TLS -> ist es ein Ticket-System? */
    suspend fun probe(rawUrl: String, pin: String? = null): ProbeResult {
        val baseUrl = normalizeBaseUrl(rawUrl) ?: return ProbeResult.InvalidUrl
        var certificate: ServerCertificate? = null
        val http = createHttpClient(engines.create(pin) { certificate = it }, appInfo, cookies = null, totalTimeoutMs = 30_000)
        return try {
            apiCall { TicketApi(http, baseUrl).publicSettings() }.fold(
                onSuccess = { settings -> ProbeResult.Ok(baseUrl, settings) },
                onFailure = { error ->
                    val cert = certificate
                    when {
                        error is ApiError.Certificate && cert != null ->
                            ProbeResult.UntrustedCertificate(baseUrl, cert.sha256Fingerprint, cert.subject)
                        error is ApiError.Server && error.status == 404 -> ProbeResult.NotTicketSystem
                        // HTML statt JSON: Adresse zeigt auf einen anderen Webserver.
                        error is ApiError.Unexpected -> ProbeResult.NotTicketSystem
                        else -> ProbeResult.Failed(error as? ApiError ?: error.toApiError())
                    }
                },
            )
        } finally {
            http.close()
        }
    }

    companion object {
        /**
         * Immer HTTPS: "https://" wird ergaenzt, ein eingegebenes "http://" wird zu "https://" (die App spricht nie
         * unverschluesselt). Pfad wird auf "/" gekuerzt, weil der Server immer im Wurzelverzeichnis laeuft.
         */
        fun normalizeBaseUrl(raw: String): String? {
            val rest = stripScheme(raw).trim()
            if (rest.isEmpty() || "://" in rest) return null
            val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
            if (authority.isEmpty() || '@' in authority) return null
            val (host, port) = splitHostPort(authority) ?: return null
            if (!isValidHost(host)) return null
            val portPart = if (port == null || port == 443) "" else ":$port"
            return "https://${host.lowercase()}$portPart/"
        }

        /** Entfernt ein vorangestelltes "https://" oder "http://" (z. B. beim Einfuegen aus dem Browser). */
        fun stripScheme(raw: String): String = raw.trim().replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")

        private fun splitHostPort(authority: String): Pair<String, Int?>? {
            if (authority.startsWith("[")) {
                val end = authority.indexOf(']').takeIf { it > 0 } ?: return null
                val host = authority.substring(0, end + 1)
                val rest = authority.substring(end + 1)
                if (rest.isEmpty()) return host to null
                if (!rest.startsWith(":")) return null
                return rest.drop(1).toIntOrNull()?.takeIf { it in 1..65535 }?.let { host to it }
            }
            val parts = authority.split(':')
            return when (parts.size) {
                1 -> parts[0] to null
                2 -> parts[1].toIntOrNull()?.takeIf { it in 1..65535 }?.let { parts[0] to it }
                else -> null
            }
        }

        private fun isValidHost(host: String): Boolean {
            if (host.startsWith("[")) return Regex("^\\[[0-9A-Fa-f:.]+]$").matches(host)
            if (host.length > 253) return false
            val labels = host.split('.')
            return labels.all { Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$").matches(it) }
        }
    }
}

/**
 * Gemeinsame Ktor-Konfiguration: JSON, keine Weiterleitungen (Schutz vor Umleitung auf fremde Hosts mit Cookies),
 * feste Zeitgrenzen, CSRF-Token und einheitliche Fehlerumwandlung in [ApiError].
 */
internal fun createHttpClient(
    engine: HttpClientEngine,
    appInfo: AppInfo,
    cookies: SecureCookiesStorage?,
    totalTimeoutMs: Long? = null,
): HttpClient = HttpClient(engine) {
    expectSuccess = false
    followRedirects = false
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 60_000
        requestTimeoutMillis = totalTimeoutMs
    }
    if (cookies != null) {
        install(HttpCookies) { storage = cookies }
        install(csrfPlugin(cookies))
    }
    defaultRequest {
        headers.append(HttpHeaders.UserAgent, "ubodigat-Ticket-App/${appInfo.version} (${appInfo.platform})")
        headers.append(HttpHeaders.Accept, "application/json")
    }
    HttpResponseValidator {
        validateResponse { response ->
            val status = response.status.value
            if (status >= 300) {
                val body = runCatching { response.bodyAsText() }.getOrNull()?.take(4096)
                throw httpError(status, body, response.headers[HttpHeaders.RetryAfter])
            }
        }
    }
}
