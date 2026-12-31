package com.ubodigat.ticketsystem.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Server contract: routes/assets/audits.ts. No inventory business rules are inferred locally. */
@Serializable
data class InventoryAudit(
    val id: String,
    val title: String,
    val status: String,
    @SerialName("location_id") val locationId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("closed_at") val closedAt: String? = null,
    val expected: Int = 0,
    val found: Int = 0,
    val missing: Int = 0,
    val unexpected: Int = 0,
)

@Serializable
data class InventoryAuditsResponse(val audits: List<InventoryAudit> = emptyList())

@Serializable
data class InventoryAuditItem(
    val id: String,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("scanned_code") val scannedCode: String? = null,
    val expected: Boolean = false,
    @SerialName("found_at") val foundAt: String? = null,
    @SerialName("inventory_number") val inventoryNumber: String? = null,
    val name: String? = null,
    @SerialName("found_location_id") val foundLocationId: String? = null,
    @SerialName("asset_condition") val assetCondition: String? = null,
    val note: String? = null,
)

@Serializable
data class InventoryAuditDetailResponse(
    val audit: InventoryAudit,
    val items: List<InventoryAuditItem> = emptyList(),
)

@Serializable
data class InventoryAuditCreated(val id: String, val expected: Int = 0)

@Serializable
data class InventoryScanResponse(
    val result: String,
    @SerialName("item_id") val itemId: String,
    val device: Device? = null,
)

@Serializable
data class InventoryCloseResponse(
    val success: Boolean,
    val moved: Int = 0,
    val conditions: Int = 0,
    val missing: Int = 0,
)
