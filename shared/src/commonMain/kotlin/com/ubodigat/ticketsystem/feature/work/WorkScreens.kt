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
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.platform.platformBackIcon
import com.ubodigat.ticketsystem.shared.icons.outlined.Add
import com.ubodigat.ticketsystem.shared.icons.outlined.DoneAll
import com.ubodigat.ticketsystem.shared.icons.outlined.Stop
import com.ubodigat.ticketsystem.shared.icons.outlined.Timer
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.minutesLabel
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
import com.ubodigat.ticketsystem.core.model.AuthUser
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
import com.ubodigat.ticketsystem.navigation.RecurringTodosKey
import com.ubodigat.ticketsystem.navigation.TimeHistoryKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.ubodigat.ticketsystem.core.designsystem.now
import com.ubodigat.ticketsystem.platform.formatMonthYear
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExtendedFloatingActionButton
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

// --- Aufgaben ---

/** Bereiche der Aufgabenliste: eigene, von Kolleg:innen zugewiesene und Aufgaben aus Tickets. */
enum class TodoSection(val title: StringResource) {
    PERSONAL(Res.string.todo_section_personal),
    ASSIGNED(Res.string.todo_section_assigned),
    TICKETS(Res.string.todo_section_tickets),
}

internal fun Todo.section(me: String?): TodoSection = when {
    kind == "ticket" -> TodoSection.TICKETS
    isOwnPersonal(me) -> TodoSection.PERSONAL
    else -> TodoSection.ASSIGNED
}

class TodosViewModel(
    private val work: WorkRepository,
    private val tickets: TicketRepository,
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<List<Todo>>>(LoadState.Loading)
    val state = _state.asStateFlow()
    private val _errors = Channel<Throwable>(Channel.BUFFERED)
    val errors = _errors.receiveAsFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _people = MutableStateFlow<List<AuthUser>>(emptyList())
    val people = _people.asStateFlow()
    private val _peopleError = MutableStateFlow<Throwable?>(null)
    val peopleError = _peopleError.asStateFlow()

    val currentUserId get() = (session.state.value as? SessionState.SignedIn)?.user?.id
    val canManageRecurring get() = (session.state.value as? SessionState.SignedIn)?.user?.roleEnum?.isStaff == true

    init {
        load()
        loadPeople()
        // Aenderungen aus dem Aufgabendetail (bearbeiten, loeschen, erledigt) uebernehmen.
        viewModelScope.launch { work.todosChanged.collect { load() } }
    }

    fun load(refresh: Boolean = false) = viewModelScope.launch {
        if (refresh) _refreshing.value = true
        work.todos().fold(
            onSuccess = { list -> _state.value = LoadState.Success(list.sortedWith(compareBy<Todo> { it.done }.thenBy { it.dueAt ?: "9999" })) },
            onFailure = { if (_state.value !is LoadState.Success) _state.value = LoadState.Failure(it) else _errors.send(it) },
        )
        _refreshing.value = false
    }

    fun loadPeople() = viewModelScope.launch {
        tickets.people().fold(
            onSuccess = { users ->
                _people.value = users.filter { it.roleEnum.isStaff && it.id != currentUserId }
                _peopleError.value = null
            },
            onFailure = { _peopleError.value = it },
        )
    }

    fun add(content: String, dueAt: Instant?, recipientIds: List<String>, onDone: () -> Unit) = viewModelScope.launch {
        work.createTodo(content.trim(), dueAt, recipientIds).onSuccess { onDone(); load(refresh = true) }.onFailure { _errors.send(it) }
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
fun TodosScreen(navigator: Navigator, viewModel: TodosViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var error by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) { viewModel.errors.collect { error = it } }
    error?.let { e ->
        val text = errorMessage(e)
        LaunchedEffect(e) { snackbar.showSnackbar(text); error = null }
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var doneFilter by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val people by viewModel.people.collectAsStateWithLifecycle()
    val peopleError by viewModel.peopleError.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { com.ubodigat.ticketsystem.navigation.AppTopBar(stringResource(Res.string.nav_todos), navigator, showBack = false) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            val label = stringResource(Res.string.todo_new)
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                modifier = Modifier.semantics { contentDescription = label },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(label) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(stringResource(Res.string.todo_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            if (viewModel.canManageRecurring) TextButton(
                onClick = { navigator.open(RecurringTodosKey) },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text(stringResource(Res.string.todo_recurring)) }
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = doneFilter == null, onClick = { doneFilter = null }, label = { Text(stringResource(Res.string.filter_all)) })
                FilterChip(selected = doneFilter == false, onClick = { doneFilter = false }, label = { Text(stringResource(Res.string.todo_open)) })
                FilterChip(selected = doneFilter == true, onClick = { doneFilter = true }, label = { Text(stringResource(Res.string.todo_done)) })
            }
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = { viewModel.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
                when (val s = state) {
                    LoadState.Loading -> SkeletonList()
                    is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                    is LoadState.Success -> {
                        val matching = s.data.filter { todo ->
                            (doneFilter == null || todo.done == doneFilter) &&
                                (search.isBlank() || todo.content.contains(search.trim(), ignoreCase = true) ||
                                    todo.ticketNumber?.contains(search.trim(), ignoreCase = true) == true ||
                                    todo.ticketTitle?.contains(search.trim(), ignoreCase = true) == true)
                        }
                        if (matching.isEmpty()) EmptyState(stringResource(if (s.data.isEmpty()) Res.string.todo_empty else Res.string.todo_no_matches))
                        else LazyColumn(Modifier.fillMaxSize()) {
                        val me = viewModel.currentUserId
                        val grouped = matching.groupBy { it.section(me) }
                        TodoSection.entries.forEach { section ->
                        val todos = grouped[section].orEmpty()
                        if (todos.isEmpty()) return@forEach
                        item(key = "section:${section.name}") {
                            SectionTitle(stringResource(section.title) + " (${todos.count { !it.done }})")
                        }
                        items(todos, key = { it.id }) { todo ->
                            ListItem(
                                modifier = Modifier.clickable { navigator.open(com.ubodigat.ticketsystem.navigation.TodoDetailKey(todo.id)) },
                                leadingContent = { Checkbox(
                                    checked = todo.done,
                                    onCheckedChange = { viewModel.toggle(todo) },
                                    modifier = Modifier.semantics { contentDescription = todo.content.lineSequence().firstOrNull().orEmpty() },
                                ) },
                                headlineContent = {
                                    Text(
                                        todo.content.lineSequence().firstOrNull().orEmpty(),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (todo.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                supportingContent = todo.ticketNumber?.let { { Text("#$it ${todo.ticketTitle.orEmpty()}", maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (!todo.done) DueBadge(todo.dueAt)
                                        if (!todo.done) IconButton(onClick = { viewModel.startTimer(todo) }) {
                                            Icon(Icons.Outlined.Timer, contentDescription = stringResource(Res.string.timer_start))
                                        }
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                        }
                        item { Spacer(Modifier.height(88.dp)) } // Platz fuer den FAB
                        }
                    }
                }
            }
        }
    }
    if (adding) TodoEditorDialog(
        title = stringResource(Res.string.todo_new),
        initialContent = "",
        initialDue = null,
        onDismiss = { adding = false },
        recipients = people,
        recipientsError = peopleError,
        onRetryRecipients = { viewModel.loadPeople() },
        onSave = { content, due, recipientIds -> viewModel.add(content, due, recipientIds) { adding = false } },
    )
}

// --- Benachrichtigungen ---

class NotificationsViewModel(private val repository: NotificationRepository) : ViewModel() {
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
fun NotificationsScreen(navigator: Navigator, viewModel: NotificationsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.nav_notifications)) },
                navigationIcon = {
                    IconButton(onClick = navigator::back) {
                        Icon(platformBackIcon, contentDescription = stringResource(Res.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.markAllRead() }) {
                        Icon(Icons.Outlined.DoneAll, contentDescription = stringResource(Res.string.notifications_mark_all))
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = false, onRefresh = { viewModel.load() }, modifier = Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(s.error, onRetry = { viewModel.load() })
                is LoadState.Success -> if (s.data.isEmpty()) EmptyState(stringResource(Res.string.notifications_empty)) else LazyColumn(Modifier.fillMaxSize()) {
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

class TimerViewModel(
    private val work: WorkRepository,
    private val tickets: TicketRepository,
    private val session: com.ubodigat.ticketsystem.core.session.SessionManager,
) : ViewModel() {
    val timer = work.timer
    val clockOffsetMs = work.clockOffsetMs
    val postponedTimerId = work.postponedTimerId
    val supportsPause: Boolean get() =
        (session.state.value as? com.ubodigat.ticketsystem.core.session.SessionState.SignedIn)?.server
            ?.supports(com.ubodigat.ticketsystem.core.model.ServerInfo.FEATURE_TIMER_PAUSE) == true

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
                current.ticketId != null -> tickets.ticket(current.ticketId!!).getOrNull()?.let { "${it.ticketNumber} · ${it.title}" }
                current.todoId != null -> work.todos().getOrNull()?.firstOrNull { it.id == current.todoId }?.content
                else -> null
            }
        }
    }
    private val _recent = MutableStateFlow<LoadState<List<WorkTimeEntry>>>(LoadState.Loading)
    val recent = _recent.asStateFlow()
    private val _history = MutableStateFlow<LoadState<List<WorkTimeEntry>>>(LoadState.Loading)
    val history = _history.asStateFlow()
    private val _historyNextCursor = MutableStateFlow<String?>(null)
    val historyNextCursor = _historyNextCursor.asStateFlow()
    private val _historyLoadingMore = MutableStateFlow(false)
    val historyLoadingMore = _historyLoadingMore.asStateFlow()
    private val _historyMoreError = MutableStateFlow<Throwable?>(null)
    val historyMoreError = _historyMoreError.asStateFlow()
    private var historyMonth: String? = null
    private var historyJob: Job? = null
    private val _summary = MutableStateFlow<LoadState<WorkTimeSummary>>(LoadState.Loading)
    val summary = _summary.asStateFlow()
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

    fun loadHistoryMonth(month: String) {
        historyJob?.cancel()
        historyMonth = month
        _history.value = LoadState.Loading
        _historyNextCursor.value = null
        _historyLoadingMore.value = false
        _historyMoreError.value = null
        historyJob = viewModelScope.launch { fetchHistory(month, null) }
    }

    fun loadMoreHistory() {
        val month = historyMonth ?: return
        val cursor = _historyNextCursor.value ?: return
        if (_historyLoadingMore.value) return
        _historyLoadingMore.value = true
        historyJob = viewModelScope.launch { fetchHistory(month, cursor) }
    }

    private suspend fun fetchHistory(month: String, cursor: String?) {
        _historyLoadingMore.value = cursor != null
        work.history(month, cursor).fold(
            onSuccess = { page ->
                if (historyMonth != month) return@fold
                val previous = if (cursor == null) emptyList() else (_history.value as? LoadState.Success)?.data.orEmpty()
                _history.value = LoadState.Success((previous + page.entries).distinctBy { it.id })
                _historyNextCursor.value = page.nextCursor?.takeUnless { it == cursor }
                _historyMoreError.value = null
            },
            onFailure = { failure ->
                if (historyMonth != month) return@fold
                if (cursor == null) _history.value = LoadState.Failure(failure)
                else _historyMoreError.value = failure
            },
        )
        if (historyMonth == month) _historyLoadingMore.value = false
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
        loadTitle(force = true)
    }

    /**
     * Stiller Abgleich im Hintergrund der sichtbaren App: Fehler (z. B. kurz offline) erscheinen nicht als Meldung,
     * der Titel wird nur neu geladen, wenn ein anderer Timer laeuft.
     */
    fun sync() = viewModelScope.launch {
        if (work.refreshTimer().isSuccess) loadTitle(force = false)
    }

    private var titleFor: String? = null

    private suspend fun loadTitle(force: Boolean) {
        val current = timer.value
        if (!force && current?.id == titleFor) return
        titleFor = current?.id
        currentTitle.value = when {
            current?.ticketId != null -> tickets.ticket(current.ticketId!!).getOrNull()?.title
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

    fun togglePause() = viewModelScope.launch {
        val current = timer.value ?: return@launch
        if (current.stoppedAt != null) return@launch
        _busy.value = true
        _error.value = null
        val result = if (current.isPaused) work.resume() else work.pause()
        result.onFailure { _error.value = it; work.refreshTimer() }
        _busy.value = false
    }

    fun postpone() { timer.value?.let { work.postponeDocumentation(it.id) } }

    /** Gestoppten Timer mit Taetigkeit (und optionalem Loesungsschritt) abschliessen. */
    fun complete(request: CompleteTimerRequest, onDone: () -> Unit) = viewModelScope.launch {
        _busy.value = true
        _error.value = null
        work.complete(request).fold(
            onSuccess = { loadRecent(); loadSummary(currentMonth()); onDone() },
            // Bei 409/412 (z. B. anderswo abgeschlossen) laedt WorkRepository den aktuellen Stand selbst nach.
            onFailure = { e -> _error.value = e },
        )
        _busy.value = false
    }

    fun clearError() { _error.value = null }
}

@Composable
fun TimerBar(onOpenTicket: (String) -> Unit, viewModel: TimerViewModel = koinViewModel()) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val clockOffset by viewModel.clockOffsetMs.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    TimerSyncEffect(viewModel)
    val current = timer ?: return
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = current.ticketId != null) { current.ticketId?.let(onOpenTicket) }.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Timer, null)
            Text(
                stringResource(if (current.stoppedAt != null) Res.string.timer_stopped else if (current.isPaused) Res.string.timer_paused else Res.string.timer_running, elapsedText(current, clockOffset)),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = viewModel::stopOrDocument) {
                if (current.stoppedAt == null) {
                    Icon(Icons.Outlined.Stop, null)
                    Text(stringResource(Res.string.timer_stop), Modifier.padding(start = 4.dp))
                } else {
                    Text(stringResource(Res.string.timer_doc_title))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(navigator: Navigator, viewModel: TimerViewModel = koinViewModel()) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    var showStartDialog by rememberSaveable { mutableStateOf(false) }
    var ticketQuery by rememberSaveable { mutableStateOf("") }
    val error by viewModel.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        viewModel.refresh()
        viewModel.loadRecent()
        viewModel.loadSummary(currentMonth())
    }
    TimerSyncEffect(viewModel)
    val title by viewModel.currentTitle.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val clockOffset by viewModel.clockOffsetMs.collectAsStateWithLifecycle()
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
                        Text(stringResource(Res.string.timer_current), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (current == null) {
                            Text(stringResource(Res.string.timer_idle), style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { viewModel.loadStartOptions(); showStartDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(Res.string.timer_start))
                            }
                        } else {
                            Text(title ?: stringResource(Res.string.nav_timer), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(elapsedText(current, clockOffset), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            current.ticketId?.let { ticketId ->
                                TextButton(onClick = { navigator.open(TicketDetailKey(ticketId)) }) {
                                    Text(stringResource(Res.string.timer_open_ticket))
                                }
                            }
                            if (current.stoppedAt == null && viewModel.supportsPause) {
                                TextButton(onClick = viewModel::togglePause, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(if (current.isPaused) Res.string.timer_resume else Res.string.timer_pause))
                                }
                            }
                            Button(
                                onClick = viewModel::stopOrDocument,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (current.stoppedAt == null) {
                                    Icon(Icons.Outlined.Stop, null)
                                    Text(stringResource(Res.string.timer_stop), Modifier.padding(start = 8.dp))
                                } else {
                                    Text(stringResource(Res.string.timer_doc_title))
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
                            Text(stringResource(Res.string.timer_today), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.todayMinutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(Res.string.timer_week), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.weekMinutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                is LoadState.Failure -> item {
                    if ((s.error as? ApiError.Server)?.status == 404) {
                        Text(stringResource(Res.string.timer_history_server_update), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LoadState.Loading -> Unit
            }
            item {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.timer_recent), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { navigator.open(TimeHistoryKey) }) { Text(stringResource(Res.string.home_view_all)) }
                }
            }
            when (val entries = recent) {
                LoadState.Loading -> item { Text(stringResource(Res.string.loading)) }
                is LoadState.Failure -> item {
                    val missingServerUpdate = (entries.error as? ApiError.Server)?.status == 404
                    Text(
                        if (missingServerUpdate) stringResource(Res.string.timer_history_server_update) else errorMessage(entries.error),
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = viewModel::loadRecent) { Text(stringResource(Res.string.action_retry)) }
                }
                is LoadState.Success -> if (entries.data.isEmpty()) {
                    item { Text(stringResource(Res.string.timer_no_entries)) }
                } else {
                    items(entries.data, key = { it.id }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = entry.ticketId != null || entry.todoId != null) {
                                entry.ticketId?.let { navigator.open(TicketDetailKey(it)) }
                                    ?: entry.todoId?.let { navigator.open(TodosKey) }
                            },
                            headlineContent = { Text(entry.activity.ifBlank { stringResource(Res.string.timer_activity) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            title = { Text(stringResource(Res.string.timer_choose_work)) },
            text = {
                Column {
                    if (busy) Text(stringResource(Res.string.loading))
                    error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(
                        value = ticketQuery,
                        onValueChange = { ticketQuery = it; viewModel.searchTickets(it) },
                        label = { Text(stringResource(Res.string.ticket_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(todoOptions, key = { "todo:${it.id}" }) { todo ->
                            ListItem(
                                modifier = Modifier.clickable(enabled = !busy) { viewModel.startTodo(todo.id) },
                                headlineContent = { Text(todo.content) },
                                supportingContent = { Text(stringResource(Res.string.nav_todos)) },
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
            confirmButton = { TextButton(onClick = { showStartDialog = false }) { Text(stringResource(Res.string.action_close)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeHistoryScreen(navigator: Navigator, viewModel: TimerViewModel = koinViewModel()) {
    var month by rememberSaveable { mutableStateOf(currentMonth()) }
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val nextCursor by viewModel.historyNextCursor.collectAsStateWithLifecycle()
    val loadingMore by viewModel.historyLoadingMore.collectAsStateWithLifecycle()
    val moreError by viewModel.historyMoreError.collectAsStateWithLifecycle()
    LaunchedEffect(month) { viewModel.loadSummary(month); viewModel.loadHistoryMonth(month) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(Res.string.timer_history_title)) },
            navigationIcon = { IconButton(onClick = navigator::back) { Icon(platformBackIcon, stringResource(Res.string.action_back)) } },
        )
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = shiftMonth(month, -1) }) { Text("‹") }
                    Text(
                        monthTitle(month),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    TextButton(
                        onClick = { month = shiftMonth(month, 1) },
                        enabled = month < currentMonth(),
                    ) { Text("›") }
                }
            }
            when (val s = summary) {
                LoadState.Loading -> item { Text(stringResource(Res.string.loading)) }
                is LoadState.Failure -> item { Text(
                    if ((s.error as? ApiError.Server)?.status == 404) stringResource(Res.string.timer_history_server_update) else errorMessage(s.error),
                    color = MaterialTheme.colorScheme.error,
                ) }
                is LoadState.Success -> item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(stringResource(Res.string.timer_month_total), style = MaterialTheme.typography.labelMedium)
                            Text(minutesLabel(s.data.monthMinutes), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            val values = s.data.dailyMinutes.associate { it.day to it.minutes }
                            val days = daysInMonth(month)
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
                Text(stringResource(Res.string.timer_recent), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            when (val entries = history) {
                LoadState.Loading -> item { Text(stringResource(Res.string.loading)) }
                is LoadState.Failure -> item {
                    Text(
                        if ((entries.error as? ApiError.Server)?.status == 404) stringResource(Res.string.timer_history_server_update)
                        else errorMessage(entries.error),
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { viewModel.loadHistoryMonth(month) }) { Text(stringResource(Res.string.action_retry)) }
                }
                is LoadState.Success -> {
                    if (entries.data.isEmpty()) item { Text(stringResource(Res.string.timer_no_entries)) }
                    else items(entries.data, key = { it.id }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.activity.ifBlank { stringResource(Res.string.timer_activity) }) },
                            supportingContent = { Text(formatDateTime(entry.createdAt)) },
                            trailingContent = { Text(minutesLabel(entry.minutes)) },
                        )
                        HorizontalDivider()
                    }
                    if (nextCursor != null) item {
                        moreError?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = viewModel::loadMoreHistory, enabled = !loadingMore) {
                            Text(stringResource(if (loadingMore) Res.string.loading else Res.string.timer_load_more))
                        }
                    }
                }
            }
        }
    }
}

/** Abstand des stillen Timer-Abgleichs im Vordergrund; ohne Push die einzige Quelle fuer Aenderungen anderer Geraete. */
private const val TIMER_SYNC_INTERVAL_MS = 60_000L

/**
 * Abgleich mit anderen Geraeten, solange die App sichtbar ist. Die Abfrage ist bedingt: Unveraendert antwortet der
 * Server mit 304 ohne Inhalt. Beim Zurueckkehren in den Vordergrund wird sofort abgeglichen.
 */
@Composable
private fun TimerSyncEffect(viewModel: TimerViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        var first = true
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!first) viewModel.sync()
            first = false
            while (true) {
                delay(TIMER_SYNC_INTERVAL_MS)
                viewModel.sync()
            }
        }
    }
}

/** [clockOffsetMs]: Serveruhr minus Geraeteuhr (WorkRepository.clockOffsetMs) -- die Dauer folgt der Serverzeit. */
@Composable
private fun elapsedText(timer: WorkTimer, clockOffsetMs: Long = 0): String {
    val fixedEnd = parseServerTime(timer.stoppedAt ?: timer.pausedAt)
    val serverNow = { now() + clockOffsetMs.milliseconds }
    val now by produceState(serverNow(), fixedEnd, clockOffsetMs) {
        while (fixedEnd == null) { delay(1_000); value = serverNow() }
    }
    return timerElapsedText(timer, now)
}

internal fun timerElapsedText(timer: WorkTimer, at: Instant): String {
    val start = parseServerTime(timer.startedAt) ?: return ""
    val end = parseServerTime(timer.stoppedAt ?: timer.pausedAt) ?: at
    val effectiveStart = start + timer.pausedMs.coerceAtLeast(0).milliseconds
    return formatElapsed(if (effectiveStart > end) end else effectiveStart, end)
}

// Abschlussdialog "Taetigkeit dokumentieren": siehe DocumentActivityDialog.kt

// Monate als "yyyy-MM" (Format der Server-Zusammenfassung, UTC wie im Web).

internal fun currentMonth(): String {
    val date = now().toLocalDateTime(TimeZone.UTC).date
    return monthKey(date.year, date.month.number)
}

private fun monthKey(year: Int, month: Int) = "$year-${month.toString().padStart(2, '0')}"

private fun parseMonth(month: String): Pair<Int, Int> {
    val (year, number) = month.split('-').map { it.toInt() }
    return year to number
}

internal fun shiftMonth(month: String, delta: Int): String {
    val (year, number) = parseMonth(month)
    val index = year * 12 + (number - 1) + delta
    return monthKey(index / 12, index % 12 + 1)
}

internal fun daysInMonth(month: String): Int {
    val (year, number) = parseMonth(month)
    val first = LocalDate(year, number, 1)
    return first.daysUntil(first.plus(DatePeriod(months = 1)))
}

private fun monthTitle(month: String): String {
    val (year, number) = parseMonth(month)
    return formatMonthYear(year, number)
}
