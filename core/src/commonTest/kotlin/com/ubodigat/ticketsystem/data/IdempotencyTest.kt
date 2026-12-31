package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.network.ApiError
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IdempotencyTest {
    private val inProgress = ApiError.Server(409, IDEMPOTENCY_IN_PROGRESS, retryAfterSeconds = 2)
    private val unknown = ApiError.Server(409, IDEMPOTENCY_OUTCOME_UNKNOWN)

    @Test
    fun networkErrorsAreRetriedWithTheSameKey() = runTest {
        val keys = IdempotencyKeys()
        val seen = mutableListOf<String>()
        val result = runIdempotent("ticket:a", keys, pause = {}) { key ->
            seen += key
            if (seen.size < 3) Result.failure(ApiError.Offline()) else Result.success("T-1")
        }
        assertEquals("T-1", result.getOrNull())
        assertEquals(1, seen.distinct().size)
    }

    @Test
    fun longRunningFirstRequestIsAwaitedInsteadOfRepeated() = runTest {
        val keys = IdempotencyKeys()
        val seen = mutableListOf<String>()
        val pauses = mutableListOf<Long>()
        val result = runIdempotent("ticket:b", keys, pause = { pauses += it }) { key ->
            seen += key
            // Erster Versuch: Zeitueberschreitung, danach meldet der Server mehrfach "laeuft noch", dann die Antwort.
            when (seen.size) {
                1 -> Result.failure(ApiError.Offline())
                in 2..6 -> Result.failure(inProgress)
                else -> Result.success("T-2")
            }
        }
        assertEquals("T-2", result.getOrNull())
        assertEquals(1, seen.distinct().size)
        assertTrue(pauses.drop(1).all { it == 2_000L })
    }

    @Test
    fun manualRetryAfterExhaustedBudgetReusesTheKey() = runTest {
        val keys = IdempotencyKeys()
        val first = mutableListOf<String>()
        val failed = runIdempotent("time-entry:1:30", keys, pause = {}) { key -> first += key; Result.failure<Unit>(ApiError.Offline()) }
        assertTrue(failed.isFailure)
        var second = ""
        runIdempotent("time-entry:1:30", keys, pause = {}) { key -> second = key; Result.success(Unit) }
        assertEquals(first.first(), second)
        // Nach dem Erfolg bekommt eine bewusst wiederholte gleiche Buchung einen neuen Schluessel.
        var third = ""
        runIdempotent("time-entry:1:30", keys, pause = {}) { key -> third = key; Result.success(Unit) }
        assertNotEquals(second, third)
    }

    @Test
    fun unknownOutcomeIsNeverRetriedAutomatically() = runTest {
        val keys = IdempotencyKeys()
        var calls = 0
        val result = runIdempotent("ticket:c", keys, pause = {}) { calls++; Result.failure<String>(unknown) }
        assertEquals(1, calls)
        assertEquals(IDEMPOTENCY_OUTCOME_UNKNOWN, (result.exceptionOrNull() as ApiError.Server).code)
    }

    @Test
    fun serverErrorsKeepTheKeySoTheServerCanAnswerTheRetry() = runTest {
        val keys = IdempotencyKeys()
        var firstKey = ""
        var calls = 0
        runIdempotent("note:x", keys, pause = {}) { key -> calls++; firstKey = key; Result.failure<Unit>(ApiError.Server(500, null)) }
        assertEquals(1, calls)
        assertEquals(firstKey, keys.keyFor("note:x"))
    }

    @Test
    fun rejectedRequestsReleaseTheKey() = runTest {
        val keys = IdempotencyKeys()
        var firstKey = ""
        runIdempotent("todo:x", keys, pause = {}) { key -> firstKey = key; Result.failure<Unit>(ApiError.Server(400, "invalid_body")) }
        assertNotEquals(firstKey, keys.keyFor("todo:x"))
    }

    @Test
    fun differentContentGetsDifferentKeysAndOldEntriesExpire() = runTest {
        var now = 0L
        val keys = IdempotencyKeys(now = { now })
        val a = keys.keyFor("ticket:A")
        assertNotEquals(a, keys.keyFor("ticket:B"))
        assertEquals(a, keys.keyFor("ticket:A"))
        now += IdempotencyKeys.MAX_AGE_MS + 1
        assertNotEquals(a, keys.keyFor("ticket:A"))
    }
}
