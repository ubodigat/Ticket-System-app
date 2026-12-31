package com.ubodigat.ticketsystem.feature

import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.feature.work.timerElapsedText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TimerElapsedTest {
    private val later = Instant.parse("2026-12-22T10:40:00Z")

    @Test
    fun pausedTimerFreezesAtServerPauseAndExcludesPreviousPauses() {
        val timer = WorkTimer(
            id = "timer", startedAt = "2026-12-22T10:00:00Z",
            pausedAt = "2026-12-22T10:20:00Z", pausedMs = 5 * 60_000,
        )
        assertEquals("0:15:00", timerElapsedText(timer, later))
    }

    @Test
    fun resumedTimerExcludesAllCompletedPauses() {
        val timer = WorkTimer(
            id = "timer", startedAt = "2026-12-22T10:00:00Z", pausedMs = 10 * 60_000,
        )
        assertEquals("0:30:00", timerElapsedText(timer, later))
    }
}
