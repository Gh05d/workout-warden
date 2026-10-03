package com.workoutwarden.timer

import android.app.Notification
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.WardenApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class TimerServiceTest {
    private val app = ApplicationProvider.getApplicationContext<WardenApplication>()
    private val timer get() = app.container.timer

    private fun idleMain() = shadowOf(Looper.getMainLooper()).idle()

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.actionTitles() = actions.map { it.title.toString() }

    @Test
    fun `the service shows the live timer and follows every change`() {
        timer.start(90, "se-1", "Plank")
        val controller = Robolectric.buildService(TimerService::class.java).create().startCommand(0, 1)
        idleMain()
        val service = controller.get()
        val shadow = shadowOf(service)
        val running = shadow.lastForegroundNotification
        assertEquals("1:30", running.title())
        assertEquals(listOf("Pause", "Restart", "Stop"), running.actionTitles())

        // Review focus 2: a change from anywhere is what the notification shows.
        timer.pause()
        idleMain()
        val notifications = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        val paused = notifications.getNotification(TimerNotifications.ID)
        assertEquals(listOf("Resume", "Restart", "Stop"), paused.actionTitles())
        assertEquals("PAUSED · Plank", paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        timer.stop()
        idleMain()
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun `swiping the TIME'S UP notification away stops the alarm, swiping a running one does nothing`() {
        // Android 14+ lets users dismiss ongoing FGS notifications; an expired one must not
        // leave the phone vibrating with no control left.
        val expired = TimerNotifications.build(app, timerNotificationContent(TimerSnapshot(TimerStatus.EXPIRED, 30, 0, "se-1", "Plank"))!!)
        assertEquals(TimerAction.STOP.intentAction, shadowOf(expired.deleteIntent).savedIntent.action)
        val running = TimerNotifications.build(app, timerNotificationContent(TimerSnapshot(TimerStatus.RUNNING, 30, 20, "se-1", "Plank", 1L))!!)
        assertNull(running.deleteIntent)
    }

    @Test
    fun `a start without a timer still enters the foreground, then stops`() {
        // startForegroundService() obliges startForeground() even if the timer was
        // stopped before the service came up.
        val controller = Robolectric.buildService(TimerService::class.java).create().startCommand(0, 1)
        idleMain()
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }
}
