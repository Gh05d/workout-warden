package com.workoutwarden.timer

import android.app.AlarmManager
import android.content.Context
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class TimerPlatformTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val alarms = ctx.getSystemService(AlarmManager::class.java)

    @Suppress("DEPRECATION") // ScheduledAlarm.operation has no non-deprecated accessor in Robolectric 4.17
    @Test
    fun `the expiry is an exact wake-up alarm at the timer's end`() {
        val platform = AndroidTimerPlatform(ctx)
        val alarm = ExpiryAlarm(1_234_567L, 45, "se-7", "Side Plank")
        platform.scheduleExpiry(alarm)
        val next = shadowOf(alarms).peekNextScheduledAlarm()!!
        assertEquals(1_234_567L, next.triggerAtMs)
        assertEquals(AlarmManager.RTC_WAKEUP, next.getType())
        val fired = shadowOf(next.operation).savedIntent
        assertEquals(TimerExpiryReceiver::class.java.name, fired.component!!.className)
        // A fresh process reads the timer back from the alarm itself.
        assertEquals(alarm, expiryAlarmOf(fired))
        platform.cancelExpiry()
        assertNull(shadowOf(alarms).peekNextScheduledAlarm())
    }

    @Test
    fun `an alarm intent without a timer reads as none`() {
        assertNull(expiryAlarmOf(android.content.Intent(ctx, TimerExpiryReceiver::class.java)))
    }

    @Test
    fun `stopping is left to the service itself`() {
        // stopService() racing a just-dispatched startForegroundService() crashes the app
        // ("did not then call startForeground"); TimerService stops itself on IDLE instead.
        AndroidTimerPlatform(ctx).stopService()
        assertNull(shadowOf(ctx as android.app.Application).nextStoppedService)
    }

    @Test
    fun `the alarm vibrates until stopped`() {
        // The instance TimerAlarm uses (SDK 31+: VibratorManager's default vibrator).
        val vibrator = ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        val alarm = TimerAlarm(ctx)
        alarm.start()
        assertTrue(shadowOf(vibrator).isVibrating)
        alarm.stop()
        assertFalse(shadowOf(vibrator).isVibrating)
        assertEquals(0L, ALARM_PATTERN.first()) // first element is a wait: 0 = buzz at once
    }

    @Test
    fun `the alarm ducks other audio and gives the focus back when stopped`() {
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        val alarm = TimerAlarm(ctx)
        alarm.start()
        val request = shadowOf(audio).lastAudioFocusRequest
        assertEquals(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request.durationHint)
        assertEquals(android.media.AudioAttributes.USAGE_ALARM, request.audioFocusRequest.audioAttributes.usage)
        alarm.stop()
        assertTrue(shadowOf(audio).lastAbandonedAudioFocusRequest != null)
    }

    @Test
    fun `notification actions reach the controller`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val c = TimerController(scope)
        c.start(30, "se-1")
        handleTimerAction(c, TimerAction.PAUSE.intentAction)
        assertEquals(TimerStatus.PAUSED, c.state.value.status)
        handleTimerAction(c, TimerAction.RESUME.intentAction)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        handleTimerAction(c, TimerAction.RESTART.intentAction)
        assertEquals(30, c.state.value.remaining)
        handleTimerAction(c, "something else")
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        handleTimerAction(c, TimerAction.STOP.intentAction)
        assertEquals(TimerSnapshot(), c.state.value)
        scope.cancel()
    }
}
