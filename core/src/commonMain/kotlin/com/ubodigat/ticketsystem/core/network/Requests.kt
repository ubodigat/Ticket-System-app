package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.AuthUser
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Anfrage-/Antwortobjekte, die nur der API-Client braucht. Feldnamen exakt wie die zod-Schemas des Servers.

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class LoginResponse(
    val success: Boolean = false,
    val user: AuthUser? = null,
    val mfaRequired: Boolean = false,
    val advancedMfa: Boolean = false,
    val mfaToken: String? = null,
)

@Serializable
data class MfaVerifyRequest(val mfaToken: String, val code: String)

@Serializable
data class MfaFlowRequest(val token: String)

@Serializable
data class MfaCodeRequest(val token: String, val code: String)

@Serializable
data class MfaStatus(
    val hasTotp: Boolean = false,
    val hasPasskey: Boolean = false,
    val satisfied: Boolean = false,
    val enrollmentRequired: Boolean = false,
    val forceTotp: Boolean = false,
)

@Serializable
data class MeResponse(val user: AuthUser)

@Serializable
data class CreateTicketRequest(
    val title: String,
    val description: String,
    val priority: String,
    val category: String? = null,
    @SerialName("custom_fields") val customFields: Map<String, String>? = null,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("on_behalf_of_user_id") val onBehalfOfUserId: String? = null,
)

@Serializable
data class UserDirectoryResponse(val users: List<AuthUser> = emptyList())

@Serializable
data class PersonalPreferencesResponse(val preferences: PersonalPreferences = PersonalPreferences())

@Serializable
data class PersonalPreferences(val accentColor: String? = null)

@Serializable
data class AccentColorPatch(val accentColor: String)

@Serializable
data class SendMessageRequest(
    val content: String,
    @SerialName("has_attachments") val hasAttachments: Boolean? = null,
)

@Serializable
data class AddNoteRequest(
    val content: String,
    val stream: String = "admin-chat",
    @SerialName("note_type") val noteType: String = "Notiz",
)

@Serializable
data class StartUploadRequest(
    @SerialName("ticket_id") val ticketId: String,
    @SerialName("message_id") val messageId: String? = null,
    val filename: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("size_bytes") val sizeBytes: Long,
)

@Serializable
data class StartUploadResponse(val id: String, @SerialName("chunk_bytes") val chunkBytes: Int)

/** Teilaufgabe eines Tickets (routes/tickets/work.ts createTodoSchema). */
@Serializable
data class CreateTicketTodoRequest(
    val content: String,
    @SerialName("assignee_user_id") val assigneeUserId: String? = null,
)

/** Persoenliche Aufgabe (routes/todos.ts createAdminTodoSchema); due_at als ISO-Zeitpunkt. */
@Serializable
data class CreateTodoRequest(
    val content: String,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("recipient_ids") val recipientIds: List<String> = emptyList(),
)

/** Manuelle Zeitbuchung (routes/tickets/work.ts): 1..1440 Minuten, Notiz bis 512 Zeichen. */
@Serializable
data class AddTimeEntryRequest(
    val minutes: Int,
    val note: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
)

@Serializable
data class CreateRecurringTodoRequest(
    val content: String,
    @SerialName("recipient_ids") val recipientIds: List<String> = emptyList(),
    @SerialName("interval_unit") val intervalUnit: String,
    @SerialName("interval_count") val intervalCount: Int,
    @SerialName("next_run_at") val nextRunAt: String,
    @SerialName("due_after_hours") val dueAfterHours: Int? = null,
)

@Serializable
data class CreatedResponse(val id: String)

@Serializable
data class StartTimerRequest(val ticketId: String? = null, val todoId: String? = null)

@Serializable
data class CompleteTimerRequest(
    val activity: String,
    val minutes: Int? = null,
    val solution: String? = null,
    @SerialName("solution_type") val solutionType: String? = null,
    @SerialName("solution_final") val solutionFinal: Boolean? = null,
)
