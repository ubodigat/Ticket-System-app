package com.ubodigat.ticketsystem.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

// Navigation 3: typsichere, serialisierbare Ziele (ueberstehen Prozess-Neustart).

@Serializable data object HomeKey : NavKey
@Serializable data object TicketListKey : NavKey
@Serializable data class TicketDetailKey(val id: String) : NavKey
@Serializable data class CreateTicketKey(val deviceId: String? = null, val deviceLabel: String? = null) : NavKey
@Serializable data object DeviceListKey : NavKey
@Serializable data class DeviceDetailKey(val id: String) : NavKey
@Serializable data object ScannerKey : NavKey
/** Scanner im Auswahlmodus: gescanntes Geraet wird ins Formular "Ticket erstellen" uebernommen. */
@Serializable data object ScanDeviceForTicketKey : NavKey
@Serializable data object TodosKey : NavKey
@Serializable data class TodoDetailKey(val id: String) : NavKey
@Serializable data object TimerKey : NavKey
@Serializable data object TimeHistoryKey : NavKey
@Serializable data object NotificationsKey : NavKey
@Serializable data object ProfileKey : NavKey
@Serializable data object KnowledgeKey : NavKey

/** Von Bildschirmen genutzte Navigation – entkoppelt Screens vom Back-Stack. */
interface Navigator {
    fun open(key: NavKey)
    /** Ersetzt das oberste Ziel (z. B. Scanner -> Geraet). */
    fun replace(key: NavKey)
    fun back()
}
