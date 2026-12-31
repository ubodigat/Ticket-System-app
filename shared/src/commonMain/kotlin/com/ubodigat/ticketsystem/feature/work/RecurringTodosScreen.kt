package com.ubodigat.ticketsystem.feature.work

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FormDateTimeField
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.formatDateTime
import com.ubodigat.ticketsystem.core.designsystem.now
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.RecurringTodoRule
import com.ubodigat.ticketsystem.core.network.CreateRecurringTodoRequest
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Instant

class RecurringTodosViewModel(
    private val work: WorkRepository,
    private val tickets: TicketRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<List<RecurringTodoRule>>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _people = MutableStateFlow<List<AuthUser>>(emptyList())
    val people = _people.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()

    init {
        load()
        viewModelScope.launch { tickets.people().onSuccess { _people.value = it.filter { person -> person.roleEnum.isStaff } }.onFailure { _errors.send(it) } }
    }

    fun load() = viewModelScope.launch {
        work.recurringTodos().fold(
            onSuccess = { _state.value = LoadState.Success(it.sortedBy { rule -> rule.nextRunAt }) },
            onFailure = { _state.value = LoadState.Failure(it) },
        )
    }

    fun create(request: CreateRecurringTodoRequest, onDone: () -> Unit) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        work.createRecurringTodo(request).fold(
            onSuccess = { onDone(); load() },
            onFailure = { onDone(); _errors.send(it); load() },
        )
        _busy.value = false
    }

    fun setActive(rule: RecurringTodoRule, active: Boolean) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        work.setRecurringTodoActive(rule.id, active).fold(
            onSuccess = { load() },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }

    fun delete(rule: RecurringTodoRule) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        work.deleteRecurringTodo(rule.id).fold(
            onSuccess = { load() },
            onFailure = { _errors.send(it); load() },
        )
        _busy.value = false
    }
}

@Composable
fun RecurringTodosScreen(navigator: Navigator, viewModel: RecurringTodosViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val people by viewModel.people.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleteRule by remember { mutableStateOf<RecurringTodoRule?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) { viewModel.errors.collect { error = it } }
    error?.let { failure ->
        val message = errorMessage(failure)
        LaunchedEffect(failure) { snackbar.showSnackbar(message); error = null }
    }

    Scaffold(
        topBar = { AppTopBar(stringResource(Res.string.todo_recurring), navigator) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Button(
                onClick = { creating = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) { Text(stringResource(Res.string.todo_recurring_new)) }
            when (val current = state) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(current.error, onRetry = viewModel::load)
                is LoadState.Success -> if (current.data.isEmpty()) {
                    EmptyState(stringResource(Res.string.todo_recurring_empty))
                } else LazyColumn {
                    items(current.data, key = { it.id }) { rule ->
                        ListItem(
                            headlineContent = { Text(rule.content, maxLines = 2) },
                            supportingContent = {
                                val interval = when (rule.intervalUnit) {
                                    "day" -> stringResource(Res.string.todo_interval_day)
                                    "week" -> stringResource(Res.string.todo_interval_week)
                                    "month" -> stringResource(Res.string.todo_interval_month)
                                    else -> stringResource(Res.string.todo_interval_year)
                                }
                                val next = parseServerTime(rule.nextRunAt)?.let(::formatDateTime) ?: rule.nextRunAt
                                Text(stringResource(Res.string.todo_recurring_schedule, rule.intervalCount, interval, next))
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = rule.active,
                                        onCheckedChange = { viewModel.setActive(rule, it) },
                                        enabled = !busy,
                                    )
                                    TextButton(onClick = { deleteRule = rule }, enabled = !busy) {
                                        Text(stringResource(Res.string.action_remove))
                                    }
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (creating) RecurringTodoEditor(
        people = people,
        busy = busy,
        onDismiss = { creating = false },
        onSave = { request -> viewModel.create(request) { creating = false } },
    )
    deleteRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { deleteRule = null },
            title = { Text(stringResource(Res.string.todo_recurring_delete)) },
            text = { Text(rule.content) },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(rule); deleteRule = null }, enabled = !busy) {
                    Text(stringResource(Res.string.action_remove))
                }
            },
            dismissButton = { TextButton(onClick = { deleteRule = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

@Composable
private fun RecurringTodoEditor(
    people: List<AuthUser>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (CreateRecurringTodoRequest) -> Unit,
) {
    var content by rememberSaveable { mutableStateOf("") }
    var intervalUnit by rememberSaveable { mutableStateOf("week") }
    var intervalCount by rememberSaveable { mutableStateOf("1") }
    var nextRun by remember { mutableStateOf<Instant?>(null) }
    var dueHours by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var recipients by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val count = intervalCount.toIntOrNull()
    val due = if (dueHours.isBlank()) null else dueHours.toIntOrNull()
    val valid = content.isNotBlank() && content.length <= 5000 && count != null && count in 1..365 &&
        nextRun != null && nextRun!! > now() && (dueHours.isBlank() || due != null && due in 1..87600)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.todo_recurring_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.todo_content), required = true) {
                    FormTextField(content, { content = it.take(5000) }, placeholder = stringResource(Res.string.todo_content_hint),
                        singleLine = false, minLines = 3)
                }
                FormSection(stringResource(Res.string.todo_recurring_interval), required = true) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "day" to Res.string.todo_interval_day,
                            "week" to Res.string.todo_interval_week,
                            "month" to Res.string.todo_interval_month,
                            "year" to Res.string.todo_interval_year,
                        ).forEach { (unit, label) ->
                            FilterChip(selected = unit == intervalUnit, onClick = { intervalUnit = unit }, label = { Text(stringResource(label)) })
                        }
                    }
                    OutlinedTextField(
                        value = intervalCount, onValueChange = { intervalCount = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(Res.string.todo_recurring_every)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
                FormSection(stringResource(Res.string.todo_recurring_next), required = true) {
                    FormDateTimeField(nextRun, { nextRun = it }, stringResource(Res.string.todo_recurring_next), clearable = false)
                }
                OutlinedTextField(
                    value = dueHours, onValueChange = { dueHours = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(Res.string.todo_recurring_due_hours)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                FormSection(stringResource(Res.string.todo_recipients)) {
                    FormTextField(search, { search = it }, placeholder = stringResource(Res.string.ticket_person_search_hint), singleLine = true)
                    val matches = people.filter { it.id in recipients } +
                        if (search.isBlank()) emptyList() else people.filter {
                            it.id !in recipients && (it.displayName.contains(search.trim(), true) || it.username.contains(search.trim(), true))
                        }.take(8)
                    matches.distinctBy { it.id }.forEach { person ->
                        FilterChip(
                            selected = person.id in recipients,
                            onClick = {
                                recipients = if (person.id in recipients) recipients - person.id
                                else if (recipients.size < 50) recipients + person.id else recipients
                            },
                            label = { Text(person.displayName) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(CreateRecurringTodoRequest(
                        content = content.trim(), recipientIds = recipients,
                        intervalUnit = intervalUnit, intervalCount = count ?: 1,
                        nextRunAt = nextRun!!.toString(), dueAfterHours = due,
                    ))
                },
                enabled = valid && !busy,
            ) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
