package com.workoutwarden.timer

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The app's engine runs inline on the main thread: a state change made in a receiver's
 * onReceive (the expiry alarm) reaches the platform before onReceive returns — i.e. while
 * AlarmManager's wakelock still holds — not in a later main-loop message. */
@RunWith(AndroidJUnit4::class)
class TimerEngineMainThreadTest {
    private class Recorder : TimerPlatform {
        val calls = mutableListOf<String>()

        override fun startService() { calls += "startService" }

        override fun stopService() { calls += "stopService" }

        override fun scheduleExpiry(alarm: ExpiryAlarm) { calls += "schedule" }

        override fun cancelExpiry() { calls += "cancel" }

        override fun startAlarm() { calls += "startAlarm" }

        override fun stopAlarm() { calls += "stopAlarm" }
    }

    @Test
    fun `a change on the main thread reaches the platform before the call returns`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = TimerController(scope)
        val platform = Recorder()
        val job = TimerEngine(controller, platform).startOnMainThread()
        controller.start(30, "se-1")
        // No looper idle here: whatever would only run in a posted message is missing.
        assertEquals(listOf("schedule", "startService"), platform.calls)
        job.cancel()
        scope.cancel()
    }
}
