package com.workoutwarden.timer

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.workoutwarden.WardenApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the process (and so the tick) alive while a timer exists and shows its
 * notification — rendered from the controller's state on every change (once a second
 * while running), so it can never disagree with the app. Ends itself on IDLE. */
class TimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var rendering: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TimerNotifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val timer = (application as WardenApplication).container.timer
        // startForegroundService() obliges startForeground() — even when the timer was
        // stopped in the meantime; the collector below ends the service right after.
        val content = timerNotificationContent(timer.state.value)
            ?: TimerNotificationContent("0:00", "Workout timer", null, null, emptyList(), expired = false)
        ServiceCompat.startForeground(this, TimerNotifications.ID, TimerNotifications.build(this, content), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (rendering == null) {
            val notifications = getSystemService(NotificationManager::class.java)
            rendering = scope.launch {
                timer.state.collect { snapshot ->
                    val c = timerNotificationContent(snapshot)
                    if (c == null) {
                        ServiceCompat.stopForeground(this@TimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notifications.notify(TimerNotifications.ID, TimerNotifications.build(this@TimerService, c))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
