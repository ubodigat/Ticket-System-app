package com.ubodigat.ticketsystem.feature.work

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.SectionTitle
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.designsystem.formatDateTime
import com.ubodigat.ticketsystem.core.designsystem.formatElapsed
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.AppNotification
import com.ubodigat.ticketsystem.core.model.TicketSummary
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.network.CompleteTimerRequest
import com.ubodigat.ticketsystem.core.model.WorkTimeEntry
import com.ubodigat.ticketsystem.core.model.WorkTimeSummary
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.data.NotificationRepository
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import com.ubodigat.ticketsystem.navigation.TodosKey
import com.ubodigat.ticketsystem.navigation.TimeHistoryKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.style.TextOverflow
import javax.inject.Inject

// --- Aufgaben ---

@HiltViewModel
class TodosViewModel @Inject constructor(private val work: WorkRepository) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<List<Todo>>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        work.todos().fold(
            onSuccess = { list -> _state.value = LoadState.Success(list.sortedWith(compareBy<Todo> { it.done }.thenBy { it.dueAt ?: "9999" })) },
            onFailure = { if (_state.value !is LoadState.Success) _state.value = LoadState.Failure(it) else _errors.send(it) },
        )
    }

    fun add(content: String) = viewModelScope.launch {
        work.createTodo(content.trim()).onSuccess { load() }.onFailure { _errors.send(it) }
    }

    fun toggle(todo: Todo) = viewModelScope.launch {
        // Optimistisch umschalten, bei Fehler neu laden.
        (_state.value as? LoadState.Success)?.let { s ->
            _state.value = LoadState.Success(s.data.map { if (it.id == todo.id) it.copy(done = !todo.done) else it })
        }
        work.setTodoDone(todo, !todo.done).onFailure { _errors.send(it); load() }
    }

    fun startTimer(todo: Todo) = viewModelScope.launch { work.startFor(todo).onFailure { _errors.send(it) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodosScreen(navigator: Navigator, viewModel: TodosViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var error by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) { viewModel.errors.collect { error = it } }
    error?.let { e ->
        val text = errorMessage(e)
        LaunchedEffect(e) { snackbar.showSnackbar(text); error = null }
    }
    var newTodo by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = { com.ubodigat.ticketsystem.navigation.AppTopBar(stringResource(R.string.nav_todos), navigator, showBack = false) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val submit = { if (newTodo.isNotBlank()) { viewModel.add(newTodo); newTodo = "" } }
                OutlinedTextField(
                    value = newTodo,
                    onValueChange = { newTodo = it },
                    placeholder = { Text(stringResource(R.string.todo_new)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = submit, enabled = newTodo.isNotBlank()) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.todo_add)) }
            }
            PullToRefreshBox(isRefreshing = false, onRefresh = { viewModel.load() }, modifier = Modifier.fillMaxSize()) {
                when (val s = state) {
                    LoadState.Loading -> SkeletonList()
                    is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                    is LoadState.Success -> if (s.data.isEmpty()) EmptyState(stringResource(R.string.todo_empty)) else LazyColumn(Modifier.fillMaxSize()) {
                        items(s.data, key = { it.id }) { todo ->
                            ListItem(
                                modifier = Modifier.clickable { navigator.open(com.ubodigat.ticketsystem.navigation.TodoDetailKey(todo.id)) },
                                leadingContent = { Checkbox(checked = todo.done, onCheckedChange = { viewModel.toggle(todo) }) },
                                headlineContent = { Text(todo.content, color = if (todo.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface) },
                                supportingContent = todo.ticketNumber?.let { { Text("#$it ${todo.ticketTitle.orEmpty()}") } },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (!todo.done) DueBadge(todo.dueAt)
                                        if (!todo.done) IconButton(onClick = { viewModel.startTimer(todo) }) {
                                            Icon(Icons.Outlined.Timer, contentDescription = stringResource(R.string.timer_start))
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
    }
}

// --- Benachrichtigungen ---

@HiltViewModel
class NotificationsViewModel @Inject constructor(private val repository: NotificationRepository) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<List<AppNotification>>>(LoadState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        repository.list().fold(
            onSuccess = { _state.value = LoadState.Success(it) },
            onFailure = { _state.value = LoadState.Failure(it) },
        )
    }

    fun open(notification: AppNotification) = viewModelScope.launch {
        if (!notification.isRead) {
            repository.markRead(notification.id)
            (_state.value as? LoadState.Success)?.let { s ->
                _state.value = LoadState.Success(s.data.map { if (it.id == notification.id) it.copy(isRead = true) else it })
            }
        }
    }

    fun markAllRead() = viewModelScope.launch { repository.markAllRead().onSuccess { load() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(navigator: Navigator, viewModel: NotificationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_notifications)) },
                navigationIcon = {
                    IconButton(onClick = navigator::back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.markAllRead() }) {
                        Icon(Icons.Outlined.DoneAll, contentDescription = stringResource(R.string.notifications_mark_all))
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = false, onRefresh = { viewModel.load() }, modifier = Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                is LoadState.Success -> if (s.data.isEmpty()) EmptyState(stringResource(R.string.notifications_empty)) else LazyColumn(Modifier.fillMaxSize()) {
                    items(s.data, key = { it.id }) { n ->
                        ListItem(
                            modifier = Modifier.clickable {
                                viewModel.open(n)
                                n.ticketId?.let { navigator.open(TicketDetailKey(it)) }
                            },
                            overlineContent = { Text(listOfNotNull(n.ticketNumber?.let { "#$it" }, formatDateTime(n.createdAt)).joinToString(" · ")) },
                            headlineContent = {
                                Text(n.message ?: n.type, fontWeight = if (n.isRead) FontWeight.Normal else FontWeight.SemiBold)
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

// --- Zeiterfassung: app-weite Leiste (Plan v2 §3) ---

@HiltViewModel
class TimerViewModel @Inject constructor(
    private val work: WorkRepository,
    private val tickets: TicketRepository,
    private val session: com.ubodigat.ticketsystem.core.session.SessionManager,
) : ViewModel() {
    val timer = work.timer
    val postponedTimerId = work.postponedTimerId

    /** Wie im Web: Taetigkeit ist Pflicht, ausser timeTrackingConfig.requireActivity ist ausdruecklich false. */
    val activityRequired: Boolean get() =
        (session.state.value as? com.ubodigat.ticketsystem.core.session.SessionState.SignedIn)?.settings?.config?.timeTrackingConfig
            ?.get("requireActivity")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } != "false"

    /** "00001 · Drucker druckt Streifen" bzw. Aufgabentext fuer die Zusammenfassung im Abschlussdialog. */
    val workLabel = MutableStateFlow<String?>(null)
    private var workLabelFor: String? = null

    fun loadWorkLabel(current: WorkTimer) {
        if (workLabelFor == current.id) return
        workLabelFor = current.id
        workLabel.value = null
        viewModelScope.launch {
            workLabel.value = when {
                current.ticketId != null -> tickets.ticket(current.ticketId).getOrNull()?.let { "${it.ticketNumber} · ${it.title}" }
                current.todoId != null -> work.todos().getOrNull()?.firstOrNull { it.id == current.todoId }?.content
                else -> null
            }
        }
    }
    private val _recent = MutableStateFlow<LoadState<List<WorkTimeEntry>>>(LoadState.Loading)
    val recent = _recent.asStateFlow()
    private val _summary = MutableStateFlow<LoadState<WorkTimeSummary>>(LoadState.Loading)
    val summary = _summary.asStateFlow()
    init { loadRecent(); loadSummary(YearMonth.now(ZoneOffset.UTC).toString()) }

    fun loadSummary(month: String) = viewModelScope.launch {
        _summary.value = LoadState.Loading
        work.summary(month).fold(
            onSuccess = { _summary.value = LoadState.Success(it) },
            onFailure = { _summary.value = LoadState.Failure(it) },
        )
    }

    fun loadRecent() = viewModelScope.launch {
        work.recentEntries().fold(
            onSuccess = { _recent.value = LoadState.Success(it) },
            onFailure = { _recent.value = LoadState.Failure(it) },
        )
    }

    private val _error = MutableStateFlow<Throwable?>(null)
    val error = _error.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    val currentTitle = MutableStateFlow<String?>(null)
    val ticketOptions = MutableStateFlow<List<TicketSummary>>(emptyList())
    val todoOptions = MutableStateFlow<List<Todo>>(emptyList())
    private var ticketSearch: Job? = null

    fun searchTickets(query: String) {
        ticketSearch?.cancel()
        ticketSearch = viewModelScope.launch {
            delay(300)
            tickets.page(null, null, query).fold(
                onSuccess = { ticketOptions.value = it.tickets.filter { ticket -> ticket.status != "Geschlossen" } },
                onFailure = { _error.value = it },
            )
        }
    }

    fun refresh() = viewModelScope.launch {
        work.refreshTimer().onFailure { _error.value = it }
        val current = timer.value
        currentTitle.value = when {
            current?.ticketId != null -> tickets.ticket(current.ticketId).getOrNull()?.title
            current?.todoId != null -> work.todos().getOrNull()?.firstOrNull { it.id == current.todoId }?.content
            else -> null
        }
    }

    fun loadStartOptions() = viewModelScope.launch {
        _busy.value = true
        _error.value = null
        tickets.page(null, null, null).fold(
            onSuccess = { ticketOptions.value = it.tickets.filter { ticket -> ticket.status != "Geschlossen" } },
            onFailure = { _error.value = it },
        )
        work.todos().fold(
            onSuccess = { todoOptions.value = it.filter { todo -> !todo.done } },
            onFailure = { _error.value = it },
        )
        _busy.value = false
    }

    fun startTicket(id: String) = viewModelScope.launch {
        _busy.value = true
        _error.value = null
        work.startForTicket(id).onSuccess { refresh() }.onFailure { _error.value = it; refresh() }
        _busy.value = false
    }

    fun startTodo(id: String) = viewModelScope.launch {
        _busy.value = true
        _error.value = null
        work.startForTodo(id).onSuccess { refresh() }.onFailure { _error.value = it; refresh() }
        _busy.value = false
    }

    /**
     * Wie im Web: Stoppen haelt die Zeit serverseitig sofort an; danach oeffnet sich "Taetigkeit dokumentieren".
     * Ist der Timer schon gestoppt, wird nur der Dialog wieder geoeffnet.
     */
    fun stopOrDocument() = viewModelScope.launch {
        val current = timer.value ?: return@launch
        work.requestDocumentation()
        if (current.stoppedAt != null) return@launch
        _busy.value = true
        _error.value = null
        work.stop().onFailure { _error.value = it }
        _busy.value = false
    }

    fun postpone() { timer.value?.let { work.postponeDocumentation(it.id) } }

    /** Gestoppten Timer mit Taetigkeit (und optionalem Loesungsschritt) abschliessen. */
    fun complete(request: CompleteTimerRequest, onDone: () -> Unit) = viewModelScope.launch {
        _busy.value = true
        _error.value = null
        work.complete(request).fold(
            onSuccess = { loadRecent(); loadSummary(YearMonth.now(ZoneOffset.UTC).toString()); onDone() },
            onFailure = { e ->
                _error.value = e
                // timer_not_stopped/Konflikt: Zustand vom Server holen (wie WorkTimer.refresh() im Web).
                if ((e as? ApiError.Server)?.status == 409) work.refreshTimer()
            },
        )
        _busy.value = false
    }

    fun clearError() { _error.value = null }
}

@Composable
fun TimerBar(onOpenTicket: (String) -> Unit, viewModel: TimerViewModel = hiltViewModel()) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    val current = timer ?: return
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = current.ticketId != null) { current.ticketId?.let(onOpenTicket) }.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Timer, null)
            Text(
                stringResource(if (current.stoppedAt == null) R.string.timer_running else R.string.timer_stopped, elapsedText(current)),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = viewModel::stopOrDocument) {
                if (current.stoppedAt == null) {
                    Icon(Icons.Outlined.Stop, null)
                    Text(stringResource(R.string.timer_stop), Modifier.padding(start = 4.dp))
                } else {
                    Text(stringResource(R.string.timer_doc_title))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(navigator: Navigator, viewModel: TimerViewModel = hiltViewModel()) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    var showStartDialog by rememberSaveable { mutableStateOf(false) }
    var ticketQuery by rememberSaveable { mutableStateOf("") }
    val error by viewModel.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    val title by viewModel.currentTitle.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    Scaffold { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val current = timer
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.timer_current), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (current == null) {
                            Text(stringResource(R.string.timer_idle), style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { viewModel.loadStartOptions(); showStartDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.timer_start))
                            }
                        } else {
                            Text(title ?: stringResource(R.string.nav_timer), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(elapsedText(current), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            current.ticketId?.let { ticketId ->
                                TextButton(onClick = { navigator.open(TicketDetailKey(ticketId)) }) {
                                    Text(stringResource(R.string.timer_open_ticket))
                                }
                            }
                            Button(
                                onClick = viewModel::stopOrDocument,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (current.stoppedAt == null) {
                                    Icon(Icons.Outlined.Stop, null)
                                    Text(stringResource(R.string.timer_stop), Modifier.padding(start = 8.dp))
                                } else {
                                    Text(stringResource(R.string.timer_doc_title))
                                }
                            }
                        }
                    }
                }
            }
            when (val s = summary) {
                is LoadState.Success -> item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.timer_today), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.todayMinutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.timer_week), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.weekMinutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                is LoadState.Failure -> item {
                    if ((s.error as? ApiError.Server)?.status == 404) {
                        Text(stringResource(R.string.timer_history_server_update), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LoadState.Loading -> Unit
            }
            item {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.timer_recent), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { navigator.open(TimeHistoryKey) }) { Text(stringResource(R.string.home_view_all)) }
                }
            }
            when (val entries = recent) {
                LoadState.Loading -> item { Text(stringResource(R.string.loading)) }
                is LoadState.Failure -> item {
                    val missingServerUpdate = (entries.error as? ApiError.Server)?.status == 404
                    Text(
                        if (missingServerUpdate) stringResource(R.string.timer_history_server_update) else errorMessage(entries.error),
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = viewModel::loadRecent) { Text(stringResource(R.string.action_retry)) }
                }
                is LoadState.Success -> if (entries.data.isEmpty()) {
                    item { Text(stringResource(R.string.timer_no_entries)) }
                } else {
                    items(entries.data, key = { it.id }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = entry.ticketId != null || entry.todoId != null) {
                                entry.ticketId?.let { navigator.open(TicketDetailKey(it)) }
                                    ?: entry.todoId?.let { navigator.open(TodosKey) }
                            },
                            headlineContent = { Text(entry.activity.ifBlank { stringResource(R.string.timer_activity) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(formatDateTime(entry.createdAt)) },
                            trailingContent = { Text(minutesLabel(entry.minutes), fontWeight = FontWeight.SemiBold) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    if (showStartDialog && timer == null) {
        val ticketOptions by viewModel.ticketOptions.collectAsStateWithLifecycle()
        val todoOptions by viewModel.todoOptions.collectAsStateWithLifecycle()
        val busy by viewModel.busy.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { showStartDialog = false },
            title = { Text(stringResource(R.string.timer_choose_work)) },
            text = {
                Column {
                    if (busy) Text(stringResource(R.string.loading))
                    error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(
                        value = ticketQuery,
                        onValueChange = { ticketQuery = it; viewModel.searchTickets(it) },
                        label = { Text(stringResource(R.string.ticket_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(todoOptions, key = { "todo:${it.id}" }) { todo ->
                            ListItem(
                                modifier = Modifier.clickable(enabled = !busy) { viewModel.startTodo(todo.id) },
                                headlineContent = { Text(todo.content) },
                                supportingContent = { Text(stringResource(R.string.nav_todos)) },
                            )
                        }
                        items(ticketOptions, key = { "ticket:${it.id}" }) { ticket ->
                            ListItem(
                                modifier = Modifier.clickable(enabled = !busy) { viewModel.startTicket(ticket.id) },
                                headlineContent = { Text(ticket.title) },
                                supportingContent = { Text("#${ticket.ticketNumber}") },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStartDialog = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

private fun minutesLabel(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeHistoryScreen(navigator: Navigator, viewModel: TimerViewModel = hiltViewModel()) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now(ZoneOffset.UTC).toString()) }
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    LaunchedEffect(month) { viewModel.loadSummary(month) }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.timer_history_title)) },
            navigationIcon = { IconButton(onClick = navigator::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
        )
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = YearMonth.parse(month).minusMonths(1).toString() }) { Text("‹") }
                    Text(
                        YearMonth.parse(month).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    TextButton(
                        onClick = { month = YearMonth.parse(month).plusMonths(1).toString() },
                        enabled = YearMonth.parse(month) < YearMonth.now(ZoneOffset.UTC),
                    ) { Text("›") }
                }
            }
            when (val s = summary) {
                LoadState.Loading -> item { Text(stringResource(R.string.loading)) }
                is LoadState.Failure -> item { Text(
                    if ((s.error as? ApiError.Server)?.status == 404) stringResource(R.string.timer_history_server_update) else errorMessage(s.error),
                    color = MaterialTheme.colorScheme.error,
                ) }
                is LoadState.Success -> item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(stringResource(R.string.timer_month_total), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.monthMinutes), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            val values = s.data.dailyMinutes.associate { it.day to it.minutes }
                            val days = YearMonth.parse(month).lengthOfMonth()
                            val maximum = (values.values.maxOrNull() ?: 0).coerceAtLeast(1)
                            val color = MaterialTheme.colorScheme.primary
                            Canvas(Modifier.fillMaxWidth().height(80.dp).padding(top = 12.dp)) {
                                val slot = size.width / days
                                for (day in 1..days) {
                                    val value = values["$month-${day.toString().padStart(2, '0')}"] ?: 0
                                    if (value > 0) {
                                        val barHeight = size.height * value / maximum
                                        drawRect(color, topLeft = Offset((day - 1) * slot + slot * .15f, size.height - barHeight),
                                            size = Size(slot * .7f, barHeight))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
                Text(stringResource(R.string.timer_recent), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            when (val entries = recent) {
                LoadState.Loading -> item { Text(stringResource(R.string.loading)) }
                is LoadState.Failure -> Unit
                is LoadState.Success -> {
                    val filtered = entries.data.filter { it.createdAt?.startsWith(month) == true }
                    if (filtered.isEmpty()) item { Text(stringResource(R.string.timer_no_entries)) }
                    else items(filtered, key = { it.id }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.activity.ifBlank { stringResource(R.string.timer_activity) }) },
                            supportingContent = { Text(formatDateTime(entry.createdAt)) },
                            trailingContent = { Text(minutesLabel(entry.minutes)) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun elapsedText(timer: WorkTimer): String {
    val start = parseServerTime(timer.startedAt) ?: return ""
    val end = parseServerTime(timer.stoppedAt)
    val now by produceState(Instant.now(), end) {
        while (end == null) { delay(1_000); value = Instant.now() }
    }
    return formatElapsed(start, end ?: now)
}

// Abschlussdialog "Taetigkeit dokumentieren": siehe DocumentActivityDialog.kt
