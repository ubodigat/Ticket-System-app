package com.ubodigat.ticketsystem.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateInventoryAuditRequest(
    val title: String,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
)

@Serializable
data class InventoryScanRequest(
    val code: String,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("asset_condition") val assetCondition: String? = null,
    val note: String? = null,
)

@Serializable
data class InventoryItemPatch(val found: Boolean)

@Serializable
data class CloseInventoryAuditRequest(
    @SerialName("apply_locations") val applyLocations: Boolean = false,
    @SerialName("apply_conditions") val applyConditions: Boolean = false,
    @SerialName("missing_status") val missingStatus: String? = null,
)
