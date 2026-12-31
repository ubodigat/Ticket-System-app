package com.ubodigat.ticketsystem.feature

import com.ubodigat.ticketsystem.feature.tickets.parseMinutesInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimeEntryInputTest {
    @Test
    fun acceptsMinutesHoursAndDecimal() {
        assertEquals(90, parseMinutesInput("90"))
        assertEquals(90, parseMinutesInput("1:30"))
        assertEquals(15, parseMinutesInput(":15"))
        assertEquals(90, parseMinutesInput("1,5"))
        assertEquals(45, parseMinutesInput("0.75"))
    }

    @Test
    fun rejectsInvalidOrOutOfRange() {
        assertNull(parseMinutesInput(""))
        assertNull(parseMinutesInput("0"))
        assertNull(parseMinutesInput("1:75"))
        assertNull(parseMinutesInput("abc"))
        assertNull(parseMinutesInput("1441"))
        assertEquals(1440, parseMinutesInput("24:00"))
    }
}
