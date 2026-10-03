package com.workoutwarden.timer

import com.workoutwarden.domain.formatClock
import kotlin.math.max

// ----- platform commands -----

/** What the exact expiry alarm carries: the whole running timer, not just its end — an
 * alarm that fires into a fresh process (the in-memory controller died with the old one)
 * can still ring it (TimerController.onExpiryAlarm). */
data class ExpiryAlarm(val endAtMillis: Long, val target: Int, val ownerKey: String, val label: String?)

/** What Android must do when the timer state changes — derived, never pushed. */
sealed interface TimerCommand {
    data object StartService : TimerCommand

    data object StopService : TimerCommand

    data class ScheduleExpiry(val alarm: ExpiryAlarm) : TimerCommand

    data object CancelExpiry : TimerCommand

    data object StartAlarm : TimerCommand

    data object StopAlarm : TimerCommand
}

/** The diff of two snapshots as platform commands. Only endpoints matter, so a
 * conflated StateFlow (skipped intermediate states) still lands consistently: the alarm
 * rings exactly while EXPIRED, the exact alarm exists exactly while RUNNING (for its
 * current end), the service runs exactly while not IDLE. */
fun timerCommands(old: TimerSnapshot, new: TimerSnapshot): List<TimerCommand> = buildList {
    if (old.status == TimerStatus.EXPIRED && new.status != TimerStatus.EXPIRED) add(TimerCommand.StopAlarm)
    if (new.status == TimerStatus.EXPIRED && old.status != TimerStatus.EXPIRED) add(TimerCommand.StartAlarm)
    if (new.status == TimerStatus.RUNNING) {
        if (old.status != TimerStatus.RUNNING || old.endAtMillis != new.endAtMillis) add(TimerCommand.ScheduleExpiry(ExpiryAlarm(new.endAtMillis!!, new.target, new.ownerKey.orEmpty(), new.label)))
    } else if (old.status == TimerStatus.RUNNING) {
        add(TimerCommand.CancelExpiry)
    }
    if (old.status == TimerStatus.IDLE && new.status != TimerStatus.IDLE) add(TimerCommand.StartService)
    if (old.status != TimerStatus.IDLE && new.status == TimerStatus.IDLE) add(TimerCommand.StopService)
}

// ----- the card's view (useTimer.ts) -----

/** remaining/target null = "show your own prescription". */
data class OwnedTimer(val status: TimerStatus, val remaining: Int?, val target: Int?, val isOwner: Boolean)

fun ownedTimer(s: TimerSnapshot, ownerKey: String): OwnedTimer {
    val isOwner = s.ownerKey == ownerKey
    if (!isOwner || s.status == TimerStatus.IDLE) return OwnedTimer(TimerStatus.IDLE, null, null, isOwner)
    return OwnedTimer(s.status, s.remaining, s.target, isOwner)
}

// ----- notification (timerNotification.ts) -----

enum class TimerAction(val title: String, val intentAction: String) {
    PAUSE("Pause", "com.workoutwarden.timer.PAUSE"),
    RESUME("Resume", "com.workoutwarden.timer.RESUME"),
    RESTART("Restart", "com.workoutwarden.timer.RESTART"),
    STOP("Stop", "com.workoutwarden.timer.STOP"),
}

data class TimerNotificationContent(
    val title: String,
    val body: String?,
    val progressMax: Int?,
    val progressCurrent: Int?,
    val actions: List<TimerAction>,
    val expired: Boolean,
)

/** The countdown is the title; progress fills as time elapses. Null = no notification. */
fun timerNotificationContent(s: TimerSnapshot): TimerNotificationContent? = when (s.status) {
    TimerStatus.IDLE -> null
    TimerStatus.RUNNING -> TimerNotificationContent(
        formatClock(s.remaining), s.label ?: "Workout timer", s.target, s.target - s.remaining,
        listOf(TimerAction.PAUSE, TimerAction.RESTART, TimerAction.STOP), expired = false,
    )
    TimerStatus.PAUSED -> TimerNotificationContent(
        formatClock(s.remaining), "PAUSED" + (s.label?.let { " · $it" } ?: ""), s.target, s.target - s.remaining,
        listOf(TimerAction.RESUME, TimerAction.RESTART, TimerAction.STOP), expired = false,
    )
    TimerStatus.EXPIRED -> TimerNotificationContent("TIME'S UP", s.label, null, null, listOf(TimerAction.STOP), expired = true)
}

// ----- timer UI (InlineTimer.tsx / CountdownTimer.tsx) -----

/** "01" to "30" for 90 s. */
fun timerDigits(seconds: Int): Pair<String, String> {
    val safe = max(0, seconds)
    return (safe / 60).toString().padStart(2, '0') to (safe % 60).toString().padStart(2, '0')
}

fun timerProgress(remaining: Int, target: Int): Float = if (target <= 0) 0f else 1f - remaining.toFloat() / target

/** Edit mode: whole minutes + seconds clamped to 0..59; garbage counts as 0. A total of
 * 0 keeps [previous] — a 0:00 timer would leave a START that does nothing. */
fun editedDuration(min: String, sec: String, previous: Int): Int {
    val m = max(0, min.trim().toIntOrNull() ?: 0)
    val s = (sec.trim().toIntOrNull() ?: 0).coerceIn(0, 59)
    return (m * 60 + s).takeIf { it > 0 } ?: previous
}

enum class TimerButton { START, PAUSE, RESUME, RESET }

data class InlineTimerUi(
    val primary: TimerButton,
    val showEdit: Boolean,
    val showReset: Boolean,
    val showProgress: Boolean,
    val blinking: Boolean,
)

/** idle → EDIT + START; running → PAUSE; paused → RESET + RESUME; expired → RESET (blinking). */
fun inlineTimerUi(status: TimerStatus): InlineTimerUi = when (status) {
    TimerStatus.IDLE -> InlineTimerUi(TimerButton.START, showEdit = true, showReset = false, showProgress = false, blinking = false)
    TimerStatus.RUNNING -> InlineTimerUi(TimerButton.PAUSE, showEdit = false, showReset = false, showProgress = true, blinking = false)
    TimerStatus.PAUSED -> InlineTimerUi(TimerButton.RESUME, showEdit = false, showReset = true, showProgress = true, blinking = false)
    TimerStatus.EXPIRED -> InlineTimerUi(TimerButton.RESET, showEdit = false, showReset = false, showProgress = false, blinking = true)
}

/** Fullscreen bezel: how many of [ticks] marks are lit for the time left. Full at the start,
 * empty at zero, and rounded up so the last mark stays lit until the time is really gone. */
fun litTicks(remaining: Int, target: Int, ticks: Int = 60): Int {
    if (target <= 0 || remaining <= 0) return 0
    return ((remaining.toLong() * ticks + target - 1) / target).toInt().coerceAtMost(ticks)
}

/** Fullscreen status line under the digits. */
fun countdownStatusLabel(status: TimerStatus): String = when (status) {
    TimerStatus.IDLE -> "READY"
    TimerStatus.RUNNING -> "RUNNING"
    TimerStatus.PAUSED -> "PAUSED"
    TimerStatus.EXPIRED -> "TIME'S UP"
}

/** Several timer cards can be on screen: the window keeps the screen on while at least
 * one holds it. acquire()/release() return true when the flag has to flip. */
class KeepAwakeCounter {
    private var holders = 0

    fun acquire(): Boolean = ++holders == 1

    fun release(): Boolean {
        if (holders == 0) return false
        return --holders == 0
    }
}
