package com.ubodigat.ticketsystem.core.platform

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.dispatch_get_main_queue

/** MDM-Vorgaben ueber "Managed App Configuration" (UserDefaults-Schluessel com.apple.configuration.managed). */
class IosManagedConfig : ManagedConfig {
    override fun read(): ManagedValues {
        val values = NSUserDefaults.standardUserDefaults.dictionaryForKey("com.apple.configuration.managed") ?: return ManagedValues()
        fun string(key: String) = (values[key] as? String)?.takeIf { it.isNotBlank() }
        fun bool(key: String, default: Boolean) = (values[key] as? Boolean) ?: (values[key] as? NSNumber)?.boolValue ?: default
        return ManagedValues(
            serverUrl = string("server_url"),
            serverName = string("server_name"),
            certPin = string("cert_pin"),
            requireAppLock = bool("require_app_lock", false),
            blockScreenshots = bool("block_screenshots", false),
            allowAdditionalServers = bool("allow_additional_servers", true),
        )
    }
}

class IosConnectivity : Connectivity {
    override fun isOnline(): Flow<Boolean> = callbackFlow {
        val monitor = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(monitor) { path -> trySend(nw_path_get_status(path) == nw_path_status_satisfied) }
        nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
        nw_path_monitor_start(monitor)
        awaitClose { nw_path_monitor_cancel(monitor) }
    }.distinctUntilChanged()
}

/** App-Version aus dem Bundle (MARKETING_VERSION, gemeinsam mit Android aus gradle.properties). */
fun iosAppInfo(isDebug: Boolean): AppInfo = AppInfo(
    version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0",
    platform = "iOS",
    isDebug = isDebug,
)

private fun appDirectory(kind: ULong, excludeFromBackup: Boolean): Path {
    val manager = NSFileManager.defaultManager
    val url = manager.URLsForDirectory(kind, NSUserDomainMask).first() as NSURL
    val dir = url.URLByAppendingPathComponent("TicketSystem", isDirectory = true)!!
    manager.createDirectoryAtURL(dir, withIntermediateDirectories = true, attributes = null, error = null)
    if (excludeFromBackup) dir.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    return dir.path!!.toPath()
}

/** iOS-Bausteine fuer Koin. */
fun iosPlatformModule(appInfo: AppInfo, timerNotifier: TimerNotifier = IosTimerNotifier()) = module {
    single { appInfo }
    single<SecretStore> { KeychainSecretStore() }
    single<HttpEngineFactory> { DarwinEngineFactory() }
    single<ManagedConfig> { IosManagedConfig() }
    single<Connectivity> { IosConnectivity() }
    single { timerNotifier }
    single {
        AppDirs(
            fileSystem = FileSystem.SYSTEM,
            files = appDirectory(NSApplicationSupportDirectory, excludeFromBackup = true),
            cache = appDirectory(NSCachesDirectory, excludeFromBackup = true),
        )
    }
    single<DataStore<Preferences>> {
        val dirs = get<AppDirs>()
        PreferenceDataStoreFactory.createWithPath(produceFile = { dirs.files / "app_preferences.preferences_pb" })
    }
}
