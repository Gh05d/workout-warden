package com.workoutwarden.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineTest {
    private class FakePlatform(private val failService: Boolean = false) : TimerPlatform {
        val calls = mutableListOf<String>()

        override fun startService() {
            calls += "startService"
            if (failService) error("ForegroundServiceStartNotAllowedException")
        }

        override fun stopService() { calls += "stopService" }

        override fun scheduleExpiry(alarm: ExpiryAlarm) { calls += "schedule@${alarm.endAtMillis}" }

        override fun cancelExpiry() { calls += "cancel" }

        override fun startAlarm() { calls += "startAlarm" }

        override fun stopAlarm() { calls += "stopAlarm" }
    }

    private fun TestScope.wired(platform: FakePlatform): TimerController {
        val controller = TimerController(backgroundScope) { 1_000_000L + testScheduler.currentTime }
        TimerEngine(controller, platform).start(backgroundScope)
        runCurrent()
        return controller
    }

    @Test
    fun `a whole timer run drives the platform in order`() = runTest(UnconfinedTestDispatcher()) {
        val p = FakePlatform()
        val c = wired(p)
        c.start(5, "se-1")
        advanceTimeBy(5_250)
        runCurrent()
        c.reset()
        assertEquals(listOf("schedule@1005000", "startService", "startAlarm", "cancel", "stopAlarm", "stopService"), p.calls)
    }

    @Test
    fun `a refused service start never stops the in-app timer or its alarm`() = runTest(UnconfinedTestDispatcher()) {
        // Review focus 4: notifications denied / FGS start not allowed.
        val p = FakePlatform(failService = true)
        val c = wired(p)
        c.start(3, "se-1")
        advanceTimeBy(3_250)
        runCurrent()
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
        assertEquals(true, "startAlarm" in p.calls)
    }
}
