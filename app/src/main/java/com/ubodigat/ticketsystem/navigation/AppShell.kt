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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TouchApp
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
import com.ubodigat.ticketsystem.R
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
enum class Tab(val root: NavKey, val label: Int, val icon: ImageVector) {
    HOME(HomeKey, R.string.nav_home, Icons.Outlined.Home),
    TICKETS(TicketListKey, R.string.nav_tickets, Icons.Outlined.ConfirmationNumber),
    DEVICES(DeviceListKey, R.string.nav_devices, Icons.Outlined.Devices),
    TODOS(TodosKey, R.string.nav_todos, Icons.Outlined.TaskAlt),
    TIMER(TimerKey, R.string.nav_timer, Icons.Outlined.Timer),
}

/**
 * Angemeldete App: adaptive Navigation (Leiste unten auf Telefonen, Rail auf Tablets/Desktop) mit einem eigenen
 * Back-Stack je Tab. Ticket- und Geraetelisten werden auf breiten Fenstern als Liste/Detail nebeneinander gezeigt.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AppShell(session: SessionState.SignedIn) {
    val connectivity = hiltViewModel<ServerConnectivityViewModel>(key = "connectivity:${session.profile.id}:${session.user.id}")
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
        Tab.HOME to rememberNavBackStack(HomeKey),
        Tab.TICKETS to rememberNavBackStack(TicketListKey),
        Tab.DEVICES to rememberNavBackStack(DeviceListKey),
        Tab.TODOS to rememberNavBackStack(TodosKey),
        Tab.TIMER to rememberNavBackStack(TimerKey),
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
        entry<TicketDetailKey>(metadata = ListDetailSceneStrategy.detailPane()) { TicketDetailScreen(it.id, navigator) }
        entry<CreateTicketKey> { CreateTicketScreen(it.deviceId, it.deviceLabel, navigator) }
        entry<DeviceListKey>(metadata = ListDetailSceneStrategy.listPane(sceneKey = "devices", detailPlaceholder = { DetailPlaceholder() })) {
            DeviceListScreen(navigator)
        }
        entry<DeviceDetailKey>(metadata = ListDetailSceneStrategy.detailPane()) { DeviceDetailScreen(it.id, navigator) }
        entry<ScannerKey> { ScannerScreen(navigator) }
        entry<ScanDeviceForTicketKey> { ScannerScreen(navigator, pickMode = true) }
        entry<TodosKey> { TodosScreen(navigator) }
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
                ?: stringResource(R.string.app_name)
            val headerTitle = when (top) {
                HomeKey -> companyName
                TicketListKey -> stringResource(R.string.nav_tickets)
                TimerKey -> stringResource(R.string.timer_title)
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
                    Icon(Icons.Outlined.Notifications, contentDescription = stringResource(R.string.nav_notifications))
                }
                val profileLabel = stringResource(R.string.nav_profile)
                IconButton(onClick = { navigator.open(ProfileKey) }, modifier = Modifier.semantics { contentDescription = profileLabel }) {
                    UserAvatar(session)
                }
            }
            if (disconnected) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                    Text(stringResource(R.string.server_disconnected), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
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
    MessageState(icon = Icons.Outlined.TouchApp, title = stringResource(R.string.detail_placeholder))
}
