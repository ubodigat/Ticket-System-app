package com.ubodigat.ticketsystem

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.datastore.AppSettings
import com.ubodigat.ticketsystem.core.designsystem.MessageState
import com.ubodigat.ticketsystem.core.designsystem.TicketTheme
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.core.security.ManagedConfig
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.core.notification.TimerNotificationController
import com.ubodigat.ticketsystem.data.PersonalAppearanceRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.feature.auth.LoginScreen
import com.ubodigat.ticketsystem.feature.onboarding.AddServerScreen
import com.ubodigat.ticketsystem.navigation.AppShell
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var session: SessionManager
    @Inject lateinit var preferences: AppPreferences
    @Inject lateinit var managedConfig: ManagedConfig
    @Inject lateinit var appLock: AppLock
    @Inject lateinit var appearance: PersonalAppearanceRepository
    @Inject lateinit var work: WorkRepository
    @Inject lateinit var timerNotification: TimerNotificationController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // MDM-Vorgabe: keine Screenshots, keine Vorschau im App-Umschalter (Plan v2 §6).
        if (managedConfig.read().blockScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        setContent {
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) timerNotification.update(work.timer.value)
            }
            val timer by work.timer.collectAsStateWithLifecycle()
            LaunchedEffect(timer?.id) {
                if (timer?.stoppedAt == null && timer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val state by session.state.collectAsStateWithLifecycle()
            val locked by appLock.locked.collectAsStateWithLifecycle()
            val accountKey = (state as? SessionState.SignedIn)?.let { "${it.profile.id}:${it.user.id}" }
            val accountAccent by appearance.accent.collectAsStateWithLifecycle()
            LaunchedEffect(accountKey) {
                if (accountKey == null) appearance.clear() else appearance.refresh(accountKey)
            }
            TicketTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentColor = accountAccent?.takeIf { it.accountKey == accountKey }?.color,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when (val s = state) {
                        SessionState.Loading -> Loading()
                        SessionState.NoServer -> AddServerScreen()
                        is SessionState.SignedOut -> key(s.profile.id) { LoginScreen(s.profile, s.reason) }
                        is SessionState.SignedIn -> when (locked) {
                            null -> Loading()
                            true -> LockScreen(::authenticate)
                            false -> key(s.profile.id, s.user.id) { AppShell(s) }
                        }
                    }
                }
            }
        }
    }

    private fun authenticate() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = appLock.unlock()
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_prompt_title))
            .setSubtitle(getString(R.string.app_name))
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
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
        title = stringResource(R.string.lock_title),
        body = stringResource(R.string.lock_body),
        action = { Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) } },
    )
}
