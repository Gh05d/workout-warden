package com.workoutwarden.timer

import com.workoutwarden.timer.TimerCommand.CancelExpiry
import com.workoutwarden.timer.TimerCommand.ScheduleExpiry
import com.workoutwarden.timer.TimerCommand.StartAlarm
import com.workoutwarden.timer.TimerCommand.StartService
import com.workoutwarden.timer.TimerCommand.StopAlarm
import com.workoutwarden.timer.TimerCommand.StopService
import com.workoutwarden.timer.TimerStatus.EXPIRED
import com.workoutwarden.timer.TimerStatus.IDLE
import com.workoutwarden.timer.TimerStatus.PAUSED
import com.workoutwarden.timer.TimerStatus.RUNNING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerModelsTest {
    private val idle = TimerSnapshot()
    private fun running(endAt: Long = 100_000, remaining: Int = 30) = TimerSnapshot(RUNNING, 30, remaining, "se-1", "Plank", endAt)
    private val paused = TimerSnapshot(PAUSED, 30, 12, "se-1", "Plank")
    private val expired = TimerSnapshot(EXPIRED, 30, 0, "se-1", "Plank")

    /** The exact alarm carries the whole timer, so a fresh process can still ring it. */
    private fun sched(endAt: Long) = ScheduleExpiry(ExpiryAlarm(endAt, 30, "se-1", "Plank"))

    // ----- commands: everything Android does is a diff of two snapshots -----

    @Test
    fun `start brings up the service and the exact alarm`() {
        assertEquals(listOf(sched(100_000), StartService), timerCommands(idle, running()))
    }

    @Test
    fun `ticks change nothing on the platform`() {
        assertEquals(emptyList<TimerCommand>(), timerCommands(running(remaining = 30), running(remaining = 29)))
    }

    @Test
    fun `pause cancels the exact alarm, resume and restart reschedule it`() {
        assertEquals(listOf(CancelExpiry), timerCommands(running(), paused))
        assertEquals(listOf(sched(200_000)), timerCommands(paused, running(endAt = 200_000)))
        assertEquals(listOf(sched(300_000)), timerCommands(running(), running(endAt = 300_000)))
    }

    @Test
    fun `expiry rings, leaving expiry silences — whatever comes next`() {
        assertEquals(listOf(StartAlarm, CancelExpiry), timerCommands(running(), expired))
        assertEquals(listOf(StopAlarm, StopService), timerCommands(expired, idle))
        // Review focus 3: a new timer started while the old one rings.
        assertEquals(listOf(StopAlarm, sched(100_000)), timerCommands(expired, running()))
    }

    @Test
    fun `stop from any state tears everything down`() {
        assertEquals(listOf(CancelExpiry, StopService), timerCommands(running(), idle))
        assertEquals(listOf(StopService), timerCommands(paused, idle))
    }

    @Test
    fun `a conflated jump still yields consistent commands`() {
        // StateFlow may skip RUNNING→EXPIRED and deliver RUNNING→IDLE: no alarm left on.
        assertEquals(listOf(CancelExpiry, StopService), timerCommands(running(), idle))
        assertEquals(listOf(StartAlarm, StartService), timerCommands(idle, expired))
    }

    // ----- owned view (useTimer.ts) -----

    @Test
    fun `only the owning card sees the live timer`() {
        assertEquals(OwnedTimer(RUNNING, 30, 30, true), ownedTimer(running(), "se-1"))
        assertEquals(OwnedTimer(IDLE, null, null, false), ownedTimer(running(), "se-2"))
        assertEquals(OwnedTimer(IDLE, null, null, true), ownedTimer(TimerSnapshot(IDLE, 30, 30, "se-1"), "se-1"))
    }

    // ----- notification content (timerNotification.ts) -----

    @Test
    fun `notification content follows the state`() {
        assertNull(timerNotificationContent(idle))
        assertEquals(
            TimerNotificationContent("0:29", "Plank", 30, 1, listOf(TimerAction.PAUSE, TimerAction.RESTART, TimerAction.STOP), false),
            timerNotificationContent(running(remaining = 29)),
        )
        assertEquals("Workout timer", timerNotificationContent(running().copy(label = null))!!.body)
        assertEquals(
            TimerNotificationContent("0:12", "PAUSED · Plank", 30, 18, listOf(TimerAction.RESUME, TimerAction.RESTART, TimerAction.STOP), false),
            timerNotificationContent(paused),
        )
        assertEquals("PAUSED", timerNotificationContent(paused.copy(label = null))!!.body)
        assertEquals(TimerNotificationContent("TIME'S UP", "Plank", null, null, listOf(TimerAction.STOP), true), timerNotificationContent(expired))
        assertEquals("Restart", TimerAction.RESTART.title)
    }

    // ----- UI decisions (InlineTimer.tsx / CountdownTimer.tsx) -----

    @Test
    fun `digits, progress and the edited duration`() {
        assertEquals("01" to "30", timerDigits(90))
        assertEquals("00" to "00", timerDigits(-3))
        assertEquals(0.25f, timerProgress(remaining = 45, target = 60), 1e-6f)
        assertEquals(0f, timerProgress(remaining = 0, target = 0), 0f)
        assertEquals(125, editedDuration("2", "5", previous = 45))
        assertEquals(179, editedDuration("2", "99", previous = 45))
        assertEquals(30, editedDuration("", "30", previous = 45))
        // 0:00 (or garbage) would leave a START that does nothing — keep the old duration.
        assertEquals(45, editedDuration("x", "y", previous = 45))
        assertEquals(45, editedDuration("0", "0", previous = 45))
    }

    @Test
    fun `buttons per status`() {
        assertEquals(InlineTimerUi(TimerButton.START, showEdit = true, showReset = false, showProgress = false, blinking = false), inlineTimerUi(IDLE))
        assertEquals(InlineTimerUi(TimerButton.PAUSE, showEdit = false, showReset = false, showProgress = true, blinking = false), inlineTimerUi(RUNNING))
        assertEquals(InlineTimerUi(TimerButton.RESUME, showEdit = false, showReset = true, showProgress = true, blinking = false), inlineTimerUi(PAUSED))
        assertEquals(InlineTimerUi(TimerButton.RESET, showEdit = false, showReset = false, showProgress = false, blinking = true), inlineTimerUi(EXPIRED))
    }

    @Test
    fun `bezel is full at the start and empty at zero`() {
        assertEquals(60, litTicks(remaining = 30, target = 30))
        assertEquals(30, litTicks(remaining = 15, target = 30))
        assertEquals(0, litTicks(remaining = 0, target = 30))
    }

    @Test
    fun `bezel keeps a tick lit while any time is left`() {
        assertEquals(58, litTicks(remaining = 29, target = 30))
        assertEquals(1, litTicks(remaining = 1, target = 600))
    }

    @Test
    fun `bezel clamps nonsense input`() {
        assertEquals(0, litTicks(remaining = -3, target = 30))
        assertEquals(60, litTicks(remaining = 40, target = 30))
        assertEquals(0, litTicks(remaining = 10, target = 0))
    }

    @Test
    fun `fullscreen status line per status`() {
        assertEquals(listOf("READY", "RUNNING", "PAUSED", "TIME'S UP"), listOf(IDLE, RUNNING, PAUSED, EXPIRED).map(::countdownStatusLabel))
    }

    @Test
    fun `keep-awake flag flips only for the first and the last holder`() {
        val c = KeepAwakeCounter()
        assertTrue(c.acquire())
        assertFalse(c.acquire())
        assertFalse(c.release())
        assertTrue(c.release())
        assertFalse(c.release())
    }
}
