package com.ubodigat.ticketsystem.core.model

import com.ubodigat.ticketsystem.core.network.FlexBoolean
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Route contract: assets/maintenance.ts. Dates are server calendar dates (YYYY-MM-DD). */
@Serializable
data class MaintenanceChecklistItem(val label: String, val ok: Boolean? = null)

@Serializable
data class MaintenancePlan(
    val id: String,
    @SerialName("device_id") val deviceId: String,
    val kind: String,
    val title: String,
    @SerialName("interval_months") val intervalMonths: Int,
    @SerialName("next_due") val nextDue: String,
    @SerialName("last_done") val lastDone: String? = null,
    @SerialName("responsible_user_id") val responsibleUserId: String? = null,
    @SerialName("reminder_days") val reminderDays: Int = 14,
    @Serializable(with = FlexBoolean::class) val active: Boolean = true,
    val checklist: List<MaintenanceChecklistItem> = emptyList(),
)

@Serializable
data class MaintenanceRecord(
    val id: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("plan_id") val planId: String? = null,
    val kind: String,
    val title: String,
    @SerialName("performed_on") val performedOn: String,
    val result: String,
    val cost: JsonElement? = null,
    @SerialName("performed_by") val performedBy: String? = null,
    val checklist: List<MaintenanceChecklistItem> = emptyList(),
    val notes: String? = null,
    @SerialName("ticket_id") val ticketId: String? = null,
)

@Serializable
data class DeviceMaintenanceResponse(
    val plans: List<MaintenancePlan> = emptyList(),
    val records: List<MaintenanceRecord> = emptyList(),
)

@Serializable
data class MaintenanceSaved(val id: String, @SerialName("next_due") val nextDue: String? = null)
