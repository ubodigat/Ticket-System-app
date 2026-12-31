package com.ubodigat.ticketsystem.core.network

import io.ktor.http.HttpHeaders
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Prueft Parsing und Fehlerabbildung gegen Antworten im Format des echten Servers (Fastify v2-API). */
class TicketApiTest {
    private val server = FakeServer()
    private val api = server.api()

    @Test
    fun ticketListParsesSnakeCaseAndIgnoresUnknownFields() = runTest {
        server.enqueue(200, """{"tickets":[{"id":"t1","ticket_number":"2026-0001","title":"Drucker","status":"Neu","priority":"Hoch",
            "assigned_to_user_id":null,"sla_due_at":"2026-12-22T10:00:00.000Z","something_new":42}],"next_cursor":"abc"}""")
        val page = api.tickets(limit = 50)
        assertEquals(1, page.tickets.size)
        assertEquals("2026-0001", page.tickets[0].ticketNumber)
        assertEquals("2026-12-22T10:00:00.000Z", page.tickets[0].dueAt)
        assertNull(page.tickets[0].assignedToUserId)
        assertEquals("abc", page.nextCursor)
        val url = server.requests.single().url
        assertEquals("/api/v2/tickets", url.encodedPath)
        assertEquals("limit=50", url.encodedQuery)
    }

    @Test
    fun ticketScopeIsSentToTheServer() = runTest {
        server.enqueue(200, """{"tickets":[],"next_cursor":null}""")
        api.tickets(scope = "mine")
        assertEquals("mine", server.requests.single().url.parameters["scope"])
    }

    @Test
    fun ticketExtraFiltersAreSentToTheServer() = runTest {
        server.enqueue(200, """{"tickets":[],"next_cursor":null}""")
        api.tickets(priority = "Hoch", category = "IT", locationId = "123e4567-e89b-42d3-a456-426614174000")
        val parameters = server.requests.single().url.parameters
        assertEquals("Hoch", parameters["priority"])
        assertEquals("IT", parameters["category"])
        assertEquals("123e4567-e89b-42d3-a456-426614174000", parameters["location_id"])
    }

    @Test
    fun sharedTodoRequestUsesServerRecipientField() {
        val body = AppJson.encodeToString(
            CreateTodoRequest.serializer(),
            CreateTodoRequest("Prüfung", recipientIds = listOf("123e4567-e89b-42d3-a456-426614174000")),
        )
        assertTrue("\"recipient_ids\":[\"123e4567-e89b-42d3-a456-426614174000\"]" in body)
    }

    @Test
    fun recurringTodoContractUsesServerFields() = runTest {
        server.enqueue(200, """{"rules":[{"id":"rule-1","content":"Prüfen","interval_unit":"week","interval_count":2,
            "next_run_at":"2027-01-05T08:00:00.000Z","recipient_ids":[],"active":1}]}""")
        val rule = api.recurringTodos().rules.single()
        assertEquals("week", rule.intervalUnit)
        assertEquals(2, rule.intervalCount)
        assertTrue(rule.active)
        server.enqueue(201, """{"id":"rule-2"}""")
        val request = CreateRecurringTodoRequest("Prüfen", intervalUnit = "month", intervalCount = 1,
            nextRunAt = "2027-02-01T08:00:00.000Z")
        assertEquals("rule-2", api.createRecurringTodo(request).id)
        assertEquals("/api/v2/todos/recurring", server.requests.last().url.encodedPath)
        val body = AppJson.encodeToString(CreateRecurringTodoRequest.serializer(), request)
        assertTrue("\"next_run_at\":\"2027-02-01T08:00:00.000Z\"" in body)
    }

    @Test
    fun maintenancePlanAndRecordFollowServerContract() = runTest {
        server.enqueue(200, """{"plans":[{"id":"p1","device_id":"d1","kind":"inspection","title":"Prüfung",
            "interval_months":12,"next_due":"2027-01-10","active":1,"checklist":[]}],"records":[]}""")
        val response = api.deviceMaintenance("d1")
        assertEquals("inspection", response.plans.single().kind)
        assertTrue(response.plans.single().active)
        assertEquals("/api/v2/devices/d1/maintenance", server.requests.last().url.encodedPath)

        server.enqueue(201, """{"id":"p2"}""")
        val plan = CreateMaintenancePlanRequest("inspection", "Prüfung", 12, "2027-01-10")
        assertEquals("p2", api.createMaintenancePlan("d1", plan).id)
        assertEquals("/api/v2/devices/d1/maintenance-plans", server.requests.last().url.encodedPath)
        assertTrue("\"interval_months\":12" in AppJson.encodeToString(CreateMaintenancePlanRequest.serializer(), plan))

        server.enqueue(200, """{"success":true}""")
        api.updateMaintenancePlan("p2", plan.copy(title = "Jährliche Prüfung"))
        assertEquals("/api/v2/maintenance-plans/p2", server.requests.last().url.encodedPath)

        server.enqueue(200, """{"success":true}""")
        api.setMaintenancePlanActive("p2", false)
        assertEquals("/api/v2/maintenance-plans/p2", server.requests.last().url.encodedPath)

        server.enqueue(201, """{"id":"r1","next_due":"2028-01-10"}""")
        val record = CreateMaintenanceRecordRequest("p2", "inspection", "Prüfung", "2027-01-10", "passed", cost = 19.5, performedBy = "Technik")
        assertEquals("r1", api.createMaintenanceRecord("d1", record).id)
        val recordBody = AppJson.encodeToString(CreateMaintenanceRecordRequest.serializer(), record)
        assertTrue("\"cost\":19.5" in recordBody)
        assertTrue("\"performed_by\":\"Technik\"" in recordBody)
        assertEquals("/api/v2/devices/d1/maintenance-records", server.requests.last().url.encodedPath)
    }

    @Test
    fun inventoryAuditReadsAndWritesFollowServerContract() = runTest {
        server.enqueue(200, """{"audits":[{"id":"a1","title":"Inventur","status":"open","expected":2,"found":1,"missing":1,"unexpected":0}]}""")
        val list = api.inventoryAudits()
        assertEquals(1, list.audits.size)
        assertEquals(1, list.audits.single().missing)
        assertEquals("/api/v2/inventory-audits", server.requests.last().url.encodedPath)

        server.enqueue(200, """{"audit":{"id":"a1","title":"Inventur","status":"open"},"items":[
            {"id":"i1","device_id":"d1","expected":true,"found_at":null,"inventory_number":"IT-1","name":"Laptop"}]}""")
        val detail = api.inventoryAudit("a1")
        assertEquals("IT-1", detail.items.single().inventoryNumber)
        assertTrue(detail.items.single().expected)
        assertEquals("/api/v2/inventory-audits/a1", server.requests.last().url.encodedPath)

        server.enqueue(201, """{"id":"a2","expected":2}""")
        val created = api.createInventoryAudit(CreateInventoryAuditRequest("Inventur"))
        assertEquals("a2", created.id)

        server.enqueue(200, """{"result":"found","item_id":"i1","device":null}""")
        assertEquals("found", api.scanInventoryAudit("a1", InventoryScanRequest("IT-1")).result)
        assertEquals("/api/v2/inventory-audits/a1/scan", server.requests.last().url.encodedPath)

        server.enqueue(200, """{"success":true}""")
        api.markInventoryItem("a1", "i1", true)
        assertEquals("/api/v2/inventory-audits/a1/items/i1", server.requests.last().url.encodedPath)

        server.enqueue(200, """{"success":true,"moved":0,"conditions":0,"missing":0}""")
        assertTrue(api.closeInventoryAudit("a1", CloseInventoryAuditRequest()).success)
        assertEquals("/api/v2/inventory-audits/a1/close", server.requests.last().url.encodedPath)
    }

    @Test
    fun ticketTodoCreationUsesTicketRouteAndIdempotencyKey() = runTest {
        server.enqueue(201, """{"id":"todo-1"}""")
        val created = api.createTicketTodo("ticket/1", CreateTicketTodoRequest("Prüfen", "123e4567-e89b-42d3-a456-426614174000"), "todo-request-1")
        assertEquals("todo-1", created.id)
        assertEquals("/api/v2/tickets/ticket%2F1/todos", server.requests.single().url.encodedPath)
        assertEquals("todo-request-1", server.requests.single().headers[TicketApi.IDEMPOTENCY_HEADER])
        assertTrue("\"assignee_user_id\":\"123e4567-e89b-42d3-a456-426614174000\"" in AppJson.encodeToString(CreateTicketTodoRequest.serializer(), CreateTicketTodoRequest("Prüfen", "123e4567-e89b-42d3-a456-426614174000")))
    }

    @Test
    fun ticketTodoUpdateUsesTicketScopedRoute() = runTest {
        server.enqueue(200, """{"success":true}""")
        api.updateTicketTodo("ticket/1", "todo/2", buildJsonObject { put("assignee_user_id", JsonNull) })
        assertEquals("/api/v2/tickets/ticket%2F1/todos/todo%2F2", server.requests.single().url.encodedPath)
    }

    @Test
    fun ticketTodoDeletionUsesTicketScopedRoute() = runTest {
        server.enqueue(200, """{"success":true}""")
        api.deleteTicketTodo("ticket/1", "todo/2")
        assertEquals("/api/v2/tickets/ticket%2F1/todos/todo%2F2", server.requests.single().url.encodedPath)
    }

    @Test
    fun pathSegmentsAreEncoded() = runTest {
        server.enqueue(200, """{"messages":[]}""")
        api.messages("a/b c")
        assertEquals("/api/v2/tickets/a%2Fb%20c/messages", server.requests.single().url.encodedPath)
    }

    @Test
    fun workTimeSummaryParsesServerTotalsAndDays() = runTest {
        server.enqueue(200, """{"month":"2026-12","month_minutes":6755,"today_minutes":204,"week_minutes":1575,
            "daily_minutes":[{"day":"2026-12-21","minutes":204}]}""")
        val summary = api.workTimeSummary("2026-12")
        assertEquals(6755, summary.monthMinutes)
        assertEquals(204, summary.dailyMinutes.single().minutes)
        assertEquals("2026-12", server.requests.single().url.parameters["month"])
    }

    @Test
    fun workTimeHistoryUsesMonthAndCursorAndRequiresPagingMetadata() = runTest {
        server.enqueue(200, """{"entries":[{"id":"entry-1","kind":"ticket","minutes":45,"activity":"Prüfung"}],"next_cursor":"next-1"}""")
        val first = api.workTimeHistory("2026-12", limit = 50)
        assertEquals("entry-1", first.entries.single().id)
        assertEquals("next-1", first.nextCursor)
        assertEquals("/api/v2/work-time-entries/history", server.requests.last().url.encodedPath)
        assertEquals("2026-12", server.requests.last().url.parameters["month"])
        assertEquals("50", server.requests.last().url.parameters["limit"])

        server.enqueue(200, """{"entries":[],"next_cursor":null}""")
        val last = api.workTimeHistory("2026-12", cursor = first.nextCursor)
        assertNull(last.nextCursor)
        assertEquals("next-1", server.requests.last().url.parameters["cursor"])
    }

    @Test
    fun mariadbZeroAndOneAreReadAsBooleans() = runTest {
        server.enqueue(200, """{"categories":[{"id":"c1","name":"IT","archived":0,"show_in_portal":1,"custom_fields":[]},
            {"id":"c2","name":"Alt","archived":1,"show_in_portal":true}]}""")
        val categories = api.categories().categories
        assertFalse(categories[0].archived)
        assertTrue(categories[0].showInPortal)
        assertTrue(categories[1].archived)
    }

    @Test
    fun advancedMfaLoginResponseIsRecognized() = runTest {
        server.enqueue(200, """{"mfaRequired":true,"advancedMfa":true,"mfaToken":"tok"}""")
        val response = api.login(LoginRequest("max", "secret"))
        assertTrue(response.mfaRequired)
        assertTrue(response.advancedMfa)
        assertEquals("tok", response.mfaToken)
    }

    @Test
    fun serverErrorCodeIsMapped() = runTest {
        server.enqueue(403, """{"error":"module_disabled"}""")
        val error = apiCall { api.devices() }.exceptionOrNull()
        assertIs<ApiError.Server>(error)
        assertEquals(403, error.status)
        assertEquals("module_disabled", error.code)
    }

    @Test
    fun problemJson401BecomesUnauthorizedWithDetail() = runTest {
        server.enqueue(401, """{"title":"Unauthorized","detail":"Session expired","status":401}""", "application/problem+json")
        val error = apiCall { api.me() }.exceptionOrNull()
        assertIs<ApiError.Unauthorized>(error)
        assertEquals("Session expired", error.detail)
    }

    @Test
    fun rateLimitCarriesRetryAfter() = runTest {
        server.enqueue(429, """{"error":"too_many_attempts"}""", "application/json", HttpHeaders.RetryAfter to "30")
        val error = apiCall { api.login(LoginRequest("max", "x")) }.exceptionOrNull()
        assertIs<ApiError.Server>(error)
        assertEquals(30, error.retryAfterSeconds)
    }

    @Test
    fun htmlInsteadOfJsonIsUnexpectedNotACrash() = runTest {
        server.enqueue(200, "<html>nginx</html>", "text/html")
        assertIs<ApiError.Unexpected>(apiCall { api.publicSettings() }.exceptionOrNull())
    }

    @Test
    fun redirectsAreNotFollowed() = runTest {
        server.enqueue(302, "", "text/plain", HttpHeaders.Location to "https://evil.example.org/")
        val error = apiCall { api.me() }.exceptionOrNull()
        assertIs<ApiError.Server>(error)
        assertEquals(302, error.status)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun userAgentNamesAppAndVersion() = runTest {
        server.enqueue(200, """{"tickets":[],"next_cursor":null}""")
        api.tickets()
        assertEquals("ubodigat-Ticket-App/1.2.0 (Test)", server.requests.single().headers[HttpHeaders.UserAgent])
    }

    @Test
    fun oversizedDownloadIsRejectedBeforeReading() = runTest {
        server.enqueue(200, "x".repeat(2048), "image/png")
        assertTrue(apiCall { api.customAvatar("u1", maxBytes = 1024) }.isFailure)
    }

    @Test
    fun idempotencyKeyIsSentWhenGiven() = runTest {
        server.enqueue(201, """{"ticket":{"id":"t1","ticket_number":"2026-0001","title":"x","status":"Neu","priority":"Mittel"}}""")
        api.createTicket(CreateTicketRequest(title = "x", description = "y", priority = "Mittel"), idempotencyKey = "k-1")
        assertEquals("k-1", server.requests.single().headers[TicketApi.IDEMPOTENCY_HEADER])
    }
}
