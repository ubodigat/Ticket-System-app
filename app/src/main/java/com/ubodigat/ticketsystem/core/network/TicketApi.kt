package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.AttachmentsResponse
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.CategoriesResponse
import com.ubodigat.ticketsystem.core.model.DeviceListResponse
import com.ubodigat.ticketsystem.core.model.DeviceResponse
import com.ubodigat.ticketsystem.core.model.DeviceTicketsResponse
import com.ubodigat.ticketsystem.core.model.LocationsResponse
import com.ubodigat.ticketsystem.core.model.KnowledgeArticlesResponse
import com.ubodigat.ticketsystem.core.model.MessageResponse
import com.ubodigat.ticketsystem.core.model.MessagesResponse
import com.ubodigat.ticketsystem.core.model.MyDevicesResponse
import com.ubodigat.ticketsystem.core.model.NoteResponse
import com.ubodigat.ticketsystem.core.model.NotesResponse
import com.ubodigat.ticketsystem.core.model.NotificationsResponse
import com.ubodigat.ticketsystem.core.model.PublicSettings
import com.ubodigat.ticketsystem.core.model.OwnProfileResponse
import com.ubodigat.ticketsystem.core.model.SettingsResponse
import com.ubodigat.ticketsystem.core.model.TicketListResponse
import com.ubodigat.ticketsystem.core.model.TicketResponse
import com.ubodigat.ticketsystem.core.model.TodosResponse
import com.ubodigat.ticketsystem.core.model.WorkTimeEntriesResponse
import com.ubodigat.ticketsystem.core.model.WorkTimeSummary
import com.ubodigat.ticketsystem.core.model.WorkTimerResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import okhttp3.ResponseBody

/**
 * Vertrag mit Ticket-System-web. Jeder Endpunkt ist im Server-Quellcode nachgesehen (Plan v2 §2.1).
 * Login laeuft noch ueber /api/v1, alles andere ueber /api/v2.
 */
interface TicketApi {

    // --- Anmeldung (routes/auth.ts, routes/passkeys.ts) ---

    @GET("api/v1/public-settings")
    suspend fun publicSettings(): PublicSettings

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    /** Einfacher TOTP-Ablauf (Konto mit TOTP, ohne erweiterte MFA-Richtlinie). */
    @POST("api/v1/auth/mfa-verify")
    suspend fun mfaVerify(@Body body: MfaVerifyRequest): LoginResponse

    /** Erweiterter Ablauf: status -> totp -> finish. */
    @POST("api/v2/mfa/login/status")
    suspend fun mfaStatus(@Body body: MfaFlowRequest): MfaStatus

    @POST("api/v2/mfa/login/totp")
    suspend fun mfaTotp(@Body body: MfaCodeRequest): JsonObject

    @POST("api/v2/mfa/login/finish")
    suspend fun mfaFinish(@Body body: MfaFlowRequest): LoginResponse

    @POST("api/v1/auth/logout")
    suspend fun logout(): JsonObject

    @GET("api/v1/auth/me")
    suspend fun me(): MeResponse

    @GET("api/v2/settings")
    suspend fun settings(): SettingsResponse

    @GET("api/v2/users/me")
    suspend fun ownProfile(): OwnProfileResponse

    @GET("api/v2/kb/articles")
    suspend fun knowledgeArticles(): KnowledgeArticlesResponse

    @GET("api/v2/users/{id}/avatar")
    suspend fun customAvatar(@Path("id") id: String): ResponseBody

    @GET("picture/avatars/avatar-{preset}.png")
    suspend fun presetAvatar(@Path("preset") preset: Int): ResponseBody

    /** Firmenlogo (Systemeinstellungen > Unternehmen), PNG/JPEG; 404 wenn keines hinterlegt ist. v = logoUploadId. */
    @Streaming
    @GET("api/v2/branding/logo")
    suspend fun companyLogo(@Query("v") version: String): ResponseBody

    // --- Tickets (routes/tickets/*) ---

    @GET("api/v2/tickets")
    suspend fun tickets(
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null,
        @Query("status") status: String? = null,
        @Query("q") query: String? = null,
        @Query("scope") scope: String? = null,
    ): TicketListResponse

    @GET("api/v2/tickets/{id}")
    suspend fun ticket(@Path("id") id: String): TicketResponse

    @POST("api/v2/tickets")
    suspend fun createTicket(@Body body: CreateTicketRequest): TicketResponse

    @PATCH("api/v2/tickets/{id}")
    suspend fun updateTicket(@Path("id") id: String, @Body body: JsonObject): TicketResponse

    @GET("api/v2/tickets/{id}/messages")
    suspend fun messages(@Path("id") id: String): MessagesResponse

    @POST("api/v2/tickets/{id}/messages")
    suspend fun sendMessage(@Path("id") id: String, @Body body: SendMessageRequest): MessageResponse

    @GET("api/v2/tickets/{id}/notes")
    suspend fun notes(@Path("id") id: String): NotesResponse

    @POST("api/v2/tickets/{id}/notes")
    suspend fun addNote(@Path("id") id: String, @Body body: AddNoteRequest): NoteResponse

    @GET("api/v2/tickets/{id}/attachments")
    suspend fun attachments(@Path("id") id: String): AttachmentsResponse

    @GET("api/v2/tickets/{id}/todos")
    suspend fun ticketTodos(@Path("id") id: String): TodosResponse

    @PATCH("api/v2/tickets/{id}/todos/{todoId}")
    suspend fun updateTicketTodo(@Path("id") id: String, @Path("todoId") todoId: String, @Body body: JsonObject): JsonElement

    @GET("api/v2/categories")
    suspend fun categories(): CategoriesResponse

    @GET("api/v2/locations")
    suspend fun locations(): LocationsResponse

    @GET("api/v2/users/directory")
    suspend fun userDirectory(): UserDirectoryResponse

    @GET("api/v2/users/me/preferences")
    suspend fun personalPreferences(): PersonalPreferencesResponse

    @PATCH("api/v2/users/me/preferences")
    suspend fun updatePersonalPreferences(@Body body: AccentColorPatch): JsonObject

    // --- Uploads in Teilstuecken (routes/uploads.ts) ---

    @POST("api/v2/uploads")
    suspend fun startUpload(@Body body: StartUploadRequest): StartUploadResponse

    @PUT("api/v2/uploads/{id}/chunks/{part}")
    suspend fun uploadChunk(@Path("id") id: String, @Path("part") part: Int, @Body chunk: RequestBody): JsonObject

    @POST("api/v2/uploads/{id}/complete")
    suspend fun completeUpload(@Path("id") id: String): JsonObject

    // --- Geraete (routes/assets/*, nur Admin + Modul "devices") ---

    @GET("api/v2/devices")
    suspend fun devices(
        @Query("q") query: String? = null,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 50,
    ): DeviceListResponse

    @GET("api/v2/devices/{id}")
    suspend fun device(@Path("id") id: String): DeviceResponse

    @GET("api/v2/devices/lookup")
    suspend fun lookupDevice(@Query("code") code: String): DeviceResponse

    @GET("api/v2/devices/{id}/tickets")
    suspend fun deviceTickets(@Path("id") id: String): DeviceTicketsResponse

    @GET("api/v2/devices/mine")
    suspend fun myDevices(): MyDevicesResponse

    // --- Aufgaben und Zeiterfassung (nur Admin-Konten) ---

    @GET("api/v2/todos")
    suspend fun todos(): TodosResponse

    @POST("api/v2/todos")
    suspend fun createTodo(@Body body: CreateTodoRequest): JsonObject

    @PATCH("api/v2/todos/{id}")
    suspend fun updateTodo(@Path("id") id: String, @Body body: JsonObject): JsonElement

    @GET("api/v2/work-time-entries")
    suspend fun recentWorkTimeEntries(): WorkTimeEntriesResponse

    @GET("api/v2/work-time-summary")
    suspend fun workTimeSummary(@Query("month") month: String): WorkTimeSummary

    @GET("api/v2/work-timer")
    suspend fun workTimer(): WorkTimerResponse

    @POST("api/v2/work-timer")
    suspend fun startTimer(@Body body: StartTimerRequest): WorkTimerResponse

    @POST("api/v2/work-timer/{id}/stop")
    suspend fun stopTimer(@Path("id") id: String): WorkTimerResponse

    @POST("api/v2/work-timer/{id}/complete")
    suspend fun completeTimer(@Path("id") id: String, @Body body: CompleteTimerRequest): JsonElement

    // --- Benachrichtigungen ---

    @GET("api/v2/notifications")
    suspend fun notifications(): NotificationsResponse

    @POST("api/v2/notifications/{id}/read")
    suspend fun markRead(@Path("id") id: String): JsonObject

    @POST("api/v2/notifications/read-all")
    suspend fun markAllRead(): JsonObject
}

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

@Serializable
data class CreateTodoRequest(val content: String)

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
