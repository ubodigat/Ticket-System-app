package com.ubodigat.ticketsystem.feature.work

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.FieldShape
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.network.CompleteTimerRequest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Server-Werte fuer solution_type (routes/workTimers.ts) und ihre Darstellung wie im Web. */
private enum class SolutionType(val value: String, val label: Int, val icon: ImageVector) {
    CAUSE("Ursache", R.string.timer_solution_cause, Icons.Outlined.Search),
    MEASURE("Maßnahme", R.string.timer_doc_measure, Icons.Outlined.Build),
    SOLUTION("Lösung", R.string.timer_solution_result, Icons.Outlined.Lightbulb),
}

/**
 * Wie WorkTimer.requireActivity() im Web: Sobald ein Timer gestoppt ist, oeffnet sich "Taetigkeit dokumentieren".
 * Einmal in der App-Shell eingebunden, damit der Dialog von jedem Tab aus erscheint.
 */
@Composable
fun TimerCompletionHost(viewModel: TimerViewModel = hiltViewModel(key = "timer-completion")) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val postponed by viewModel.postponedTimerId.collectAsStateWithLifecycle()
    val current = timer ?: return
    if (current.stoppedAt == null || current.id == postponed) return
    LaunchedEffect(current.id) { viewModel.loadWorkLabel(current); viewModel.clearError() }
    DocumentActivityDialog(current, viewModel)
}

@Composable
private fun DocumentActivityDialog(timer: WorkTimer, viewModel: TimerViewModel) {
    val context = LocalContext.current
    val label by viewModel.workLabel.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val required = viewModel.activityRequired
    val isTicket = timer.ticketId != null

    val start = parseServerTime(timer.startedAt) ?: Instant.now()
    val end = parseServerTime(timer.stoppedAt) ?: Instant.now()
    // Gleiche Rundung wie der Server (timerMinutes): angefangene Minuten zaehlen, mindestens 1.
    val measured = maxOf(1, ((Duration.between(start, end).toMillis() + 59_999) / 60_000).toInt())

    var minutesText by rememberSaveable(timer.id) { mutableStateOf(measured.toString()) }
    var activity by rememberSaveable(timer.id) { mutableStateOf("") }
    var solution by rememberSaveable(timer.id, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var solutionType by rememberSaveable(timer.id) { mutableStateOf(SolutionType.MEASURE) }
    var solutionFinal by rememberSaveable(timer.id) { mutableStateOf(false) }
    var showValidation by rememberSaveable(timer.id) { mutableStateOf(false) }

    val minutes = minutesText.toIntOrNull()
    val minutesValid = minutes != null && minutes in 1..20160
    val activityMissing = required && activity.isBlank()
    val savedText = stringResource(R.string.timer_doc_saved)

    Dialog(
        // Wie im Web nicht durch Tippen daneben schliessbar; "Spaeter" laesst den Timer gestoppt stehen.
        onDismissRequest = viewModel::postpone,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp).imePadding(),
        ) {
            Column {
                Text(
                    stringResource(R.string.timer_doc_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SummaryCard(
                        rows = listOf(
                            stringResource(if (isTicket) R.string.timer_doc_ticket else R.string.timer_doc_todo) to (label ?: "…"),
                            stringResource(R.string.timer_doc_period) to formatPeriod(start, end),
                            stringResource(R.string.timer_doc_measured) to pluralStringResource(R.plurals.minutes_count, measured, measured),
                        ),
                    )
                    DialogLabel(stringResource(R.string.timer_doc_recorded))
                    FormTextField(
                        value = minutesText,
                        onValueChange = { minutesText = it.filter(Char::isDigit).take(5) },
                        placeholder = measured.toString(),
                        isError = showValidation && !minutesValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(180.dp),
                    )
                    Text(
                        stringResource(if (showValidation && !minutesValid) R.string.timer_doc_minutes_invalid else R.string.timer_doc_recorded_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (showValidation && !minutesValid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(if (required) R.string.timer_doc_prompt_required else R.string.timer_doc_prompt_optional),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    DialogLabel(stringResource(if (required) R.string.timer_doc_activity_required else R.string.timer_doc_activity_optional))
                    FormTextField(
                        value = activity,
                        onValueChange = { activity = it.take(4000) },
                        placeholder = "",
                        singleLine = false,
                        minLines = 3,
                        isError = showValidation && activityMissing,
                    )
                    // Loesungsschritte gibt es nur bei Tickets (Server: solution_requires_ticket).
                    if (isTicket) SolutionSection(
                        solution = solution,
                        onSolutionChange = { solution = it.copy(text = it.text.take(10_000)) },
                        type = solutionType,
                        onTypeChange = { solutionType = it; if (it != SolutionType.SOLUTION) solutionFinal = false },
                        final = solutionFinal,
                        onFinalChange = { solutionFinal = it },
                    )
                    error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = viewModel::postpone, enabled = !busy) { Text(stringResource(R.string.timer_doc_later)) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            showValidation = true
                            if (!minutesValid || activityMissing) return@Button
                            val solutionText = solution.text.trim()
                            viewModel.complete(
                                CompleteTimerRequest(
                                    activity = activity.trim(),
                                    minutes = minutes,
                                    solution = solutionText.takeIf { isTicket && it.isNotEmpty() },
                                    solutionType = solutionType.value.takeIf { isTicket && solutionText.isNotEmpty() },
                                    solutionFinal = (solutionType == SolutionType.SOLUTION && solutionFinal).takeIf { isTicket && solutionText.isNotEmpty() },
                                ),
                            ) { Toast.makeText(context, savedText, Toast.LENGTH_SHORT).show() }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text(stringResource(R.string.timer_doc_save), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Kasten mit Ticket, Zeitraum und gemessener Zeit wie `.work-timer-summary` im Web. */
@Composable
private fun SummaryCard(rows: List<Pair<String, String>>) {
    val tone = LocalSemanticColors.current.danger
    Surface(
        shape = FieldShape,
        color = tone.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, tone.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { (key, value) ->
                Row {
                    Text(key, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DialogLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SolutionSection(
    solution: TextFieldValue,
    onSolutionChange: (TextFieldValue) -> Unit,
    type: SolutionType,
    onTypeChange: (SolutionType) -> Unit,
    final: Boolean,
    onFinalChange: (Boolean) -> Unit,
) {
    Surface(
        shape = FieldShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.timer_doc_solution), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val semantic = LocalSemanticColors.current
                SolutionType.entries.forEach { option ->
                    val tone = when (option) {
                        SolutionType.CAUSE -> semantic.warning
                        SolutionType.MEASURE -> semantic.info
                        SolutionType.SOLUTION -> semantic.success
                    }
                    FilterChip(
                        selected = type == option,
                        onClick = { onTypeChange(option) },
                        label = { Text(stringResource(option.label).uppercase(), fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp) },
                        leadingIcon = { Icon(option.icon, null, Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tone.copy(alpha = 0.16f),
                            selectedLabelColor = tone,
                            selectedLeadingIconColor = tone,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = type == option,
                            selectedBorderColor = tone,
                            selectedBorderWidth = 1.dp,
                        ),
                    )
                }
            }
            Row {
                FormatButton(Icons.Outlined.FormatBold, R.string.format_bold) { onSolutionChange(solution.wrapSelection("**")) }
                FormatButton(Icons.Outlined.FormatItalic, R.string.format_italic) { onSolutionChange(solution.wrapSelection("*")) }
                FormatButton(Icons.AutoMirrored.Outlined.FormatListBulleted, R.string.format_list) { onSolutionChange(solution.prefixLines(numbered = false)) }
                FormatButton(Icons.Outlined.FormatListNumbered, R.string.format_numbered) { onSolutionChange(solution.prefixLines(numbered = true)) }
            }
            FormTextField(
                value = solution,
                onValueChange = onSolutionChange,
                placeholder = stringResource(R.string.timer_doc_solution_hint),
                minLines = 3,
            )
            if (type == SolutionType.SOLUTION) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = final, onCheckedChange = onFinalChange)
                Text(stringResource(R.string.timer_final_solution), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun FormatButton(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(label), Modifier.size(20.dp)) }
}

/** Markdown wie insertMarkdownText() im Web: Auswahl einschliessen bzw. Markierung am Cursor einfuegen. */
internal fun TextFieldValue.wrapSelection(marker: String): TextFieldValue {
    val s = selection.min
    val e = selection.max
    val newText = text.substring(0, s) + marker + text.substring(s, e) + marker + text.substring(e)
    val cursor = if (s == e) TextRange(s + marker.length) else TextRange(s + marker.length, e + marker.length)
    return TextFieldValue(newText, cursor)
}

/** Wie insertMarkdownList() im Web: markierte Zeilen (oder die aktuelle) als Liste kennzeichnen. */
internal fun TextFieldValue.prefixLines(numbered: Boolean): TextFieldValue {
    val lineStart = text.lastIndexOf('\n', selection.min - 1) + 1
    val lineEnd = text.indexOf('\n', selection.max).let { if (it < 0) text.length else it }
    val block = text.substring(lineStart, lineEnd).split('\n')
        .mapIndexed { i, line -> (if (numbered) "${i + 1}. " else "- ") + line }
        .joinToString("\n")
    val newText = text.substring(0, lineStart) + block + text.substring(lineEnd)
    return TextFieldValue(newText, TextRange(lineStart + block.length))
}

/** "21.12.2026 12:24 – 12:25"; ueber Mitternacht mit beiden Daten. */
private fun formatPeriod(start: Instant, end: Instant): String {
    val zone = ZoneId.systemDefault()
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val s = start.atZone(zone)
    val e = end.atZone(zone)
    val startText = "${s.format(date)} ${s.format(time)}"
    return if (s.toLocalDate() == e.toLocalDate()) "$startText – ${e.format(time)}" else "$startText – ${e.format(date)} ${e.format(time)}"
}
