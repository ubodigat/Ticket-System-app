package com.ubodigat.ticketsystem.feature.devices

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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.ubodigat.ticketsystem.core.designsystem.Badge
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.SectionTitle
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.designsystem.StatusBadge
import com.ubodigat.ticketsystem.core.designsystem.formatDate
import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.model.DeviceTicket
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.navigation.CreateTicketKey
import com.ubodigat.ticketsystem.navigation.DeviceDetailKey
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.ScannerKey
import com.ubodigat.ticketsystem.navigation.TicketDetailKey
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DeviceListUiState(
    val query: String = "",
    val devices: List<Device> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: Throwable? = null,
)

@HiltViewModel
class DeviceListViewModel @Inject constructor(private val repository: DeviceRepository) : ViewModel() {
    private val _state = MutableStateFlow(DeviceListUiState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    init { reload() }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        reload(debounce = true)
    }

    fun refresh() = reload(refresh = true)

    fun reload(debounce: Boolean = false, refresh: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(350)
            _state.update { it.copy(loading = !refresh, refreshing = refresh, error = null) }
            repository.page(_state.value.query, 0).fold(
                onSuccess = { page -> _state.update { it.copy(devices = page.devices, total = page.total, loading = false, refreshing = false) } },
                onFailure = { e -> _state.update { it.copy(error = e, loading = false, refreshing = false) } },
            )
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.devices.size >= s.total) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            repository.page(s.query, s.devices.size).fold(
                onSuccess = { page -> _state.update { it.copy(devices = it.devices + page.devices, total = page.total, loadingMore = false) } },
                onFailure = { _state.update { it.copy(loadingMore = false) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(navigator: Navigator, viewModel: DeviceListViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(nearEnd, state.devices.size) { if (nearEnd) viewModel.loadMore() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_devices)) },
                actions = {
                    IconButton(onClick = { navigator.open(ScannerKey) }) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = stringResource(R.string.scan_title))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.device_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                when {
                    state.loading -> SkeletonList()
                    state.error != null && state.devices.isEmpty() -> ErrorState(state.error!!, onRetry = { viewModel.reload() })
                    state.devices.isEmpty() -> EmptyState(stringResource(R.string.device_empty))
                    else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(state.devices, key = { it.id }) { device ->
                            DeviceRow(device) { navigator.open(DeviceDetailKey(device.id)) }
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
}

@Composable
fun DeviceRow(device: Device, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        overlineContent = { Text(device.inventoryNumber) },
        headlineContent = { Text(device.name) },
        supportingContent = device.subtitle?.let { { Text(it) } },
        trailingContent = if (device.openTicketCount > 0) {
            { Badge(stringResource(R.string.device_open_count, device.openTicketCount), LocalSemanticColors.current.warning) }
        } else null,
    )
}

data class DeviceDetailData(val device: Device, val tickets: List<DeviceTicket>)

@HiltViewModel(assistedFactory = DeviceDetailViewModel.Factory::class)
class DeviceDetailViewModel @AssistedInject constructor(
    @Assisted private val deviceId: String,
    private val repository: DeviceRepository,
) : ViewModel() {
    @AssistedFactory interface Factory { fun create(deviceId: String): DeviceDetailViewModel }

    private val _state = MutableStateFlow<LoadState<DeviceDetailData>>(LoadState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = LoadState.Loading
        viewModelScope.launch {
            val tickets = async { repository.tickets(deviceId) }
            repository.device(deviceId).fold(
                onSuccess = { _state.value = LoadState.Success(DeviceDetailData(it, tickets.await().getOrDefault(emptyList()))) },
                onFailure = { _state.value = LoadState.Failure(it) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(deviceId: String, navigator: Navigator, showBack: Boolean = true) {
    val viewModel = hiltViewModel<DeviceDetailViewModel, DeviceDetailViewModel.Factory>(key = "device:$deviceId") { it.create(deviceId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val data = (state as? LoadState.Success)?.data

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(data?.device?.inventoryNumber ?: "") },
                navigationIcon = {
                    if (showBack) IconButton(onClick = navigator::back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                LoadState.Loading -> SkeletonList(rows = 4)
                is LoadState.Failure -> ErrorState(s.error, onRetry = viewModel::load)
                is LoadState.Success -> DeviceContent(s.data, navigator)
            }
        }
    }
}

@Composable
private fun DeviceContent(data: DeviceDetailData, navigator: Navigator) {
    val device = data.device
    val open = data.tickets.filter { it.isOpen }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(device.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                device.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (open.isNotEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = LocalSemanticColors.current.warning.copy(alpha = 0.12f))) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Warning, null, tint = LocalSemanticColors.current.warning)
                            Text(stringResource(R.string.device_open_tickets_warning, open.size), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Button(
                    onClick = { navigator.open(CreateTicketKey(deviceId = device.id, deviceLabel = "${device.inventoryNumber} · ${device.name}")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.ReportProblem, null)
                    Text(stringResource(R.string.device_report_problem), Modifier.padding(start = 8.dp))
                }
            }
        }
        item { SectionTitle(stringResource(R.string.device_details)) }
        val rows = listOf<Pair<Int, String?>>(
            R.string.device_status to device.status,
            R.string.device_condition to device.assetCondition,
            R.string.device_serial to device.serialNumber,
            R.string.device_location_detail to device.locationDetail,
            R.string.device_cost_center to device.costCenter,
            R.string.device_purchase_date to formatDate(device.purchaseDate).ifEmpty { null },
            R.string.device_warranty to formatDate(device.warrantyUntil).ifEmpty { null },
            R.string.device_notes to device.notes,
        ).filter { !it.second.isNullOrBlank() }
        items(rows, key = { it.first }) { (label, value) ->
            ListItem(overlineContent = { Text(stringResource(label)) }, headlineContent = { Text(value.orEmpty()) })
        }
        item { SectionTitle(stringResource(R.string.device_ticket_history)) }
        if (data.tickets.isEmpty()) item { Text(stringResource(R.string.device_no_tickets), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(data.tickets, key = { "t" + it.id }) { ticket ->
            ListItem(
                modifier = Modifier.clickable { navigator.open(TicketDetailKey(ticket.id)) },
                overlineContent = { Text("#${ticket.ticketNumber} · ${formatDate(ticket.createdAt)}") },
                headlineContent = { Text(ticket.title) },
                trailingContent = { StatusBadge(ticket.status) },
            )
        }
    }
}
