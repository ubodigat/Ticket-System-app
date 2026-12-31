package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.ui.graphics.Color
import com.ubodigat.ticketsystem.feature.work.daysInMonth
import com.ubodigat.ticketsystem.feature.work.shiftMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

class FormattingTest {

    @Test
    fun htmlBecomesPlainTextWithoutTagsOrScripts() {
        val html = "<h2>Drucker</h2><p>Erst <b>aus</b> &amp; wieder an.</p><ul><li>Kabel</li><li>Papier</li></ul>" +
            "<script>alert(1)</script><a href=\"https://evil.example\">Link</a>"
        assertEquals("Drucker\nErst aus & wieder an.\n• Kabel\n• Papier\nLink", htmlToPlainText(html))
    }

    @Test
    fun htmlEntitiesAreDecoded() {
        assertEquals("Größe < 5 € 😀", htmlToPlainText("Gr&ouml;&szlig;e &lt; 5 &#8364; &#x1F600;"))
    }

    @Test
    fun serverTimesInAllFormatsAreParsed() {
        assertEquals(Instant.parse("2026-12-21T10:15:00Z"), parseServerTime("2026-12-21T10:15:00Z"))
        assertEquals(Instant.parse("2026-12-21T10:15:00Z"), parseServerTime("2026-12-21 10:15:00"))
        assertNotNull(parseServerTime("2026-12-21"))
        assertNull(parseServerTime(""))
        assertNull(parseServerTime("kaputt"))
    }

    @Test
    fun elapsedTimeIsFormattedAsHoursMinutesSeconds() {
        val start = Instant.parse("2026-12-21T10:00:00Z")
        assertEquals("1:02:03", formatElapsed(start, Instant.parse("2026-12-21T11:02:03Z")))
        assertEquals("0:00:00", formatElapsed(start, Instant.parse("2026-12-21T09:00:00Z")))
    }

    @Test
    fun monthsShiftAcrossYearBoundaries() {
        assertEquals("2027-01", shiftMonth("2026-12", 1))
        assertEquals("2025-12", shiftMonth("2026-01", -1))
        assertEquals(29, daysInMonth("2028-02"))
        assertEquals(31, daysInMonth("2026-12"))
    }

    @Test
    fun onlyValidHexAccentColorsAreAccepted() {
        assertEquals(Color(0xFF4F46E5), parseHexColor("#4f46e5"))
        assertNull(parseHexColor("4f46e5"))
        assertNull(parseHexColor("#4f46e5ff"))
        assertNull(parseHexColor(null))
    }
}
