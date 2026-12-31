package com.ubodigat.ticketsystem.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.network.AppJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // Material You ist auf unterstuetzten Android-Geraeten standardmaessig aktiv.
    val dynamicColor: Boolean = true,
    val appLock: Boolean = false,
)

/**
 * Nicht geheime Einstellungen: Serverprofile ohne Zugangsdaten, aktives Profil, Darstellung, App-Sperre.
 * Geheimnisse liegen ausschliesslich im [com.ubodigat.ticketsystem.core.platform.SecretStore].
 * Der [DataStore] kommt aus dem Plattformmodul (Dateipfad je Betriebssystem).
 */
class AppPreferences(private val store: DataStore<Preferences>) {

    val profiles: Flow<List<ServerProfile>> = store.data.map { decodeProfiles(it[PROFILES]) }
    val activeProfileId: Flow<String?> = store.data.map { it[ACTIVE_PROFILE] }
    val settings: Flow<AppSettings> = store.data.map {
        AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { mode -> mode.name == it[THEME] } ?: ThemeMode.SYSTEM,
            dynamicColor = it[DYNAMIC_COLOR] ?: true,
            appLock = it[APP_LOCK] ?: false,
        )
    }

    suspend fun currentProfiles(): List<ServerProfile> = profiles.first()

    suspend fun upsertProfile(profile: ServerProfile, makeActive: Boolean = true) {
        store.edit { prefs ->
            val list = decodeProfiles(prefs[PROFILES]).filterNot { it.id == profile.id } + profile
            prefs[PROFILES] = AppJson.encodeToString(ListSerializer(ServerProfile.serializer()), list)
            if (makeActive) prefs[ACTIVE_PROFILE] = profile.id
        }
    }

    suspend fun removeProfile(id: String) {
        store.edit { prefs ->
            val list = decodeProfiles(prefs[PROFILES]).filterNot { it.id == id }
            prefs[PROFILES] = AppJson.encodeToString(ListSerializer(ServerProfile.serializer()), list)
            if (prefs[ACTIVE_PROFILE] == id) {
                list.firstOrNull()?.let { prefs[ACTIVE_PROFILE] = it.id } ?: prefs.remove(ACTIVE_PROFILE)
            }
        }
    }

    suspend fun setActiveProfile(id: String) { store.edit { it[ACTIVE_PROFILE] = id } }
    suspend fun setThemeMode(mode: ThemeMode) { store.edit { it[THEME] = mode.name } }
    suspend fun setDynamicColor(enabled: Boolean) { store.edit { it[DYNAMIC_COLOR] = enabled } }
    suspend fun setAppLock(enabled: Boolean) { store.edit { it[APP_LOCK] = enabled } }

    private fun decodeProfiles(raw: String?): List<ServerProfile> = raw?.let {
        runCatching { AppJson.decodeFromString(ListSerializer(ServerProfile.serializer()), it) }.getOrNull()
    } ?: emptyList()

    private companion object {
        val PROFILES = stringPreferencesKey("profiles")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val APP_LOCK = booleanPreferencesKey("app_lock")
    }
}
