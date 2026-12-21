package com.ubodigat.ticketsystem.feature.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.PriorityBadge
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.designsystem.statusLabel
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.model.TicketStatus
import com.ubodigat.ticketsystem.core.model.TicketListResponse
import com.ubodigat.ticketsystem.core.model.TicketSummary
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.navigation.CreateTicketKey
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

data class TicketListUiState(
    val query: String = "",
    val status: String? = null,
    val scope: String? = null,
    val tickets: List<TicketSummary> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: Throwable? = null,
)

@HiltViewModel
class TicketListViewModel @Inject constructor(
    private val repository: TicketRepository,
    private val session: SessionManager,
) : ViewModel() {
    val isStaff get() = (session.state.value as? SessionState.SignedIn)?.user?.roleEnum?.isStaff == true
    private val _state = MutableStateFlow(TicketListUiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    // Server ohne `scope`-Parameter (vor dem Update) antwortet mit 400: dann ungefiltert laden und lokal filtern.
    private var serverSupportsScope = true

    init {
        reload()
        // Schnellfilter-Wunsch (z. B. Kachel "Nicht zugewiesen" auf der Startseite) uebernehmen.
        viewModelScope.launch {
            repository.scopeRequest.collect { request ->
                if (request == null) return@collect
                repository.consumeScopeRequest()
                if (request.scope != _state.value.scope) setScope(request.scope)
            }
        }
    }

    private suspend fun fetch(cursor: String?, s: TicketListUiState): Result<TicketListResponse> {
        if (s.scope != null && serverSupportsScope) {
            val result = repository.page(cursor, s.status, s.query, s.scope)
            if ((result.exceptionOrNull() as? ApiError.Server)?.status != 400) return result
            serverSupportsScope = false
        }
        val result = repository.page(cursor, s.status, s.query, null)
        val scope = s.scope ?: return result
        val me = (session.state.value as? SessionState.SignedIn)?.user?.id
        return result.map { page -> page.copy(tickets = page.tickets.filter { it.matchesScope(scope, me, isStaff) }) }
    }

    /** Gleiche Semantik wie der Server (routes/tickets/lists.ts): Staff = zugewiesen, Nutzer = selbst erstellt. */
    private fun TicketSummary.matchesScope(scope: String, me: String?, staff: Boolean): Boolean = when (scope) {
        "mine" -> me != null && (if (staff) assignedToUserId == me else createdByUserId == me)
        "unassigned" -> staff && assignedToUserId == null
        else -> true
    }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        reload(debounce = true)
    }

    fun setStatus(status: String?) {
        _state.update { it.copy(status = status) }
        reload()
    }

    fun setScope(scope: String?) {
        _state.update { it.copy(scope = scope) }
        reload()
    }

    fun refresh() = reload(refresh = true)

    fun reload(debounce: Boolean = false, refresh: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(350)
            _state.update { it.copy(loading = !refresh, refreshing = refresh, error = null,
                tickets = if (refresh) it.tickets else emptyList(), nextCursor = if (refresh) it.nextCursor else null) }
            val s = _state.value
            fetch(null, s).fold(
                onSuccess = { page -> _state.update { it.copy(tickets = page.tickets, nextCursor = page.nextCursor, loading = false, refreshing = false) } },
                onFailure = { e -> _state.update { it.copy(error = e, loading = false, refreshing = false) } },
            )
        }
    }

    fun loadMore() {
        val s = _state.value
        val cursor = s.nextCursor ?: return
        if (s.loadingMore || s.loading) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            fetch(cursor, s).fold(
                onSuccess = { page -> _state.update { it.copy(tickets = it.tickets + page.tickets, nextCursor = page.nextCursor, loadingMore = false) } },
                onFailure = { _state.update { it.copy(loadingMore = false) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketListScreen(navigator: Navigator, viewModel: TicketListViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showFilters by remember { mutableStateOf(false) }
    val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(nearEnd, state.nextCursor) { if (nearEnd) viewModel.loadMore() }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { navigator.open(CreateTicketKey()) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.ticket_new)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.scope == null, onClick = { viewModel.setScope(null) }, label = { Text(stringResource(R.string.ticket_scope_all)) })
                FilterChip(selected = state.scope == "mine", onClick = { viewModel.setScope("mine") }, label = { Text(stringResource(R.string.ticket_scope_mine)) })
                if (viewModel.isStaff) FilterChip(selected = state.scope == "unassigned", onClick = { viewModel.setScope("unassigned") }, label = { Text(stringResource(R.string.ticket_scope_unassigned)) })
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.ticket_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            OutlinedButton(
                onClick = { showFilters = true },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null)
                Text(
                    state.status?.let { statusLabel(it) } ?: stringResource(R.string.filter_all),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                when {
                    state.loading -> SkeletonList()
                    state.error != null && state.tickets.isEmpty() && state.scope != null && (state.error as? ApiError.Server)?.status == 400 ->
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.ticket_scope_server_update), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { viewModel.setScope(null) }) { Text(stringResource(R.string.ticket_scope_all)) }
                        }
                    state.error != null && state.tickets.isEmpty() -> ErrorState(state.error!!, onRetry = { viewModel.reload() })
                    state.tickets.isEmpty() -> EmptyState(stringResource(R.string.ticket_empty))
                    else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(state.tickets, key = { it.id }) { ticket ->
                            TicketRow(ticket) { navigator.open(TicketDetailKey(ticket.id)) }
                            HorizontalDivider()
                        }
                        if (state.loadingMore) item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }
    if (showFilters) {
        AlertDialog(
            onDismissRequest = { showFilters = false },
            title = { Text(stringResource(R.string.ticket_filters)) },
            text = {
                Column {
                    listOf<String?>(null).plus(TicketStatus.ALL).forEach { status ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                viewModel.setStatus(status)
                                showFilters = false
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = state.status == status, onClick = {
                                viewModel.setStatus(status)
                                showFilters = false
                            })
                            Text(status?.let { statusLabel(it) } ?: stringResource(R.string.filter_all))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFilters = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
fun TicketRow(ticket: TicketSummary, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(ticket.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "#${ticket.ticketNumber} · ${statusLabel(ticket.status)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (ticket.priority == TicketPriority.HIGH || ticket.priority == TicketPriority.CRITICAL) PriorityBadge(ticket.priority)
                val due = parseServerTime(ticket.dueAt)
                if (ticket.status != TicketStatus.CLOSED && due != null && Duration.between(Instant.now(), due).toHours() <= 24) {
                    DueBadge(ticket.dueAt)
                }
            }
        },
    )
}
