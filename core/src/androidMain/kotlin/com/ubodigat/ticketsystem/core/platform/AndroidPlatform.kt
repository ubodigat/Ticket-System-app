package com.ubodigat.ticketsystem.core.platform

import android.content.Context
import android.content.RestrictionsManager
import android.net.ConnectivityManager
import android.net.Network
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.koin.dsl.module

/** MDM-Vorgaben ueber RestrictionsManager (res/xml/app_restrictions.xml). */
class AndroidManagedConfig(private val context: Context) : ManagedConfig {
    override fun read(): ManagedValues {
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

class AndroidConnectivity(context: Context) : Connectivity {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    override fun isOnline(): Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(manager.activeNetwork != null) }
        }
        trySend(manager.activeNetwork != null)
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}

/**
 * Android-Bausteine fuer Koin. [appInfo] und [timerNotifier] liefert die App-Huelle (BuildConfig, Benachrichtigung).
 */
fun androidPlatformModule(context: Context, appInfo: AppInfo, timerNotifier: TimerNotifier) = module {
    single { appInfo }
    single<SecretStore> { AndroidSecretStore(context) }
    single<HttpEngineFactory> { OkHttpEngineFactory() }
    single<ManagedConfig> { AndroidManagedConfig(context) }
    single<Connectivity> { AndroidConnectivity(context) }
    single { timerNotifier }
    single { AndroidFiles(context) }
    single { AppDirs(FileSystem.SYSTEM, context.noBackupFilesDir.toOkioPath(), context.cacheDir.toOkioPath()) }
    single<DataStore<Preferences>> {
        PreferenceDataStoreFactory.createWithPath(
            produceFile = { context.filesDir.resolve("datastore/app_preferences.preferences_pb").toOkioPath() },
        )
    }
}
