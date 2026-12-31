package com.ubodigat.ticketsystem.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant

/** Zeitangaben vom Server: ISO-8601, MySQL "yyyy-MM-dd HH:mm:ss" (UTC) oder reines Datum (lokaler Tagesbeginn). */
object ServerTime {
    fun parse(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Instant.parse(raw) }.getOrNull()
            ?: runCatching { Instant.parse(raw.replace(' ', 'T').let { if (it.endsWith("Z")) it else it + "Z" }) }.getOrNull()
            ?: runCatching { LocalDate.parse(raw.take(10)).atStartOfDayIn(TimeZone.currentSystemDefault()) }.getOrNull()
    }
}
