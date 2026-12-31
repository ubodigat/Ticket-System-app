package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.model.MaintenanceChecklistItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateMaintenancePlanRequest(
    val kind: String,
    val title: String,
    @SerialName("interval_months") val intervalMonths: Int,
    @SerialName("next_due") val nextDue: String,
    @SerialName("responsible_user_id") val responsibleUserId: String? = null,
    @SerialName("reminder_days") val reminderDays: Int? = null,
    val checklist: List<MaintenanceChecklistItem> = emptyList(),
    val active: Boolean = true,
)

@Serializable
data class CreateMaintenanceRecordRequest(
    @SerialName("plan_id") val planId: String? = null,
    val kind: String,
    val title: String,
    @SerialName("performed_on") val performedOn: String,
    val result: String = "done",
    val cost: Double? = null,
    @SerialName("performed_by") val performedBy: String? = null,
    val checklist: List<MaintenanceChecklistItem> = emptyList(),
    val notes: String? = null,
    @SerialName("ticket_id") val ticketId: String? = null,
)
