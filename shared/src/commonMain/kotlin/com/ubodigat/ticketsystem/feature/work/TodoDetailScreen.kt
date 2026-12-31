package com.ubodigat.ticketsystem.feature.work

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Zeiterfassung fuer eine Aufgabe: Ticket-Aufgaben buchen auf das Ticket, persoenliche auf die Aufgabe (Server-Regel). */
internal suspend fun WorkRepository.startFor(todo: Todo) =
    if (todo.kind == "ticket" && todo.ticketId != null) startForTicket(todo.ticketId) else startForTodo(todo.id)

@HiltViewModel(assistedFactory = TodoDetailViewModel.Factory::class)
class TodoDetailViewModel @AssistedInject constructor(
    @Assisted private val todoId: String,
    private val work: WorkRepository,
) : ViewModel() {
    @AssistedFactory interface Factory { fun create(todoId: String): TodoDetailViewModel }

    // Es gibt keinen Einzelabruf: die Aufgabe kommt aus GET /api/v2/todos (eigene + zugewiesene Ticket-Aufgaben).
    private val _state = MutableStateFlow<LoadState<Todo?>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<Throwable?>(null)
    val error = _error.asStateFlow()
    val timer = work.timer

    init { load() }

    fun load() = viewModelScope.launch {
        work.todos().fold(
            onSuccess = { list -> _state.value = LoadState.Success(list.firstOrNull { it.id == todoId }) },
            onFailure = { _state.value = LoadState.Failure(it) },
        )
    }

    fun setDone(todo: Todo, done: Boolean, onDone: () -> Unit = {}) = action {
        work.setTodoDone(todo, done).map { }.onSuccess {
            _state.value = LoadState.Success(todo.copy(done = done))
            onDone()
        }
    }

    fun startTimer(todo: Todo) = action { work.startFor(todo).map { } }

    private fun action(block: suspend () -> Result<Unit>) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            block().onFailure { _error.value = it }
            _busy.value = false
        }
    }
}

@Composable
fun TodoDetailScreen(todoId: String, navigator: Navigator) {
    val viewModel = hiltViewModel<TodoDetailViewModel, TodoDetailViewModel.Factory>(key = "todo:$todoId") { it.create(todoId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.todo_detail_title), navigator) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList(rows = 3)
                is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                is LoadState.Success -> s.data?.let { TodoContent(it, viewModel, navigator) }
                    ?: EmptyState(stringResource(R.string.todo_not_found))
            }
        }
    }
}

@Composable
private fun TodoContent(todo: Todo, viewModel: TodoDetailViewModel, navigator: Navigator) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    // Erste Zeile = Titel, Rest = Beschreibung (Aufgaben haben serverseitig nur ein Textfeld).
    val title = todo.content.lineSequence().firstOrNull().orEmpty().trim()
    val description = todo.content.lines().drop(1).joinToString("\n").trim()
    val timerHere = timer?.let { (it.todoId != null && it.todoId == todo.id) || (todo.kind == "ticket" && it.ticketId == todo.ticketId) } == true

    Column(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        dueText(todo.dueAt)?.let { (text, overdue) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val color = if (overdue && !todo.done) LocalSemanticColors.current.danger else MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.Outlined.CalendarToday, null, Modifier.size(18.dp), tint = color)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (description.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.todo_description), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(description, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (todo.ticketId != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().clickable { navigator.open(TicketDetailKey(todo.ticketId)) },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.ConfirmationNumber, null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.todo_linked_ticket), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            listOfNotNull(todo.ticketNumber?.let { "#$it" }, todo.ticketTitle).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                }
            }
        }
        if (!todo.done) {
            Button(
                onClick = { viewModel.startTimer(todo) },
                enabled = !busy && timer == null,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp))
                Text(
                    stringResource(if (timerHere) R.string.timer_notification_title else R.string.timer_start),
                    Modifier.weight(1f).padding(start = 8.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        if (todo.done) {
            OutlinedButton(
                onClick = { viewModel.setDone(todo, false) },
                enabled = !busy,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.todo_reopen)) }
        } else {
            Button(
                onClick = { viewModel.setDone(todo, true) { navigator.back() } },
                enabled = !busy,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else {
                    Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.todo_complete), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** "Faellig heute/morgen/am …" bzw. ueberfaellig, bezogen auf den Kalendertag in der Geraete-Zeitzone. */
@Composable
private fun dueText(raw: String?): Pair<String, Boolean>? {
    val due = parseServerTime(raw)?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: return null
    val today = LocalDate.now()
    val date = due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    return when {
        due.isBefore(today) -> stringResource(R.string.todo_overdue_since, date) to true
        due == today -> stringResource(R.string.todo_due_today) to false
        due == today.plusDays(1) -> stringResource(R.string.todo_due_tomorrow) to false
        else -> stringResource(R.string.todo_due_on, date) to false
    }
}
