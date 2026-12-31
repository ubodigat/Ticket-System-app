package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.AssetCategoriesResponse
import com.ubodigat.ticketsystem.core.model.AttachmentsResponse
import com.ubodigat.ticketsystem.core.model.CategoriesResponse
import com.ubodigat.ticketsystem.core.model.DeviceListResponse
import com.ubodigat.ticketsystem.core.model.DeviceResponse
import com.ubodigat.ticketsystem.core.model.DeviceSaved
import com.ubodigat.ticketsystem.core.model.DeviceTicketsResponse
import com.ubodigat.ticketsystem.core.model.InventoryAuditsResponse
import com.ubodigat.ticketsystem.core.model.InventoryAuditDetailResponse
import com.ubodigat.ticketsystem.core.model.InventoryAuditCreated
import com.ubodigat.ticketsystem.core.model.InventoryScanResponse
import com.ubodigat.ticketsystem.core.model.InventoryCloseResponse
import com.ubodigat.ticketsystem.core.model.DeviceMaintenanceResponse
import com.ubodigat.ticketsystem.core.model.MaintenanceSaved
import com.ubodigat.ticketsystem.core.model.KnowledgeArticlesResponse
import com.ubodigat.ticketsystem.core.model.LocationsResponse
import com.ubodigat.ticketsystem.core.model.MessageResponse
import com.ubodigat.ticketsystem.core.model.MessagesResponse
import com.ubodigat.ticketsystem.core.model.MyDevicesResponse
import com.ubodigat.ticketsystem.core.model.NoteResponse
import com.ubodigat.ticketsystem.core.model.NotesResponse
import com.ubodigat.ticketsystem.core.model.NotificationsResponse
import com.ubodigat.ticketsystem.core.model.OwnProfileResponse
import com.ubodigat.ticketsystem.core.model.PublicSettings
import com.ubodigat.ticketsystem.core.model.RecurringTodoRulesResponse
import com.ubodigat.ticketsystem.core.model.ServerInfo
import com.ubodigat.ticketsystem.core.model.SettingsResponse
import com.ubodigat.ticketsystem.core.model.TicketListResponse
import com.ubodigat.ticketsystem.core.model.TicketResponse
import com.ubodigat.ticketsystem.core.model.TicketTimeEntriesResponse
import com.ubodigat.ticketsystem.core.model.TodosResponse
import com.ubodigat.ticketsystem.core.model.WorkTimeEntriesResponse
import com.ubodigat.ticketsystem.core.model.WorkTimeSummary
import com.ubodigat.ticketsystem.core.model.WorkTimerResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Vertrag mit Ticket-System-web. Jeder Endpunkt ist im Server-Quellcode nachgesehen (app/server/src/http/routes).
 * Login laeuft noch ueber /api/v1, alles andere ueber /api/v2. Fehlerantworten werden im [HttpClient] zentral in
 * [ApiError] umgewandelt (siehe [createHttpClient]); hier stehen nur Pfade und Datentypen.
 */
class TicketApi(private val client: HttpClient, baseUrl: String) {
    private val base = baseUrl.trimEnd('/') + "/"

    private fun url(path: String) = base + path
    private fun seg(value: String) = value.encodeURLPathPart()

    private suspend inline fun <reified T> getJson(path: String, block: HttpRequestBuilder.() -> Unit = {}): T =
        client.get(url(path), block).body()

    private suspend inline fun <reified B : Any, reified T> postJson(
        path: String,
        body: B,
        idempotencyKey: String? = null,
        ifMatch: String? = null,
    ): T =
        client.post(url(path)) {
            contentType(ContentType.Application.Json)
            idempotencyKey?.let { header(IDEMPOTENCY_HEADER, it) }
            ifMatch?.let { header(HttpHeaders.IfMatch, it) }
            setBody(body)
        }.body()

    private suspend inline fun <reified T> postEmpty(path: String, idempotencyKey: String? = null, ifMatch: String? = null): T =
        client.post(url(path)) {
            idempotencyKey?.let { header(IDEMPOTENCY_HEADER, it) }
            ifMatch?.let { header(HttpHeaders.IfMatch, it) }
        }.body()

    private suspend inline fun <reified B : Any, reified T> patchJson(path: String, body: B): T =
        client.patch(url(path)) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()

    // --- Server und Anmeldung (routes/auth.ts, routes/mfa*.ts) ---

    suspend fun publicSettings(): PublicSettings = getJson("api/v1/public-settings")

    /** Server-Erweiterung S1; aeltere Server antworten mit 404 -> [ServerInfo.LEGACY]. */
    suspend fun serverInfo(): ServerInfo = getJson("api/app-info")

    suspend fun login(body: LoginRequest): LoginResponse = postJson("api/v1/auth/login", body)

    /** Einfacher TOTP-Ablauf (Konto mit TOTP, ohne erweiterte MFA-Richtlinie). */
    suspend fun mfaVerify(body: MfaVerifyRequest): LoginResponse = postJson("api/v1/auth/mfa-verify", body)

    /** Erweiterter Ablauf: status -> totp -> finish. */
    suspend fun mfaStatus(body: MfaFlowRequest): MfaStatus = postJson("api/v2/mfa/login/status", body)
    suspend fun mfaTotp(body: MfaCodeRequest): JsonObject = postJson("api/v2/mfa/login/totp", body)
    suspend fun mfaFinish(body: MfaFlowRequest): LoginResponse = postJson("api/v2/mfa/login/finish", body)

    suspend fun logout(): JsonObject = postEmpty("api/v1/auth/logout")
    suspend fun me(): MeResponse = getJson("api/v1/auth/me")
    suspend fun settings(): SettingsResponse = getJson("api/v2/settings")
    suspend fun ownProfile(): OwnProfileResponse = getJson("api/v2/users/me")
    suspend fun knowledgeArticles(): KnowledgeArticlesResponse = getJson("api/v2/kb/articles")

    suspend fun customAvatar(id: String, maxBytes: Long): ByteArray = download("api/v2/users/${seg(id)}/avatar", maxBytes)
    suspend fun presetAvatar(preset: Int, maxBytes: Long): ByteArray = download("picture/avatars/avatar-$preset.png", maxBytes)

    /** Firmenlogo (Systemeinstellungen > Unternehmen), PNG/JPEG; 404 wenn keines hinterlegt ist. v = logoUploadId. */
    suspend fun <T> companyLogo(version: String, maxBytes: Long, consume: suspend (ByteReadChannel) -> T): T =
        stream("api/v2/branding/logo", maxBytes, { parameter("v", version) }, consume)

    // --- Tickets (routes/tickets/*) ---

    suspend fun tickets(
        limit: Int = 50,
        cursor: String? = null,
        status: String? = null,
        query: String? = null,
        scope: String? = null,
        priority: String? = null,
        category: String? = null,
        locationId: String? = null,
    ): TicketListResponse = getJson("api/v2/tickets") {
        parameter("limit", limit)
        parameter("cursor", cursor)
        parameter("status", status)
        parameter("q", query)
        parameter("scope", scope)
        parameter("priority", priority)
        parameter("category", category)
        parameter("location_id", locationId)
    }

    suspend fun ticket(id: String): TicketResponse = getJson("api/v2/tickets/${seg(id)}")

    suspend fun createTicket(body: CreateTicketRequest, idempotencyKey: String? = null): TicketResponse =
        postJson("api/v2/tickets", body, idempotencyKey)

    suspend fun updateTicket(id: String, body: JsonObject): TicketResponse = patchJson("api/v2/tickets/${seg(id)}", body)

    suspend fun messages(id: String): MessagesResponse = getJson("api/v2/tickets/${seg(id)}/messages")

    suspend fun sendMessage(id: String, body: SendMessageRequest, idempotencyKey: String? = null): MessageResponse =
        postJson("api/v2/tickets/${seg(id)}/messages", body, idempotencyKey)

    suspend fun notes(id: String): NotesResponse = getJson("api/v2/tickets/${seg(id)}/notes")

    suspend fun addNote(id: String, body: AddNoteRequest, idempotencyKey: String? = null): NoteResponse =
        postJson("api/v2/tickets/${seg(id)}/notes", body, idempotencyKey)

    suspend fun attachments(id: String): AttachmentsResponse = getJson("api/v2/tickets/${seg(id)}/attachments")
    suspend fun ticketTodos(id: String): TodosResponse = getJson("api/v2/tickets/${seg(id)}/todos")

    suspend fun createTicketTodo(id: String, body: CreateTicketTodoRequest, idempotencyKey: String? = null): CreatedResponse =
        postJson("api/v2/tickets/${seg(id)}/todos", body, idempotencyKey)

    suspend fun updateTicketTodo(id: String, todoId: String, body: JsonObject): JsonElement =
        patchJson("api/v2/tickets/${seg(id)}/todos/${seg(todoId)}", body)

    suspend fun deleteTicketTodo(id: String, todoId: String): JsonObject =
        client.delete(url("api/v2/tickets/${seg(id)}/todos/${seg(todoId)}")).body()

    suspend fun timeEntries(id: String): TicketTimeEntriesResponse = getJson("api/v2/tickets/${seg(id)}/time-entries")

    /** Manuelle Zeitbuchung am Ticket (routes/tickets/work.ts: minutes 1..1440, note <= 512, started_at ISO). */
    suspend fun addTimeEntry(id: String, body: AddTimeEntryRequest, idempotencyKey: String? = null): CreatedResponse =
        postJson("api/v2/tickets/${seg(id)}/time-entries", body, idempotencyKey)

    suspend fun deleteTimeEntry(id: String, entryId: String): JsonObject =
        client.delete(url("api/v2/tickets/${seg(id)}/time-entries/${seg(entryId)}")).body()

    suspend fun categories(): CategoriesResponse = getJson("api/v2/categories")
    suspend fun locations(): LocationsResponse = getJson("api/v2/locations")
    suspend fun userDirectory(): UserDirectoryResponse = getJson("api/v2/users/directory")
    suspend fun personalPreferences(): PersonalPreferencesResponse = getJson("api/v2/users/me/preferences")
    suspend fun updatePersonalPreferences(body: AccentColorPatch): JsonObject = patchJson("api/v2/users/me/preferences", body)

    // --- Uploads in Teilstuecken (routes/uploads.ts) ---

    suspend fun startUpload(body: StartUploadRequest): StartUploadResponse = postJson("api/v2/uploads", body)

    suspend fun uploadChunk(id: String, part: Int, chunk: ByteArray): JsonObject =
        client.put(url("api/v2/uploads/${seg(id)}/chunks/$part")) {
            contentType(ContentType.Application.OctetStream)
            setBody(chunk)
        }.body()

    suspend fun completeUpload(id: String): JsonObject = postEmpty("api/v2/uploads/${seg(id)}/complete")

    // --- Geraete (routes/assets/*, Modul "devices") ---

    suspend fun devices(query: String? = null, offset: Int = 0, limit: Int = 50): DeviceListResponse = getJson("api/v2/devices") {
        parameter("q", query)
        parameter("offset", offset)
        parameter("limit", limit)
    }

    suspend fun device(id: String): DeviceResponse = getJson("api/v2/devices/${seg(id)}")
    suspend fun lookupDevice(code: String): DeviceResponse = getJson("api/v2/devices/lookup") { parameter("code", code) }
    suspend fun deviceTickets(id: String): DeviceTicketsResponse = getJson("api/v2/devices/${seg(id)}/tickets")
    suspend fun myDevices(): MyDevicesResponse = getJson("api/v2/devices/mine")

    /** Felder wie deviceInputSchema (routes/assets/devices.ts); name + category_id Pflicht. */
    suspend fun createDevice(body: JsonObject, idempotencyKey: String? = null): DeviceSaved =
        postJson("api/v2/devices", body, idempotencyKey)
    suspend fun updateDevice(id: String, body: JsonObject): DeviceSaved = patchJson("api/v2/devices/${seg(id)}", body)
    suspend fun deviceCategories(): AssetCategoriesResponse = getJson("api/v2/asset-categories")

    // Inventur: sämtliche Änderungen werden vom Server autorisiert und validiert.
    suspend fun inventoryAudits(): InventoryAuditsResponse = getJson("api/v2/inventory-audits")
    suspend fun inventoryAudit(id: String): InventoryAuditDetailResponse = getJson("api/v2/inventory-audits/${seg(id)}")
    suspend fun createInventoryAudit(body: CreateInventoryAuditRequest): InventoryAuditCreated =
        postJson("api/v2/inventory-audits", body)
    suspend fun scanInventoryAudit(id: String, body: InventoryScanRequest): InventoryScanResponse =
        postJson("api/v2/inventory-audits/${seg(id)}/scan", body)
    suspend fun markInventoryItem(id: String, itemId: String, found: Boolean): JsonObject =
        patchJson("api/v2/inventory-audits/${seg(id)}/items/${seg(itemId)}", InventoryItemPatch(found))
    suspend fun closeInventoryAudit(id: String, body: CloseInventoryAuditRequest): InventoryCloseResponse =
        postJson("api/v2/inventory-audits/${seg(id)}/close", body)

    suspend fun deviceMaintenance(id: String): DeviceMaintenanceResponse = getJson("api/v2/devices/${seg(id)}/maintenance")
    suspend fun createMaintenancePlan(id: String, body: CreateMaintenancePlanRequest): MaintenanceSaved =
        postJson("api/v2/devices/${seg(id)}/maintenance-plans", body)
    suspend fun updateMaintenancePlan(id: String, body: CreateMaintenancePlanRequest): JsonObject =
        patchJson("api/v2/maintenance-plans/${seg(id)}", body)
    suspend fun setMaintenancePlanActive(id: String, active: Boolean): JsonObject =
        patchJson("api/v2/maintenance-plans/${seg(id)}", buildJsonObject { put("active", JsonPrimitive(active)) })
    suspend fun createMaintenanceRecord(id: String, body: CreateMaintenanceRecordRequest): MaintenanceSaved =
        postJson("api/v2/devices/${seg(id)}/maintenance-records", body)

    // --- Aufgaben und Zeiterfassung (nur Admin-Konten) ---

    suspend fun todos(): TodosResponse = getJson("api/v2/todos")
    suspend fun createTodo(body: CreateTodoRequest, idempotencyKey: String? = null): CreatedResponse =
        postJson("api/v2/todos", body, idempotencyKey)
    suspend fun updateTodo(id: String, body: JsonObject): JsonElement = patchJson("api/v2/todos/${seg(id)}", body)
    suspend fun deleteTodo(id: String): JsonElement = client.delete(url("api/v2/todos/${seg(id)}")).body()

    suspend fun recurringTodos(): RecurringTodoRulesResponse = getJson("api/v2/todos/recurring")
    suspend fun createRecurringTodo(body: CreateRecurringTodoRequest): CreatedResponse = postJson("api/v2/todos/recurring", body)
    suspend fun setRecurringTodoActive(id: String, active: Boolean): JsonObject =
        patchJson("api/v2/todos/recurring/${seg(id)}", buildJsonObject { put("active", JsonPrimitive(active)) })
    suspend fun deleteRecurringTodo(id: String): JsonObject =
        client.delete(url("api/v2/todos/recurring/${seg(id)}")).body()

    suspend fun recentWorkTimeEntries(): WorkTimeEntriesResponse = getJson("api/v2/work-time-entries")
    /** Neuer Serververtrag: Monat und Cursor werden serverseitig ausgewertet. Alte Instanzen liefern 404. */
    suspend fun workTimeHistory(month: String, cursor: String? = null, limit: Int = 100): com.ubodigat.ticketsystem.core.model.WorkTimeHistoryPage =
        getJson("api/v2/work-time-entries/history") {
            parameter("month", month)
            parameter("limit", limit.coerceIn(1, 100))
            cursor?.let { parameter("cursor", it) }
        }
    suspend fun workTimeSummary(month: String): WorkTimeSummary = getJson("api/v2/work-time-summary") { parameter("month", month) }
    suspend fun workTimer(): WorkTimerResponse = getJson("api/v2/work-timer")

    /**
     * Bedingte Abfrage (`timer_revision`): `null`, wenn sich seit [knownEtag] nichts geaendert hat (304, ohne Body).
     * Aeltere Server ignorieren `If-None-Match` und antworten immer mit 200.
     */
    suspend fun workTimerIfChanged(knownEtag: String): WorkTimerResponse? = try {
        getJson<WorkTimerResponse>("api/v2/work-timer") { header(HttpHeaders.IfNoneMatch, knownEtag) }
    } catch (error: ApiError.Server) {
        if (error.status == 304) null else throw error
    }

    // ifMatch: Versionskennung des Timers (412 timer_changed bei veraltetem Stand); idempotencyKey: sichere Wiederholung.
    suspend fun startTimer(body: StartTimerRequest, idempotencyKey: String? = null): WorkTimerResponse =
        postJson("api/v2/work-timer", body, idempotencyKey)
    suspend fun stopTimer(id: String, ifMatch: String? = null, idempotencyKey: String? = null): WorkTimerResponse =
        postEmpty("api/v2/work-timer/${seg(id)}/stop", idempotencyKey, ifMatch)
    /** Server-Erweiterung S3. */
    suspend fun pauseTimer(id: String, ifMatch: String? = null, idempotencyKey: String? = null): WorkTimerResponse =
        postEmpty("api/v2/work-timer/${seg(id)}/pause", idempotencyKey, ifMatch)
    suspend fun resumeTimer(id: String, ifMatch: String? = null, idempotencyKey: String? = null): WorkTimerResponse =
        postEmpty("api/v2/work-timer/${seg(id)}/resume", idempotencyKey, ifMatch)

    suspend fun completeTimer(id: String, body: CompleteTimerRequest, idempotencyKey: String? = null, ifMatch: String? = null): JsonElement =
        postJson("api/v2/work-timer/${seg(id)}/complete", body, idempotencyKey, ifMatch)

    // --- Benachrichtigungen ---

    suspend fun notifications(): NotificationsResponse = getJson("api/v2/notifications")
    suspend fun markRead(id: String): JsonObject = postEmpty("api/v2/notifications/${seg(id)}/read")
    suspend fun markAllRead(): JsonObject = postEmpty("api/v2/notifications/read-all")

    // --- Binaerdaten mit Groessengrenze ---

    private suspend fun download(path: String, maxBytes: Long): ByteArray = stream(path, maxBytes, {}) { channel ->
        val buffer = ByteArray(16 * 1024)
        val out = ArrayList<ByteArray>()
        var total = 0L
        while (true) {
            val read = channel.readAvailable(buffer)
            if (read < 0) break
            if (read == 0) { if (channel.isClosedForRead) break else continue }
            total += read
            if (total > maxBytes) throw IOException("too_large")
            out += buffer.copyOf(read)
        }
        val result = ByteArray(total.toInt())
        var offset = 0
        out.forEach { it.copyInto(result, offset); offset += it.size }
        result
    }

    /** Liest eine Antwort gestreamt; Antworten ueber [maxBytes] (laut Content-Length) werden gar nicht erst gelesen. */
    private suspend fun <T> stream(
        path: String,
        maxBytes: Long,
        block: HttpRequestBuilder.() -> Unit,
        consume: suspend (ByteReadChannel) -> T,
    ): T = client.prepareGet(url(path), block).execute { response ->
        val length = response.contentLength()
        if (length != null && length > maxBytes) throw IOException("too_large")
        consume(response.bodyAsChannel())
    }

    companion object {
        const val IDEMPOTENCY_HEADER = "Idempotency-Key"
    }
}
