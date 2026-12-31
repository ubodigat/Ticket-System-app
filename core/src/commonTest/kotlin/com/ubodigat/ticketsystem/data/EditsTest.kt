package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.model.TicketDetail
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class EditsTest {
    private val ticket = TicketDetail(
        id = "t1",
        ticketNumber = "1001",
        title = "Drucker",
        description = "Papierstau",
        priority = "Normal",
        category = "Hardware",
        assignedToUserId = "u1",
        assignedToUsername = "anna",
        customDueAt = "2026-12-24T10:00:00.000Z",
        locationId = "l1",
    )

    @Test
    fun unchangedTicketSendsNothing() {
        assertTrue(TicketEdit.from(ticket).changesFrom(ticket, includeDue = true).isEmpty())
    }

    @Test
    fun onlyChangedFieldsAreSent() {
        val changes = TicketEdit.from(ticket).copy(title = "  Drucker defekt ", priority = "Hoch").changesFrom(ticket, includeDue = true)
        assertEquals(setOf("title", "priority"), changes.keys)
        assertEquals(JsonPrimitive("Drucker defekt"), changes["title"])
    }

    @Test
    fun clearingSendsNull() {
        val changes = TicketEdit.from(ticket).copy(category = " ", assigneeId = null, locationId = null).changesFrom(ticket, includeDue = true)
        assertEquals(JsonNull, changes["category"])
        assertEquals(JsonNull, changes["assigned_to_user_id"])
        assertEquals(JsonNull, changes["assigned_to_username"])
        assertEquals(JsonNull, changes["location_id"])
    }

    @Test
    fun reassignSendsOnlyId() {
        val changes = TicketEdit.from(ticket).copy(assigneeId = "u2").changesFrom(ticket, includeDue = true)
        assertEquals(JsonPrimitive("u2"), changes["assigned_to_user_id"])
        assertFalse("assigned_to_username" in changes)
    }

    @Test
    fun dueIsOnlySentWithSlaModule() {
        val edit = TicketEdit.from(ticket).copy(dueAt = Instant.parse("2026-12-31T12:00:00Z"))
        assertFalse("custom_due_at" in edit.changesFrom(ticket, includeDue = false))
        assertEquals(JsonPrimitive("2026-12-31T12:00:00Z"), edit.changesFrom(ticket, includeDue = true)["custom_due_at"])
    }

    private val device = Device(id = "d1", inventoryNumber = "IT-0001", name = "Laptop", manufacturer = "Lenovo", categoryId = "c1")

    @Test
    fun deviceDraftValidation() {
        assertFalse(DeviceDraft(name = "Laptop").canSave) // Kategorie fehlt
        assertTrue(DeviceDraft(name = "Laptop", categoryId = "c1").canSave)
        assertFalse(DeviceDraft(name = "Laptop", categoryId = "c1", inventoryNumber = "IT 01").canSave)
    }

    @Test
    fun deviceCreateOmitsBlankFields() {
        val json = DeviceDraft(name = " Laptop ", categoryId = "c1", model = " ").toCreateJson()
        assertEquals(setOf("name", "category_id"), json.keys)
        assertEquals(JsonPrimitive("Laptop"), json["name"])
    }

    @Test
    fun deviceChangesOnlyDiff() {
        val draft = DeviceDraft.from(device)
        assertTrue(draft.changesFrom(device).isEmpty())
        val changes = draft.copy(manufacturer = "", serialNumber = "SN1").changesFrom(device)
        assertEquals(JsonNull, changes["manufacturer"])
        assertEquals(JsonPrimitive("SN1"), changes["serial_number"])
        assertEquals(2, changes.size)
    }

    @Test
    fun scannedCodeBecomesInventoryOrSerial() {
        assertEquals("IT-0042", DeviceDraft.fromScannedCode(" IT-0042 ").inventoryNumber)
        val url = DeviceDraft.fromScannedCode("https://x.example/d?id=1")
        assertEquals("", url.inventoryNumber)
        assertEquals("https://x.example/d?id=1", url.serialNumber)
    }
}
