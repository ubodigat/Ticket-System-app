package com.ubodigat.ticketsystem.core.model

import com.ubodigat.ticketsystem.core.network.FlexBoolean
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Datenmodelle = Antworten der v2-API (Ticket-System-web, app/server/src/http/routes). Feldnamen 1:1 wie der Server.
// Unbekannte Felder werden ignoriert, damit neuere Serverversionen die App nicht brechen.

/** Ein eingerichteter Server. Jedes Profil hat eigene Cookies, eigenen Schluessel und eigenen Pin. */
@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    /** SHA-256 des Serverzertifikats (Hex mit ':'), nur bei selbst signierten Zertifikaten gesetzt. */
    val certPin: String? = null,
    val managed: Boolean = false,
)

enum class Role { USER, ADMIN, SUPERADMIN;
    val isStaff get() = this != USER
    companion object {
        fun from(value: String?) = when (value) {
            "superadmin" -> SUPERADMIN
            "admin" -> ADMIN
            else -> USER
        }
    }
}

@Serializable
data class AuthUser(
    val id: String,
    val username: String,
    val name: String? = null,
    val email: String? = null,
    val role: String = "user",
    @SerialName("location_ids") val locationIds: List<String> = emptyList(),
) {
    val roleEnum get() = Role.from(role)
    val displayName get() = name?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class PublicSettings(
    val companyName: String? = null,
    val portalName: String? = null,
    val defaultTheme: String? = null,
)

/**
 * Faehigkeiten des Servers (`GET /api/v2/server/info`, Server-Erweiterung S1). Aeltere Server kennen den Endpunkt
 * nicht; dann gilt [LEGACY] und die App nutzt nur die Grundfunktionen.
 */
@Serializable
data class ServerInfo(
    val version: String? = null,
    val apiLevel: Int = 0,
    val minAppVersion: String? = null,
    val features: List<String> = emptyList(),
) {
    fun supports(feature: String) = feature in features

    companion object {
        val LEGACY = ServerInfo()
        const val FEATURE_TIMER_PAUSE = "timer-pause"
        const val FEATURE_IDEMPOTENCY = "idempotency"
        const val FEATURE_MOBILE_SESSIONS = "mobile-sessions"
        const val FEATURE_PUSH = "push"
        const val FEATURE_TICKET_SCOPE = "ticket-scope"
    }
}

@Serializable
data class Modules(
    val sla: Boolean = true,
    val approvals: Boolean = true,
    val devices: Boolean = false,
    val satisfaction: Boolean = false,
    val announcements: Boolean = false,
    val secrets: Boolean = false,
)

@Serializable
data class ServerConfig(
    val modules: Modules = Modules(),
    val uploadLimitBytes: Long? = null,
    val timeTrackingConfig: JsonObject? = null,
    val companyBrandingConfig: JsonObject? = null,
    val avatarConfig: JsonObject? = null,
)

@Serializable
data class SettingsResponse(
    val companyName: String? = null,
    val portalName: String? = null,
    val config: ServerConfig = ServerConfig(),
)

@Serializable
data class AvatarDescriptor(val preset: Int? = null, val custom: Long? = null)

@Serializable
data class OwnProfile(val avatar: AvatarDescriptor = AvatarDescriptor())

@Serializable
data class OwnProfileResponse(val user: OwnProfile)

// --- Tickets ---

/** Status bleiben serverseitig deutsch (ARCHITECTURE.md "Sprachen"); uebersetzt wird nur die Anzeige. */
object TicketStatus {
    const val NEW = "Neu"
    const val IN_PROGRESS = "In Bearbeitung"
    const val WAITING_USER = "Warten auf Benutzer"
    const val WAITING_VENDOR = "Warten auf externen Dienstleister"
    const val WAITING_INTERNAL = "Warten auf interne Rückmeldung"
    const val CLOSED = "Geschlossen"
    val ALL = listOf(NEW, IN_PROGRESS, WAITING_USER, WAITING_VENDOR, WAITING_INTERNAL, CLOSED)
}

object TicketPriority {
    const val LOW = "Niedrig"
    const val NORMAL = "Normal"
    const val HIGH = "Hoch"
    const val CRITICAL = "Kritisch"
    val ALL = listOf(LOW, NORMAL, HIGH, CRITICAL)
}

@Serializable
data class TicketSummary(
    val id: String,
    @SerialName("ticket_number") val ticketNumber: String,
    val title: String = "",
    val status: String = TicketStatus.NEW,
    val priority: String = TicketPriority.NORMAL,
    val category: String? = null,
    val type: String = "ticket",
    @SerialName("created_by_user_id") val createdByUserId: String? = null,
    @SerialName("created_by_username") val createdByUsername: String? = null,
    @SerialName("assigned_to_user_id") val assignedToUserId: String? = null,
    @SerialName("assigned_to_username") val assignedToUsername: String? = null,
    @SerialName("sla_due_at") val slaDueAt: String? = null,
    @SerialName("custom_due_at") val customDueAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("last_message_role") val lastMessageRole: String? = null,
) {
    val dueAt get() = customDueAt ?: slaDueAt
}

@Serializable
data class TicketListResponse(val tickets: List<TicketSummary> = emptyList(), @SerialName("next_cursor") val nextCursor: String? = null)

@Serializable
data class TicketDetail(
    val id: String,
    @SerialName("ticket_number") val ticketNumber: String,
    val title: String = "",
    val description: String = "",
    val status: String = TicketStatus.NEW,
    val priority: String = TicketPriority.NORMAL,
    val category: String? = null,
    val type: String = "ticket",
    @SerialName("created_by_user_id") val createdByUserId: String? = null,
    @SerialName("created_by_username") val createdByUsername: String? = null,
    @SerialName("assigned_to_user_id") val assignedToUserId: String? = null,
    @SerialName("assigned_to_username") val assignedToUsername: String? = null,
    @SerialName("sla_due_at") val slaDueAt: String? = null,
    @SerialName("custom_due_at") val customDueAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("custom_fields") val customFields: JsonElement? = null,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
) {
    val dueAt get() = customDueAt ?: slaDueAt
}

@Serializable
data class TicketResponse(val ticket: TicketDetail)

@Serializable
data class TicketMessage(
    val id: String,
    @SerialName("sender_user_id") val senderUserId: String? = null,
    @SerialName("sender_username") val senderUsername: String = "",
    @SerialName("sender_name") val senderName: String = "",
    @SerialName("sender_role") val senderRole: String = "user",
    val content: String = "",
    @SerialName("has_attachments") @Serializable(with = FlexBoolean::class) val hasAttachments: Boolean = false,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class MessagesResponse(val messages: List<TicketMessage> = emptyList())

@Serializable
data class MessageResponse(val message: TicketMessage)

@Serializable
data class TicketNote(
    val id: String,
    @SerialName("author_username") val authorUsername: String = "",
    @SerialName("author_name") val authorName: String? = null,
    val stream: String = "admin-chat",
    @SerialName("note_type") val noteType: String = "",
    val content: String = "",
    @SerialName("is_pinned") @Serializable(with = FlexBoolean::class) val isPinned: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class NotesResponse(val notes: List<TicketNote> = emptyList())

@Serializable
data class NoteResponse(val note: TicketNote)

@Serializable
data class Attachment(
    val id: String,
    val filename: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class AttachmentsResponse(val attachments: List<Attachment> = emptyList())

/** Zusatzfeld einer Kategorie (domain/customFields.ts). Pflicht und Auswahl prueft verbindlich der Server. */
@Serializable
data class CustomFieldDefinition(
    val id: String,
    val label: String = "",
    val type: String = "text",
    val required: Boolean = false,
    val options: List<String> = emptyList(),
)

@Serializable
data class Category(
    val id: String,
    val name: String,
    @Serializable(with = FlexBoolean::class) val archived: Boolean = false,
    @SerialName("show_in_portal") @Serializable(with = FlexBoolean::class) val showInPortal: Boolean = true,
    @SerialName("custom_fields") val customFields: List<CustomFieldDefinition> = emptyList(),
)

@Serializable
data class CategoriesResponse(val categories: List<Category> = emptyList())

// --- Geraete (Modul "devices", nur Admin-Konten) ---

@Serializable
data class Device(
    val id: String,
    @SerialName("inventory_number") val inventoryNumber: String,
    val name: String = "",
    val manufacturer: String? = null,
    val model: String? = null,
    @SerialName("serial_number") val serialNumber: String? = null,
    val status: String = "",
    @SerialName("asset_condition") val assetCondition: String? = null,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("location_detail") val locationDetail: String? = null,
    @SerialName("assigned_user_id") val assignedUserId: String? = null,
    @SerialName("cost_center") val costCenter: String? = null,
    @SerialName("warranty_until") val warrantyUntil: String? = null,
    @SerialName("purchase_date") val purchaseDate: String? = null,
    val notes: String? = null,
    @SerialName("archived_at") val archivedAt: String? = null,
    @SerialName("open_ticket_count") val openTicketCount: Int = 0,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("barcode") val barcode: String? = null,
) {
    val subtitle get() = listOfNotNull(manufacturer, model).joinToString(" ").ifBlank { null }
}

@Serializable
data class DeviceListResponse(val devices: List<Device> = emptyList(), val total: Int = 0)

@Serializable
data class DeviceResponse(val device: Device)

@Serializable
data class DeviceTicket(
    val id: String,
    @SerialName("ticket_number") val ticketNumber: String,
    val title: String = "",
    val status: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("archived_at") val archivedAt: String? = null,
) {
    val isOpen get() = status != TicketStatus.CLOSED && archivedAt == null
}

@Serializable
data class DeviceTicketsResponse(val tickets: List<DeviceTicket> = emptyList())

@Serializable
data class MyDevice(
    val id: String,
    @SerialName("inventory_number") val inventoryNumber: String,
    val name: String = "",
)

@Serializable
data class MyDevicesResponse(val devices: List<MyDevice> = emptyList())

@Serializable
data class Location(
    val id: String,
    val name: String = "",
    @SerialName("parent_id") val parentId: String? = null,
    @Serializable(with = FlexBoolean::class) val archived: Boolean = false,
    /** Person gehoert diesem Standort an (Pflichtauswahl beim Ticket, wenn mehrere). */
    @Serializable(with = FlexBoolean::class) val assigned: Boolean = false,
)

@Serializable
data class LocationsResponse(val locations: List<Location> = emptyList())

@Serializable
data class KnowledgeArticle(val id: String, val title: String, val content: String = "", val category: String? = null)

@Serializable
data class KnowledgeArticlesResponse(val articles: List<KnowledgeArticle> = emptyList())

// --- Aufgaben, Zeiterfassung, Benachrichtigungen ---

@Serializable
data class Todo(
    val id: String,
    val kind: String = "personal",
    val content: String = "",
    @Serializable(with = FlexBoolean::class) val done: Boolean = false,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("ticket_id") val ticketId: String? = null,
    @SerialName("ticket_number") val ticketNumber: String? = null,
    @SerialName("ticket_title") val ticketTitle: String? = null,
    @SerialName("assignee_username") val assigneeUsername: String? = null,
    @SerialName("assignee_user_id") val assigneeUserId: String? = null,
    @SerialName("created_by_user_id") val createdByUserId: String? = null,
)

@Serializable
data class TodosResponse(val todos: List<Todo> = emptyList())

@Serializable
data class WorkTimer(
    val id: String,
    @SerialName("ticket_id") val ticketId: String? = null,
    @SerialName("todo_id") val todoId: String? = null,
    @SerialName("started_at") val startedAt: String,
    @SerialName("stopped_at") val stoppedAt: String? = null,
    /** Server-Erweiterung S3: laufende Pause seit (null = keine Pause). */
    @SerialName("paused_at") val pausedAt: String? = null,
    /** Server-Erweiterung S3: Summe abgeschlossener Pausen in Millisekunden. */
    @SerialName("paused_ms") val pausedMs: Long = 0,
) {
    val isPaused get() = pausedAt != null && stoppedAt == null
}

@Serializable
data class WorkTimerResponse(val timer: WorkTimer? = null)

@Serializable
data class WorkTimeEntry(
    val id: String,
    val kind: String,
    @SerialName("ticket_id") val ticketId: String? = null,
    @SerialName("todo_id") val todoId: String? = null,
    @SerialName("ticket_number") val ticketNumber: String? = null,
    val minutes: Int,
    val activity: String = "",
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class WorkTimeEntriesResponse(val entries: List<WorkTimeEntry> = emptyList())

@Serializable
data class DailyMinutes(val day: String, val minutes: Int)

@Serializable
data class WorkTimeSummary(
    val month: String,
    @SerialName("month_minutes") val monthMinutes: Int = 0,
    @SerialName("today_minutes") val todayMinutes: Int = 0,
    @SerialName("week_minutes") val weekMinutes: Int = 0,
    @SerialName("daily_minutes") val dailyMinutes: List<DailyMinutes> = emptyList(),
)

@Serializable
data class AppNotification(
    val id: String,
    val type: String = "",
    @SerialName("ticket_id") val ticketId: String? = null,
    @SerialName("ticket_number") val ticketNumber: String? = null,
    val message: String? = null,
    @SerialName("is_read") @Serializable(with = FlexBoolean::class) val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class NotificationsResponse(val notifications: List<AppNotification> = emptyList())
