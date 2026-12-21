package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.security.SecureStorage
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Cookie-Speicher eines Serverprofils. Der Server arbeitet mit einem signierten Sitzungs-Cookie
 * (`__Host-ticket_session`) und einem CSRF-Cookie (`__Host-csrf_token`), siehe http/cookies.ts.
 * Die Cookies liegen verschluesselt im Keystore-gesicherten [SecureStorage] dieses Profils, damit eine Sitzung einen
 * App-Neustart innerhalb der serverseitigen Laufzeit uebersteht. Die Laufzeit selbst prueft immer der Server.
 */
class ProfileCookieJar(
    private val profileId: String,
    private val storage: SecureStorage,
) : CookieJar {

    private val cookies = mutableListOf<Cookie>()
    private var loaded = false

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        ensureLoaded()
        for (cookie in cookies) {
            this.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) this.cookies += cookie
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        ensureLoaded()
        val now = System.currentTimeMillis()
        if (cookies.removeAll { it.expiresAt <= now }) persist()
        return cookies.filter { it.matches(url) }
    }

    @Synchronized
    fun csrfToken(url: HttpUrl): String? =
        loadForRequest(url).firstOrNull { it.name == "__Host-csrf_token" || it.name == "csrf_token" }?.value

    @Synchronized
    fun hasSession(url: HttpUrl): Boolean =
        loadForRequest(url).any { it.name == "__Host-ticket_session" || it.name == "ticket_session" }

    @Synchronized
    fun clear() {
        cookies.clear()
        loaded = true
        storage.put(profileId, KEY, null)
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val stored = storage.get(profileId, KEY) ?: return
        val entries = runCatching { AppJson.decodeFromString(ListSerializer(StoredCookie.serializer()), stored) }.getOrDefault(emptyList())
        entries.mapNotNullTo(cookies) { entry ->
            entry.url.toHttpUrlOrNull()?.let { Cookie.parse(it, entry.header) }
        }
    }

    private fun persist() {
        val entries = cookies.map { StoredCookie(url = "https://${it.domain}${it.path}", header = it.toString()) }
        storage.put(profileId, KEY, AppJson.encodeToString(ListSerializer(StoredCookie.serializer()), entries))
    }

    @kotlinx.serialization.Serializable
    private data class StoredCookie(val url: String, val header: String)

    private companion object {
        const val KEY = "cookies"
    }
}

/** Haengt bei jeder veraendernden Anfrage das zur Sitzung gehoerende CSRF-Token an (http/requestGuards.ts). */
class CsrfInterceptor(private val jar: ProfileCookieJar) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method !in MUTATING) return chain.proceed(request)
        val token = jar.csrfToken(request.url) ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("x-csrf-token", token).build())
    }

    private companion object {
        val MUTATING = setOf("POST", "PUT", "PATCH", "DELETE")
    }
}
