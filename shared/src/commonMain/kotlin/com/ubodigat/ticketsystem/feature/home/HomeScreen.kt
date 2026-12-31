package com.ubodigat.ticketsystem.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.automirrored.outlined.ArrowForwardIos
import com.ubodigat.ticketsystem.shared.icons.outlined.Add
import com.ubodigat.ticketsystem.shared.icons.outlined.Assignment
import com.ubodigat.ticketsystem.shared.icons.outlined.ConfirmationNumber
import com.ubodigat.ticketsystem.shared.icons.outlined.CloudOff
import com.ubodigat.ticketsystem.shared.icons.outlined.QrCodeScanner
import com.ubodigat.ticketsystem.shared.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.formatElapsed
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.TicketStatus
import com.ubodigat.ticketsystem.core.model.TicketSummary
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.CreateTicketKey
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.ScannerKey
import com.ubodigat.ticketsystem.navigation.TicketListKey
import com.ubodigat.ticketsystem.navigation.TodosKey
import com.ubodigat.ticketsystem.navigation.TimerKey
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.ubodigat.ticketsystem.core.designsystem.now
import com.ubodigat.ticketsystem.core.designsystem.toLocal
import com.ubodigat.ticketsystem.core.designsystem.today
import com.ubodigat.ticketsystem.platform.DateStyle
import com.ubodigat.ticketsystem.platform.formatLocalDate

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: Throwable? = null,
    val myTickets: List<TicketSummary> = emptyList(),
    val unassigned: List<TicketSummary> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val hasMoreTickets: Boolean = false,
)

class HomeViewModel(
    private val tickets: TicketRepository,
    private val work: WorkRepository,
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state = _state.asStateFlow()
    val timer = work.timer
    private val _timerTitle = MutableStateFlow<String?>(null)
    val timerTitle = _timerTitle.asStateFlow()
    private val signedIn get() = session.state.value as? SessionState.SignedIn
    val isStaff get() = signedIn?.user?.roleEnum?.isStaff == true
    val devicesEnabled get() = isStaff && signedIn?.settings?.config?.modules?.devices == true
    val userName get() = signedIn?.user?.displayName.orEmpty()
    val offline get() = signedIn?.offline == true

    init {
        load()
        // Titel folgt dem Timer, auch wenn er auf einem anderen Bildschirm oder Geraet gestartet wurde.
        viewModelScope.launch {
            timer.map { it?.ticketId to it?.todoId }.distinctUntilChanged().collectLatest { ids ->
                val ticketId = ids.first
                val todoId = ids.second
                _timerTitle.value = when {
                    !isStaff -> null
                    ticketId != null -> tickets.ticket(ticketId).getOrNull()?.title
                    todoId != null -> work.todos().getOrNull()?.firstOrNull { it.id == todoId }?.content
                    else -> null
                }
            }
        }
    }

    /** Ticketliste mit vorausgewaehltem Schnellfilter oeffnen ("mine" / "unassigned"). */
    fun openTickets(navigator: Navigator, scope: String?) {
        tickets.requestScope(scope)
        navigator.open(TicketListKey)
    }

    fun load(refresh: Boolean = false) {
        _state.update { it.copy(loading = !refresh && it.myTickets.isEmpty(), refreshing = refresh, error = null) }
        viewModelScope.launch {
            val userId = signedIn?.user?.id
            val todos = async { if (isStaff) work.todos() else Result.success(emptyList()) }
            if (isStaff) work.refreshTimer()
            tickets.page(null, null, null).fold(
                onSuccess = { page ->
                    val open = page.tickets.filter { it.status != TicketStatus.CLOSED }
                    val mine = open.filter { if (isStaff) it.assignedToUserId == userId else it.createdByUserId == userId }
                    _state.update {
                        it.copy(
                            loading = false, refreshing = false,
                            myTickets = mine.sortedBy { t -> t.dueAt ?: "9999" },
                            hasMoreTickets = page.nextCursor != null,
                            unassigned = if (isStaff) open.filter { t -> t.assignedToUserId == null } else emptyList(),
                            todos = todos.await().getOrDefault(emptyList()).filter { t -> !t.done }.sortedBy { t -> t.dueAt ?: "9999" },
                        )
                    }
                },
                onFailure = { e -> _state.update { it.copy(loading = false, refreshing = false, error = e) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navigator: Navigator, viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val timerTitle by viewModel.timerTitle.collectAsStateWithLifecycle()
    val greeting = when (now().toLocal().hour) {
        in 5..10 -> stringResource(Res.string.home_greeting_morning)
        in 11..17 -> stringResource(Res.string.home_greeting_day)
        else -> stringResource(Res.string.home_greeting_evening)
    }
    Scaffold { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { viewModel.load(refresh = true) },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            when {
                state.loading -> SkeletonList()
                state.error != null && state.myTickets.isEmpty() -> ErrorState(state.error!!, onRetry = { viewModel.load() })
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (viewModel.offline) item {
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.CloudOff, null) },
                            headlineContent = { Text(stringResource(Res.string.home_offline)) },
                        )
                    }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Text("$greeting, ${viewModel.userName.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(formatLocalDate(today(), DateStyle.FULL), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Card(
                                onClick = { navigator.open(CreateTicketKey()) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                modifier = Modifier.weight(1f).height(104.dp),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                    Icon(Icons.Outlined.Add, null)
                                    Text(stringResource(Res.string.ticket_new), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (viewModel.devicesEnabled) Card(
                                onClick = { navigator.open(ScannerKey) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier.weight(1f).height(104.dp),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                    Icon(Icons.Outlined.QrCodeScanner, null)
                                    Text(stringResource(Res.string.scan_title), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    if (viewModel.isStaff) item {
                        Card(
                            onClick = { navigator.open(TimerKey) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Timer, null, modifier = Modifier.size(20.dp))
                                    Text(stringResource(Res.string.timer_title), Modifier.padding(start = 8.dp).weight(1f), fontWeight = FontWeight.SemiBold)
                                    Icon(Icons.AutoMirrored.Outlined.ArrowForwardIos, null, modifier = Modifier.size(16.dp))
                                }
                                Text(homeElapsed(timer), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                Text(if (timer == null) stringResource(Res.string.home_no_activity) else timerTitle ?: stringResource(Res.string.timer_title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        Text(stringResource(Res.string.home_work_overview), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    item {
                        HomeWorkRow(Icons.Outlined.ConfirmationNumber, stringResource(if (viewModel.isStaff) Res.string.home_assigned_to_me else Res.string.home_my_open_tickets), if (state.hasMoreTickets) null else state.myTickets.size) {
                            viewModel.openTickets(navigator, "mine")
                        }
                    }
                    if (viewModel.isStaff) item {
                        HomeWorkRow(Icons.Outlined.ConfirmationNumber, stringResource(Res.string.home_unassigned_title), if (state.hasMoreTickets) null else state.unassigned.size) {
                            viewModel.openTickets(navigator, "unassigned")
                        }
                    }
                    if (viewModel.isStaff) item {
                        HomeWorkRow(Icons.Outlined.Assignment, stringResource(Res.string.home_open_todos), state.todos.size) { navigator.open(TodosKey) }
                    }
                    if (viewModel.isStaff && state.todos.isNotEmpty()) item {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(Res.string.home_next_task), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { navigator.open(TodosKey) }) { Text(stringResource(Res.string.home_view_all)) }
                        }
                        val next = state.todos.first()
                        ListItem(
                            modifier = Modifier.clickable { navigator.open(TodosKey) },
                            headlineContent = { Text(next.content) },
                            trailingContent = next.dueAt?.let { due -> { DueBadge(due) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeWorkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, count: Int?, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(label) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(count?.toString() ?: "–", fontWeight = FontWeight.SemiBold)
                Icon(Icons.AutoMirrored.Outlined.ArrowForwardIos, null, Modifier.padding(start = 12.dp).size(14.dp))
            }
        },
    )
}

@Composable
private fun homeElapsed(timer: WorkTimer?): String {
    if (timer == null) return "0:00:00"
    val start = parseServerTime(timer.startedAt) ?: return "0:00:00"
    val end = parseServerTime(timer.stoppedAt)
    val now by produceState(now(), timer.id, end) {
        while (end == null) { delay(1_000); value = now() }
    }
    return formatElapsed(start, end ?: now)
}
