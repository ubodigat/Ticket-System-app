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
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Add
import com.ubodigat.ticketsystem.shared.icons.outlined.Search
import com.ubodigat.ticketsystem.shared.icons.outlined.Tune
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.designsystem.DueBadge
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.PriorityBadge
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.designsystem.statusLabel
import com.ubodigat.ticketsystem.core.model.Category
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.designsystem.FormDropdown
import com.ubodigat.ticketsystem.core.designsystem.FormSection
import com.ubodigat.ticketsystem.core.designsystem.priorityLabel
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.ubodigat.ticketsystem.core.designsystem.now
import kotlin.time.Duration.Companion.hours

/** Zusatzfilter werden auf aktuellen Servern vor der Seitennummerierung abgefragt. */
data class TicketExtraFilter(
    val priority: String? = null,
    val category: String? = null,
    val locationId: String? = null,
) {
    val activeCount get() = listOfNotNull(priority, category, locationId).size
    fun matches(t: TicketSummary) = (priority == null || t.priority == priority) &&
        (category == null || t.category == category) && (locationId == null || t.locationId == locationId)
}

data class TicketListUiState(
    val query: String = "",
    val status: String? = null,
    val scope: String? = null,
    val extra: TicketExtraFilter = TicketExtraFilter(),
    val categories: List<Category> = emptyList(),
    val locations: List<Location> = emptyList(),
    val tickets: List<TicketSummary> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: Throwable? = null,
) {
    val visibleTickets get() = if (extra.activeCount == 0) tickets else tickets.filter(extra::matches)
    val activeFilterCount get() = extra.activeCount + (if (status != null) 1 else 0)
}

class TicketListViewModel(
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
        // Im Bearbeiten-Bildschirm geaenderte Tickets sofort aktualisieren.
        viewModelScope.launch { repository.changed.collect { refresh() } }
        // Auswahllisten fuer die Filter; Fehler blenden nur den jeweiligen Filter aus.
        viewModelScope.launch {
            val categories = repository.categories().getOrDefault(emptyList())
            val locations = if (isStaff) repository.locations().getOrDefault(emptyList()) else emptyList()
            _state.update { it.copy(categories = categories, locations = locations) }
        }
    }

    fun setExtra(extra: TicketExtraFilter) {
        _state.update { it.copy(extra = extra) }
        reload()
    }

    fun resetFilters() {
        _state.update { it.copy(extra = TicketExtraFilter(), status = null) }
        reload()
    }

    private suspend fun fetch(cursor: String?, s: TicketListUiState): Result<TicketListResponse> {
        val serverFilters = (session.state.value as? SessionState.SignedIn)?.server?.supports(com.ubodigat.ticketsystem.core.model.ServerInfo.FEATURE_TICKET_FILTERS) == true
        val extra = if (serverFilters) s.extra else TicketExtraFilter()
        suspend fun request(scope: String?) = repository.page(cursor, s.status, s.query, scope,
            priority = extra.priority, category = extra.category, locationId = extra.locationId)
        if (s.scope != null && serverSupportsScope) {
            val result = request(s.scope)
            if ((result.exceptionOrNull() as? ApiError.Server)?.status != 400) return result
            serverSupportsScope = false
        }
        val result = request(null)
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
fun TicketListScreen(navigator: Navigator, viewModel: TicketListViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showFilters by remember { mutableStateOf(false) }
    val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(nearEnd, state.nextCursor) { if (nearEnd) viewModel.loadMore() }

    Scaffold(
        floatingActionButton = {
            val label = stringResource(Res.string.ticket_new)
            ExtendedFloatingActionButton(
                onClick = { navigator.open(CreateTicketKey()) },
                modifier = Modifier.semantics { contentDescription = label },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(label) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.scope == null, onClick = { viewModel.setScope(null) }, label = { Text(stringResource(Res.string.ticket_scope_all)) })
                FilterChip(selected = state.scope == "mine", onClick = { viewModel.setScope("mine") }, label = { Text(stringResource(Res.string.ticket_scope_mine)) })
                if (viewModel.isStaff) FilterChip(selected = state.scope == "unassigned", onClick = { viewModel.setScope("unassigned") }, label = { Text(stringResource(Res.string.ticket_scope_unassigned)) })
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(Res.string.ticket_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            OutlinedButton(
                onClick = { showFilters = true },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null)
                val count = state.activeFilterCount
                Text(
                    when {
                        count == 0 -> stringResource(Res.string.filter_all)
                        count == 1 && state.status != null -> statusLabel(state.status!!)
                        else -> stringResource(Res.string.ticket_filters_active, count)
                    },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                when {
                    state.loading -> SkeletonList()
                    state.error != null && state.tickets.isEmpty() && state.scope != null && (state.error as? ApiError.Server)?.status == 400 ->
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(Res.string.ticket_scope_server_update), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { viewModel.setScope(null) }) { Text(stringResource(Res.string.ticket_scope_all)) }
                        }
                    state.error != null && state.tickets.isEmpty() -> ErrorState(state.error!!, onRetry = { viewModel.reload() })
                    state.visibleTickets.isEmpty() && !state.loadingMore && state.nextCursor == null ->
                        EmptyState(stringResource(Res.string.ticket_empty))
                    else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(state.visibleTickets, key = { it.id }) { ticket ->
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
    if (showFilters) TicketFilterSheet(state, viewModel, onDismiss = { showFilters = false })
}

/** Status (vom Server gefiltert), Prioritaet, Kategorie und Standort; Aenderungen gelten sofort. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TicketFilterSheet(state: TicketListUiState, viewModel: TicketListViewModel, onDismiss: () -> Unit) {
    val any = stringResource(Res.string.filter_all)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(Res.string.ticket_filters), style = MaterialTheme.typography.titleLarge)
            FormSection(stringResource(Res.string.device_status)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf<String?>(null).plus(TicketStatus.ALL).forEach { status ->
                        FilterChip(
                            selected = state.status == status,
                            onClick = { viewModel.setStatus(status) },
                            label = { Text(status?.let { statusLabel(it) } ?: any) },
                        )
                    }
                }
            }
            FormSection(stringResource(Res.string.ticket_priority)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf<String?>(null).plus(TicketPriority.ALL).forEach { priority ->
                        FilterChip(
                            selected = state.extra.priority == priority,
                            onClick = { viewModel.setExtra(state.extra.copy(priority = priority)) },
                            label = { Text(priority?.let { priorityLabel(it) } ?: any) },
                        )
                    }
                }
            }
            if (state.categories.isNotEmpty()) FormSection(stringResource(Res.string.ticket_category)) {
                FormDropdown(
                    value = state.extra.category ?: any,
                    placeholder = any,
                    options = listOf<String?>(null) + state.categories.map { it.name },
                    optionLabel = { it ?: any },
                    onSelect = { viewModel.setExtra(state.extra.copy(category = it)) },
                )
            }
            if (state.locations.isNotEmpty()) FormSection(stringResource(Res.string.ticket_location)) {
                FormDropdown(
                    value = state.locations.firstOrNull { it.id == state.extra.locationId }?.name ?: any,
                    placeholder = any,
                    options = listOf<Location?>(null) + state.locations,
                    optionLabel = { it?.name ?: any },
                    onSelect = { viewModel.setExtra(state.extra.copy(locationId = it?.id)) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                OutlinedButton(onClick = viewModel::resetFilters, enabled = state.activeFilterCount > 0, modifier = Modifier.weight(1f)) {
                    Text(stringResource(Res.string.filter_reset))
                }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.action_close)) }
            }
        }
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
                if (ticket.status != TicketStatus.CLOSED && due != null && due - now() < 25.hours) {
                    DueBadge(ticket.dueAt)
                }
            }
        },
    )
}
