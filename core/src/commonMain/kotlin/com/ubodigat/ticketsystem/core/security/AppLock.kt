package com.ubodigat.ticketsystem.core.security

import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.platform.ManagedConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * App-Sperre: Nach Kaltstart und nach mehr als [grace] im Hintergrund muss sich die Person mit Biometrie bzw.
 * Geraete-PIN (Android) oder Face ID / Code (iOS) entsperren. Die Kulanzzeit verhindert eine Sperre nach Fotoauswahl
 * oder Kamera-Dialog. MDM kann die Sperre erzwingen (require_app_lock).
 *
 * Die Plattform meldet Vorder-/Hintergrund ueber [onForeground]/[onBackground]
 * (Android: ProcessLifecycleOwner, iOS: scenePhase).
 */
class AppLock(
    preferences: AppPreferences,
    private val managedConfig: ManagedConfig,
    private val grace: Duration = 60.seconds,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    /** null = Einstellung noch nicht gelesen. */
    private val _locked = MutableStateFlow<Boolean?>(null)
    val locked: StateFlow<Boolean?> = _locked.asStateFlow()

    @Volatile private var enabled = false
    @Volatile private var backgroundSince: TimeMark? = null

    init {
        scope.launch {
            preferences.settings.collect { settings ->
                val wasKnown = _locked.value != null
                enabled = settings.appLock || managedConfig.read().requireAppLock
                when {
                    !enabled -> _locked.value = false
                    // Beim Kaltstart gesperrt beginnen; spaeteres Einschalten sperrt nicht sofort.
                    !wasKnown -> _locked.value = true
                }
            }
        }
    }

    fun onBackground() {
        backgroundSince = timeSource.markNow()
    }

    fun onForeground() {
        val since = backgroundSince
        if (enabled && since != null && since.elapsedNow() > grace) _locked.value = true
        backgroundSince = null
    }

    fun unlock() {
        _locked.value = false
    }
}
