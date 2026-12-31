package com.ubodigat.ticketsystem.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.datastore.AppSettings
import com.ubodigat.ticketsystem.core.designsystem.LocalShowMessage
import com.ubodigat.ticketsystem.core.designsystem.MessageState
import com.ubodigat.ticketsystem.core.designsystem.TicketTheme
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.data.PersonalAppearanceRepository
import com.ubodigat.ticketsystem.feature.auth.LoginScreen
import com.ubodigat.ticketsystem.feature.onboarding.AddServerScreen
import com.ubodigat.ticketsystem.navigation.AppShell
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Lock
import com.ubodigat.ticketsystem.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Gemeinsamer Einstieg der Oberflaeche fuer Android und iOS: Theme, Sitzungszustand, App-Sperre.
 * [onUnlock] startet die Geraete-Authentifizierung der Plattform (BiometricPrompt bzw. Face ID / Touch ID)
 * und ruft bei Erfolg [AppLock.unlock] auf.
 */
@Composable
fun App(onUnlock: () -> Unit) {
    val session = koinInject<SessionManager>()
    val preferences = koinInject<AppPreferences>()
    val appLock = koinInject<AppLock>()
    val appearance = koinInject<PersonalAppearanceRepository>()

    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val state by session.state.collectAsStateWithLifecycle()
    val locked by appLock.locked.collectAsStateWithLifecycle()
    val accountKey = (state as? SessionState.SignedIn)?.let { "${it.profile.id}:${it.user.id}" }
    val accountAccent by appearance.accent.collectAsStateWithLifecycle()
    LaunchedEffect(accountKey) {
        if (accountKey == null) appearance.clear() else appearance.refresh(accountKey)
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = remember(snackbar, scope) { { text -> scope.launch { snackbar.showSnackbar(text) } } }

    TicketTheme(
        themeMode = settings.themeMode,
        dynamicColor = settings.dynamicColor,
        accentColor = accountAccent?.takeIf { it.accountKey == accountKey }?.color,
    ) {
        CompositionLocalProvider(LocalShowMessage provides showMessage) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize()) {
                    when (val s = state) {
                        SessionState.Loading -> Loading()
                        SessionState.NoServer -> AddServerScreen()
                        is SessionState.SignedOut -> key(s.profile.id) { LoginScreen(s.profile, s.reason) }
                        is SessionState.SignedIn -> when (locked) {
                            null -> Loading()
                            true -> LockScreen(onUnlock)
                            false -> key(s.profile.id, s.user.id) { AppShell(s) }
                        }
                    }
                    // Ueber der Navigationsleiste, damit Bestaetigungen nach dem Schliessen von Dialogen sichtbar sind.
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
                }
            }
        }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    MessageState(
        icon = Icons.Outlined.Lock,
        title = stringResource(Res.string.lock_title),
        body = stringResource(Res.string.lock_body),
        action = { Button(onClick = onUnlock) { Text(stringResource(Res.string.lock_unlock)) } },
    )
}
