package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.platform.SecretStore
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.http.Cookie
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.Clock

/**
 * Cookie-Speicher eines Serverprofils. Der Server arbeitet mit einem signierten Sitzungs-Cookie
 * (`__Host-ticket_session`) und einem CSRF-Cookie (`__Host-csrf_token`), siehe http/cookies.ts.
 * Die Cookies liegen ausschliesslich verschluesselt im [SecretStore] (Android Keystore / iOS Keychain), damit eine
 * Sitzung einen App-Neustart innerhalb der serverseitigen Laufzeit uebersteht. Die Laufzeit selbst prueft immer der
 * Server; ein Widerruf dort wirkt sofort (401 -> Anmeldung).
 *
 * Bewusst eigener Speicher statt System-Cookie-Speicher: Auf iOS wuerde NSHTTPCookieStorage Cookies unverschluesselt
 * auf die Platte schreiben und zwischen Profilen teilen.
 */
class SecureCookiesStorage(
    private val profileId: String,
    private val store: SecretStore,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : CookiesStorage {
    private val mutex = Mutex()
    private var cookies: MutableList<StoredCookie>? = null

    override suspend fun get(requestUrl: Url): List<Cookie> = mutex.withLock {
        val list = loaded()
        if (list.removeAll { it.expiresAt <= now() }) persist(list)
        list.filter { it.matches(requestUrl) }.map { it.toCookie() }
    }

    override suspend fun addCookie(requestUrl: Url, cookie: Cookie): Unit = mutex.withLock {
        val list = loaded()
        val domainAttr = cookie.domain?.trimStart('.')?.lowercase()
        val host = requestUrl.host.lowercase()
        // Fremde Domains ablehnen (RFC 6265 5.3): nur der eigene Host oder eine uebergeordnete Domain davon.
        if (domainAttr != null && host != domainAttr && !host.endsWith(".$domainAttr")) return@withLock
        val stored = StoredCookie(
            name = cookie.name,
            value = cookie.value,
            domain = domainAttr ?: host,
            hostOnly = domainAttr == null,
            path = cookie.path?.takeIf { it.startsWith("/") } ?: defaultPath(requestUrl),
            expiresAt = when {
                cookie.maxAge != null -> now() + cookie.maxAge!!.toLong() * 1000
                cookie.expires != null -> cookie.expires!!.timestamp
                else -> SESSION_END
            },
            secure = cookie.secure,
            httpOnly = cookie.httpOnly,
        )
        list.removeAll { it.name == stored.name && it.domain == stored.domain && it.path == stored.path }
        if (stored.expiresAt > now() && stored.value.isNotEmpty()) list += stored
        persist(list)
    }

    override fun close() = Unit

    suspend fun csrfToken(url: Url): String? =
        get(url).firstOrNull { it.name == CSRF_COOKIE || it.name == "csrf_token" }?.value

    suspend fun hasSession(url: Url): Boolean =
        get(url).any { it.name == SESSION_COOKIE || it.name == "ticket_session" }

    suspend fun clear() = mutex.withLock {
        cookies = mutableListOf()
        store.put(profileId, KEY, null)
    }

    private fun loaded(): MutableList<StoredCookie> = cookies ?: run {
        val restored = store.get(profileId, KEY)?.let {
            runCatching { AppJson.decodeFromString(ListSerializer(StoredCookie.serializer()), it) }.getOrNull()
        }.orEmpty().toMutableList()
        cookies = restored
        restored
    }

    private fun persist(list: List<StoredCookie>) {
        store.put(profileId, KEY, AppJson.encodeToString(ListSerializer(StoredCookie.serializer()), list))
    }

    private fun defaultPath(url: Url): String {
        val path = url.encodedPath
        return if (!path.startsWith("/") || path.count { it == '/' } <= 1) "/" else path.substringBeforeLast('/')
    }

    @Serializable
    internal data class StoredCookie(
        val name: String,
        val value: String,
        val domain: String,
        val hostOnly: Boolean,
        val path: String,
        val expiresAt: Long,
        val secure: Boolean,
        val httpOnly: Boolean,
    ) {
        fun matches(url: Url): Boolean {
            val host = url.host.lowercase()
            val domainOk = if (hostOnly) host == domain else host == domain || host.endsWith(".$domain")
            val requestPath = url.encodedPath.ifEmpty { "/" }
            val pathOk = requestPath == path || requestPath.startsWith(if (path.endsWith("/")) path else "$path/")
            val schemeOk = !secure || url.protocol.name == "https"
            return domainOk && pathOk && schemeOk
        }

        fun toCookie() = Cookie(
            name = name,
            value = value,
            domain = domain,
            path = path,
            expires = if (expiresAt == SESSION_END) null else GMTDate(expiresAt),
            secure = secure,
            httpOnly = httpOnly,
        )
    }

    companion object {
        const val SESSION_COOKIE = "__Host-ticket_session"
        const val CSRF_COOKIE = "__Host-csrf_token"
        private const val KEY = "cookies"
        /** Sitzungs-Cookie ohne Ablaufdatum: gilt, bis der Server die Sitzung beendet. */
        private const val SESSION_END = Long.MAX_VALUE
    }
}

/** Haengt bei jeder veraendernden Anfrage das zur Sitzung gehoerende CSRF-Token an (http/requestGuards.ts). */
internal fun csrfPlugin(cookies: SecureCookiesStorage) = createClientPlugin("Csrf") {
    onRequest { request, _ ->
        if (request.method !in MUTATING) return@onRequest
        val token = cookies.csrfToken(request.url.build()) ?: return@onRequest
        request.headers["x-csrf-token"] = token
    }
}

private val MUTATING = setOf(HttpMethod.Post, HttpMethod.Put, HttpMethod.Patch, HttpMethod.Delete)
