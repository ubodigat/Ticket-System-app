package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.runtime.Composable
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.model.TicketStatus
import com.ubodigat.ticketsystem.core.time.ServerTime
import com.ubodigat.ticketsystem.platform.formatLocalDate
import com.ubodigat.ticketsystem.platform.formatLocalTime
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

fun now(): Instant = Clock.System.now()

fun Instant.toLocal(): LocalDateTime = toLocalDateTime(TimeZone.currentSystemDefault())

fun today(): LocalDate = now().toLocal().date

/** Der Server speichert in UTC (ARCHITECTURE.md "Zeit"); angezeigt wird in der Zeitzone des Geraets. */
fun parseServerTime(raw: String?): Instant? = ServerTime.parse(raw)

fun formatDateTime(instant: Instant): String {
    val local = instant.toLocal()
    return "${formatLocalDate(local.date)}, ${formatLocalTime(local.time)}"
}

fun formatDateTime(raw: String?): String = parseServerTime(raw)?.let(::formatDateTime) ?: ""

fun formatDate(raw: String?): String = parseServerTime(raw)?.let { formatLocalDate(it.toLocal().date) } ?: raw.orEmpty()

/** Frist relativ zu jetzt, z. B. "faellig in 3 h" oder "seit 2 Tagen ueberfaellig". */
@Composable
fun formatDue(raw: String?): String? {
    val due = parseServerTime(raw) ?: return null
    val diff = due - now()
    val overdue = diff.isNegative()
    val abs = diff.absoluteValue
    val amount = when {
        abs.inWholeDays >= 1 -> stringResource(Res.string.duration_days, abs.inWholeDays)
        abs.inWholeHours >= 1 -> stringResource(Res.string.duration_hours, abs.inWholeHours)
        else -> stringResource(Res.string.duration_minutes, maxOf(1, abs.inWholeMinutes))
    }
    return if (overdue) stringResource(Res.string.due_overdue, amount) else stringResource(Res.string.due_in, amount)
}

fun isOverdue(raw: String?): Boolean = parseServerTime(raw)?.let { it < now() } == true

/** Dauer in Minuten, z. B. "1 h 30 min" oder "45 min". */
fun minutesLabel(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"

private fun Long.twoDigits() = toString().padStart(2, '0')

fun formatElapsed(start: Instant, now: Instant = Clock.System.now()): String {
    val seconds = (now - start).inWholeSeconds.coerceAtLeast(0)
    return "${seconds / 3600}:${((seconds % 3600) / 60).twoDigits()}:${(seconds % 60).twoDigits()}"
}

/** Status/Prioritaet bleiben auf dem Server deutsch; uebersetzt wird nur die Anzeige (wie Lang.status() im Web). */
@Composable
fun statusLabel(status: String): String = when (status) {
    TicketStatus.NEW -> stringResource(Res.string.status_new)
    TicketStatus.IN_PROGRESS -> stringResource(Res.string.status_in_progress)
    TicketStatus.WAITING_USER -> stringResource(Res.string.status_waiting_user)
    TicketStatus.WAITING_VENDOR -> stringResource(Res.string.status_waiting_vendor)
    TicketStatus.WAITING_INTERNAL -> stringResource(Res.string.status_waiting_internal)
    TicketStatus.CLOSED -> stringResource(Res.string.status_closed)
    else -> status
}

/** Lebenszyklus-Status eines Geraets (Standardschluessel wie im Web); eigene Status zeigen ihren Schluessel. */
@Composable
fun assetStatusLabel(status: String): String = when (status) {
    "ordered" -> stringResource(Res.string.asset_status_ordered)
    "received" -> stringResource(Res.string.asset_status_received)
    "in_stock" -> stringResource(Res.string.asset_status_in_stock)
    "in_use" -> stringResource(Res.string.asset_status_in_use)
    "loaned" -> stringResource(Res.string.asset_status_loaned)
    "maintenance" -> stringResource(Res.string.asset_status_maintenance)
    "returned" -> stringResource(Res.string.asset_status_returned)
    "retired" -> stringResource(Res.string.asset_status_retired)
    "disposed" -> stringResource(Res.string.asset_status_disposed)
    "lost" -> stringResource(Res.string.asset_status_lost)
    else -> status
}

@Composable
fun assetConditionLabel(condition: String): String = when (condition) {
    "new" -> stringResource(Res.string.asset_condition_new)
    "good" -> stringResource(Res.string.asset_condition_good)
    "fair" -> stringResource(Res.string.asset_condition_fair)
    "poor" -> stringResource(Res.string.asset_condition_poor)
    "defective" -> stringResource(Res.string.asset_condition_defective)
    else -> condition
}

@Composable
fun priorityLabel(priority: String): String = when (priority) {
    TicketPriority.LOW -> stringResource(Res.string.priority_low)
    TicketPriority.NORMAL -> stringResource(Res.string.priority_normal)
    TicketPriority.HIGH -> stringResource(Res.string.priority_high)
    TicketPriority.CRITICAL -> stringResource(Res.string.priority_critical)
    else -> priority
}
