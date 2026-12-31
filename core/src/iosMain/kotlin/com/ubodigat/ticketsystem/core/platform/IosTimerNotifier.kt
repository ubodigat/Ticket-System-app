package com.ubodigat.ticketsystem.core.platform

import com.ubodigat.ticketsystem.core.model.WorkTimer
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

/**
 * iOS kennt keine dauerhafte Benachrichtigung wie Android. Stattdessen erinnert eine lokale Mitteilung, wenn die
 * Zeiterfassung nach [REMINDER_SECONDS] noch laeuft (vergessene Timer). Inhalt bewusst ohne Ticketdaten (Sperrbildschirm).
 * Gestoppte, pausierte oder beendete Timer entfernen die Erinnerung.
 */
class IosTimerNotifier : TimerNotifier {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    private var scheduledFor: String? = null
    private var asked = false

    override fun update(timer: WorkTimer?) {
        val running = timer?.takeIf { it.stoppedAt == null && !it.isPaused }
        if (running == null) {
            if (scheduledFor != null) {
                center.removePendingNotificationRequestsWithIdentifiers(listOf(ID))
                center.removeDeliveredNotificationsWithIdentifiers(listOf(ID))
                scheduledFor = null
            }
            return
        }
        if (scheduledFor == running.id) return
        scheduledFor = running.id
        if (!asked) {
            asked = true
            center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { _, _ -> schedule() }
        } else schedule()
    }

    private fun schedule() {
        val german = (NSLocale.preferredLanguages.firstOrNull() as? String)?.startsWith("de") == true
        val content = UNMutableNotificationContent().apply {
            setTitle(if (german) "Zeiterfassung läuft noch" else "Time tracking is still running")
            setBody(if (german) "Stoppe oder pausiere den Timer, wenn du fertig bist." else "Stop or pause the timer when you are done.")
        }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(REMINDER_SECONDS, repeats = false)
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(ID, content, trigger), withCompletionHandler = null)
    }

    private companion object {
        const val ID = "work-timer-reminder"
        const val REMINDER_SECONDS = 2.0 * 60 * 60
    }
}
