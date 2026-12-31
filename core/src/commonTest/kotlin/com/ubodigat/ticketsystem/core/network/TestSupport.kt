package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.platform.AppInfo
import com.ubodigat.ticketsystem.core.platform.SecretStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel

internal const val TEST_BASE = "https://tickets.example.com/"
internal val TEST_APP = AppInfo(version = "1.2.0", platform = "Test", isDebug = true)

/** Geheimnisspeicher im Arbeitsspeicher (statt Keystore/Keychain). */
internal class MemorySecretStore : SecretStore {
    val values = mutableMapOf<Pair<String, String>, String>()
    override fun put(profileId: String, key: String, value: String?) {
        if (value == null) values.remove(profileId to key) else values[profileId to key] = value
    }
    override fun get(profileId: String, key: String): String? = values[profileId to key]
    override fun wipe(profileId: String) { values.keys.removeAll { it.first == profileId } }
}

/** Server-Attrappe: beantwortet Anfragen der Reihe nach und merkt sich, was die App geschickt hat. */
internal class FakeServer {
    val requests = mutableListOf<HttpRequestData>()
    private val responses = ArrayDeque<suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()

    val engine = MockEngine { request ->
        requests += request
        val next = responses.removeFirstOrNull() ?: error("Keine Antwort fuer ${request.method.value} ${request.url}")
        next(request)
    }

    fun enqueue(
        status: Int,
        body: String,
        contentType: String = "application/json",
        vararg headers: Pair<String, String>,
    ) {
        // Gleichnamige Header (mehrere Set-Cookie) zusammenfassen, sonst gewinnt nur der letzte.
        val all = (listOf(HttpHeaders.ContentType to contentType) + headers)
            .groupBy({ it.first }, { it.second })
            .map { it.key to it.value }
        responses += { respond(ByteReadChannel(body), HttpStatusCode.fromValue(status), headersOf(*all.toTypedArray())) }
    }

    fun api(cookies: SecureCookiesStorage? = null) = TicketApi(createHttpClient(engine, TEST_APP, cookies), TEST_BASE)
}
