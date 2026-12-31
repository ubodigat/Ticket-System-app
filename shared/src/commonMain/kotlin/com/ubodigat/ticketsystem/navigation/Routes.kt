package com.ubodigat.ticketsystem.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

// Navigation 3: typsichere, serialisierbare Ziele (ueberstehen Prozess-Neustart).

@Serializable data object HomeKey : NavKey
@Serializable data object TicketListKey : NavKey
@Serializable data class TicketDetailKey(val id: String) : NavKey
@Serializable data class EditTicketKey(val id: String) : NavKey
@Serializable data class CreateTicketKey(val deviceId: String? = null, val deviceLabel: String? = null) : NavKey
@Serializable data object DeviceListKey : NavKey
@Serializable data object InventoryAuditsKey : NavKey
@Serializable data class InventoryAuditKey(val id: String) : NavKey
@Serializable data class InventoryScanKey(val auditId: String) : NavKey
@Serializable data class DeviceDetailKey(val id: String) : NavKey
@Serializable data class DeviceMaintenanceKey(val deviceId: String) : NavKey
/** Geraet anlegen ([id] = null) oder bearbeiten; [code] = unbekannter Scan, der als Inventar-/Seriennummer vorbelegt wird. */
@Serializable data class EditDeviceKey(val id: String? = null, val code: String? = null) : NavKey
@Serializable data object ScannerKey : NavKey
/** Scanner im Auswahlmodus: gescanntes Geraet wird ins Formular "Ticket erstellen" uebernommen. */
@Serializable data object ScanDeviceForTicketKey : NavKey
@Serializable data object TodosKey : NavKey
@Serializable data object RecurringTodosKey : NavKey
@Serializable data class TodoDetailKey(val id: String) : NavKey
@Serializable data object TimerKey : NavKey
@Serializable data object TimeHistoryKey : NavKey
@Serializable data object NotificationsKey : NavKey
@Serializable data object ProfileKey : NavKey
@Serializable data object KnowledgeKey : NavKey

/**
 * Ohne Reflexion (iOS) muss jedes Ziel fuer das Speichern des Back-Stacks bekannt sein.
 * Neues Ziel = hier eintragen.
 */
val NavSavedStateConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(HomeKey::class)
            subclass(TicketListKey::class)
            subclass(TicketDetailKey::class)
            subclass(CreateTicketKey::class)
            subclass(EditTicketKey::class)
            subclass(EditDeviceKey::class)
            subclass(DeviceListKey::class)
            subclass(InventoryAuditsKey::class)
            subclass(InventoryAuditKey::class)
            subclass(InventoryScanKey::class)
            subclass(DeviceDetailKey::class)
            subclass(DeviceMaintenanceKey::class)
            subclass(ScannerKey::class)
            subclass(ScanDeviceForTicketKey::class)
            subclass(TodosKey::class)
            subclass(RecurringTodosKey::class)
            subclass(TodoDetailKey::class)
            subclass(TimerKey::class)
            subclass(TimeHistoryKey::class)
            subclass(NotificationsKey::class)
            subclass(ProfileKey::class)
            subclass(KnowledgeKey::class)
        }
    }
}

/** Von Bildschirmen genutzte Navigation – entkoppelt Screens vom Back-Stack. */
interface Navigator {
    fun open(key: NavKey)
    /** Ersetzt das oberste Ziel (z. B. Scanner -> Geraet). */
    fun replace(key: NavKey)
    fun back()
}
