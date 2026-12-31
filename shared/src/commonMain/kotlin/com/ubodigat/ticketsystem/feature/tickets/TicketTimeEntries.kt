package com.ubodigat.ticketsystem.feature.tickets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ubodigat.ticketsystem.core.designsystem.FormDateTimeField
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.formatDateTime
import com.ubodigat.ticketsystem.core.designsystem.minutesLabel
import com.ubodigat.ticketsystem.core.designsystem.now
import com.ubodigat.ticketsystem.core.model.TicketTimeEntry
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Add
import com.ubodigat.ticketsystem.shared.icons.outlined.Delete
import com.ubodigat.ticketsystem.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** Laenge der Notiz und erlaubte Dauer wie im Server-Schema (routes/tickets/work.ts). */
internal const val TIME_NOTE_MAX = 512
internal const val TIME_MINUTES_MAX = 1440

/** Eingabe "1:30", "90" oder "1,5" (Stunden mit Komma) -> Minuten; null bei ungueltiger Eingabe. */
internal fun parseMinutesInput(raw: String): Int? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val minutes = when {
        ':' in text -> {
            val (h, m) = text.split(':', limit = 2)
            val hours = h.ifBlank { "0" }.toIntOrNull() ?: return null
            val mins = m.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            hours * 60 + mins
        }
        ',' in text || '.' in text -> {
            val hours = text.replace(',', '.').toDoubleOrNull() ?: return null
            kotlin.math.round(hours * 60).toInt()
        }
        else -> text.toIntOrNull() ?: return null
    }
    return minutes.takeIf { it in 1..TIME_MINUTES_MAX }
}

/** Zeitbuchungen im Tab "Details": Summe, Liste, eigene Eintraege loeschen, manuell buchen. */
@Composable
internal fun TimeEntriesSection(entries: List<TicketTimeEntry>, currentUserId: String?, busy: Boolean, viewModel: TicketDetailViewModel) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TicketTimeEntry?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.time_entries_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (entries.isNotEmpty()) Text(
                stringResource(Res.string.time_entries_total, minutesLabel(entries.sumOf { it.minutes })),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (entries.isEmpty()) {
            Text(stringResource(Res.string.time_entries_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else entries.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${minutesLabel(entry.minutes)} · ${entry.username}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(formatDateTime(entry.startedAt ?: entry.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    entry.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (entry.userId != null && entry.userId == currentUserId) {
                    IconButton(onClick = { deleting = entry }, enabled = !busy) {
                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(Res.string.time_entry_delete))
                    }
                }
            }
        }
        FilledTonalButton(onClick = { adding = true }, enabled = !busy, modifier = Modifier.padding(bottom = 16.dp)) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Text(stringResource(Res.string.time_entry_add), Modifier.padding(start = 8.dp))
        }
    }

    if (adding) AddTimeEntryDialog(
        busy = busy,
        onDismiss = { adding = false },
        onSave = { minutes, note, startedAt -> viewModel.addTimeEntry(minutes, note, startedAt) { adding = false } },
    )
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(Res.string.time_entry_delete)) },
            text = { Text(stringResource(Res.string.time_entry_delete_confirm, minutesLabel(entry.minutes))) },
            confirmButton = {
                TextButton(onClick = { deleting = null; viewModel.deleteTimeEntry(entry) }) {
                    Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { OutlinedButton(onClick = { deleting = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

@Composable
private fun AddTimeEntryDialog(busy: Boolean, onDismiss: () -> Unit, onSave: (Int, String, Instant?) -> Unit) {
    var duration by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var startedAt by remember { mutableStateOf<Instant?>(null) }
    val minutes = parseMinutesInput(duration)
    val startInFuture = startedAt?.let { it > now() } == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.time_entry_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.time_entry_duration), required = true) {
                    FormTextField(
                        value = duration,
                        onValueChange = { duration = it.take(6) },
                        placeholder = "1:30",
                        isError = duration.isNotBlank() && minutes == null,
                        supportingText = stringResource(Res.string.time_entry_duration_hint),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    )
                }
                FormSection(stringResource(Res.string.time_entry_note)) {
                    FormTextField(
                        value = note,
                        onValueChange = { note = it.take(TIME_NOTE_MAX) },
                        placeholder = stringResource(Res.string.time_entry_note_hint),
                        singleLine = false,
                        minLines = 2,
                    )
                }
                FormSection(stringResource(Res.string.time_entry_start)) {
                    FormDateTimeField(
                        value = startedAt,
                        onValueChange = { startedAt = it },
                        placeholder = stringResource(Res.string.time_entry_start_hint),
                    )
                    if (startInFuture) Text(stringResource(Res.string.time_entry_start_future), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { minutes?.let { onSave(it, note, startedAt) } }, enabled = minutes != null && !startInFuture && !busy) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
