package com.ubodigat.ticketsystem.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Prueft Parsing und Fehlerabbildung gegen Antworten im Format des echten Servers (Fastify v2-API). */
class TicketApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: TicketApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TicketApi::class.java)
    }

    @After
    fun tearDown() = server.close()

    private fun enqueue(code: Int, body: String, vararg headers: Pair<String, String>) {
        val builder = MockResponse.Builder().code(code).body(body).addHeader("Content-Type", "application/json")
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        server.enqueue(builder.build())
    }

    @Test
    fun `ticket list parses snake case and unknown fields`() = runTest {
        enqueue(200, """{"tickets":[{"id":"t1","ticket_number":"2026-0001","title":"Drucker","status":"Neu","priority":"Hoch",
            "assigned_to_user_id":null,"sla_due_at":"2026-12-22T10:00:00.000Z","something_new":42}],"next_cursor":"abc"}""")
        val page = api.tickets(limit = 50, cursor = null, status = null, query = null)
        assertEquals(1, page.tickets.size)
        assertEquals("2026-0001", page.tickets[0].ticketNumber)
        assertEquals("2026-12-22T10:00:00.000Z", page.tickets[0].dueAt)
        assertNull(page.tickets[0].assignedToUserId)
        assertEquals("abc", page.nextCursor)
        val request = server.takeRequest()
        assertEquals("/api/v2/tickets", request.url.encodedPath)
        assertEquals("limit=50", request.url.encodedQuery)
    }

    @Test
    fun `ticket scope is sent to the server`() = runTest {
        enqueue(200, """{"tickets":[],"next_cursor":null}""")
        api.tickets(scope = "mine")
        val request = server.takeRequest()
        assertEquals("mine", request.url.queryParameter("scope"))
    }

    @Test
    fun `work time summary parses server totals and days`() = runTest {
        enqueue(200, """{"month":"2026-12","month_minutes":6755,"today_minutes":204,"week_minutes":1575,
            "daily_minutes":[{"day":"2026-12-21","minutes":204}]}""")
        val summary = api.workTimeSummary("2026-12")
        assertEquals(6755, summary.monthMinutes)
        assertEquals(204, summary.dailyMinutes.single().minutes)
        assertEquals("2026-12", server.takeRequest().url.queryParameter("month"))
    }

    @Test
    fun `mariadb 0 and 1 are read as booleans`() = runTest {
        enqueue(200, """{"categories":[{"id":"c1","name":"IT","archived":0,"show_in_portal":1,"custom_fields":[]},
            {"id":"c2","name":"Alt","archived":1,"show_in_portal":true}]}""")
        val categories = api.categories().categories
        assertFalse(categories[0].archived)
        assertTrue(categories[0].showInPortal)
        assertTrue(categories[1].archived)
    }

    @Test
    fun `advanced mfa login response is recognized`() = runTest {
        enqueue(200, """{"mfaRequired":true,"advancedMfa":true,"mfaToken":"tok"}""")
        val response = api.login(LoginRequest("max", "secret"))
        assertTrue(response.mfaRequired)
        assertTrue(response.advancedMfa)
        assertEquals("tok", response.mfaToken)
    }

    @Test
    fun `server error code is mapped`() = runTest {
        enqueue(403, """{"error":"module_disabled"}""")
        val error = apiCall { api.devices(query = null, offset = 0, limit = 50) }.exceptionOrNull()
        assertTrue(error is ApiError.Server)
        error as ApiError.Server
        assertEquals(403, error.status)
        assertEquals("module_disabled", error.code)
    }

    @Test
    fun `401 problem json becomes unauthorized with detail`() = runTest {
        enqueue(401, """{"title":"Unauthorized","detail":"Session expired","status":401}""")
        val error = apiCall { api.me() }.exceptionOrNull()
        assertTrue(error is ApiError.Unauthorized)
        assertEquals("Session expired", (error as ApiError.Unauthorized).detail)
    }

    @Test
    fun `rate limit carries retry after`() = runTest {
        enqueue(429, """{"error":"too_many_attempts"}""", "Retry-After" to "30")
        val error = apiCall { api.login(LoginRequest("max", "x")) }.exceptionOrNull() as ApiError.Server
        assertEquals(30, error.retryAfterSeconds)
    }

    @Test
    fun `html instead of json is unexpected not a crash`() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("<html>nginx</html>").addHeader("Content-Type", "text/html").build())
        val error = apiCall { api.publicSettings() }.exceptionOrNull()
        assertTrue(error is ApiError.Unexpected)
    }
}
