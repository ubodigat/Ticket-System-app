package com.ubodigat.ticketsystem.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.network.AppJson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_preferences")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // Standard aus: sonst ueberdeckt Material You die vom Server synchronisierte Akzentfarbe.
    val dynamicColor: Boolean = false,
    val appLock: Boolean = false,
)

/**
 * Nicht geheime Einstellungen (Plan v2 §8 :core:datastore): Serverprofile ohne Zugangsdaten, aktives Profil,
 * Darstellung, App-Sperre. Geheimnisse liegen ausschliesslich im SecureStorage.
 */
@Singleton
class AppPreferences @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val store get() = context.dataStore

    val profiles: Flow<List<ServerProfile>> = store.data.map { decodeProfiles(it[PROFILES]) }
    val activeProfileId: Flow<String?> = store.data.map { it[ACTIVE_PROFILE] }
    val settings: Flow<AppSettings> = store.data.map {
        AppSettings(
            themeMode = runCatching { ThemeMode.valueOf(it[THEME] ?: "") }.getOrDefault(ThemeMode.SYSTEM),
            dynamicColor = it[DYNAMIC_COLOR] ?: false,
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

    suspend fun setActiveProfile(id: String) = store.edit { it[ACTIVE_PROFILE] = id }
    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[THEME] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[DYNAMIC_COLOR] = enabled }
    suspend fun setAppLock(enabled: Boolean) = store.edit { it[APP_LOCK] = enabled }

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
