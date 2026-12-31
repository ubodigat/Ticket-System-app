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
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.automirrored.outlined.KeyboardArrowRight
import com.ubodigat.ticketsystem.shared.icons.outlined.CalendarToday
import com.ubodigat.ticketsystem.shared.icons.outlined.Check
import com.ubodigat.ticketsystem.shared.icons.outlined.ConfirmationNumber
import com.ubodigat.ticketsystem.shared.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.ubodigat.ticketsystem.core.designsystem.toLocal
import com.ubodigat.ticketsystem.core.designsystem.today
import com.ubodigat.ticketsystem.platform.formatLocalDate
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.ubodigat.ticketsystem.core.designsystem.FormDateTimeField
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.FormTextField
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.shared.icons.outlined.Delete
import com.ubodigat.ticketsystem.shared.icons.outlined.Edit
import kotlin.time.Instant

/** Zeiterfassung fuer eine Aufgabe: Ticket-Aufgaben buchen auf das Ticket, persoenliche auf die Aufgabe (Server-Regel). */
internal suspend fun WorkRepository.startFor(todo: Todo): Result<com.ubodigat.ticketsystem.core.model.WorkTimer?> {
    val ticketId = todo.ticketId
    return if (todo.kind == "ticket" && ticketId != null) startForTicket(ticketId) else startForTodo(todo.id)
}

/** Eigene persoenliche Aufgabe: Inhalt und Frist darf nur die Person aendern, die sie angelegt hat. */
internal fun Todo.isOwnPersonal(me: String?) = kind == "personal" && (creatorId == null || creatorId == me)

class TodoDetailViewModel(
    private val todoId: String,
    private val work: WorkRepository,
    private val session: SessionManager,
) : ViewModel() {
    val currentUserId get() = (session.state.value as? SessionState.SignedIn)?.user?.id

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

    fun edit(todo: Todo, content: String, dueAt: Instant?, onDone: () -> Unit) = action {
        work.updateTodo(todo.id, content, dueAt).onSuccess {
            _state.value = LoadState.Success(todo.copy(content = content.trim(), dueAt = dueAt?.toString()))
            onDone()
        }
    }

    /** Persoenliche Aufgabe aus der eigenen Liste entfernen. */
    fun delete(todo: Todo, onDone: () -> Unit) = action { work.deleteTodo(todo.id).onSuccess { onDone() } }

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
    val viewModel = koinViewModel<TodoDetailViewModel>(key = "todo:$todoId") { parametersOf(todoId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val todo = (state as? LoadState.Success)?.data
    val own = todo?.isOwnPersonal(viewModel.currentUserId) == true
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            AppTopBar(stringResource(Res.string.todo_detail_title), navigator, actions = {
                if (own) IconButton(onClick = { editing = true }, enabled = !busy) {
                    Icon(Icons.Outlined.Edit, contentDescription = stringResource(Res.string.todo_edit))
                }
                if (todo?.kind == "personal") IconButton(onClick = { deleting = true }, enabled = !busy) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(Res.string.todo_delete))
                }
            })
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList(rows = 3)
                is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                is LoadState.Success -> s.data?.let { TodoContent(it, viewModel, navigator) }
                    ?: EmptyState(stringResource(Res.string.todo_not_found))
            }
        }
    }
    if (editing && todo != null) TodoEditorDialog(
        title = stringResource(Res.string.todo_edit),
        initialContent = todo.content,
        initialDue = parseServerTime(todo.dueAt),
        busy = busy,
        onDismiss = { editing = false },
        onSave = { content, due, _ -> viewModel.edit(todo, content, due) { editing = false } },
    )
    if (deleting && todo != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(Res.string.todo_delete)) },
        text = { Text(stringResource(if (own) Res.string.todo_delete_confirm else Res.string.todo_delete_assigned_confirm)) },
        confirmButton = {
            TextButton(onClick = { deleting = false; viewModel.delete(todo) { navigator.back() } }) {
                Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { OutlinedButton(onClick = { deleting = false }) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

/** Aufgabe anlegen/bearbeiten: Text (erste Zeile = Titel) und optionale Frist, wie im Web. */
@Composable
internal fun TodoEditorDialog(
    title: String,
    initialContent: String,
    initialDue: Instant?,
    onDismiss: () -> Unit,
    onSave: (String, Instant?, List<String>) -> Unit,
    busy: Boolean = false,
    recipients: List<AuthUser>? = null,
    recipientsError: Throwable? = null,
    onRetryRecipients: (() -> Unit)? = null,
) {
    var content by rememberSaveable { mutableStateOf(initialContent) }
    var due by remember { mutableStateOf(initialDue) }
    var recipientQuery by rememberSaveable { mutableStateOf("") }
    var selectedRecipients by rememberSaveable { mutableStateOf(emptyList<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormSection(stringResource(Res.string.todo_content), required = true) {
                    FormTextField(
                        value = content,
                        onValueChange = { content = it.take(TODO_CONTENT_MAX) },
                        placeholder = stringResource(Res.string.todo_content_hint),
                        singleLine = false,
                        minLines = 3,
                    )
                }
                FormSection(stringResource(Res.string.todo_due)) {
                    FormDateTimeField(value = due, onValueChange = { due = it }, placeholder = stringResource(Res.string.todo_due_none))
                }
                if (recipients != null) FormSection(stringResource(Res.string.todo_recipients)) {
                    if (recipientsError != null) {
                        Text(errorMessage(recipientsError), color = MaterialTheme.colorScheme.error)
                        onRetryRecipients?.let { retry -> TextButton(onClick = retry) { Text(stringResource(Res.string.action_retry)) } }
                    }
                    FormTextField(
                        value = recipientQuery,
                        onValueChange = { recipientQuery = it },
                        placeholder = stringResource(Res.string.ticket_person_search_hint),
                        singleLine = true,
                    )
                    val selectedPeople = recipients.filter { it.id in selectedRecipients }
                    val matches = selectedPeople + if (recipientQuery.isBlank()) emptyList() else recipients.filter { person ->
                        person.id !in selectedRecipients &&
                            (person.displayName.contains(recipientQuery.trim(), ignoreCase = true) ||
                                person.username.contains(recipientQuery.trim(), ignoreCase = true))
                    }.take(8)
                    matches.forEach { person ->
                        FilterChip(
                            selected = person.id in selectedRecipients,
                            onClick = {
                                selectedRecipients = if (person.id in selectedRecipients) selectedRecipients - person.id
                                else if (selectedRecipients.size < 50) selectedRecipients + person.id else selectedRecipients
                            },
                            label = { Text(person.displayName) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(content, due, selectedRecipients) }, enabled = content.isNotBlank() && !busy) { Text(stringResource(Res.string.action_save)) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

/** Laenge wie im Server-Schema (routes/work/todos.ts). */
private const val TODO_CONTENT_MAX = 5000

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
                Text(stringResource(Res.string.todo_description), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(description, style = MaterialTheme.typography.bodyLarge)
            }
        }
        val linkedTicketId = todo.ticketId
        if (linkedTicketId != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().clickable { navigator.open(TicketDetailKey(linkedTicketId)) },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.ConfirmationNumber, null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(Res.string.todo_linked_ticket), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                    stringResource(if (timerHere) Res.string.timer_notification_title else Res.string.timer_start),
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
            ) { Text(stringResource(Res.string.todo_reopen)) }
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
                    Text(stringResource(Res.string.todo_complete), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** "Faellig heute/morgen/am …" bzw. ueberfaellig, bezogen auf den Kalendertag in der Geraete-Zeitzone. */
@Composable
private fun dueText(raw: String?): Pair<String, Boolean>? {
    val due = parseServerTime(raw)?.toLocal()?.date ?: return null
    val today = today()
    val date = formatLocalDate(due)
    return when {
        due < today -> stringResource(Res.string.todo_overdue_since, date) to true
        due == today -> stringResource(Res.string.todo_due_today) to false
        due == today.plus(DatePeriod(days = 1)) -> stringResource(Res.string.todo_due_tomorrow) to false
        else -> stringResource(Res.string.todo_due_on, date) to false
    }
}
