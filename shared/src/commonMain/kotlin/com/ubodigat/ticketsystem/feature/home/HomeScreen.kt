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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Timer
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: Throwable? = null,
    val myTickets: List<TicketSummary> = emptyList(),
    val unassigned: List<TicketSummary> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val hasMoreTickets: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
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

    init { load() }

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
            if (isStaff) {
                work.refreshTimer()
                val current = timer.value
                _timerTitle.value = when {
                    current?.ticketId != null -> tickets.ticket(current.ticketId).getOrNull()?.title
                    current?.todoId != null -> work.todos().getOrNull()?.firstOrNull { it.id == current.todoId }?.content
                    else -> null
                }
            }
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
fun HomeScreen(navigator: Navigator, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    val timerTitle by viewModel.timerTitle.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val greeting = when (java.time.LocalTime.now().hour) {
        in 5..10 -> if (locale.language == "de") "Guten Morgen" else "Good morning"
        in 11..17 -> if (locale.language == "de") "Guten Tag" else "Good afternoon"
        else -> if (locale.language == "de") "Guten Abend" else "Good evening"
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
                            headlineContent = { Text(stringResource(R.string.home_offline)) },
                        )
                    }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Text("$greeting, ${viewModel.userName.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    Text(stringResource(R.string.ticket_new), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (viewModel.devicesEnabled) Card(
                                onClick = { navigator.open(ScannerKey) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier.weight(1f).height(104.dp),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                    Icon(Icons.Outlined.QrCodeScanner, null)
                                    Text(stringResource(R.string.scan_title), fontWeight = FontWeight.SemiBold)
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
                                    Text(stringResource(R.string.timer_title), Modifier.padding(start = 8.dp).weight(1f), fontWeight = FontWeight.SemiBold)
                                    Icon(Icons.AutoMirrored.Outlined.ArrowForwardIos, null, modifier = Modifier.size(16.dp))
                                }
                                Text(homeElapsed(timer), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                Text(if (timer == null) stringResource(R.string.home_no_activity) else timerTitle ?: stringResource(R.string.timer_title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        Text(stringResource(R.string.home_work_overview), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    item {
                        HomeWorkRow(Icons.Outlined.ConfirmationNumber, stringResource(if (viewModel.isStaff) R.string.home_assigned_to_me else R.string.home_my_open_tickets), if (state.hasMoreTickets) null else state.myTickets.size) {
                            viewModel.openTickets(navigator, "mine")
                        }
                    }
                    if (viewModel.isStaff) item {
                        HomeWorkRow(Icons.Outlined.ConfirmationNumber, stringResource(R.string.home_unassigned_title), if (state.hasMoreTickets) null else state.unassigned.size) {
                            viewModel.openTickets(navigator, "unassigned")
                        }
                    }
                    if (viewModel.isStaff) item {
                        HomeWorkRow(Icons.Outlined.Assignment, stringResource(R.string.home_open_todos), state.todos.size) { navigator.open(TodosKey) }
                    }
                    if (viewModel.isStaff && state.todos.isNotEmpty()) item {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (locale.language == "de") "Nächste Aufgabe" else "Next task", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { navigator.open(TodosKey) }) { Text(stringResource(R.string.home_view_all)) }
                        }
                        val next = state.todos.first()
                        ListItem(
                            modifier = Modifier.clickable { navigator.open(TodosKey) },
                            headlineContent = { Text(next.content) },
                            supportingContent = next.dueAt?.let { due -> { Text(due.substringBefore('T')) } },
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
    if (timer == null) return "00:00:00"
    val start = parseServerTime(timer.startedAt) ?: return "00:00:00"
    val end = parseServerTime(timer.stoppedAt)
    val now by produceState(Instant.now(), timer.id, end) {
        while (end == null) { delay(1_000); value = Instant.now() }
    }
    return formatElapsed(start, end ?: now)
}
