package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.model.TicketStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Der Server speichert in UTC (ARCHITECTURE.md "Zeit"); angezeigt wird in der Zeitzone des Geraets. */
fun parseServerTime(raw: String?): Instant? {
    if (raw.isNullOrBlank()) return null
    return runCatching { Instant.parse(raw) }.getOrNull()
        ?: runCatching { Instant.parse(raw.replace(' ', 'T').let { if (it.endsWith("Z")) it else it + "Z" }) }.getOrNull()
        ?: runCatching { LocalDate.parse(raw.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant() }.getOrNull()
}

private val dateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

fun formatDateTime(raw: String?): String =
    parseServerTime(raw)?.atZone(ZoneId.systemDefault())?.format(dateTimeFormatter) ?: ""

fun formatDate(raw: String?): String =
    parseServerTime(raw)?.atZone(ZoneId.systemDefault())?.format(dateFormatter) ?: raw.orEmpty()

/** Frist relativ zu jetzt, z. B. "faellig in 3 h" oder "seit 2 Tagen ueberfaellig". */
@Composable
fun formatDue(raw: String?): String? {
    val due = parseServerTime(raw) ?: return null
    val diff = Duration.between(Instant.now(), due)
    val overdue = diff.isNegative
    val abs = diff.abs()
    val amount = when {
        abs.toDays() >= 1 -> stringResource(R.string.duration_days, abs.toDays())
        abs.toHours() >= 1 -> stringResource(R.string.duration_hours, abs.toHours())
        else -> stringResource(R.string.duration_minutes, maxOf(1, abs.toMinutes()))
    }
    return if (overdue) stringResource(R.string.due_overdue, amount) else stringResource(R.string.due_in, amount)
}

fun isOverdue(raw: String?): Boolean = parseServerTime(raw)?.isBefore(Instant.now()) == true

fun formatElapsed(start: Instant, now: Instant = Instant.now()): String {
    val seconds = Duration.between(start, now).seconds.coerceAtLeast(0)
    return "%d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
}

/** Status/Prioritaet bleiben auf dem Server deutsch; uebersetzt wird nur die Anzeige (wie Lang.status() im Web). */
@Composable
fun statusLabel(status: String): String = when (status) {
    TicketStatus.NEW -> stringResource(R.string.status_new)
    TicketStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
    TicketStatus.WAITING_USER -> stringResource(R.string.status_waiting_user)
    TicketStatus.WAITING_VENDOR -> stringResource(R.string.status_waiting_vendor)
    TicketStatus.WAITING_INTERNAL -> stringResource(R.string.status_waiting_internal)
    TicketStatus.CLOSED -> stringResource(R.string.status_closed)
    else -> status
}

@Composable
fun priorityLabel(priority: String): String = when (priority) {
    TicketPriority.LOW -> stringResource(R.string.priority_low)
    TicketPriority.NORMAL -> stringResource(R.string.priority_normal)
    TicketPriority.HIGH -> stringResource(R.string.priority_high)
    TicketPriority.CRITICAL -> stringResource(R.string.priority_critical)
    else -> priority
}
