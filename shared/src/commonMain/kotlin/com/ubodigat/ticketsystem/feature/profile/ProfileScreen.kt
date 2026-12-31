package com.ubodigat.ticketsystem.feature.profile

import android.os.Build
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.BuildConfig
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.datastore.AppSettings
import com.ubodigat.ticketsystem.core.datastore.ThemeMode
import com.ubodigat.ticketsystem.core.designsystem.SectionTitle
import com.ubodigat.ticketsystem.core.designsystem.UserAvatar
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.model.Role
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.security.ManagedConfig
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.PersonalAppearanceRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.navigation.Navigator
import com.ubodigat.ticketsystem.navigation.NotificationsKey
import com.ubodigat.ticketsystem.navigation.KnowledgeKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val session: SessionManager,
    private val preferences: AppPreferences,
    private val work: WorkRepository,
    private val appearance: PersonalAppearanceRepository,
    private val managedConfig: ManagedConfig,
) : ViewModel() {
    val sessionState = session.state
    val profiles = preferences.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings = preferences.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val accent = appearance.accent
    private val _accentError = MutableStateFlow<Throwable?>(null)
    val accentError = _accentError.asStateFlow()
    private val _savingAccent = MutableStateFlow(false)
    val savingAccent = _savingAccent.asStateFlow()
    private val _syncBusy = MutableStateFlow(false)
    val syncBusy = _syncBusy.asStateFlow()

    /** MDM kann die App-Sperre erzwingen; dann ist der Schalter gesperrt. */
    val appLockForced get() = managedConfig.read().requireAppLock
    val canAddServers get() = session.allowAdditionalServers()

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { preferences.setDynamicColor(enabled) }
    fun saveAccent(color: String, onSaved: () -> Unit) = viewModelScope.launch {
        val signedIn = session.state.value as? SessionState.SignedIn ?: return@launch
        _savingAccent.value = true
        _accentError.value = null
        appearance.update("${signedIn.profile.id}:${signedIn.user.id}", color.trim()).fold(
            onSuccess = { onSaved() },
            onFailure = { _accentError.value = it },
        )
        _savingAccent.value = false
    }
    fun setAppLock(enabled: Boolean) = viewModelScope.launch { preferences.setAppLock(enabled) }
    fun sync() = viewModelScope.launch {
        _syncBusy.value = true
        session.refreshSettings()
        work.refreshTimer()
        val current = session.state.value as? SessionState.SignedIn
        if (current != null) appearance.refresh("${current.profile.id}:${current.user.id}")
        _syncBusy.value = false
    }
    fun switchServer(id: String) = viewModelScope.launch { work.clear(); session.switchServer(id) }
    fun addServer() = session.showAddServer()
    fun removeServer(id: String) = viewModelScope.launch { work.clear(); session.removeServer(id) }
    fun logout() = viewModelScope.launch { work.clear(); session.logout() }
}


@Composable
private fun ProfileMenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(label) },
        trailingContent = { Text("›", style = MaterialTheme.typography.titleLarge) },
    )
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(navigator: Navigator, viewModel: ProfileViewModel = hiltViewModel()) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val accent by viewModel.accent.collectAsStateWithLifecycle()
    val accentError by viewModel.accentError.collectAsStateWithLifecycle()
    val savingAccent by viewModel.savingAccent.collectAsStateWithLifecycle()
    val syncBusy by viewModel.syncBusy.collectAsStateWithLifecycle()
    var showAccent by remember { mutableStateOf(false) }
    var accentDraft by remember(accent?.color) { mutableStateOf(accent?.color ?: "#4f46e5") }
    val signedIn = session as? SessionState.SignedIn ?: return
    var confirmLogout by remember { mutableStateOf(false) }
    var removeCandidate by remember { mutableStateOf<ServerProfile?>(null) }
    val context = LocalContext.current
    val biometricAvailable = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    var page by rememberSaveable { mutableStateOf("profile") }
    BackHandler(enabled = page != "profile") { page = "profile" }
    var showTheme by remember { mutableStateOf(false) }
    val pageTitle = when (page) {
        "settings" -> stringResource(R.string.profile_settings_title)
        "servers" -> stringResource(R.string.profile_servers)
        "security" -> stringResource(R.string.profile_security)
        "sync" -> stringResource(R.string.profile_sync)
        else -> stringResource(R.string.nav_profile)
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(pageTitle) },
            navigationIcon = {
                IconButton(onClick = { if (page == "profile") navigator.back() else page = "profile" }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            },
            actions = {
                IconButton(onClick = { navigator.open(NotificationsKey) }) {
                    Icon(Icons.Outlined.Notifications, contentDescription = stringResource(R.string.nav_notifications))
                }
                UserAvatar(signedIn, modifier = Modifier.padding(end = 8.dp))
            },
        )
    }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            when (page) {
                "profile" -> {
                    item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            UserAvatar(signedIn, size = 60.dp)
                            Text(signedIn.user.displayName, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
                            Text(when (signedIn.user.roleEnum) {
                                Role.SUPERADMIN -> stringResource(R.string.role_superadmin)
                                Role.ADMIN -> stringResource(R.string.role_admin)
                                Role.USER -> stringResource(R.string.role_user)
                            }, style = MaterialTheme.typography.bodyMedium)
                            Text(signedIn.profile.name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item { ProfileMenuRow(Icons.Outlined.Settings, stringResource(R.string.profile_settings_title)) { page = "settings" } }
                    item { ProfileMenuRow(Icons.Outlined.Dns, stringResource(R.string.profile_servers)) { page = "servers" } }
                    if (signedIn.user.roleEnum.isStaff) item { ProfileMenuRow(Icons.Outlined.MenuBook, stringResource(R.string.profile_knowledge)) { navigator.open(KnowledgeKey) } }
                    item { ProfileMenuRow(Icons.Outlined.Sync, stringResource(R.string.profile_sync)) { page = "sync" } }
                    item { ProfileMenuRow(Icons.Outlined.Security, stringResource(R.string.profile_security)) { page = "security" } }
                    item { HorizontalDivider(Modifier.padding(16.dp)) }
                    item {
                        ListItem(
                            modifier = Modifier.clickable { confirmLogout = true },
                            leadingContent = { Icon(Icons.AutoMirrored.Outlined.Logout, null, tint = MaterialTheme.colorScheme.error) },
                            headlineContent = { Text(stringResource(R.string.profile_logout), color = MaterialTheme.colorScheme.error) },
                        )
                    }
                    item {
                        Text(stringResource(R.string.profile_version, BuildConfig.VERSION_NAME), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "servers" -> {
                    items(profiles, key = { it.id }) { profile ->
                        val active = profile.id == signedIn.profile.id
                        ListItem(
                            modifier = Modifier.clickable(enabled = !active) { viewModel.switchServer(profile.id) },
                            leadingContent = { Icon(if (active) Icons.Outlined.CheckCircle else Icons.Outlined.Dns, null) },
                            headlineContent = { Text(profile.name) },
                            supportingContent = { Text(profile.baseUrl) },
                            trailingContent = if (!profile.managed) {
                                { IconButton(onClick = { removeCandidate = profile }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.profile_remove_server))
                                } }
                            } else null,
                        )
                        HorizontalDivider()
                    }
                    if (viewModel.canAddServers) item {
                        ProfileMenuRow(Icons.Outlined.Add, stringResource(R.string.profile_add_server), viewModel::addServer)
                    }
                }
                "settings" -> {
                    item { SectionTitle(stringResource(R.string.profile_appearance)) }
                    item {
                        ListItem(
                            modifier = Modifier.clickable { showTheme = true },
                            leadingContent = { Icon(Icons.Outlined.Palette, null) },
                            headlineContent = { Text(stringResource(R.string.profile_theme)) },
                            supportingContent = { Text(stringResource(when (settings.themeMode) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            })) },
                        )
                        HorizontalDivider()
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) item {
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Palette, null) },
                            headlineContent = { Text(stringResource(R.string.profile_dynamic_color)) },
                            supportingContent = { Text(stringResource(R.string.profile_dynamic_color_body)) },
                            trailingContent = { Switch(checked = settings.dynamicColor, onCheckedChange = viewModel::setDynamicColor) },
                        )
                        HorizontalDivider()
                    }
                    if (!settings.dynamicColor) item {
                        ListItem(
                            modifier = Modifier.clickable { showAccent = true },
                            leadingContent = { Icon(Icons.Outlined.Palette, null, tint = accent?.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text(stringResource(R.string.profile_accent_color)) },
                            supportingContent = { Text(accent?.color ?: stringResource(R.string.profile_accent_default)) },
                        )
                        HorizontalDivider()
                    }
                    item {
                        ListItem(
                            modifier = Modifier.clickable(enabled = Build.VERSION.SDK_INT >= 33) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}")))
                                }
                            },
                            leadingContent = { Icon(Icons.Outlined.Settings, null) },
                            headlineContent = { Text(stringResource(R.string.profile_language)) },
                            supportingContent = { Text(androidx.compose.ui.platform.LocalConfiguration.current.locales[0].displayLanguage) },
                        )
                        HorizontalDivider()
                    }
                    item { SectionTitle(stringResource(R.string.profile_security)) }
                    item {
                        val forced = viewModel.appLockForced
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Security, null) },
                            headlineContent = { Text(stringResource(R.string.profile_app_lock)) },
                            supportingContent = { Text(stringResource(when {
                                forced -> R.string.profile_app_lock_forced
                                !biometricAvailable -> R.string.profile_app_lock_unavailable
                                else -> R.string.profile_app_lock_body
                            })) },
                            trailingContent = { Switch(
                                checked = forced || settings.appLock,
                                enabled = !forced && biometricAvailable,
                                onCheckedChange = viewModel::setAppLock,
                            ) },
                        )
                        HorizontalDivider()
                    }
                    item { ProfileMenuRow(Icons.Outlined.Notifications, stringResource(R.string.nav_notifications)) { navigator.open(NotificationsKey) } }
                }
                "sync" -> {
                    item {
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Sync, null) },
                            headlineContent = { Text(signedIn.profile.name) },
                            supportingContent = { Text(if (signedIn.offline) stringResource(R.string.server_disconnected) else signedIn.profile.baseUrl) },
                        )
                        TextButton(onClick = viewModel::sync, enabled = !syncBusy, modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(if (syncBusy) R.string.loading else R.string.profile_sync_now))
                        }
                    }
                }
                "security" -> {
                    item {
                        val forced = viewModel.appLockForced
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Security, null) },
                            headlineContent = { Text(stringResource(R.string.profile_app_lock)) },
                            supportingContent = { Text(stringResource(if (forced) R.string.profile_app_lock_forced else R.string.profile_app_lock_body)) },
                            trailingContent = { Switch(
                                checked = forced || settings.appLock,
                                enabled = !forced && biometricAvailable,
                                onCheckedChange = viewModel::setAppLock,
                            ) },
                        )
                    }
                }
            }
        }
    }

    if (showTheme) {
        AlertDialog(
            onDismissRequest = { showTheme = false },
            title = { Text(stringResource(R.string.profile_theme)) },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        TextButton(onClick = { viewModel.setTheme(mode); showTheme = false }) {
                            Text(stringResource(when (mode) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            }))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTheme = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    if (showAccent) {
        AlertDialog(
            onDismissRequest = { showAccent = false },
            title = { Text(stringResource(R.string.profile_accent_color)) },
            text = {
                androidx.compose.foundation.layout.Column {
                    OutlinedTextField(
                        value = accentDraft,
                        onValueChange = { accentDraft = it.take(7) },
                        label = { Text("#RRGGBB") },
                        singleLine = true,
                    )
                    accentError?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.saveAccent(accentDraft) { showAccent = false } },
                    enabled = !savingAccent && Regex("^#[0-9a-fA-F]{6}$").matches(accentDraft),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showAccent = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.profile_logout)) },
            text = { Text(stringResource(R.string.profile_logout_body)) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; viewModel.logout() }) { Text(stringResource(R.string.profile_logout)) } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    removeCandidate?.let { profile ->
        AlertDialog(
            onDismissRequest = { removeCandidate = null },
            title = { Text(stringResource(R.string.profile_remove_server)) },
            text = { Text(stringResource(R.string.profile_remove_server_body, profile.name)) },
            confirmButton = { TextButton(onClick = { removeCandidate = null; viewModel.removeServer(profile.id) }) { Text(stringResource(R.string.action_remove)) } },
            dismissButton = { TextButton(onClick = { removeCandidate = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
