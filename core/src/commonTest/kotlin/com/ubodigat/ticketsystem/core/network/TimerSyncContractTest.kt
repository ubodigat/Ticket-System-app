package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.WorkTimer
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Geraeteuebergreifender Timer-Abgleich gegen Antworten im Format des Servers (Ticket-System-web, workTimers.ts;
 * Vertrag docs/MOBILE_API_CONTRACT.md §5).
 */
class TimerSyncContractTest {
    private val server = FakeServer()
    private val api = server.api()

    private val timerJson = """{"id":"tm1","ticket_id":"t1","todo_id":null,"started_at":"2026-12-31T08:00:00.000Z",
        "stopped_at":null,"paused_at":null,"paused_ms":0,"revision":3}"""

    @Test
    fun timerResponseCarriesRevisionAndServerTime() = runTest {
        server.enqueue(200, """{"timer":$timerJson,"server_time":"2026-12-31T09:00:00.000Z"}""")
        val response = api.workTimer()
        assertEquals(3, response.timer?.revision)
        assertEquals("2026-12-31T09:00:00.000Z", response.serverTime)
        // Gleiche Kennung wie der Server-ETag "timer-<id>-<revision>".
        assertEquals("\"timer-tm1-3\"", response.timer?.etag)
    }

    @Test
    fun olderServersWithoutRevisionGetNoPrecondition() = runTest {
        server.enqueue(200, """{"timer":{"id":"tm1","started_at":"2026-12-31T08:00:00.000Z"}}""")
        val timer = api.workTimer().timer!!
        assertNull(timer.revision)
        assertNull(timer.etag)
        server.enqueue(200, """{"timer":{"id":"tm1","started_at":"2026-12-31T08:00:00.000Z","stopped_at":"2026-12-31T09:00:00.000Z"}}""")
        api.stopTimer(timer.id, timer.etag)
        assertNull(server.requests.last().headers[HttpHeaders.IfMatch])
    }

    @Test
    fun unchangedTimerIsAnswered304WithoutBody() = runTest {
        server.enqueue(304, "")
        assertNull(api.workTimerIfChanged("\"timer-tm1-3\""))
        assertEquals("\"timer-tm1-3\"", server.requests.single().headers[HttpHeaders.IfNoneMatch])
        server.enqueue(200, """{"timer":null,"server_time":"2026-12-31T09:00:00.000Z"}""")
        val changed = api.workTimerIfChanged("\"timer-tm1-3\"")
        assertNull(changed?.timer)
        assertEquals("2026-12-31T09:00:00.000Z", changed?.serverTime)
    }

    @Test
    fun timerChangesSendPreconditionAndIdempotencyKey() = runTest {
        server.enqueue(200, """{"timer":$timerJson,"server_time":"2026-12-31T09:00:00.000Z"}""")
        api.pauseTimer("tm1", ifMatch = "\"timer-tm1-3\"", idempotencyKey = "key-pause-1")
        val request = server.requests.single()
        assertEquals("/api/v2/work-timer/tm1/pause", request.url.encodedPath)
        assertEquals("\"timer-tm1-3\"", request.headers[HttpHeaders.IfMatch])
        assertEquals("key-pause-1", request.headers[TicketApi.IDEMPOTENCY_HEADER])

        server.enqueue(201, """{"entryId":"e1","ticketId":"t1","minutes":5,"measured":5,"server_time":"2026-12-31T09:00:00.000Z"}""")
        api.completeTimer("tm1", CompleteTimerRequest(activity = "Fertig"), idempotencyKey = "key-complete", ifMatch = "\"timer-tm1-4\"")
        assertEquals("\"timer-tm1-4\"", server.requests.last().headers[HttpHeaders.IfMatch])
        assertEquals("key-complete", server.requests.last().headers[TicketApi.IDEMPOTENCY_HEADER])
    }

    @Test
    fun staleTimerActionsSurfaceDistinctConflictCodes() = runTest {
        server.enqueue(412, """{"error":"timer_changed","timer":$timerJson,"server_time":"2026-12-31T09:00:00.000Z"}""")
        val changed = assertFailsWith<ApiError.Server> { api.stopTimer("tm1", "\"timer-tm1-2\"") }
        assertEquals(412, changed.status)
        assertEquals("timer_changed", changed.code)

        server.enqueue(409, """{"error":"timer_not_found","timer":null,"server_time":"2026-12-31T09:00:00.000Z"}""")
        val gone = assertFailsWith<ApiError.Server> { api.completeTimer("tm1", CompleteTimerRequest(activity = "x")) }
        assertEquals(409, gone.status)
        assertEquals("timer_not_found", gone.code)
    }

    @Test
    fun timerEtagMatchesServerFormat() {
        val timer = WorkTimer(id = "abc", startedAt = "2026-12-31T08:00:00.000Z", revision = 12)
        assertEquals("\"timer-abc-12\"", timer.etag)
        assertTrue(timer.copy(revision = null).etag == null)
    }
}
