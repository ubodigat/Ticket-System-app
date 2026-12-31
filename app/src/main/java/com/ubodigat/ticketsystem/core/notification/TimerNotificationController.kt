package com.ubodigat.ticketsystem.core.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ubodigat.ticketsystem.MainActivity
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.parseServerTime
import com.ubodigat.ticketsystem.core.model.WorkTimer
import com.ubodigat.ticketsystem.core.platform.TimerNotifier

/** Laufende Zeiterfassung als fortlaufende Benachrichtigung mit Stoppuhr. */
class TimerNotificationController(private val context: Context) : TimerNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override fun update(timer: WorkTimer?) {
        if (timer == null || timer.stoppedAt != null) {
            clear()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val systemManager = context.getSystemService(NotificationManager::class.java)
        systemManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.timer_notification_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val startedAt = (parseServerTime(timer.startedAt)?.toEpochMilliseconds() ?: System.currentTimeMillis()) + timer.pausedMs.coerceAtLeast(0)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(context.getString(if (timer.isPaused) R.string.timer_notification_paused else R.string.timer_notification_title))
            .setContentText(context.getString(R.string.timer_notification_body))
            .setContentIntent(pendingIntent)
            .setWhen(startedAt)
            .setShowWhen(!timer.isPaused)
            .setUsesChronometer(!timer.isPaused)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setRequestPromotedOngoing(true)
            .build()
        @Suppress("MissingPermission")
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun clear() = manager.cancel(NOTIFICATION_ID)

    private companion object {
        const val CHANNEL_ID = "work_timer"
        const val NOTIFICATION_ID = 101
    }
}
