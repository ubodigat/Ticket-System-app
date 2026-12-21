package com.ubodigat.ticketsystem.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ubodigat.ticketsystem.core.notification.TimerNotificationController
import com.ubodigat.ticketsystem.core.model.AppNotification
import com.ubodigat.ticketsystem.core.model.Attachment
import com.ubodigat.ticketsystem.core.model.Category
import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.model.DeviceListResponse
import com.ubodigat.ticketsystem.core.model.DeviceTicket
import com.ubodigat.ticketsystem.core.model.Location
import com.ubodigat.ticketsystem.core.model.MyDevice
import com.ubodigat.ticketsystem.core.model.TicketDetail
import com.ubodigat.ticketsystem.core.model.TicketListResponse
import com.ubodigat.ticketsystem.core.model.TicketMessage
import com.ubodigat.ticketsystem.core.model.TicketNote
import com.ubodigat.ticketsystem.core.model.Todo
import com.ubodigat.ticketsystem.core.model.WorkTimeEntry
import com.ubodigat.ticketsystem.core.model.WorkTimeSummary
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.network.AccentColorPatch
import com.ubodigat.ticketsystem.core.network.AddNoteRequest
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.network.CompleteTimerRequest
import com.ubodigat.ticketsystem.core.network.CreateTicketRequest
import com.ubodigat.ticketsystem.core.network.CreateTodoRequest
import com.ubodigat.ticketsystem.core.network.SendMessageRequest
import com.ubodigat.ticketsystem.core.network.StartTimerRequest
import com.ubodigat.ticketsystem.core.network.StartUploadRequest
import com.ubodigat.ticketsystem.core.session.SessionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.DataInputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// Plan v2 §8: Repository je Fachbereich statt einer TicketRepository fuer alles. Der Server entscheidet Rechte,
// Pflichtfelder und Status; die Repositories reichen nur weiter und melden Fehler als ApiError.

data class AccountAccent(val accountKey: String, val color: String?)

@Singleton
class PersonalAppearanceRepository @Inject constructor(private val session: SessionManager) {
    private val _accent = MutableStateFlow<AccountAccent?>(null)
    val accent: StateFlow<AccountAccent?> = _accent.asStateFlow()

    suspend fun refresh(accountKey: String): Result<Unit> {
        if (_accent.value?.accountKey != accountKey) _accent.value = AccountAccent(accountKey, null)
        return session.call { personalPreferences().preferences.accentColor }
            .map { color ->
                if (_accent.value?.accountKey == accountKey) _accent.value = AccountAccent(accountKey, color)
            }
    }

    suspend fun update(accountKey: String, color: String): Result<Unit> {
        if (!Regex("^#[0-9a-fA-F]{6}$").matches(color)) {
            return Result.failure(IllegalArgumentException("Invalid accent color"))
        }
        return session.call { updatePersonalPreferences(AccentColorPatch(color)) }
            .map { if (_accent.value?.accountKey == accountKey) _accent.value = AccountAccent(accountKey, color) }
    }

    fun clear() { _accent.value = null }
}

/** Schnellfilter-Wunsch an die Ticketliste (z. B. von der Startseite); `scope = null` heisst "Alle". */
data class TicketScopeRequest(val scope: String?)

@Singleton
class TicketRepository @Inject constructor(private val session: SessionManager) {
    private val _scopeRequest = MutableStateFlow<TicketScopeRequest?>(null)
    val scopeRequest: StateFlow<TicketScopeRequest?> = _scopeRequest.asStateFlow()
    fun requestScope(scope: String?) { _scopeRequest.value = TicketScopeRequest(scope) }
    fun consumeScopeRequest() { _scopeRequest.value = null }


    suspend fun page(cursor: String?, status: String?, query: String?, scope: String? = null): Result<TicketListResponse> =
        session.call { tickets(limit = PAGE_SIZE, cursor = cursor, status = status, query = query?.takeIf { it.length >= 2 }, scope = scope) }

    suspend fun ticket(id: String): Result<TicketDetail> = session.call { ticket(id).ticket }
    suspend fun messages(id: String): Result<List<TicketMessage>> = session.call { messages(id).messages }
    suspend fun notes(id: String): Result<List<TicketNote>> = session.call { notes(id).notes }
    suspend fun attachments(id: String): Result<List<Attachment>> = session.call { attachments(id).attachments }
    suspend fun todosForTicket(id: String): Result<List<Todo>> = session.call { ticketTodos(id).todos }
    suspend fun categories(): Result<List<Category>> {
        val isStaff = (session.state.value as? com.ubodigat.ticketsystem.core.session.SessionState.SignedIn)?.user?.roleEnum?.isStaff == true
        return session.call { categories().categories.filter { !it.archived && (isStaff || it.showInPortal) } }
    }
    suspend fun locations(): Result<List<Location>> = session.call { locations().locations.filter { !it.archived } }
    suspend fun people(): Result<List<com.ubodigat.ticketsystem.core.model.AuthUser>> = session.call { userDirectory().users }

    suspend fun create(request: CreateTicketRequest): Result<TicketDetail> = session.call { createTicket(request).ticket }

    suspend fun reply(id: String, text: String, hasAttachments: Boolean = false): Result<TicketMessage> =
        session.call { sendMessage(id, SendMessageRequest(text, hasAttachments.takeIf { it })).message }

    suspend fun addNote(id: String, text: String): Result<TicketNote> = session.call { addNote(id, AddNoteRequest(text)).note }

    suspend fun setStatus(id: String, status: String): Result<TicketDetail> =
        session.call { updateTicket(id, buildJsonObject { put("status", JsonPrimitive(status)) }).ticket }

    /** "Uebernehmen": sich selbst zuweisen. */
    suspend fun assignToMe(id: String, userId: String, username: String): Result<TicketDetail> = session.call {
        updateTicket(id, buildJsonObject {
            put("assigned_to_user_id", JsonPrimitive(userId))
            put("assigned_to_username", JsonPrimitive(username))
        }).ticket
    }

    suspend fun unassign(id: String): Result<TicketDetail> = session.call {
        updateTicket(id, buildJsonObject {
            put("assigned_to_user_id", JsonNull)
            put("assigned_to_username", JsonNull)
        }).ticket
    }

    companion object { const val PAGE_SIZE = 50 }
}

@Singleton
class DeviceRepository @Inject constructor(private val session: SessionManager) {
    suspend fun page(query: String?, offset: Int): Result<DeviceListResponse> =
        session.call { devices(query = query?.takeIf { it.isNotBlank() }, offset = offset, limit = PAGE_SIZE) }

    suspend fun device(id: String): Result<Device> = session.call { device(id).device }
    suspend fun lookup(code: String): Result<Device> = session.call { lookupDevice(code.trim()).device }
    suspend fun tickets(id: String): Result<List<DeviceTicket>> = session.call { deviceTickets(id).tickets }
    suspend fun mine(): Result<List<MyDevice>> = session.call { myDevices().devices }

    private val _picked = MutableStateFlow<Device?>(null)
    /** Im Scanner-Auswahlmodus gescanntes Geraet fuer "Ticket erstellen" (einmalig abzuholen). */
    val picked: StateFlow<Device?> = _picked.asStateFlow()
    fun offerPicked(device: Device) { _picked.value = device }
    fun consumePicked() { _picked.value = null }

    companion object { const val PAGE_SIZE = 50 }
}

@Singleton
class WorkRepository @Inject constructor(
    private val session: SessionManager,
    private val timerNotification: TimerNotificationController,
) {
    private val _timer = MutableStateFlow<WorkTimer?>(null)
    /** Laufende Zeiterfassung, app-weit sichtbar (Plan v2 §3: Timer-Leiste statt eigenem Tab). */
    val timer: StateFlow<WorkTimer?> = _timer.asStateFlow()

    suspend fun todos(): Result<List<Todo>> = session.call { todos().todos }
    suspend fun recentEntries(): Result<List<WorkTimeEntry>> = session.call { recentWorkTimeEntries().entries }
    suspend fun summary(month: String): Result<WorkTimeSummary> = session.call { workTimeSummary(month) }
    suspend fun createTodo(content: String) = session.call { createTodo(CreateTodoRequest(content)) }
    suspend fun setTodoDone(id: String, done: Boolean) =
        session.call { updateTodo(id, buildJsonObject { put("done", JsonPrimitive(done)) }) }

    suspend fun refreshTimer(): Result<WorkTimer?> = session.call { workTimer().timer }.onSuccess(::setTimer)

    suspend fun startForTicket(ticketId: String): Result<WorkTimer?> = start(StartTimerRequest(ticketId = ticketId))
    suspend fun startForTodo(todoId: String): Result<WorkTimer?> = start(StartTimerRequest(todoId = todoId))

    private suspend fun start(request: StartTimerRequest): Result<WorkTimer?> =
        session.call { startTimer(request).timer }.onSuccess(::setTimer)

    suspend fun stop(): Result<WorkTimer?> {
        val current = _timer.value ?: return Result.success(null)
        return session.call { stopTimer(current.id).timer }.onSuccess(::setTimer)
    }

    /** Gestoppten Timer als Zeitbuchung mit Taetigkeit abschliessen. */
    suspend fun complete(request: CompleteTimerRequest): Result<Unit> {
        val current = _timer.value ?: return Result.success(Unit)
        return session.call { completeTimer(current.id, request) }
            .map { }.onSuccess { setTimer(null) }
    }

    private val _postponedTimerId = MutableStateFlow<String?>(null)
    /**
     * Gestoppter Timer, dessen Dokumentation auf "Spaeter" verschoben wurde. Wie im Web oeffnet sich der
     * Dialog sonst bei jedem gestoppten Timer von selbst; die Zeit bleibt bis zum Abschluss gestoppt stehen.
     */
    val postponedTimerId: StateFlow<String?> = _postponedTimerId.asStateFlow()
    fun postponeDocumentation(timerId: String) { _postponedTimerId.value = timerId }
    fun requestDocumentation() { _postponedTimerId.value = null }

    /** Erledigt-Status: persoenliche Aufgaben ueber /todos, Ticket-Aufgaben ueber /tickets/{id}/todos. */
    suspend fun setTodoDone(todo: Todo, done: Boolean) = if (todo.kind == "ticket" && todo.ticketId != null) {
        session.call { updateTicketTodo(todo.ticketId, todo.id, buildJsonObject { put("done", JsonPrimitive(done)) }) }
    } else setTodoDone(todo.id, done)

    private fun setTimer(timer: WorkTimer?) {
        _timer.value = timer
        timerNotification.update(timer)
    }

    fun clear() = setTimer(null)
}

@Singleton
class NotificationRepository @Inject constructor(private val session: SessionManager) {
    suspend fun list(): Result<List<AppNotification>> = session.call { notifications().notifications }
    suspend fun markRead(id: String) = session.call { markRead(id) }
    suspend fun markAllRead() = session.call { markAllRead() }
}

/** Datei-Upload in Teilstuecken wie die Weboberflaeche (POST /uploads -> PUT chunks -> POST complete). */
@Singleton
class UploadRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val session: SessionManager,
) {
    suspend fun uploadToTicket(ticketId: String, uri: Uri, messageId: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "foto.jpg"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size <= 0) size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size <= 0) return@withContext Result.failure(ApiError.Unexpected(IOException("unknown attachment size")))
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        session.call {
            val upload = startUpload(StartUploadRequest(ticketId = ticketId, messageId = messageId, filename = name, mimeType = mime, sizeBytes = size))
            val chunkSize = upload.chunkBytes.coerceAtLeast(1)
            val octet = "application/octet-stream".toMediaType()
            val input = resolver.openInputStream(uri) ?: throw IOException("unreadable attachment")
            DataInputStream(input).use { stream ->
                var part = 0
                var remaining = size
                while (remaining > 0) {
                    val expected = minOf(remaining, chunkSize.toLong()).toInt()
                    val bytes = ByteArray(expected)
                    stream.readFully(bytes)
                    uploadChunk(upload.id, part, bytes.toRequestBody(octet))
                    remaining -= bytes.size
                    part++
                }
            }
            completeUpload(upload.id)
            Unit
        }
    }
}
