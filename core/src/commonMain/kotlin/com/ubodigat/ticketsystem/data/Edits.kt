package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.model.Device
import com.ubodigat.ticketsystem.core.model.TicketDetail
import com.ubodigat.ticketsystem.core.time.ServerTime
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Instant

// Formularinhalte -> PATCH-Koerper. Gesendet werden nur geaenderte Felder (der Server protokolliert jede Aenderung
// einzeln und benachrichtigt danach); "leer" wird als null gesendet, damit der Wert geloescht wird.

private fun JsonObjectBuilder.putNullable(key: String, value: String?) {
    put(key, value?.let(::JsonPrimitive) ?: JsonNull)
}

private fun String?.blankToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** Bearbeitbare Felder eines Tickets (routes/tickets/detail.ts updateTicketSchema, nur Support-Konten). */
data class TicketEdit(
    val title: String,
    val description: String,
    val priority: String,
    val category: String?,
    val assigneeId: String?,
    val dueAt: Instant?,
    val locationId: String?,
) {
    /** Nur geaenderte Felder; [includeDue] = Modul "Loesungsfristen" aktiv (sonst ignoriert der Server die Frist). */
    fun changesFrom(original: TicketDetail, includeDue: Boolean): JsonObject = buildJsonObject {
        val newTitle = title.trim()
        val newDescription = description.trim()
        if (newTitle != original.title) put("title", JsonPrimitive(newTitle))
        if (newDescription != original.description) put("description", JsonPrimitive(newDescription))
        if (priority != original.priority) put("priority", JsonPrimitive(priority))
        if (category.blankToNull() != original.category.blankToNull()) putNullable("category", category.blankToNull())
        if (assigneeId != original.assignedToUserId) {
            // Der Server ermittelt den Benutzernamen selbst aus der ID.
            putNullable("assigned_to_user_id", assigneeId)
            if (assigneeId == null) put("assigned_to_username", JsonNull)
        }
        if (includeDue && dueAt != ServerTime.parse(original.customDueAt)) putNullable("custom_due_at", dueAt?.toString())
        if (locationId != original.locationId) putNullable("location_id", locationId)
    }

    companion object {
        fun from(ticket: TicketDetail) = TicketEdit(
            title = ticket.title,
            description = ticket.description,
            priority = ticket.priority,
            category = ticket.category,
            assigneeId = ticket.assignedToUserId,
            dueAt = ServerTime.parse(ticket.customDueAt),
            locationId = ticket.locationId,
        )
    }
}

/** Formular "Geraet anlegen/bearbeiten" (routes/assets/devices.ts deviceInputSchema). */
data class DeviceDraft(
    val name: String = "",
    val categoryId: String? = null,
    /** Leer: der Server vergibt die naechste Nummer. */
    val inventoryNumber: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val serialNumber: String = "",
    val locationId: String? = null,
    val locationDetail: String = "",
    val costCenter: String = "",
    val notes: String = "",
) {
    val inventoryNumberValid get() = inventoryNumber.trim().let { it.length <= 64 && INVENTORY.matches(it) }
    val canSave get() = name.isNotBlank() && name.length <= 255 && categoryId != null && inventoryNumberValid

    fun toCreateJson(): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(name.trim()))
        put("category_id", JsonPrimitive(categoryId.orEmpty()))
        inventoryNumber.blankToNull()?.let { put("inventory_number", JsonPrimitive(it)) }
        texts().forEach { (key, value) -> value.blankToNull()?.let { put(key, JsonPrimitive(it)) } }
        locationId?.let { put("location_id", JsonPrimitive(it)) }
    }

    fun changesFrom(original: Device): JsonObject = buildJsonObject {
        if (name.trim() != original.name) put("name", JsonPrimitive(name.trim()))
        if (categoryId != null && categoryId != original.categoryId) put("category_id", JsonPrimitive(categoryId))
        inventoryNumber.blankToNull()?.let { if (it != original.inventoryNumber) put("inventory_number", JsonPrimitive(it)) }
        val before = from(original).texts().toMap()
        texts().forEach { (key, value) -> if (value.blankToNull() != before[key].blankToNull()) putNullable(key, value.blankToNull()) }
        if (locationId != original.locationId) putNullable("location_id", locationId)
    }

    private fun texts(): List<Pair<String, String>> = listOf(
        "manufacturer" to manufacturer, "model" to model, "serial_number" to serialNumber,
        "location_detail" to locationDetail, "cost_center" to costCenter, "notes" to notes,
    )

    companion object {
        private val INVENTORY = Regex("^[A-Za-z0-9_./-]*$")

        fun from(device: Device) = DeviceDraft(
            name = device.name,
            categoryId = device.categoryId,
            inventoryNumber = device.inventoryNumber,
            manufacturer = device.manufacturer.orEmpty(),
            model = device.model.orEmpty(),
            serialNumber = device.serialNumber.orEmpty(),
            locationId = device.locationId,
            locationDetail = device.locationDetail.orEmpty(),
            costCenter = device.costCenter.orEmpty(),
            notes = device.notes.orEmpty(),
        )

        /**
         * Neues Geraet aus einem unbekannten Scan: passt der Code zum Format der Inventarnummer, wird er dazu,
         * sonst zur Seriennummer (der Server sucht Scans in beiden Feldern).
         */
        fun fromScannedCode(code: String): DeviceDraft {
            val trimmed = code.trim()
            return if (trimmed.length <= 64 && INVENTORY.matches(trimmed)) DeviceDraft(inventoryNumber = trimmed)
            else DeviceDraft(serialNumber = trimmed.take(128))
        }
    }
}
