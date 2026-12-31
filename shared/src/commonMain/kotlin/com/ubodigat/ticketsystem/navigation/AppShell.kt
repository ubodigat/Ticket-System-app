package com.ubodigat.ticketsystem.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.ConfirmationNumber
import com.ubodigat.ticketsystem.shared.icons.outlined.Devices
import com.ubodigat.ticketsystem.shared.icons.outlined.Home
import com.ubodigat.ticketsystem.shared.icons.outlined.Notifications
import com.ubodigat.ticketsystem.shared.icons.outlined.Person
import com.ubodigat.ticketsystem.shared.icons.outlined.Timer
import com.ubodigat.ticketsystem.shared.icons.outlined.TaskAlt
import com.ubodigat.ticketsystem.shared.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.core.branding.CompanyLogo
import com.ubodigat.ticketsystem.core.designsystem.MessageState
import com.ubodigat.ticketsystem.core.designsystem.UserAvatar
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.feature.devices.DeviceDetailScreen
import com.ubodigat.ticketsystem.feature.devices.DeviceListScreen
import com.ubodigat.ticketsystem.feature.home.HomeScreen
import com.ubodigat.ticketsystem.feature.profile.ProfileScreen
import com.ubodigat.ticketsystem.feature.profile.KnowledgeScreen
import com.ubodigat.ticketsystem.feature.scanner.ScannerScreen
import com.ubodigat.ticketsystem.feature.tickets.CreateTicketScreen
import com.ubodigat.ticketsystem.feature.tickets.TicketDetailScreen
import com.ubodigat.ticketsystem.feature.tickets.TicketListScreen
import com.ubodigat.ticketsystem.feature.work.NotificationsScreen
import com.ubodigat.ticketsystem.feature.work.TimerBar
import com.ubodigat.ticketsystem.feature.work.TimerScreen
import com.ubodigat.ticketsystem.feature.work.TimeHistoryScreen
import com.ubodigat.ticketsystem.feature.work.TodosScreen

/** Hauptbereiche: Start, Tickets, Geraete, Aufgaben und Zeiterfassung. */
enum class Tab(val root: NavKey, val label: StringResource, val icon: ImageVector) {
    HOME(HomeKey, Res.string.nav_home, Icons.Outlined.Home),
    TICKETS(TicketListKey, Res.string.nav_tickets, Icons.Outlined.ConfirmationNumber),
    DEVICES(DeviceListKey, Res.string.nav_devices, Icons.Outlined.Devices),
    TODOS(TodosKey, Res.string.nav_todos, Icons.Outlined.TaskAlt),
    TIMER(TimerKey, Res.string.nav_timer, Icons.Outlined.Timer),
}

/**
 * Angemeldete App: adaptive Navigation (Leiste unten auf Telefonen, Rail auf Tablets/Desktop) mit einem eigenen
 * Back-Stack je Tab. Ticket- und Geraetelisten werden auf breiten Fenstern als Liste/Detail nebeneinander gezeigt.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AppShell(session: SessionState.SignedIn) {
    val connectivity = koinViewModel<ServerConnectivityViewModel>(key = "connectivity:${session.profile.id}:${session.user.id}")
    val disconnected by connectivity.disconnected.collectAsStateWithLifecycle()
    val isStaff = session.user.roleEnum.isStaff
    val tabs = remember(isStaff, session.settings.config.modules.devices) {
        Tab.entries.filter {
            when (it) {
                Tab.DEVICES -> isStaff && session.settings.config.modules.devices
                Tab.TODOS, Tab.TIMER -> isStaff
                else -> true
            }
        }
    }
    var current by rememberSaveable { mutableStateOf(Tab.HOME) }
    if (current !in tabs) current = Tab.HOME

    // Ein Back-Stack je Tab; feste Aufrufreihenfolge (Compose-Regel), auch fuer ausgeblendete Tabs.
    val stacks: Map<Tab, NavBackStack<NavKey>> = mapOf(
        Tab.HOME to rememberNavBackStack(NavSavedStateConfiguration, HomeKey),
        Tab.TICKETS to rememberNavBackStack(NavSavedStateConfiguration, TicketListKey),
        Tab.DEVICES to rememberNavBackStack(NavSavedStateConfiguration, DeviceListKey),
        Tab.TODOS to rememberNavBackStack(NavSavedStateConfiguration, TodosKey),
        Tab.TIMER to rememberNavBackStack(NavSavedStateConfiguration, TimerKey),
    )

    val navigator = remember(stacks, tabs) {
        object : Navigator {
            override fun open(key: NavKey) {
                val tab = Tab.entries.firstOrNull { it.root == key && it in tabs }
                if (tab != null) {
                    current = tab
                    stacks.getValue(tab).let { s -> while (s.size > 1) s.removeAt(s.lastIndex) }
                } else {
                    val stack = stacks.getValue(current)
                    if (stack.lastOrNull() != key) stack.add(key)
                }
            }

            override fun replace(key: NavKey) {
                val stack = stacks.getValue(current)
                if (stack.size > 1) stack.removeAt(stack.lastIndex)
                stack.add(key)
            }

            override fun back() {
                val stack = stacks.getValue(current)
                when {
                    stack.size > 1 -> stack.removeAt(stack.lastIndex)
                    current != Tab.HOME -> current = Tab.HOME
                }
            }
        }
    }

    val provider = entryProvider<NavKey> {
        entry<HomeKey> { HomeScreen(navigator) }
        entry<TicketListKey>(metadata = ListDetailSceneStrategy.listPane(sceneKey = "tickets", detailPlaceholder = { DetailPlaceholder() })) {
            TicketListScreen(navigator)
        }
        entry<TicketDetailKey>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "tickets")) { TicketDetailScreen(it.id, navigator) }
        entry<CreateTicketKey> { CreateTicketScreen(it.deviceId, it.deviceLabel, navigator) }
        entry<EditTicketKey> { com.ubodigat.ticketsystem.feature.tickets.EditTicketScreen(it.id, navigator) }
        entry<EditDeviceKey> { com.ubodigat.ticketsystem.feature.devices.EditDeviceScreen(it.id, it.code, navigator) }
        entry<DeviceListKey>(metadata = ListDetailSceneStrategy.listPane(sceneKey = "devices", detailPlaceholder = { DetailPlaceholder() })) {
            DeviceListScreen(navigator)
        }
        entry<DeviceDetailKey>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "devices")) { DeviceDetailScreen(it.id, navigator) }
        entry<DeviceMaintenanceKey> { com.ubodigat.ticketsystem.feature.devices.DeviceMaintenanceScreen(it.deviceId, navigator) }
        entry<InventoryAuditsKey> { com.ubodigat.ticketsystem.feature.devices.InventoryAuditsScreen(navigator) }
        entry<InventoryAuditKey> { com.ubodigat.ticketsystem.feature.devices.InventoryAuditScreen(it.id, navigator) }
        entry<InventoryScanKey> { ScannerScreen(navigator, inventoryAuditId = it.auditId) }
        entry<ScannerKey> { ScannerScreen(navigator) }
        entry<ScanDeviceForTicketKey> { ScannerScreen(navigator, pickMode = true) }
        entry<TodosKey> { TodosScreen(navigator) }
        entry<RecurringTodosKey> { com.ubodigat.ticketsystem.feature.work.RecurringTodosScreen(navigator) }
        entry<TodoDetailKey> { com.ubodigat.ticketsystem.feature.work.TodoDetailScreen(it.id, navigator) }
        entry<TimerKey> { TimerScreen(navigator) }
        entry<TimeHistoryKey> { TimeHistoryScreen(navigator) }
        entry<NotificationsKey> { NotificationsScreen(navigator) }
        entry<ProfileKey> { ProfileScreen(navigator) }
        entry<KnowledgeKey> { KnowledgeScreen(navigator) }
    }

    val entriesByTab: Map<Tab, List<NavEntry<NavKey>>> = Tab.entries.associateWith { tab ->
        // Eigene Dekoratoren je Tab: Zustand und ViewModels eines Tabs bleiben beim Tabwechsel erhalten.
        rememberDecoratedNavEntries(
            backStack = stacks.getValue(tab),
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
            entryProvider = provider,
        )
    }
    val home = entriesByTab.getValue(Tab.HOME)
    // Start liegt unter jedem anderen Tab: "Zurueck" an der Wurzel eines Tabs fuehrt (mit Predictive Back) zum Start.
    val visible = if (current == Tab.HOME) home else listOf(home.first()) + entriesByTab.getValue(current)

    androidx.compose.runtime.CompositionLocalProvider(LocalSignedInSession provides session) {
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            tabs.forEach { tab ->
                item(
                    selected = tab == current,
                    onClick = { navigator.open(tab.root) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.label)) },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            val top = stacks.getValue(current).lastOrNull()
            val companyName = session.settings.companyName?.takeIf { it.isNotBlank() }
                ?: session.settings.portalName?.takeIf { it.isNotBlank() }
                ?: stringResource(Res.string.app_name)
            val headerTitle = when (top) {
                HomeKey -> companyName
                TicketListKey -> stringResource(Res.string.nav_tickets)
                TimerKey -> stringResource(Res.string.timer_title)
                else -> null
            }
            if (headerTitle != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (top == HomeKey) {
                    // Startseite: im System hinterlegtes Firmenlogo, sonst der Firmenname.
                    Box(Modifier.weight(1f), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        CompanyLogo(
                            profileId = session.profile.id,
                            contentDescription = companyName,
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            alignment = androidx.compose.ui.Alignment.CenterStart,
                        ) {
                            Text(headerTitle, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    Text(headerTitle, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = { navigator.open(NotificationsKey) }) {
                    Icon(Icons.Outlined.Notifications, contentDescription = stringResource(Res.string.nav_notifications))
                }
                val profileLabel = stringResource(Res.string.nav_profile)
                IconButton(onClick = { navigator.open(ProfileKey) }, modifier = Modifier.semantics { contentDescription = profileLabel }) {
                    UserAvatar(session)
                }
            }
            if (disconnected) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                    Text(stringResource(Res.string.server_disconnected), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
            if (isStaff && current != Tab.TIMER) TimerBar(onOpenTicket = { navigator.open(TicketDetailKey(it)) })
            // Gestoppter Timer -> "Taetigkeit dokumentieren" (wie im Web), unabhaengig vom aktuellen Tab.
            if (isStaff) com.ubodigat.ticketsystem.feature.work.TimerCompletionHost()
            NavDisplay(
                entries = visible,
                modifier = Modifier.weight(1f),
                sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
                onBack = navigator::back,
            )
        }
    }
    }
}

@Composable
private fun DetailPlaceholder() {
    MessageState(icon = Icons.Outlined.TouchApp, title = stringResource(Res.string.detail_placeholder))
}
