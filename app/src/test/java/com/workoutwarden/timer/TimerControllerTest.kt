package com.workoutwarden.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ported from timerController.test.ts. The virtual scheduler drives both the tick and
 * the clock; [jump] moves only the clock (Android freezing the process). */
@OptIn(ExperimentalCoroutinesApi::class)
class TimerControllerTest {
    private var jump = 0L

    private fun TestScope.controller() = TimerController(backgroundScope) { 1_000_000L + testScheduler.currentTime + jump }

    private fun TestScope.advance(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `start runs with the full duration and the owner`() = runTest {
        val c = controller()
        c.start(90, "se-1", "Dead Hang")
        val s = c.state.value
        assertEquals(TimerStatus.RUNNING, s.status)
        assertEquals(90, s.remaining)
        assertEquals(90, s.target)
        assertEquals("se-1", s.ownerKey)
        assertEquals("Dead Hang", s.label)
        assertEquals(1_000_000L + 90_000, s.endAtMillis)
    }

    @Test
    fun `remaining comes from the wall clock, not from counting ticks`() = runTest {
        val c = controller()
        c.start(60, "se-1")
        jump = 25_000 // 25 s pass while the process is frozen
        advance(250) // one tick
        assertEquals(35, c.state.value.remaining)
    }

    @Test
    fun `pause holds the remaining time, resume continues from it`() = runTest {
        val c = controller()
        c.start(60, "se-1")
        advance(10_000)
        c.pause()
        assertEquals(TimerStatus.PAUSED, c.state.value.status)
        assertEquals(50, c.state.value.remaining)
        assertNull(c.state.value.endAtMillis)
        advance(30_000)
        assertEquals(50, c.state.value.remaining)
        c.resume()
        advance(5_000)
        assertEquals(45, c.state.value.remaining)
    }

    @Test
    fun `the end of the countdown expires the timer`() = runTest {
        val c = controller()
        c.start(5, "se-1")
        advance(5_250)
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
        assertEquals(0, c.state.value.remaining)
        assertNull(c.state.value.endAtMillis)
    }

    @Test
    fun `the exact alarm expires a timer whose tick stalled`() = runTest {
        val c = controller()
        c.start(5, "se-1")
        jump = 6_000 // Doze: no tick ran, the AlarmManager fires
        c.onExpiryAlarm()
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
    }

    @Test
    fun `an expiry alarm into a fresh process still rings`() = runTest {
        // Review: the process died while RUNNING; the exact alarm brings its own copy.
        val c = controller()
        c.onExpiryAlarm(ExpiryAlarm(endAtMillis = 1_000_000L - 500, target = 30, ownerKey = "se-1", label = "Plank"))
        val s = c.state.value
        assertEquals(TimerStatus.EXPIRED, s.status)
        assertEquals("se-1", s.ownerKey)
        assertEquals("Plank", s.label)
        assertEquals(30, s.target)
        assertNull(s.endAtMillis)
    }

    @Test
    fun `an early alarm into a fresh process keeps the timer running until its end`() = runTest {
        val c = controller()
        c.onExpiryAlarm(ExpiryAlarm(endAtMillis = 1_000_000L + 2_000, target = 30, ownerKey = "se-1", label = null))
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        assertEquals(2, c.state.value.remaining)
        advance(2_000)
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
    }

    @Test
    fun `a stale alarm never brings back a timer this process reset or stopped`() = runTest {
        val alarm = ExpiryAlarm(endAtMillis = 1_000_000L - 500, target = 30, ownerKey = "se-1", label = null)
        val reset = controller()
        reset.start(30, "se-1")
        reset.reset()
        reset.onExpiryAlarm(alarm)
        assertEquals(TimerStatus.IDLE, reset.state.value.status)
        val stopped = controller()
        stopped.start(30, "se-1")
        stopped.stop()
        stopped.onExpiryAlarm(alarm)
        assertEquals(TimerSnapshot(), stopped.state.value)
    }

    @Test
    fun `pause and resume never add time`() = runTest {
        // Review: pause used to round the time left up to whole seconds, so every
        // pause/resume handed out up to a second extra.
        val c = controller()
        c.start(30, "se-1") // ends at 1_030_000
        advance(10_400) // 19.6 s left, shown as 20
        c.pause()
        assertEquals(20, c.state.value.remaining)
        c.resume()
        assertEquals(1_030_000L, c.state.value.endAtMillis)
    }

    @Test
    fun `an early expiry alarm does nothing`() = runTest {
        val c = controller()
        c.start(60, "se-1")
        c.onExpiryAlarm()
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
    }

    @Test
    fun `a new start replaces the running timer`() = runTest {
        val c = controller()
        c.start(60, "se-1")
        advance(10_000)
        c.start(30, "se-2")
        val s = c.state.value
        assertEquals(TimerSnapshot(TimerStatus.RUNNING, 30, 30, "se-2", null, s.endAtMillis), s)
    }

    @Test
    fun `reset goes back to idle at full duration and keeps the owner`() = runTest {
        val c = controller()
        c.start(60, "se-1", "Plank")
        advance(60_250)
        c.reset()
        assertEquals(TimerSnapshot(TimerStatus.IDLE, 60, 60, "se-1", "Plank", null), c.state.value)
        advance(5_000) // no tick left running
        assertEquals(60, c.state.value.remaining)
    }

    @Test
    fun `stop clears everything`() = runTest {
        val c = controller()
        c.start(60, "se-1")
        c.stop()
        assertEquals(TimerSnapshot(), c.state.value)
    }

    @Test
    fun `restart runs the same timer again from its full duration`() = runTest {
        val c = controller()
        c.start(45, "se-1", "Hang")
        advance(20_000)
        c.restart()
        assertEquals(45, c.state.value.remaining)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        assertEquals("Hang", c.state.value.label)
    }

    @Test
    fun `transitions from the wrong state are ignored`() = runTest {
        val c = controller()
        c.pause()
        c.resume()
        c.restart()
        assertEquals(TimerSnapshot(), c.state.value)
        c.start(0, "se-1")
        assertEquals(TimerSnapshot(), c.state.value)
        c.start(30, "se-1")
        val running = c.state.value
        c.resume()
        assertEquals(running, c.state.value)
    }

    @Test
    fun `rapid start, pause and resume keep one consistent end time`() = runTest {
        // Review focus 5: no stale endAt from an earlier span survives a fast sequence.
        val c = controller()
        c.start(30, "se-1")
        advance(400)
        c.pause()
        c.resume()
        val endAt = c.state.value.endAtMillis!!
        assertEquals(1_000_000L + 30_000, endAt) // the instant pause/resume costs nothing and adds nothing
        advance(29_000)
        c.restart()
        assertEquals(30, c.state.value.remaining)
        advance(29_900)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        advance(200)
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
    }
}
