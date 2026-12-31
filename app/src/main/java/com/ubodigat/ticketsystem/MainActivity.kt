package com.ubodigat.ticketsystem

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.datastore.AppSettings
import com.ubodigat.ticketsystem.core.datastore.ThemeMode
import com.ubodigat.ticketsystem.core.platform.ManagedConfig
import com.ubodigat.ticketsystem.core.platform.TimerNotifier
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.data.WorkRepository
import com.ubodigat.ticketsystem.shared.App
import org.koin.android.ext.android.inject

/** Android-Huelle: Oberflaeche aus :shared, dazu Biometrie, Bildschirmschutz und Benachrichtigungsberechtigung. */
class MainActivity : FragmentActivity() {
    private val managedConfig: ManagedConfig by inject()
    private val appLock: AppLock by inject()
    private val work: WorkRepository by inject()
    private val timerNotification: TimerNotifier by inject()
    private val preferences: AppPreferences by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // MDM-Vorgabe: keine Screenshots, keine Vorschau im App-Umschalter (Plan v2 §6).
        if (managedConfig.read().blockScreenshots) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        setContent {
            // Symbole der Systemleisten nach dem Design der App richten, nicht nur nach dem System: Bei "Dunkel"
            // in der App und hellem System waeren Uhrzeit und Akku sonst dunkel auf dunklem Grund.
            val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val systemDark = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(DARK_NAV_SCRIM)
                    else SystemBarStyle.light(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM),
                )
            }
            // Laufende Zeiterfassung als Benachrichtigung: Berechtigung erst anfragen, wenn ein Timer laeuft.
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) timerNotification.update(work.timer.value)
            }
            val timer by work.timer.collectAsStateWithLifecycle()
            LaunchedEffect(timer?.id) {
                if (timer?.stoppedAt == null && timer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            App(onUnlock = ::authenticate)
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

    private companion object {
        // Wie die Standard-Abdunklung von enableEdgeToEdge() fuer die 3-Tasten-Navigation.
        val LIGHT_NAV_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_NAV_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
