package com.ubodigat.ticketsystem.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.platform.Connectivity
import com.ubodigat.ticketsystem.core.session.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Server erreichbar? Prueft bei Netzwechsel sofort und sonst alle 30 s (ohne Netz: sofort "getrennt"). */
class ServerConnectivityViewModel(
    connectivity: Connectivity,
    private val session: SessionManager,
) : ViewModel() {
    private val _disconnected = MutableStateFlow(false)
    val disconnected = _disconnected.asStateFlow()

    init {
        viewModelScope.launch {
            connectivity.isOnline().collect { online -> if (online) probe() else _disconnected.value = true }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                probe()
            }
        }
    }

    private fun probe() {
        viewModelScope.launch {
            val result = session.call { settings() }
            when {
                result.isSuccess -> _disconnected.value = false
                result.exceptionOrNull() is ApiError.Offline -> _disconnected.value = true
            }
        }
    }
}
