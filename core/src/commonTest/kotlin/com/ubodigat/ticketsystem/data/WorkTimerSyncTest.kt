package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.network.FakeServer
import com.ubodigat.ticketsystem.core.network.TicketApi
import com.ubodigat.ticketsystem.core.network.apiCall
import com.ubodigat.ticketsystem.core.session.ApiCaller
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/** Abgleich des Timers zwischen Geraeten auf Repository-Ebene (MOBILE_API_CONTRACT.md §5). */
class WorkTimerSyncTest {
    private val server = FakeServer()
    private val api = server.api()
    private val notified = mutableListOf<WorkTimer?>()
    private val repository = WorkRepository(
        session = object : ApiCaller {
            override suspend fun <T> call(block: suspend TicketApi.() -> T): Result<T> = apiCall { api.block() }
        },
        timerNotifier = { notified += it },
    )

    private fun timer(revision: Int, ticket: String = "t1", paused: Boolean = false) =
        """{"id":"tm1","ticket_id":"$ticket","started_at":"2026-12-31T08:00:00.000Z","stopped_at":null,
            "paused_at":${if (paused) "\"2026-12-31T08:30:00.000Z\"" else "null"},"paused_ms":0,"revision":$revision}"""

    private fun response(timer: String?, serverTime: String = "2026-12-31T09:00:00.000Z") =
        """{"timer":${timer ?: "null"},"server_time":"$serverTime"}"""

    @Test
    fun knownStateIsRefreshedConditionallyAnd304KeepsIt() = runTest {
        server.enqueue(200, response(timer(3)))
        repository.refreshTimer()
        assertNull(server.requests.last().headers[HttpHeaders.IfNoneMatch])

        server.enqueue(304, "")
        val unchanged = repository.refreshTimer().getOrThrow()
        assertEquals("\"timer-tm1-3\"", server.requests.last().headers[HttpHeaders.IfNoneMatch])
        assertEquals(3, unchanged?.revision)
        assertEquals(3, repository.timer.value?.revision)
    }

    @Test
    fun noTimerIsAlsoComparedOnceTheServerSupportsRevisions() = runTest {
        server.enqueue(200, response(null))
        repository.refreshTimer()
        server.enqueue(304, "")
        repository.refreshTimer()
        assertEquals("\"timer-none\"", server.requests.last().headers[HttpHeaders.IfNoneMatch])
        assertNull(repository.timer.value)
    }

    @Test
    fun olderServersAreAskedUnconditionally() = runTest {
        server.enqueue(200, """{"timer":{"id":"tm1","started_at":"2026-12-31T08:00:00.000Z"}}""")
        repository.refreshTimer()
        server.enqueue(200, """{"timer":null}""")
        repository.refreshTimer()
        assertNull(server.requests.last().headers[HttpHeaders.IfNoneMatch])
        assertNull(repository.timer.value)
        assertEquals(0L, repository.clockOffsetMs.value)
    }

    @Test
    fun displayUsesServerClockOffset() = runTest {
        val serverNow = Clock.System.now() + 1.hours
        server.enqueue(200, response(timer(1), serverTime = serverNow.toString()))
        repository.refreshTimer()
        assertTrue(abs(repository.clockOffsetMs.value - 3_600_000L) < 60_000L, "offset=${repository.clockOffsetMs.value}")
    }

    @Test
    fun staleActionLoadsTheCurrentStateInsteadOfOverwriting() = runTest {
        server.enqueue(200, response(timer(3)))
        repository.refreshTimer()

        // Ein anderes Geraet hat inzwischen pausiert (Revision 4): Server lehnt "Stopp" mit 412 ab.
        server.enqueue(412, """{"error":"timer_changed","timer":${timer(4, paused = true)}}""")
        server.enqueue(200, response(timer(4, paused = true)))
        val result = repository.stop()

        assertEquals("timer_changed", (result.exceptionOrNull() as ApiError.Server).code)
        val stop = server.requests[1]
        assertEquals("/api/v2/work-timer/tm1/stop", stop.url.encodedPath)
        assertEquals("\"timer-tm1-3\"", stop.headers[HttpHeaders.IfMatch])
        assertTrue(!stop.headers[TicketApi.IDEMPOTENCY_HEADER].isNullOrBlank())
        assertEquals(HttpMethod.Get, server.requests[2].method)
        assertEquals(4, repository.timer.value?.revision)
        assertTrue(repository.timer.value?.pausedAt != null)
        assertEquals(3, server.requests.size) // keine automatische Wiederholung
    }

    @Test
    fun startingTheSameWorkElsewhereCountsAsSuccess() = runTest {
        server.enqueue(409, """{"error":"timer_already_running"}""")
        server.enqueue(200, response(timer(2, ticket = "t1")))
        val result = repository.startForTicket("t1")
        assertEquals("tm1", result.getOrThrow()?.id)
        assertEquals("tm1", repository.timer.value?.id)
    }

    @Test
    fun startingWhileOtherWorkRunsShowsTheRunningTimer() = runTest {
        server.enqueue(409, """{"error":"timer_already_running"}""")
        server.enqueue(200, response(timer(2, ticket = "other")))
        val result = repository.startForTicket("t1")
        assertEquals(WorkRepository.TIMER_ALREADY_RUNNING, (result.exceptionOrNull() as ApiError.Server).code)
        assertEquals("other", repository.timer.value?.ticketId)
        assertEquals("other", notified.last()?.ticketId)
    }
}
