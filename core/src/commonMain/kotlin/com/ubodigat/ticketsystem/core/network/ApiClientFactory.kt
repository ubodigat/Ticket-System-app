package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.BuildConfig
import com.ubodigat.ticketsystem.core.model.PublicSettings
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.security.SecureStorage
import android.util.Log
import okhttp3.Call
import okhttp3.ConnectionSpec
import okhttp3.EventListener
import okhttp3.Protocol
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.TlsVersion
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Alles, was zu einem Serverprofil gehoert: eigener HTTP-Client, eigener Cookie-Speicher, eigener Pin. */
class ApiClient(
    val profile: ServerProfile,
    val api: TicketApi,
    val cookies: ProfileCookieJar,
)

/** Ergebnis des Verbindungstests beim Hinzufuegen eines Servers. */
sealed interface ProbeResult {
    data class Ok(val baseUrl: String, val settings: PublicSettings) : ProbeResult
    /** Zertifikat ist dem System unbekannt (z. B. selbst signiert). Fingerabdruck zum Abgleich anzeigen. */
    data class UntrustedCertificate(val baseUrl: String, val fingerprint: String, val subject: String) : ProbeResult
    data class Failed(val error: ApiError) : ProbeResult
    data object InvalidUrl : ProbeResult
    /** Antwortet, ist aber kein ubodigat Ticket-System. */
    data object NotTicketSystem : ProbeResult
}

@Singleton
class ApiClientFactory @Inject constructor(
    private val storage: SecureStorage,
) {
    private val clients = mutableMapOf<String, ApiClient>()

    @Synchronized
    fun clientFor(profile: ServerProfile): ApiClient {
        clients[profile.id]?.takeIf { it.profile == profile }?.let { return it }
        val jar = ProfileCookieJar(profile.id, storage)
        val http = baseHttpClient(profile.certPin)
            .cookieJar(jar)
            .addInterceptor(CsrfInterceptor(jar))
            .build()
        return ApiClient(profile, retrofit(profile.baseUrl, http).create(TicketApi::class.java), jar)
            .also { clients[profile.id] = it }
    }

    @Synchronized
    fun forget(profileId: String) {
        clients.remove(profileId)
    }

    /** Verbindungstest: Erreichbarkeit -> TLS -> ist es ein Ticket-System? (Plan v2 §6) */
    suspend fun probe(rawUrl: String, pin: String? = null): ProbeResult {
        val baseUrl = normalizeBaseUrl(rawUrl) ?: return ProbeResult.InvalidUrl
        var chain: Array<X509Certificate>? = null
        // Gesamtzeit begrenzen: der Verbindungstest darf nie endlos laden.
        val http = baseHttpClient(pin) { chain = it }.callTimeout(30, TimeUnit.SECONDS).build()
        val api = retrofit(baseUrl, http).create(TicketApi::class.java)
        return apiCall { api.publicSettings() }.fold(
            onSuccess = { settings -> ProbeResult.Ok(baseUrl, settings) },
            onFailure = { error ->
                if (BuildConfig.DEBUG) Log.w(TAG, "probe $baseUrl failed", error)
                val leaf = chain?.firstOrNull()
                when {
                    error is ApiError.Certificate && leaf != null ->
                        ProbeResult.UntrustedCertificate(baseUrl, leaf.sha256Fingerprint(), leaf.subjectX500Principal.name)
                    error is ApiError.Server && error.status == 404 -> ProbeResult.NotTicketSystem
                    // HTML statt JSON: Adresse zeigt auf einen anderen Webserver.
                    error is ApiError.Unexpected -> ProbeResult.NotTicketSystem
                    else -> ProbeResult.Failed(error as? ApiError ?: error.toApiError())
                }
            },
        )
    }

    private fun baseHttpClient(pin: String?, onChain: ((Array<X509Certificate>) -> Unit)? = null): OkHttpClient.Builder {
        val trustManager = PinningTrustManager(PinningTrustManager.systemTrustManager(), pin, onChain)
        return OkHttpClient.Builder()
            .sslSocketFactory(PinningTrustManager.socketFactory(trustManager), trustManager)
            // Der Server spricht nur TLS 1.3 (PRD S-10).
            .connectionSpecs(listOf(ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS).tlsVersions(TlsVersion.TLS_1_3).build()))
            .followRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .apply { if (BuildConfig.DEBUG) eventListener(DebugEventListener) }
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", "ubodigat-Ticket-App/${BuildConfig.VERSION_NAME} (Android)")
                        .header("Accept", "application/json")
                        .build(),
                )
            }
    }

    private fun retrofit(baseUrl: String, http: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl.toHttpUrl())
        .client(http)
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

    companion object {
        private const val TAG = "TicketNet"

        /**
         * Immer HTTPS: "https://" wird ergaenzt, ein eingegebenes "http://" wird zu "https://" (die App spricht nie
         * unverschluesselt). Pfad wird auf "/" gekuerzt, weil der Server immer im Wurzelverzeichnis laeuft.
         */
        fun normalizeBaseUrl(raw: String): String? {
            val host = stripScheme(raw).trim().removeSuffix("/")
            if (host.isEmpty() || "://" in host) return null
            val url = "https://$host".toHttpUrlOrNull() ?: return null
            return url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString()
        }

        /** Entfernt ein vorangestelltes "https://" oder "http://" (z. B. beim Einfuegen aus dem Browser). */
        fun stripScheme(raw: String): String = raw.trim().replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")
    }
}

/** Nur Debug-Builds: Verbindungsablauf im Logcat (Tag "TicketNet"). Keine Header, Cookies oder Inhalte. */
private object DebugEventListener : EventListener() {
    private const val TAG = "TicketNet"
    private fun log(call: Call, msg: String) {
        Log.d(TAG, "${call.request().url.host}${call.request().url.encodedPath}: $msg")
    }

    override fun callStart(call: Call) = log(call, "start")
    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<java.net.InetAddress>) =
        log(call, "dns -> ${inetAddressList.joinToString()}")
    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) = log(call, "connect $inetSocketAddress")
    override fun secureConnectEnd(call: Call, handshake: okhttp3.Handshake?) =
        log(call, "tls ${handshake?.tlsVersion} ${handshake?.cipherSuite}")
    override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?, ioe: IOException) =
        log(call, "connect failed $inetSocketAddress: $ioe")
    override fun responseHeadersEnd(call: Call, response: okhttp3.Response) = log(call, "http ${response.code}")
    override fun callEnd(call: Call) = log(call, "end")
    override fun callFailed(call: Call, ioe: IOException) = log(call, "failed: $ioe")
}
