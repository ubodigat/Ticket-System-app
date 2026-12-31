package com.ubodigat.ticketsystem.feature.tickets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.automirrored.outlined.Send
import com.ubodigat.ticketsystem.shared.icons.outlined.AccountCircle
import com.ubodigat.ticketsystem.shared.icons.outlined.AttachFile
import com.ubodigat.ticketsystem.shared.icons.outlined.Lock
import com.ubodigat.ticketsystem.shared.icons.outlined.LockOpen
import com.ubodigat.ticketsystem.shared.icons.outlined.MoreVert
import com.ubodigat.ticketsystem.shared.icons.outlined.PersonAdd
import com.ubodigat.ticketsystem.shared.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.FieldShape
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.PriorityBadge
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.fieldColors
import com.ubodigat.ticketsystem.core.designsystem.formatDateTime
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.designsystem.statusLabel
import com.ubodigat.ticketsystem.core.model.Attachment
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.TicketDetail
import com.ubodigat.ticketsystem.core.model.TicketMessage
import com.ubodigat.ticketsystem.core.model.TicketNote
import com.ubodigat.ticketsystem.core.model.TicketStatus
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.core.model.TicketTimeEntry
import com.ubodigat.ticketsystem.navigation.EditTicketKey
import com.ubodigat.ticketsystem.shared.icons.outlined.Edit
import com.ubodigat.ticketsystem.shared.icons.outlined.Delete
import kotlin.time.Instant
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.UploadRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.AppTopBar
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.core.platform.PickedFile
import com.ubodigat.ticketsystem.platform.rememberFilePicker
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.ubodigat.ticketsystem.core.designsystem.toLocal
import com.ubodigat.ticketsystem.core.designsystem.today
import com.ubodigat.ticketsystem.platform.formatLocalTime
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus

data class TicketDetailData(
    val ticket: TicketDetail,
    val messages: List<TicketMessage>,
    val notes: List<TicketNote>,
    val attachments: List<Attachment>,
    val todos: List<Todo>,
    val todosError: Throwable? = null,
    /** Zeitbuchungen (nur Support-Konten). */
    val timeEntries: List<TicketTimeEntry> = emptyList(),
)

class TicketDetailViewModel(
    private val ticketId: String,
    private val repository: TicketRepository,
    private val uploads: UploadRepository,
    private val work: WorkRepository,
    private val session: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow<LoadState<TicketDetailData>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _messages = Channel<Throwable?>(Channel.BUFFERED)
    /** null = Erfolg, sonst Fehler fuer die Snackbar. */
    val events = _messages.receiveAsFlow()
    val timer = work.timer
    private val _staff = MutableStateFlow<List<AuthUser>>(emptyList())
    val staff = _staff.asStateFlow()
    private val _staffError = MutableStateFlow<Throwable?>(null)
    val staffError = _staffError.asStateFlow()

    val user: AuthUser? get() = (session.state.value as? SessionState.SignedIn)?.user
    val isStaff get() = user?.roleEnum?.isStaff == true

    init {
        load()
        // Nach "Ticket bearbeiten" neu laden.
        viewModelScope.launch { repository.changed.collect { if (it == ticketId) load(refresh = true) } }
    }

    fun load(refresh: Boolean = false) {
        if (refresh) _refreshing.value = true else _state.value = LoadState.Loading
        viewModelScope.launch {
            val ticket = async { repository.ticket(ticketId) }
            val messages = async { repository.messages(ticketId) }
            val notes = async { if (isStaff) repository.notes(ticketId) else Result.success(emptyList()) }
            val attachments = async { repository.attachments(ticketId) }
            val todos = async { repository.todosForTicket(ticketId) }
            val timeEntries = async { if (isStaff) repository.timeEntries(ticketId) else Result.success(emptyList()) }
            ticket.await().fold(
                onSuccess = {
                    _state.value = LoadState.Success(
                        TicketDetailData(
                            it,
                            messages.await().getOrDefault(emptyList()),
                            notes.await().getOrDefault(emptyList()),
                            attachments.await().getOrDefault(emptyList()),
                            todos.await().getOrDefault(emptyList()),
                            todos.await().exceptionOrNull(),
                            timeEntries.await().getOrDefault(emptyList()),
                        ),
                    )
                },
                onFailure = { if (!refresh) _state.value = LoadState.Failure(it) else _messages.send(it) },
            )
            _refreshing.value = false
        }
    }

    fun send(text: String, internal: Boolean, onDone: () -> Unit) = action {
        val result = if (internal) repository.addNote(ticketId, text).map { } else repository.reply(ticketId, text).map { }
        result.onSuccess { onDone() }
    }

    fun setStatus(status: String) = action { repository.setStatus(ticketId, status).map { } }

    fun assignToMe() = action {
        val u = user ?: return@action Result.success(Unit)
        repository.assignToMe(ticketId, u.id, u.username).map { }
    }

    fun upload(files: List<PickedFile>) = action {
        var result = Result.success(Unit)
        for (file in files) {
            result = uploads.uploadToTicket(ticketId, file)
            if (result.isFailure) break
        }
        result
    }

    fun startTimer() = action { work.startForTicket(ticketId).map { } }

    /** Manuelle Zeitbuchung; [onDone] schliesst den Dialog nur bei Erfolg. */
    fun addTimeEntry(minutes: Int, note: String, startedAt: Instant?, onDone: () -> Unit) = action {
        repository.addTimeEntry(ticketId, minutes, note, startedAt).map { }.onSuccess { onDone() }
    }

    fun deleteTimeEntry(entry: TicketTimeEntry) = action { repository.deleteTimeEntry(ticketId, entry.id) }

    fun loadStaff() {
        viewModelScope.launch {
            repository.staff().fold(
                onSuccess = { _staff.value = it; _staffError.value = null },
                onFailure = { _staffError.value = it },
            )
        }
    }

    fun createTodo(content: String, assigneeUserId: String?, onDone: () -> Unit) = action {
        repository.createTodoForTicket(ticketId, content, assigneeUserId).map { }.onSuccess { onDone() }
    }

    fun updateTodo(todo: Todo, content: String, assigneeUserId: String?, onDone: () -> Unit) = action {
        repository.updateTodoForTicket(ticketId, todo, content, assigneeUserId).onSuccess { onDone() }
    }

    fun deleteTodo(todo: Todo, onDone: () -> Unit) = action {
        repository.deleteTodoForTicket(ticketId, todo.id).onSuccess { onDone() }
    }

    /** Ticket-Aufgaben abhaken: PATCH /tickets/{id}/todos/{todoId}. */
    fun setTodoDone(todo: Todo, done: Boolean) = action {
        work.setTodoDone(todo.copy(kind = "ticket", ticketId = ticketId), done).map { }
    }

    private fun action(block: suspend () -> Result<Unit>) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val result = block()
            _busy.value = false
            result.fold(onSuccess = { _messages.send(null); load(refresh = true) }, onFailure = { _messages.send(it) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(ticketId: String, navigator: Navigator, showBack: Boolean = true) {
    val viewModel = koinViewModel<TicketDetailViewModel>(key = "ticket:$ticketId") { parametersOf(ticketId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingError by remember { mutableStateOf<Throwable?>(null) }
    var statusDialog by remember { mutableStateOf(false) }
    val savedText = stringResource(Res.string.saved)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { error -> if (error == null) snackbar.showSnackbar(savedText) else pendingError = error }
    }
    pendingError?.let { error ->
        val text = errorMessage(error)
        LaunchedEffect(error) { snackbar.showSnackbar(text); pendingError = null }
    }
    val pickFiles = rememberFilePicker { files -> viewModel.upload(files.take(5)) }
    val data = (state as? LoadState.Success)?.data

    Scaffold(
        topBar = { AppTopBar(stringResource(Res.string.ticket_details_title), navigator, showBack = showBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().imePadding()) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                is LoadState.Success -> TicketContent(
                    data = s.data,
                    viewModel = viewModel,
                    busy = busy,
                    refreshing = refreshing,
                    onChangeStatus = { statusDialog = true },
                    onAttach = pickFiles,
                    onEdit = { navigator.open(EditTicketKey(ticketId)) },
                )
            }
        }
    }

    if (statusDialog && data != null) {
        StatusDialog(current = data.ticket.status, onDismiss = { statusDialog = false }) { status ->
            statusDialog = false
            viewModel.setStatus(status)
        }
    }
}

/** Ein Eintrag im Verlauf: Beschreibung, Nachricht oder (nur Mitarbeitende) interne Notiz. */
private data class TimelineEntry(val key: String, val author: String, val time: String?, val text: String, val internalType: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TicketContent(
    data: TicketDetailData,
    viewModel: TicketDetailViewModel,
    busy: Boolean,
    refreshing: Boolean,
    onChangeStatus: () -> Unit,
    onAttach: () -> Unit,
    onEdit: () -> Unit,
) {
    val isStaff = viewModel.isStaff
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var addingTodo by rememberSaveable { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<Todo?>(null) }
    var deletingTodo by remember { mutableStateOf<Todo?>(null) }
    val staff by viewModel.staff.collectAsStateWithLifecycle()
    val staffError by viewModel.staffError.collectAsStateWithLifecycle()
    val ticket = data.ticket
    val timeline = remember(data) {
        buildList {
            if (ticket.description.isNotBlank()) add(TimelineEntry("description", ticket.createdByUsername.orEmpty(), ticket.createdAt, ticket.description))
            data.messages.forEach { add(TimelineEntry("m:${it.id}", it.senderName.ifBlank { it.senderUsername }, it.createdAt, it.content)) }
            data.notes.forEach { add(TimelineEntry("n:${it.id}", it.authorName ?: it.authorUsername, it.createdAt, it.content, it.noteType.ifBlank { "Notiz" })) }
        }.sortedBy { parseServerTime(it.time) }
    }
    Column(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { viewModel.load(refresh = true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize()) {
                item { TicketHeader(ticket, isStaff, onChangeStatus, onAttach, onEdit, viewModel) }
                item {
                    TextTabs(
                        titles = listOf(
                            stringResource(Res.string.ticket_tab_conversation),
                            stringResource(Res.string.ticket_tab_details),
                            stringResource(Res.string.ticket_tab_tasks) + if (data.todos.isNotEmpty()) " (${data.todos.count { !it.done }})" else "",
                        ),
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
                when (tab) {
                    0 -> {
                        if (timeline.isEmpty()) item { EmptyState(stringResource(Res.string.ticket_no_messages), modifier = Modifier.padding(top = 16.dp)) }
                        else items(timeline, key = { it.key }) { TimelineItem(it) }
                        if (isStaff && ticket.status != TicketStatus.CLOSED) item {
                            val runningHere = timer?.ticketId == ticket.id
                            Button(
                                onClick = viewModel::startTimer,
                                enabled = !busy && timer == null,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp),
                            ) {
                                Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp))
                                Text(
                                    stringResource(if (runningHere) Res.string.timer_notification_title else Res.string.timer_start),
                                    Modifier.weight(1f).padding(start = 8.dp),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    1 -> {
                        item { DetailsTab(data) }
                        if (isStaff) item { TimeEntriesSection(data.timeEntries, viewModel.user?.id, busy, viewModel) }
                    }
                    else -> {
                        if (isStaff) item {
                            TextButton(
                                onClick = { viewModel.loadStaff(); addingTodo = true },
                                enabled = !busy,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            ) { Text(stringResource(Res.string.todo_add)) }
                        }
                        when {
                        data.todosError != null -> item { Text(errorMessage(data.todosError), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                        data.todos.isEmpty() -> item { EmptyState(stringResource(Res.string.todo_empty), modifier = Modifier.padding(top = 16.dp)) }
                        else -> items(data.todos, key = { "todo:${it.id}" }) { todo ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = todo.done, onCheckedChange = { viewModel.setTodoDone(todo, it) }, enabled = isStaff && !busy)
                                Column(Modifier.weight(1f)) {
                                    Text(todo.content, style = MaterialTheme.typography.bodyLarge,
                                        color = if (todo.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                    todo.assigneeUsername?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                if (isStaff) {
                                    var menuOpen by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                                            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(Res.string.more_actions))
                                        }
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(Res.string.todo_edit)) },
                                                leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                                onClick = { menuOpen = false; viewModel.loadStaff(); editingTodo = todo },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(Res.string.todo_delete)) },
                                                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                                onClick = { menuOpen = false; deletingTodo = todo },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
        if (ticket.status != TicketStatus.CLOSED || isStaff) Composer(isStaff, busy, onAttach, onSend = viewModel::send)
    }
    deletingTodo?.let { todo ->
        AlertDialog(
            onDismissRequest = { deletingTodo = null },
            title = { Text(stringResource(Res.string.todo_delete)) },
            text = { Text(stringResource(Res.string.todo_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteTodo(todo) { deletingTodo = null } }, enabled = !busy) {
                    Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deletingTodo = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
    if (addingTodo || editingTodo != null) key(editingTodo?.id) {
        val original = editingTodo
        var content by rememberSaveable { mutableStateOf(original?.content.orEmpty()) }
        var assigneeQuery by rememberSaveable { mutableStateOf("") }
        var assigneeId by rememberSaveable { mutableStateOf(original?.assigneeUserId) }
        val closeDialog = { addingTodo = false; editingTodo = null }
        AlertDialog(
            onDismissRequest = closeDialog,
            title = { Text(stringResource(if (original == null) Res.string.todo_add else Res.string.todo_edit)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it.take(2000) },
                        label = { Text(stringResource(Res.string.todo_content)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = assigneeQuery,
                        onValueChange = { assigneeQuery = it },
                        label = { Text(stringResource(Res.string.ticket_detail_assignee)) },
                        placeholder = { Text(stringResource(Res.string.ticket_person_search_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (staffError != null) {
                        Text(errorMessage(staffError!!), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = viewModel::loadStaff) { Text(stringResource(Res.string.action_retry)) }
                    }
                    val selected = staff.firstOrNull { it.id == assigneeId }
                    val previousAssigneeName = original?.assigneeUsername
                    if (assigneeId != null && selected == null && previousAssigneeName != null) {
                        FilterChip(selected = true, onClick = { assigneeId = null }, label = { Text(previousAssigneeName) })
                    }
                    val matches = listOfNotNull(selected) + if (assigneeQuery.isBlank()) emptyList() else staff.filter {
                        it.id != assigneeId && (it.displayName.contains(assigneeQuery.trim(), ignoreCase = true) || it.username.contains(assigneeQuery.trim(), ignoreCase = true))
                    }.take(8)
                    matches.forEach { person ->
                        FilterChip(
                            selected = person.id == assigneeId,
                            onClick = { assigneeId = if (person.id == assigneeId) null else person.id },
                            label = { Text(person.displayName) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (original == null) viewModel.createTodo(content, assigneeId, closeDialog)
                    else viewModel.updateTodo(original, content, assigneeId, closeDialog)
                }, enabled = content.isNotBlank() && !busy) {
                    Text(stringResource(Res.string.action_save))
                }
            },
            dismissButton = { TextButton(onClick = closeDialog) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

@Composable
private fun TicketHeader(
    ticket: TicketDetail,
    isStaff: Boolean,
    onChangeStatus: () -> Unit,
    onAttach: () -> Unit,
    onEdit: () -> Unit,
    viewModel: TicketDetailViewModel,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("#${ticket.ticketNumber}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(ticket.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(ticket.status, onClick = if (isStaff) onChangeStatus else null)
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(Res.string.more_actions)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.ticket_add_attachments)) },
                        leadingIcon = { Icon(Icons.Outlined.AttachFile, null) },
                        onClick = { menu = false; onAttach() },
                    )
                    if (isStaff) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.ticket_edit_title)) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = { menu = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.ticket_take_over)) },
                            leadingIcon = { Icon(Icons.Outlined.PersonAdd, null) },
                            onClick = { menu = false; viewModel.assignToMe() },
                        )
                        DropdownMenuItem(text = { Text(stringResource(Res.string.ticket_change_status)) }, onClick = { menu = false; onChangeStatus() })
                    }
                }
            }
        }
    }
}

/** Status als runde, getoente Pille wie in der Vorlage; fuer Mitarbeitende antippbar (Status aendern). */
@Composable
private fun StatusPill(status: String, onClick: (() -> Unit)?) {
    val c = LocalSemanticColors.current
    val color = when {
        status == TicketStatus.NEW -> c.info
        status == TicketStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
        status.startsWith("Warten") -> c.wait
        status == TicketStatus.CLOSED -> c.success
        else -> c.neutral
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        contentColor = color,
        modifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
    ) {
        Text(statusLabel(status), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** Schlichte Text-Tabs mit Unterstrich (Vorlage: "Verlauf  Details  Aufgaben"). */
@Composable
private fun TextTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp)) {
            titles.forEachIndexed { index, title ->
                val active = index == selected
                Column(
                    Modifier.clickable(role = Role.Tab) { onSelect(index) }.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        Modifier.padding(top = 6.dp).height(2.dp).width(24.dp)
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(1.dp)),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun TimelineItem(entry: TimelineEntry) {
    val internal = entry.internalType != null
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column {
                Text(entry.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(relativeTime(entry.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val warning = LocalSemanticColors.current.warning
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (internal) warning.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (internal) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = warning)
                    Text(
                        stringResource(Res.string.ticket_internal_label) + " · " + entry.internalType,
                        Modifier.padding(start = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = warning,
                    )
                }
                Text(entry.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun DetailsTab(data: TicketDetailData) {
    val ticket = data.ticket
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DetailRow(stringResource(Res.string.ticket_priority)) { PriorityBadge(ticket.priority) }
        if (ticket.status != TicketStatus.CLOSED && ticket.dueAt != null) DetailRow(stringResource(Res.string.ticket_detail_due)) { DueBadge(ticket.dueAt) }
        ticket.category?.let { DetailText(stringResource(Res.string.ticket_category), it) }
        ticket.createdByUsername?.let { DetailText(stringResource(Res.string.ticket_detail_created_by), it) }
        DetailText(stringResource(Res.string.ticket_detail_created), formatDateTime(ticket.createdAt))
        DetailText(stringResource(Res.string.ticket_detail_assignee), ticket.assignedToUsername ?: stringResource(Res.string.ticket_unassigned))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(Res.string.ticket_tab_attachments), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (data.attachments.isEmpty()) {
            Text(stringResource(Res.string.ticket_no_attachments), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else data.attachments.forEach { AttachmentRow(it) }
    }
}

@Composable
private fun DetailText(label: String, value: String) = DetailRow(label) { Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }

@Composable
private fun DetailRow(label: String, value: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(120.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        value()
    }
}

@Composable
private fun AttachmentRow(attachment: Attachment) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AttachFile, null)
        Spacer(Modifier.size(12.dp))
        Column {
            Text(attachment.filename ?: attachment.id, style = MaterialTheme.typography.bodyMedium)
            Text(listOfNotNull(attachment.sizeBytes?.let { "${it / 1024} KB" }, formatDateTime(attachment.createdAt)).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Eingabe wie in der Vorlage: Bueroklammer links, Senden rechts; Mitarbeitende schalten per Schloss auf "intern". */
@Composable
private fun Composer(isStaff: Boolean, busy: Boolean, onAttach: () -> Unit, onSend: (String, Boolean, () -> Unit) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var internal by rememberSaveable { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(if (internal) Res.string.ticket_note_hint else Res.string.ticket_message_hint)) },
                maxLines = 5,
                shape = FieldShape,
                colors = fieldColors(),
                leadingIcon = {
                    IconButton(onClick = onAttach, enabled = !busy) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = stringResource(Res.string.ticket_add_attachments))
                    }
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isStaff) IconButton(onClick = { internal = !internal }) {
                            Icon(
                                if (internal) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = stringResource(Res.string.ticket_internal_toggle),
                                tint = if (internal) LocalSemanticColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onSend(text.trim(), internal) { text = "" } }, enabled = text.isNotBlank() && !busy) {
                            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(Res.string.action_send))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "Heute, 09:15 Uhr" / "Gestern, …" wie in der Vorlage, sonst Datum mit Uhrzeit. */
@Composable
private fun relativeTime(raw: String?): String {
    val local = parseServerTime(raw)?.toLocal() ?: return ""
    val time = formatLocalTime(local.time)
    return when (local.date) {
        today() -> stringResource(Res.string.time_today_at, time)
        today().minus(DatePeriod(days = 1)) -> stringResource(Res.string.time_yesterday_at, time)
        else -> formatDateTime(raw)
    }
}

@Composable
private fun StatusDialog(current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    var selected by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.ticket_change_status)) },
        text = {
            Column {
                TicketStatus.ALL.forEach { status ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = selected == status, onClick = { selected = status })
                        Text(statusLabel(status))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(selected) }, enabled = selected != current) { Text(stringResource(Res.string.action_save)) } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
