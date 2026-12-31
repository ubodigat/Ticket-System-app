package com.ubodigat.ticketsystem.core.network

import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sitzungs- und CSRF-Cookies wie im Server (http/cookies.ts, http/requestGuards.ts). */
class SessionCookieTest {
    private val store = MemorySecretStore()
    private var clock = 1_000_000L
    private val cookies = SecureCookiesStorage("p1", store) { clock }
    private val server = FakeServer()
    private val api = server.api(cookies)

    private fun loginResponse() = server.enqueue(
        200, """{"success":true}""", "application/json",
        HttpHeaders.SetCookie to "__Host-ticket_session=sess; Path=/; Secure; HttpOnly; SameSite=Strict",
        HttpHeaders.SetCookie to "__Host-csrf_token=csrf123; Path=/; Secure; SameSite=Strict",
    )

    @Test
    fun loginStoresSessionAndMutatingRequestsCarryCsrfToken() = runTest {
        loginResponse()
        api.login(LoginRequest("max", "secret"))
        assertTrue(cookies.hasSession(Url(TEST_BASE)))

        server.enqueue(200, """{"ok":true}""")
        api.markAllRead()
        val post = server.requests.last()
        assertEquals("csrf123", post.headers["x-csrf-token"])
        val cookieHeader = post.headers[HttpHeaders.Cookie].orEmpty()
        assertTrue("__Host-ticket_session=sess" in cookieHeader)
    }

    @Test
    fun readOnlyRequestsDoNotSendCsrfHeader() = runTest {
        loginResponse()
        api.login(LoginRequest("max", "secret"))
        server.enqueue(200, """{"tickets":[],"next_cursor":null}""")
        api.tickets()
        assertNull(server.requests.last().headers["x-csrf-token"])
    }

    @Test
    fun cookiesSurviveRestartViaSecretStoreAndAreClearedOnLogout() = runTest {
        loginResponse()
        api.login(LoginRequest("max", "secret"))
        val restored = SecureCookiesStorage("p1", store) { clock }
        assertTrue(restored.hasSession(Url(TEST_BASE)))
        restored.clear()
        assertFalse(SecureCookiesStorage("p1", store) { clock }.hasSession(Url(TEST_BASE)))
    }

    @Test
    fun profilesDoNotShareCookies() = runTest {
        loginResponse()
        api.login(LoginRequest("max", "secret"))
        assertFalse(SecureCookiesStorage("p2", store) { clock }.hasSession(Url(TEST_BASE)))
    }

    @Test
    fun cookiesForForeignDomainsAreRejected() = runTest {
        server.enqueue(200, """{"success":true}""", "application/json",
            HttpHeaders.SetCookie to "tracker=1; Domain=evil.example.org; Path=/; Secure")
        api.login(LoginRequest("max", "secret"))
        assertTrue(cookies.get(Url("https://evil.example.org/")).isEmpty())
        assertTrue(cookies.get(Url(TEST_BASE)).isEmpty())
    }

    @Test
    fun expiredCookiesAreDropped() = runTest {
        server.enqueue(200, """{"success":true}""", "application/json",
            HttpHeaders.SetCookie to "__Host-ticket_session=sess; Path=/; Secure; Max-Age=60")
        api.login(LoginRequest("max", "secret"))
        assertTrue(cookies.hasSession(Url(TEST_BASE)))
        clock += 61_000
        assertFalse(cookies.hasSession(Url(TEST_BASE)))
    }

    @Test
    fun secureCookiesAreNeverSentOverPlainHttp() = runTest {
        loginResponse()
        api.login(LoginRequest("max", "secret"))
        assertTrue(cookies.get(Url("http://tickets.example.com/")).isEmpty())
    }
}
