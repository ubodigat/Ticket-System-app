package com.ubodigat.ticketsystem.core.security

import android.content.Context
import android.content.RestrictionsManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Vom MDM vorgegebene Werte (res/xml/app_restrictions.xml, Plan v2 §6). Ohne MDM sind alle Werte leer bzw. Standard. */
data class ManagedValues(
    val serverUrl: String? = null,
    val serverName: String? = null,
    val certPin: String? = null,
    val requireAppLock: Boolean = false,
    val blockScreenshots: Boolean = false,
    val allowAdditionalServers: Boolean = true,
)

@Singleton
class ManagedConfig @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun read(): ManagedValues {
        val manager = context.getSystemService(RestrictionsManager::class.java) ?: return ManagedValues()
        val bundle = manager.applicationRestrictions ?: return ManagedValues()
        return ManagedValues(
            serverUrl = bundle.getString("server_url")?.takeIf { it.isNotBlank() },
            serverName = bundle.getString("server_name")?.takeIf { it.isNotBlank() },
            certPin = bundle.getString("cert_pin")?.takeIf { it.isNotBlank() },
            requireAppLock = bundle.getBoolean("require_app_lock", false),
            blockScreenshots = bundle.getBoolean("block_screenshots", false),
            allowAdditionalServers = bundle.getBoolean("allow_additional_servers", true),
        )
    }
}
