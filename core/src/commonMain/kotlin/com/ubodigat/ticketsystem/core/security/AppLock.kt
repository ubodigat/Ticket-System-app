package com.ubodigat.ticketsystem.core.security

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-Sperre (Plan v2 §5): Nach Kaltstart und nach mehr als [GRACE_MS] im Hintergrund muss sich die Person mit
 * Biometrie oder Geraete-PIN entsperren. Die Kulanzzeit verhindert eine Sperre nach Fotoauswahl oder Kamera-Dialog.
 * MDM kann die Sperre erzwingen (require_app_lock).
 */
@Singleton
class AppLock @Inject constructor(
    preferences: AppPreferences,
    private val managedConfig: ManagedConfig,
) : DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** null = Einstellung noch nicht gelesen. */
    private val _locked = MutableStateFlow<Boolean?>(null)
    val locked: StateFlow<Boolean?> = _locked.asStateFlow()

    @Volatile private var enabled = false
    private var backgroundSince = 0L

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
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

    override fun onStop(owner: LifecycleOwner) {
        backgroundSince = SystemClock.elapsedRealtime()
    }

    override fun onStart(owner: LifecycleOwner) {
        if (enabled && backgroundSince > 0 && SystemClock.elapsedRealtime() - backgroundSince > GRACE_MS) {
            _locked.value = true
        }
        backgroundSince = 0
    }

    fun unlock() {
        _locked.value = false
    }

    private companion object {
        const val GRACE_MS = 60_000L
    }
}
