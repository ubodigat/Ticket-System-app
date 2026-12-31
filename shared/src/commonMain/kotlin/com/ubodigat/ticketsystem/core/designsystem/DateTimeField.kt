package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ubodigat.ticketsystem.platform.formatLocalDate
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.CalendarToday
import com.ubodigat.ticketsystem.shared.icons.outlined.Close
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** Der DatePicker arbeitet mit Mitternacht UTC des gewaehlten Tages. */
private fun LocalDate.toPickerMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
private fun pickerMillisToDate(millis: Long): LocalDate = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date

/**
 * Datum (optional mit Uhrzeit) als Formularfeld: Antippen oeffnet Kalender, danach ggf. die Uhrzeit.
 * Gespeichert wird ein Zeitpunkt in der Zeitzone des Geraets; [clearable] blendet "Entfernen" ein.
 */
@Composable
fun FormDateTimeField(
    value: Instant?,
    onValueChange: (Instant?) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    withTime: Boolean = true,
    clearable: Boolean = true,
    defaultTime: LocalTime = LocalTime(17, 0),
) {
    var pickDate by remember { mutableStateOf(false) }
    var pendingDate by remember { mutableStateOf<LocalDate?>(null) }
    val current = value?.toLocal()
    val text = when {
        value == null -> ""
        withTime -> formatDateTime(value)
        else -> formatLocalDate(current!!.date)
    }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = {},
            readOnly = true,
            enabled = false,
            placeholder = { Text(placeholder) },
            trailingIcon = {
                if (clearable && value != null) {
                    IconButton(onClick = { onValueChange(null) }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.action_remove))
                    }
                } else Icon(Icons.Outlined.CalendarToday, null)
            },
            singleLine = true,
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        )
        Box(
            Modifier.matchParentSize().padding(end = if (clearable && value != null) 52.dp else 0.dp)
                .clickable(role = Role.Button) { pickDate = true },
        )
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (current?.date ?: today()).toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickDate = false
                        val date = state.selectedDateMillis?.let(::pickerMillisToDate) ?: return@TextButton
                        if (withTime) pendingDate = date
                        else onValueChange(date.atStartOfDayIn(TimeZone.currentSystemDefault()))
                    },
                    enabled = state.selectedDateMillis != null,
                ) { Text(stringResource(if (withTime) Res.string.action_continue else Res.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(Res.string.action_cancel)) } },
        ) { DatePicker(state = state) }
    }

    pendingDate?.let { date ->
        val initial = current?.time ?: defaultTime
        val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pendingDate = null },
            title = { Text(stringResource(Res.string.pick_time)) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDate = null
                    onValueChange(LocalDateTime(date, LocalTime(state.hour, state.minute)).toInstant(TimeZone.currentSystemDefault()))
                }) { Text(stringResource(Res.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pendingDate = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}
