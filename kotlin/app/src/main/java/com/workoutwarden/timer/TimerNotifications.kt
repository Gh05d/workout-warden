package com.workoutwarden.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import com.workoutwarden.MainActivity
import com.workoutwarden.R
import com.workoutwarden.ui.theme.WardenColors

/** The timer notification (timerNotification.ts) built from [TimerNotificationContent]. */
object TimerNotifications {
    const val ID = 4711
    const val CHANNEL_TIMER = "timer"
    const val CHANNEL_EXPIRED = "timer-expired"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TIMER, "Timer", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) },
        )
        // Sound and vibration come from TimerAlarm, not from the channel.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EXPIRED, "Timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    fun build(context: Context, content: TimerNotificationContent): Notification =
        NotificationCompat.Builder(context, if (content.expired) CHANNEL_EXPIRED else CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setColor(WardenColors.primary.toArgb())
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!content.expired)
            .setCategory(if (content.expired) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(if (content.expired) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .apply {
                content.progressMax?.let { setProgress(it, content.progressCurrent ?: 0, false) }
                content.actions.forEach { addAction(0, it.title, actionIntent(context, it)) }
                // Android 14+ lets users swipe ongoing notifications away: an expired one
                // must take the alarm with it. Never on a running one — the next tick reposts
                // it, and a swipe must not kill a running timer.
                if (content.expired) setDeleteIntent(actionIntent(context, TimerAction.STOP))
            }
            .build()

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun actionIntent(context: Context, action: TimerAction): PendingIntent = PendingIntent.getBroadcast(
        context,
        action.ordinal + 1,
        Intent(context, TimerActionReceiver::class.java).setAction(action.intentAction),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
