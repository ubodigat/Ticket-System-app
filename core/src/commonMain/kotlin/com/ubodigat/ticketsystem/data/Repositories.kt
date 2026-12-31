package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.model.AppNotification
import com.ubodigat.ticketsystem.core.model.AssetCategory
import com.ubodigat.ticketsystem.core.model.DeviceResponse
import com.ubodigat.ticketsystem.core.model.DeviceSaved
import com.ubodigat.ticketsystem.core.model.DeviceRights
import com.ubodigat.ticketsystem.core.model.InventoryAudit
import com.ubodigat.ticketsystem.core.model.InventoryAuditDetailResponse
import com.ubodigat.ticketsystem.core.model.InventoryAuditCreated
import com.ubodigat.ticketsystem.core.model.InventoryScanResponse
import com.ubodigat.ticketsystem.core.model.InventoryCloseResponse
import com.ubodigat.ticketsystem.core.model.DeviceMaintenanceResponse
import com.ubodigat.ticketsystem.core.model.MaintenanceSaved
import com.ubodigat.ticketsystem.core.model.TicketTimeEntry
import com.ubodigat.ticketsystem.core.network.AddTimeEntryRequest
import com.ubodigat.ticketsystem.core.model.Attachment
import com.ubodigat.ticketsystem.core.model.AuthUser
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
import com.ubodigat.ticketsystem.core.model.RecurringTodoRule
import com.ubodigat.ticketsystem.core.model.WorkTimeEntry
import com.ubodigat.ticketsystem.core.model.WorkTimeSummary
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.model.WorkTimerResponse
import com.ubodigat.ticketsystem.core.time.ServerTime
import kotlin.time.Clock
import com.ubodigat.ticketsystem.core.network.AccentColorPatch
import com.ubodigat.ticketsystem.core.network.AddNoteRequest
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.network.CompleteTimerRequest
import com.ubodigat.ticketsystem.core.network.CreateTicketRequest
import com.ubodigat.ticketsystem.core.network.CreateTicketTodoRequest
import com.ubodigat.ticketsystem.core.network.CreateTodoRequest
import com.ubodigat.ticketsystem.core.network.CreateRecurringTodoRequest
import com.ubodigat.ticketsystem.core.network.CreateInventoryAuditRequest
import com.ubodigat.ticketsystem.core.network.InventoryScanRequest
import com.ubodigat.ticketsystem.core.network.CloseInventoryAuditRequest
import com.ubodigat.ticketsystem.core.network.CreateMaintenancePlanRequest
import com.ubodigat.ticketsystem.core.network.CreateMaintenanceRecordRequest
import com.ubodigat.ticketsystem.core.network.SendMessageRequest
import com.ubodigat.ticketsystem.core.network.StartTimerRequest
import com.ubodigat.ticketsystem.core.network.StartUploadRequest
import com.ubodigat.ticketsystem.core.platform.PickedFile
import com.ubodigat.ticketsystem.core.platform.TimerNotifier
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okio.buffer
import okio.use
import kotlin.time.Instant

// Anlegende Aufrufe laufen ueber runIdempotent (Idempotency.kt): stabiler Schluessel je Aktion und Inhalt, sichere
// Wiederholung bei Netzfehlern -- keine doppelten Tickets, Nachrichten, Notizen, Zeitbuchungen, Aufgaben oder Geraete.

// Ein Repository je Fachbereich. Der Server entscheidet Rechte, Pflichtfelder und Status; die Repositories reichen
// nur weiter und melden Fehler als ApiError.

data class AccountAccent(val accountKey: String, val color: String?)

class PersonalAppearanceRepository(private val session: SessionManager) {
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
        if (!ACCENT.matches(color)) return Result.failure(IllegalArgumentException("Invalid accent color"))
        return session.call { updatePersonalPreferences(AccentColorPatch(color)) }
            .map { if (_accent.value?.accountKey == accountKey) _accent.value = AccountAccent(accountKey, color) }
    }

    fun clear() { _accent.value = null }

    private companion object { val ACCENT = Regex("^#[0-9a-fA-F]{6}$") }
}

/** Schnellfilter-Wunsch an die Ticketliste (z. B. von der Startseite); `scope = null` heisst "Alle". */
data class TicketScopeRequest(val scope: String?)

class TicketRepository(private val session: SessionManager) {
    private val _scopeRequest = MutableStateFlow<TicketScopeRequest?>(null)
    val scopeRequest: StateFlow<TicketScopeRequest?> = _scopeRequest.asStateFlow()
    fun requestScope(scope: String?) { _scopeRequest.value = TicketScopeRequest(scope) }
    fun consumeScopeRequest() { _scopeRequest.value = null }

    suspend fun page(
        cursor: String?, status: String?, query: String?, scope: String? = null,
        priority: String? = null, category: String? = null, locationId: String? = null,
    ): Result<TicketListResponse> = session.call {
        tickets(limit = PAGE_SIZE, cursor = cursor, status = status, query = query?.takeIf { it.length >= 2 },
            scope = scope, priority = priority, category = category, locationId = locationId)
    }

    suspend fun ticket(id: String): Result<TicketDetail> = session.call { ticket(id).ticket }
    suspend fun messages(id: String): Result<List<TicketMessage>> = session.call { messages(id).messages }
    suspend fun notes(id: String): Result<List<TicketNote>> = session.call { notes(id).notes }
    suspend fun attachments(id: String): Result<List<Attachment>> = session.call { attachments(id).attachments }
    suspend fun todosForTicket(id: String): Result<List<Todo>> = session.call { ticketTodos(id).todos }
    suspend fun createTodoForTicket(id: String, content: String, assigneeUserId: String? = null): Result<String> =
        CreateTicketTodoRequest(content.trim(), assigneeUserId).let { request ->
            runIdempotent("ticket-todo:$id:$request") { key -> session.call { createTicketTodo(id, request, key).id } }
        }.onSuccess { _changed.tryEmit(id) }

    /** Nur geaenderte Felder senden; der Server prueft Staff-Rolle und Ticket-Zugriff des Assignees. */
    suspend fun updateTodoForTicket(id: String, original: Todo, content: String, assigneeUserId: String?): Result<Unit> {
        val changes = buildJsonObject {
            if (content.trim() != original.content) put("content", JsonPrimitive(content.trim()))
            if (assigneeUserId != original.assigneeUserId) put("assignee_user_id", assigneeUserId?.let(::JsonPrimitive) ?: JsonNull)
        }
        if (changes.isEmpty()) return Result.success(Unit)
        return session.call { updateTicketTodo(id, original.id, changes) }.map { }
            .onSuccess { _changed.tryEmit(id) }
    }

    suspend fun deleteTodoForTicket(id: String, todoId: String): Result<Unit> =
        session.call { deleteTicketTodo(id, todoId) }.map { }
            .onSuccess { _changed.tryEmit(id) }

    suspend fun categories(): Result<List<Category>> {
        val isStaff = (session.state.value as? SessionState.SignedIn)?.user?.roleEnum?.isStaff == true
        return session.call { categories().categories.filter { !it.archived && (isStaff || it.showInPortal) } }
    }
    suspend fun locations(): Result<List<Location>> = session.call { locations().locations.filter { !it.archived } }
    suspend fun people(): Result<List<AuthUser>> = session.call { userDirectory().users }

    /** Zuweisbare Personen: aktive Support-Konten (die Rolle liefert das Verzeichnis nur Support-Konten). */
    suspend fun staff(): Result<List<AuthUser>> = people().map { users -> users.filter { it.roleEnum.isStaff } }

    private val _changed = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** IDs von Tickets, die an anderer Stelle geaendert wurden (Detail und Liste laden dann neu). */
    val changed: SharedFlow<String> = _changed.asSharedFlow()

    /** Ticket aendern; [changes] enthaelt nur geaenderte Felder (siehe [TicketEdit.changesFrom]). */
    suspend fun update(id: String, changes: JsonObject): Result<TicketDetail> =
        if (changes.isEmpty()) ticket(id) else session.call { updateTicket(id, changes).ticket }.onSuccess { _changed.tryEmit(id) }

    suspend fun timeEntries(id: String): Result<List<TicketTimeEntry>> = session.call { timeEntries(id).entries }

    /** Manuelle Zeitbuchung; [startedAt] = Beginn der Taetigkeit (null: endet jetzt). */
    suspend fun addTimeEntry(id: String, minutes: Int, note: String?, startedAt: Instant?): Result<String> {
        val request = AddTimeEntryRequest(minutes, note?.trim()?.takeIf { it.isNotEmpty() }, startedAt?.toString())
        return runIdempotent("time-entry:$id:$request") { key -> session.call { addTimeEntry(id, request, key).id } }
    }

    suspend fun deleteTimeEntry(id: String, entryId: String): Result<Unit> = session.call { deleteTimeEntry(id, entryId) }.map { }

    suspend fun create(request: CreateTicketRequest): Result<TicketDetail> =
        runIdempotent("ticket:$request") { key -> session.call { createTicket(request, key).ticket } }

    suspend fun reply(id: String, text: String, hasAttachments: Boolean = false): Result<TicketMessage> =
        SendMessageRequest(text, hasAttachments.takeIf { it }).let { request ->
            runIdempotent("message:$id:$request") { key -> session.call { sendMessage(id, request, key).message } }
        }

    suspend fun addNote(id: String, text: String): Result<TicketNote> =
        runIdempotent("note:$id:$text") { key -> session.call { addNote(id, AddNoteRequest(text), key).note } }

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

class DeviceRepository(private val session: SessionManager) {
    /** Zuletzt gemeldetes Recht "edit" (Anlegen und Bearbeiten, routes/assets/devices.ts assetAccess). */
    private var editRight: Pair<String, Boolean>? = null
    private val accountKey get() = (session.state.value as? SessionState.SignedIn)?.let { "${it.profile.id}:${it.user.id}" }
    private fun rememberRight(edit: Boolean) { accountKey?.let { editRight = it to edit } }

    suspend fun page(query: String?, offset: Int): Result<DeviceListResponse> =
        session.call { devices(query = query?.takeIf { it.isNotBlank() }, offset = offset, limit = PAGE_SIZE) }
            .onSuccess { rememberRight(it.can.edit) }

    suspend fun device(id: String): Result<Device> = session.call { device(id).device }
    /** Geraet mit den Rechten der angemeldeten Person (Bearbeiten-Knopf nur mit Recht "edit"). */
    suspend fun deviceWithRights(id: String): Result<DeviceResponse> = session.call { device(id) }.onSuccess { rememberRight(it.can.edit) }

    /** Darf die Person Geraete anlegen/bearbeiten? Nutzt den letzten Stand dieses Kontos, sonst eine kleine Abfrage. */
    suspend fun canEdit(): Boolean {
        editRight?.takeIf { it.first == accountKey }?.let { return it.second }
        return session.call { devices(query = null, offset = 0, limit = 1) }.map { it.can.edit }
            .onSuccess(::rememberRight).getOrDefault(false)
    }
    suspend fun categories(): Result<List<AssetCategory>> = session.call { deviceCategories().categories.filter { !it.archived } }
    private val _changed = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** IDs angelegter oder geaenderter Geraete (Liste und Detail laden dann neu). */
    val changed: SharedFlow<String> = _changed.asSharedFlow()

    suspend fun create(draft: DeviceDraft): Result<DeviceSaved> =
        draft.toCreateJson().let { body ->
            runIdempotent("device:$body") { key -> session.call { createDevice(body, key) } }
        }.onSuccess { _changed.tryEmit(it.id) }

    suspend fun update(original: Device, draft: DeviceDraft): Result<DeviceSaved> {
        val changes = draft.changesFrom(original)
        if (changes.isEmpty()) return Result.success(DeviceSaved(original.id, original.inventoryNumber))
        return session.call { updateDevice(original.id, changes) }.onSuccess { _changed.tryEmit(it.id) }
    }
    suspend fun lookup(code: String): Result<Device> = session.call { lookupDevice(code.trim()).device }
    suspend fun tickets(id: String): Result<List<DeviceTicket>> = session.call { deviceTickets(id).tickets }
    suspend fun mine(): Result<List<MyDevice>> = session.call { myDevices().devices }

    /** Serverseitige Inventurrechte; jede Schreibroute prüft diese erneut. */
    suspend fun rights(): Result<DeviceRights> = session.call { devices(limit = 1).can }
    suspend fun audits(): Result<List<InventoryAudit>> = session.call { inventoryAudits().audits }
    suspend fun audit(id: String): Result<InventoryAuditDetailResponse> = session.call { inventoryAudit(id) }
    private val _auditsChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val auditsChanged: SharedFlow<Unit> = _auditsChanged.asSharedFlow()
    suspend fun createAudit(request: CreateInventoryAuditRequest): Result<InventoryAuditCreated> =
        session.call { createInventoryAudit(request) }.onSuccess { _auditsChanged.tryEmit(Unit) }
    suspend fun scanAudit(id: String, request: InventoryScanRequest): Result<InventoryScanResponse> =
        session.call { scanInventoryAudit(id, request) }.onSuccess { _auditsChanged.tryEmit(Unit) }
    suspend fun markAuditItem(id: String, itemId: String, found: Boolean): Result<Unit> =
        session.call { markInventoryItem(id, itemId, found) }.map { }.onSuccess { _auditsChanged.tryEmit(Unit) }
    suspend fun closeAudit(id: String, request: CloseInventoryAuditRequest): Result<InventoryCloseResponse> =
        session.call { closeInventoryAudit(id, request) }.onSuccess { _auditsChanged.tryEmit(Unit) }

    private val _maintenanceChanged = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val maintenanceChanged: SharedFlow<String> = _maintenanceChanged.asSharedFlow()
    suspend fun maintenance(id: String): Result<DeviceMaintenanceResponse> = session.call { deviceMaintenance(id) }
    suspend fun createPlan(deviceId: String, request: CreateMaintenancePlanRequest): Result<MaintenanceSaved> =
        session.call { createMaintenancePlan(deviceId, request) }.onSuccess { _maintenanceChanged.tryEmit(deviceId) }
    suspend fun updatePlan(deviceId: String, planId: String, request: CreateMaintenancePlanRequest): Result<Unit> =
        session.call { updateMaintenancePlan(planId, request) }.map { }.onSuccess { _maintenanceChanged.tryEmit(deviceId) }
    suspend fun setPlanActive(deviceId: String, planId: String, active: Boolean): Result<Unit> =
        session.call { setMaintenancePlanActive(planId, active) }.map { }.onSuccess { _maintenanceChanged.tryEmit(deviceId) }
    suspend fun recordMaintenance(deviceId: String, request: CreateMaintenanceRecordRequest): Result<MaintenanceSaved> =
        session.call { createMaintenanceRecord(deviceId, request) }.onSuccess { _maintenanceChanged.tryEmit(deviceId) }

    private val _picked = MutableStateFlow<Device?>(null)
    /** Im Scanner-Auswahlmodus gescanntes Geraet fuer "Ticket erstellen" (einmalig abzuholen). */
    val picked: StateFlow<Device?> = _picked.asStateFlow()
    fun offerPicked(device: Device) { _picked.value = device }
    fun consumePicked() { _picked.value = null }

    companion object { const val PAGE_SIZE = 50 }
}

class WorkRepository(
    private val session: com.ubodigat.ticketsystem.core.session.ApiCaller,
    private val timerNotifier: TimerNotifier,
) {
    private val _timer = MutableStateFlow<WorkTimer?>(null)
    /** Laufende Zeiterfassung, app-weit sichtbar (Timer-Leiste statt eigenem Tab). */
    val timer: StateFlow<WorkTimer?> = _timer.asStateFlow()

    suspend fun todos(): Result<List<Todo>> = session.call { todos().todos }
    suspend fun recurringTodos(): Result<List<RecurringTodoRule>> = session.call { recurringTodos().rules }
    suspend fun createRecurringTodo(request: CreateRecurringTodoRequest): Result<String> =
        session.call { createRecurringTodo(request).id }
    suspend fun setRecurringTodoActive(id: String, active: Boolean): Result<Unit> =
        session.call { setRecurringTodoActive(id, active) }.map { }
    suspend fun deleteRecurringTodo(id: String): Result<Unit> =
        session.call { deleteRecurringTodo(id) }.map { }

    suspend fun recentEntries(): Result<List<WorkTimeEntry>> = session.call { recentWorkTimeEntries().entries }
    suspend fun history(month: String, cursor: String? = null): Result<com.ubodigat.ticketsystem.core.model.WorkTimeHistoryPage> =
        session.call { workTimeHistory(month, cursor) }
    suspend fun summary(month: String): Result<WorkTimeSummary> = session.call { workTimeSummary(month) }
    suspend fun createTodo(content: String, dueAt: Instant? = null, recipientIds: List<String> = emptyList()): Result<String> =
        CreateTodoRequest(content.trim(), dueAt?.toString(), recipientIds.distinct()).let { request ->
            runIdempotent("todo:$request") { key -> session.call { createTodo(request, key).id } }
        }

    private val _todosChanged = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** IDs geaenderter Aufgaben (die Aufgabenliste laedt dann neu). */
    val todosChanged: SharedFlow<String> = _todosChanged.asSharedFlow()

    /** Nur eigene persoenliche Aufgaben sind aenderbar (Server: 403 sonst). */
    suspend fun updateTodo(id: String, content: String, dueAt: Instant?): Result<Unit> = session.call {
        updateTodo(id, buildJsonObject {
            put("content", JsonPrimitive(content.trim()))
            put("due_at", dueAt?.let { JsonPrimitive(it.toString()) } ?: JsonNull)
        })
    }.map { }.onSuccess { _todosChanged.tryEmit(id) }

    /** Entfernt die Aufgabe aus der eigenen Liste (fuer andere Beteiligte bleibt sie bestehen). */
    suspend fun deleteTodo(id: String): Result<Unit> = session.call { deleteTodo(id) }.map { }.onSuccess { _todosChanged.tryEmit(id) }
    suspend fun setTodoDone(id: String, done: Boolean) =
        session.call { updateTodo(id, buildJsonObject { put("done", JsonPrimitive(done)) }) }

    // Refresh und Schreibvorgaenge muessen in Server-Reihenfolge beim UI ankommen.
    // Sonst kann ein langsamer GET einen gerade gestarteten oder abgeschlossenen Timer wiederherstellen.
    private val timerMutex = Mutex()

    private val _clockOffsetMs = MutableStateFlow(0L)
    /**
     * Abweichung Serveruhr minus Geraeteuhr in Millisekunden (aus `server_time`). Die Anzeige rechnet damit, damit
     * eine falsch gehende Geraeteuhr die Dauer nicht verfaelscht. 0 bei Servern ohne `timer_revision`.
     */
    val clockOffsetMs: StateFlow<Long> = _clockOffsetMs.asStateFlow()

    // Geraeteuebergreifender Abgleich (MOBILE_API_CONTRACT.md §5). Gilt nur mit Revision vom Server; aeltere Server
    // bekommen unbedingte Anfragen wie bisher.

    /** Holt den Timerstand; mit bekannter Revision bedingt (304 = unveraendert, kein Body). */
    suspend fun refreshTimer(): Result<WorkTimer?> = timerMutex.withLock { refreshLocked() }

    private suspend fun refreshLocked(): Result<WorkTimer?> {
        val known = knownEtag()
        return session.call { if (known != null) workTimerIfChanged(known) else workTimer() }
            .map { response -> if (response == null) _timer.value else accept(response) }
    }

    /** ETag des zuletzt bekannten Stands; "timer-none" nur, wenn der Server Revisionen kennt. */
    private fun knownEtag(): String? = _timer.value?.etag ?: if (_timer.value == null && revisionsSupported) NO_TIMER_ETAG else null
    private var revisionsSupported = false

    private fun accept(response: WorkTimerResponse): WorkTimer? {
        if (response.serverTime != null || response.timer?.revision != null) revisionsSupported = true
        response.serverTime?.let(ServerTime::parse)?.let { server ->
            _clockOffsetMs.value = (server - Clock.System.now()).inWholeMilliseconds
        }
        setTimer(response.timer)
        return response.timer
    }

    suspend fun startForTicket(ticketId: String): Result<WorkTimer?> = start(StartTimerRequest(ticketId = ticketId))
    suspend fun startForTodo(todoId: String): Result<WorkTimer?> = start(StartTimerRequest(todoId = todoId))

    private suspend fun start(request: StartTimerRequest): Result<WorkTimer?> = timerMutex.withLock {
        val response: Result<WorkTimerResponse> =
            runIdempotent("timer-start:$request") { key -> session.call { startTimer(request, key) } }
        val result: Result<WorkTimer?> = response.map { started -> accept(started) }
        val error = result.exceptionOrNull() as? ApiError.Server
        if (error?.status != 409) return@withLock result
        // Es laeuft bereits ein Timer (z. B. im Browser oder auf einem anderen Geraet gestartet): Stand uebernehmen.
        // Gehoert er zu genau dieser Arbeit, ist das Ziel erreicht; sonst eindeutige Meldung statt "Fehler 409".
        val running = refreshLocked().getOrNull()
        if (running != null && running.stoppedAt == null && running.ticketId == request.ticketId && running.todoId == request.todoId) {
            Result.success(running)
        } else Result.failure(ApiError.Server(409, TIMER_ALREADY_RUNNING))
    }

    suspend fun stop(): Result<WorkTimer?> = change("stop") { id, etag, key -> stopTimer(id, etag, key) }
    suspend fun pause(): Result<WorkTimer?> = change("pause") { id, etag, key -> pauseTimer(id, etag, key) }
    suspend fun resume(): Result<WorkTimer?> = change("resume") { id, etag, key -> resumeTimer(id, etag, key) }

    /**
     * Aenderung am bekannten Stand: mit `If-Match` (ein anderes Geraet hat inzwischen etwas geaendert -> 412 statt
     * Ueberschreiben) und Idempotency-Key (eine Wiederholung nach Netzabbruch liefert die erste Antwort). Bei 409/412
     * wird der aktuelle Stand geladen und der Fehler gemeldet; es wird nie automatisch erneut gesendet.
     */
    private suspend fun change(
        action: String,
        call: suspend com.ubodigat.ticketsystem.core.network.TicketApi.(id: String, etag: String?, key: String) -> WorkTimerResponse,
    ): Result<WorkTimer?> = timerMutex.withLock {
        val current = _timer.value ?: return@withLock Result.success(null)
        val etag = current.etag
        runIdempotent("timer-$action:${current.id}:${current.revision}") { key -> session.call { call(current.id, etag, key) } }
            .map(::accept)
            .onFailure { error -> if (error.isTimerConflict()) refreshLocked() }
    }

    /** Gestoppten Timer als Zeitbuchung mit Taetigkeit abschliessen. */
    suspend fun complete(request: CompleteTimerRequest): Result<Unit> = timerMutex.withLock {
        val current = _timer.value ?: return@withLock Result.success(Unit)
        runIdempotent("timer-complete:${current.id}:$request") { key -> session.call { completeTimer(current.id, request, key, current.etag) } }
            .map { }
            .onSuccess { setTimer(null) }
            .onFailure { error -> if (error.isTimerConflict()) refreshLocked() }
    }

    private fun Throwable.isTimerConflict() = this is ApiError.Server && (status == 409 || status == 412)

    private val _postponedTimerId = MutableStateFlow<String?>(null)
    /**
     * Gestoppter Timer, dessen Dokumentation auf "Spaeter" verschoben wurde. Wie im Web oeffnet sich der
     * Dialog sonst bei jedem gestoppten Timer von selbst; die Zeit bleibt bis zum Abschluss gestoppt stehen.
     */
    val postponedTimerId: StateFlow<String?> = _postponedTimerId.asStateFlow()
    fun postponeDocumentation(timerId: String) { _postponedTimerId.value = timerId }
    fun requestDocumentation() { _postponedTimerId.value = null }

    /** Erledigt-Status: persoenliche Aufgaben ueber /todos, Ticket-Aufgaben ueber /tickets/{id}/todos. */
    suspend fun setTodoDone(todo: Todo, done: Boolean) = (if (todo.kind == "ticket" && todo.ticketId != null) {
        session.call { updateTicketTodo(todo.ticketId, todo.id, buildJsonObject { put("done", JsonPrimitive(done)) }) }
    } else setTodoDone(todo.id, done)).onSuccess { _todosChanged.tryEmit(todo.id) }

    private fun setTimer(timer: WorkTimer?) {
        _timer.value = timer
        timerNotifier.update(timer)
    }

    fun clear() {
        revisionsSupported = false
        _clockOffsetMs.value = 0
        setTimer(null)
    }

    companion object {
        private const val NO_TIMER_ETAG = "\"timer-none\""
        /** Eigener Code der App: Start abgelehnt, weil bereits ein anderer Timer laeuft. */
        const val TIMER_ALREADY_RUNNING = "timer_already_running"
    }
}

class NotificationRepository(private val session: SessionManager) {
    suspend fun list(): Result<List<AppNotification>> = session.call { notifications().notifications }
    suspend fun markRead(id: String) = session.call { markRead(id) }
    suspend fun markAllRead() = session.call { markAllRead() }
}

/** Datei-Upload in Teilstuecken wie die Weboberflaeche (POST /uploads -> PUT chunks -> POST complete). */
class UploadRepository(private val session: SessionManager) {
    suspend fun uploadToTicket(ticketId: String, file: PickedFile, messageId: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        val size = file.size
        if (size <= 0) return@withContext Result.failure(ApiError.Unexpected(IOException("unknown attachment size")))
        session.call {
            val upload = startUpload(
                StartUploadRequest(ticketId = ticketId, messageId = messageId, filename = file.name, mimeType = file.mimeType, sizeBytes = size),
            )
            val chunkSize = upload.chunkBytes.coerceAtLeast(1)
            file.open().buffer().use { source ->
                var part = 0
                var remaining = size
                while (remaining > 0) {
                    val bytes = source.readByteArray(minOf(remaining, chunkSize.toLong()))
                    uploadChunk(upload.id, part, bytes)
                    remaining -= bytes.size
                    part++
                }
            }
            completeUpload(upload.id)
            Unit
        }
    }
}
