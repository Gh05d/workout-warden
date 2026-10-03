package com.workoutwarden.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max

enum class TimerStatus { IDLE, RUNNING, PAUSED, EXPIRED }

data class TimerSnapshot(
    val status: TimerStatus = TimerStatus.IDLE,
    /** Duration the timer was started with (seconds). */
    val target: Int = 0,
    /** Remaining seconds — wall-clock derived while running. */
    val remaining: Int = 0,
    /** Identity of the card that started it ("se-<sessionExerciseId>"); null after stop(). */
    val ownerKey: String? = null,
    val label: String? = null,
    /** Absolute end (epoch ms) while RUNNING, else null — what the exact alarm targets. */
    val endAtMillis: Long? = null,
    /** Exact time left (ms) while PAUSED — [remaining] rounds up for display, resuming from
     * it would add up to a second per pause. */
    val pausedMillis: Long? = null,
)

const val TICK_MS = 250L

/**
 * The single global workout timer (timerController.ts). Exactly one timer; a new
 * start replaces it. Time is wall-clock based: start() stores an absolute end and
 * remaining is always derived from [now] — the tick only refreshes, so a frozen
 * process is correct again the moment anything recomputes.
 *
 * This class only holds state. Service, notification, exact alarm and the alarm
 * sound are all derived from [state] (see TimerEngine / TimerService), so in-app UI
 * and notification can't disagree. Call it from the main thread.
 */
class TimerController(
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(TimerSnapshot())
    val state: StateFlow<TimerSnapshot> = _state.asStateFlow()

    private var tick: Job? = null

    /** False only in a process that never started a timer — see [onExpiryAlarm]. */
    private var startedHere = false

    private fun remainingAt(endAt: Long): Int = max(0, ceil((endAt - now()) / 1000.0).toInt())

    fun start(durationSec: Int, owner: String, label: String? = null) {
        if (durationSec <= 0) return
        startedHere = true
        _state.value = TimerSnapshot(TimerStatus.RUNNING, durationSec, durationSec, owner, label, now() + durationSec * 1000L)
        startTick()
    }

    fun pause() {
        val s = _state.value
        if (s.status != TimerStatus.RUNNING) return
        stopTick()
        val endAt = s.endAtMillis!!
        _state.value = s.copy(status = TimerStatus.PAUSED, remaining = remainingAt(endAt), endAtMillis = null, pausedMillis = max(0L, endAt - now()))
    }

    fun resume() {
        val s = _state.value
        if (s.status != TimerStatus.PAUSED) return
        _state.value = s.copy(status = TimerStatus.RUNNING, endAtMillis = now() + (s.pausedMillis ?: s.remaining * 1000L), pausedMillis = null)
        startTick()
    }

    /** In-app RESET: idle at full duration, owner kept (the card shows its prescription). */
    fun reset() {
        stopTick()
        val s = _state.value
        _state.value = s.copy(status = TimerStatus.IDLE, remaining = s.target, endAtMillis = null, pausedMillis = null)
    }

    /** Notification "Restart": run the same timer again from its full duration. */
    fun restart() {
        val s = _state.value
        val owner = s.ownerKey ?: return
        if (s.target <= 0) return
        start(s.target, owner, s.label)
    }

    /** Full dismiss: alarm, owner and notification all go away. */
    fun stop() {
        stopTick()
        _state.value = TimerSnapshot()
    }

    /** Tick, and return to the foreground: recompute from the wall clock. */
    fun refresh() {
        val s = _state.value
        if (s.status != TimerStatus.RUNNING) return
        val remaining = remainingAt(s.endAtMillis!!)
        if (remaining <= 0) {
            stopTick()
            _state.value = s.copy(status = TimerStatus.EXPIRED, remaining = 0, endAtMillis = null)
        } else if (remaining != s.remaining) {
            _state.value = s.copy(remaining = remaining)
        }
    }

    /** The exact alarm fired (Doze path) — expires only if the time really is up. An alarm
     * into a process that never started a timer means the process died while it ran: the
     * [alarm]'s copy brings it back (EXPIRED if its end passed, else RUNNING towards it), so
     * it rings instead of silently missing. A timer this process reset or stopped never
     * comes back. */
    fun onExpiryAlarm(alarm: ExpiryAlarm? = null) {
        if (alarm != null && !startedHere && _state.value.status == TimerStatus.IDLE) restore(alarm) else refresh()
    }

    private fun restore(alarm: ExpiryAlarm) {
        startedHere = true
        val remaining = remainingAt(alarm.endAtMillis)
        if (remaining <= 0) {
            _state.value = TimerSnapshot(TimerStatus.EXPIRED, alarm.target, 0, alarm.ownerKey, alarm.label)
        } else {
            _state.value = TimerSnapshot(TimerStatus.RUNNING, alarm.target, remaining, alarm.ownerKey, alarm.label, alarm.endAtMillis)
            startTick()
        }
    }

    private fun startTick() {
        tick?.cancel()
        tick = scope.launch {
            while (true) {
                delay(TICK_MS)
                refresh()
            }
        }
    }

    private fun stopTick() {
        tick?.cancel()
        tick = null
    }
}
