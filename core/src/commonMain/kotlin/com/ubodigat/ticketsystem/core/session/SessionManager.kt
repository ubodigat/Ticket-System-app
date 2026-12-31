package com.ubodigat.ticketsystem.core.session

import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.model.SettingsResponse
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.network.ApiError
import com.ubodigat.ticketsystem.core.network.AppJson
import com.ubodigat.ticketsystem.core.network.LoginRequest
import com.ubodigat.ticketsystem.core.network.LoginResponse
import com.ubodigat.ticketsystem.core.network.MfaCodeRequest
import com.ubodigat.ticketsystem.core.network.MfaFlowRequest
import com.ubodigat.ticketsystem.core.network.MfaVerifyRequest
import com.ubodigat.ticketsystem.core.network.TicketApi
import com.ubodigat.ticketsystem.core.network.apiCall
import com.ubodigat.ticketsystem.core.security.ManagedConfig
import com.ubodigat.ticketsystem.core.security.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object Loading : SessionState
    data object NoServer : SessionState
    data class SignedOut(val profile: ServerProfile, val reason: SignOutReason? = null) : SessionState
    data class SignedIn(
        val profile: ServerProfile,
        val user: AuthUser,
        val settings: SettingsResponse,
        /** true, wenn der Server beim Start nicht erreichbar war und mit zwischengespeicherten Daten gearbeitet wird. */
        val offline: Boolean = false,
    ) : SessionState
}

enum class SignOutReason { EXPIRED, USER }

/** Naechster Schritt der Anmeldung. */
sealed interface LoginStep {
    data object Done : LoginStep
    /** Sechsstelliger Code der Authenticator-App. */
    data class NeedTotp(internal val token: String, internal val advanced: Boolean) : LoginStep
    /** Passkey ist Pflicht (Server-Richtlinie). In der App erst mit Server-Erweiterung S3 moeglich. */
    data object PasskeyRequired : LoginStep
    /** Zweiter Faktor muss erst eingerichtet werden -> im Web erledigen. */
    data object EnrollmentRequired : LoginStep
}

/**
 * Zentrale Sitzungsverwaltung (Plan v2 §8 :core:session). Haelt das aktive Serverprofil und dessen Anmeldestatus.
 * Der Server bleibt die Instanz fuer Rechte und Sitzungsdauer; die App reagiert nur auf 401.
 */
@Singleton
class SessionManager @Inject constructor(
    private val preferences: AppPreferences,
    private val clients: ApiClientFactory,
    private val storage: SecureStorage,
    private val managedConfig: ManagedConfig,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        scope.launch { restore() }
    }

    private suspend fun restore() {
        applyManagedServer()
        val profiles = preferences.currentProfiles()
        val activeId = preferences.activeProfileId.first()
        val profile = profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
        if (profile == null) {
            _state.value = SessionState.NoServer
            return
        }
        val client = clients.clientFor(profile)
        if (!client.cookies.hasSession(profile.baseUrl.toHttpUrl())) {
            _state.value = SessionState.SignedOut(profile)
            return
        }
        loadSignedIn(profile).onFailure { error ->
            val cachedUser = storage.get(profile.id, KEY_USER)?.let { runCatching { AppJson.decodeFromString(AuthUser.serializer(), it) }.getOrNull() }
            _state.value = if (error is ApiError.Offline && cachedUser != null) {
                SessionState.SignedIn(profile, cachedUser, cachedSettings(profile), offline = true)
            } else {
                SessionState.SignedOut(profile)
            }
        }
    }

    /** MDM-Vorgabe: Serverprofil automatisch anlegen (Plan v2 §6). */
    private suspend fun applyManagedServer() {
        val managed = managedConfig.read()
        val url = managed.serverUrl?.let { ApiClientFactory.normalizeBaseUrl(it) } ?: return
        val existing = preferences.currentProfiles().firstOrNull { it.managed }
        val profile = ServerProfile(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = managed.serverName ?: existing?.name ?: url,
            baseUrl = url,
            certPin = managed.certPin,
            managed = true,
        )
        if (profile != existing) preferences.upsertProfile(profile, makeActive = existing == null)
    }

    fun allowAdditionalServers(): Boolean = managedConfig.read().allowAdditionalServers

    private suspend fun loadSignedIn(profile: ServerProfile): Result<Unit> = withContext(Dispatchers.IO) {
        val api = clients.clientFor(profile).api
        apiCall {
            val user = api.me().user
            val settings = runCatching { api.settings() }.getOrElse { SettingsResponse() }
            storage.put(profile.id, KEY_USER, AppJson.encodeToString(AuthUser.serializer(), user))
            storage.put(profile.id, KEY_SETTINGS, AppJson.encodeToString(SettingsResponse.serializer(), settings))
            _state.value = SessionState.SignedIn(profile, user, settings)
        }
    }

    private fun cachedSettings(profile: ServerProfile): SettingsResponse =
        storage.get(profile.id, KEY_SETTINGS)?.let { runCatching { AppJson.decodeFromString(SettingsResponse.serializer(), it) }.getOrNull() }
            ?: SettingsResponse()

    suspend fun addServer(baseUrl: String, name: String, certPin: String?) {
        val profile = ServerProfile(id = UUID.randomUUID().toString(), name = name, baseUrl = baseUrl, certPin = certPin)
        preferences.upsertProfile(profile)
        _state.value = SessionState.SignedOut(profile)
    }

    suspend fun switchServer(profileId: String) {
        val profile = preferences.currentProfiles().firstOrNull { it.id == profileId } ?: return
        preferences.setActiveProfile(profileId)
        _state.value = SessionState.Loading
        restoreFor(profile)
    }

    private suspend fun restoreFor(profile: ServerProfile) {
        val client = clients.clientFor(profile)
        if (!client.cookies.hasSession(profile.baseUrl.toHttpUrl())) {
            _state.value = SessionState.SignedOut(profile)
            return
        }
        loadSignedIn(profile).onFailure { _state.value = SessionState.SignedOut(profile) }
    }

    /** Neues Profil anlegen: aktuelles abmelden-frei verlassen und zur Serverauswahl. */
    fun showAddServer() {
        _state.value = SessionState.NoServer
    }

    suspend fun cancelAddServer() {
        val activeId = preferences.activeProfileId.first() ?: return
        switchServer(activeId)
    }

    suspend fun login(username: String, password: String): Result<LoginStep> {
        val profile = currentProfile() ?: return Result.failure(IllegalStateException("no profile"))
        val api = clients.clientFor(profile).api
        return apiCall { api.login(LoginRequest(username.trim(), password)) }.mapCatching { handleLogin(profile, api, it) }
    }

    suspend fun submitTotp(step: LoginStep.NeedTotp, code: String): Result<LoginStep> {
        val profile = currentProfile() ?: return Result.failure(IllegalStateException("no profile"))
        val api = clients.clientFor(profile).api
        return apiCall {
            if (step.advanced) {
                api.mfaTotp(MfaCodeRequest(step.token, code))
                api.mfaFinish(MfaFlowRequest(step.token))
            } else {
                api.mfaVerify(MfaVerifyRequest(step.token, code))
            }
        }.mapCatching { handleLogin(profile, api, it) }
    }

    private suspend fun handleLogin(profile: ServerProfile, api: TicketApi, response: LoginResponse): LoginStep {
        val token = response.mfaToken
        if (response.mfaRequired && token != null) {
            if (!response.advancedMfa) return LoginStep.NeedTotp(token, advanced = false)
            val status = api.mfaStatus(MfaFlowRequest(token))
            return when {
                status.satisfied -> {
                    val finished = api.mfaFinish(MfaFlowRequest(token))
                    handleLogin(profile, api, finished)
                }
                status.enrollmentRequired -> LoginStep.EnrollmentRequired
                status.hasTotp -> LoginStep.NeedTotp(token, advanced = true)
                status.hasPasskey -> LoginStep.PasskeyRequired
                else -> LoginStep.EnrollmentRequired
            }
        }
        if (!response.success) throw ApiError.Unauthorized()
        loadSignedIn(profile).getOrThrow()
        return LoginStep.Done
    }

    /** Abmelden: Sitzung serverseitig widerrufen, dann Cookies, Schluessel und Zwischenspeicher loeschen (Plan v2 §5). */
    suspend fun logout() {
        val profile = currentProfile() ?: return
        val client = clients.clientFor(profile)
        apiCall { client.api.logout() }
        client.cookies.clear()
        storage.wipe(profile.id)
        clients.forget(profile.id)
        _state.value = SessionState.SignedOut(profile, SignOutReason.USER)
    }

    suspend fun removeServer(profileId: String) {
        val profile = preferences.currentProfiles().firstOrNull { it.id == profileId } ?: return
        apiCall { clients.clientFor(profile).api.logout() }
        storage.wipe(profileId)
        clients.forget(profileId)
        preferences.removeProfile(profileId)
        restore()
    }

    /** Von Repositories aufgerufen, wenn der Server 401 meldet (Sitzung abgelaufen, widerrufen, Konto gesperrt). */
    fun onSessionExpired() {
        val current = _state.value as? SessionState.SignedIn ?: return
        clients.clientFor(current.profile).cookies.clear()
        _state.value = SessionState.SignedOut(current.profile, SignOutReason.EXPIRED)
    }

    suspend fun refreshSettings() {
        val current = _state.value as? SessionState.SignedIn ?: return
        loadSignedIn(current.profile)
    }

    fun currentProfile(): ServerProfile? = when (val s = _state.value) {
        is SessionState.SignedIn -> s.profile
        is SessionState.SignedOut -> s.profile
        else -> null
    }

    /** API des angemeldeten Profils. */
    fun api(): TicketApi {
        val profile = (_state.value as? SessionState.SignedIn)?.profile ?: throw ApiError.Unauthorized()
        return clients.clientFor(profile).api
    }

    /** API-Aufruf mit einheitlicher Fehlerbehandlung; 401 fuehrt zur Anmeldung zurueck. */
    suspend fun <T> call(block: suspend TicketApi.() -> T): Result<T> =
        apiCall { api().block() }.onFailure { if (it is ApiError.Unauthorized) onSessionExpired() }

    private companion object {
        const val KEY_USER = "user"
        const val KEY_SETTINGS = "settings"
    }
}
