package com.ubodigat.ticketsystem.navigation

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ServerConnectivityViewModel @Inject constructor(
    @param:ApplicationContext context: Context,
    private val session: SessionManager,
) : ViewModel() {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val _disconnected = MutableStateFlow(false)
    val disconnected = _disconnected.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            if (connectivity.activeNetwork == null) _disconnected.value = true
            else probe()
        }

        override fun onAvailable(network: Network) = probe()
    }

    init {
        connectivity.registerDefaultNetworkCallback(callback)
        viewModelScope.launch {
            while (true) {
                probe()
                delay(30_000)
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

    override fun onCleared() {
        connectivity.unregisterNetworkCallback(callback)
        super.onCleared()
    }
}
