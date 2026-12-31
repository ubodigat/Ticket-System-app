package com.ubodigat.ticketsystem

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ubodigat.ticketsystem.core.di.coreModule
import com.ubodigat.ticketsystem.core.notification.TimerNotificationController
import com.ubodigat.ticketsystem.core.platform.AppInfo
import com.ubodigat.ticketsystem.core.platform.androidPlatformModule
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.shared.di.uiModule
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class TicketApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val appInfo = AppInfo(version = BuildConfig.VERSION_NAME, platform = "Android", isDebug = BuildConfig.DEBUG)
        startKoin {
            androidContext(this@TicketApplication)
            modules(
                androidPlatformModule(this@TicketApplication, appInfo, TimerNotificationController(this@TicketApplication)),
                coreModule,
                uiModule,
            )
        }
        // App-Sperre: Vorder-/Hintergrund des ganzen Prozesses (nicht einzelner Activities).
        val appLock = get<AppLock>()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = appLock.onForeground()
            override fun onStop(owner: LifecycleOwner) = appLock.onBackground()
        })
    }
}
