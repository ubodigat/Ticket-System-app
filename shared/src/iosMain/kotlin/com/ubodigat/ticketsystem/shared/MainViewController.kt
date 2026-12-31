package com.ubodigat.ticketsystem.shared

import androidx.compose.ui.window.ComposeUIViewController
import com.ubodigat.ticketsystem.core.di.coreModule
import com.ubodigat.ticketsystem.core.platform.iosAppInfo
import com.ubodigat.ticketsystem.core.platform.iosPlatformModule
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.shared.di.uiModule
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIViewController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.experimental.ExperimentalNativeApi

private var started = false

@OptIn(ExperimentalNativeApi::class)
private fun startOnce() {
    if (started) return
    started = true
    startKoin {
        modules(iosPlatformModule(iosAppInfo(isDebug = Platform.isDebugBinary)), coreModule, uiModule)
    }
    // App-Sperre: Vorder-/Hintergrund der ganzen App (wie ProcessLifecycleOwner auf Android).
    val appLock = KoinPlatform.getKoin().get<AppLock>()
    val center = NSNotificationCenter.defaultCenter
    val queue = NSOperationQueue.mainQueue
    center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, queue) { _ -> appLock.onBackground() }
    center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, queue) { _ -> appLock.onForeground() }
}

/** Face ID / Touch ID, ersatzweise Geraete-Code (wie BiometricPrompt mit DEVICE_CREDENTIAL). */
private fun authenticate(appLock: AppLock, reason: String) {
    LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { success, _ ->
        if (success) dispatch_async(dispatch_get_main_queue()) { appLock.unlock() }
    }
}

/** Einstieg fuer die iOS-App (iosApp/Sources/TicketSystemApp.swift). */
fun MainViewController(): UIViewController {
    startOnce()
    val appLock = KoinPlatform.getKoin().get<AppLock>()
    return ComposeUIViewController {
        App(onUnlock = { authenticate(appLock, "ubodigat Tickets") })
    }
}
