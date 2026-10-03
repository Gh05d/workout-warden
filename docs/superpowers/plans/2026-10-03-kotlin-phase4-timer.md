# Kotlin Rewrite — Phase 4: Timer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Timed exercises get their real timer: an in-card `InlineTimer` and a fullscreen `CountdownTimer` over one global `TimerController`, a foreground service with a live notification (Pause / Reset / Stop, Resume when paused), an exact-alarm expiry that fires with the phone locked, and an alarm (sound on the alarm stream + repeating vibration) until reset or stop.

**Architecture:** `TimerController` is a pure, wall-clock state machine (`StateFlow<TimerSnapshot>`, injected clock and scope). Everything Android does is **derived from the state**: the `TimerEngine` diffs consecutive snapshots into commands (start/stop service, schedule/cancel the exact alarm, start/stop the alarm) and runs them on the `TimerPlatform`; the `TimerService` renders its notification from the current snapshot. In-app buttons and notification actions only call controller methods, so UI, notification and alarm agree by construction. Spec deviation (deliberate, ledgered): RN drove notifications imperatively per transition with a generation counter against stale async tails; deriving them from state removes that whole class of race.

**Tech Stack:** Kotlin coroutines (`StateFlow`, `runTest` virtual time), `androidx.core` (`NotificationCompat`, `ServiceCompat`, `ContextCompat`), `AlarmManager.setExactAndAllowWhileIdle`, `MediaPlayer` (`USAGE_ALARM`), `Vibrator`/`VibrationEffect`, Robolectric 4.17 (`ShadowAlarmManager`, `ShadowVibrator`, `buildService`), Compose.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — "Timer (Phase 4)", "UI and navigation" (Accordion removal stops the alarm, vibration patterns start with 0), carry-over "Phase 4: `launchMode="singleTask"`".

## Global Constraints

- Everything new in `kotlin/`; RN code stays unchanged (exceptions: `CLAUDE.md`, the spec).
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` (+ `:app:assembleDebug` for UI/manifest tasks). Composables have no automated tests; decisions live in pure functions.
- **Wall clock:** `start()` stores an absolute end time; `remaining = max(0, ceil((endAt − now) / 1000))`, always derived from the clock — the tick only refreshes.
- **Exactly one global timer;** a new start replaces it (and silences a ringing alarm).
- **Alarm** only from status: entering `EXPIRED` starts it, leaving `EXPIRED` stops it — never from inside a state update, never from a composable. Vibration pattern `[0, 600, 250, 600, 250, 1200]` repeating (first element is a wait — it must be 0).
- **Notification:** title `m:ss` (`formatClock`), body label or `"Workout timer"`; paused body `"PAUSED · label"`; expired title `"TIME'S UP"`. Actions running → Pause / Reset / Stop; paused → Resume / Reset / Stop; expired → Stop; "Reset" = restart from full duration; tapping opens the app.
- **Permissions exactly as RN:** `POST_NOTIFICATIONS` (asked at the first timer start), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (maxSdk 32), `VIBRATE`. Service `foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`. A denied permission or a refused service start must never break the in-app timer.
- **Keep-screen-on** while an `InlineTimer`/`CountdownTimer` is composed; an `InlineTimer` removed while its timer rings stops the alarm (spec: Accordion removal).
- Colours: `WardenColors` tokens only (this plan adds `alarm`); icons via `kotlin/scripts/fetch-icons.py`.
- Never install a `-Pcutover` build; device steps use `com.workoutwarden.kt`.
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (helper scripts for anything with variables, pipes or heredocs).
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **Phone locked / app in the background:** the timer still expires on time — alarm rings, notification flips to TIME'S UP → pinned in Task 2 (expiry via `onExpiryAlarm` with a stalled tick) and Task 4 (exact alarm scheduled for `endAt`, receiver path).
2. **Notification buttons and in-app buttons never disagree** (pause in the notification, resume in the app, reset from either) → pinned in Task 3 (content derived from the snapshot) and Task 5 (service renders the live state).
3. **A second timer started while the first rings** stops the alarm and replaces the timer; reset/stop/card removal always silence vibration → pinned in Task 3 (command diff) and Task 4 (engine + vibrator).
4. **Notification permission denied / service start refused** → in-app timer and alarm keep working → pinned in Task 4 (platform failures swallowed by the engine).
5. **Rapid taps** (start→pause→resume within a second, restart at 0:01, resume after the clock passed endAt) never resurrect a stale end time or an extra expiry → pinned in Task 2.

---

## File Structure

```
kotlin/scripts/fetch-icons.py (+5 icons), test_fetch_icons.py
kotlin/app/src/main/res/raw/timer_done.mp3            # copied from the RN app
kotlin/app/src/main/res/values/ids.xml                 # keep_awake_counter view tag
kotlin/app/src/main/AndroidManifest.xml                # permissions, service, receivers, singleTask
kotlin/app/src/main/java/com/workoutwarden/
  domain/TimeFormat.kt          # formatClock (moved from ui/session)
  timer/TimerController.kt      # TimerStatus, TimerSnapshot, the state machine
  timer/TimerModels.kt          # commands diff, owned view, notification content, UI decisions, keep-awake counter
  timer/TimerPlatform.kt        # TimerPlatform, AndroidTimerPlatform, TimerAlarm
  timer/TimerEngine.kt          # snapshot diff → platform
  timer/TimerReceivers.kt       # action + expiry receivers, handleTimerAction
  timer/TimerNotifications.kt   # channels, builder, pending intents
  timer/TimerService.kt         # FGS rendering the notification from state
  ui/timer/KeepScreenOn.kt, InlineTimer.kt, CountdownTimerDialog.kt
  ui/session/ExerciseCard.kt    # placeholder → InlineTimer + fullscreen
  ui/nav/WardenApp.kt           # POST_NOTIFICATIONS at first start
  AppContainer.kt, WardenApplication.kt, MainActivity.kt
```

---

### Task 1: Assets — icons, alarm sound, colour, shared clock format

**Files:**
- Modify: `kotlin/scripts/fetch-icons.py`, `kotlin/scripts/test_fetch_icons.py`, `kotlin/app/src/main/java/com/workoutwarden/ui/theme/WardenColors.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionModels.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/session/ExerciseCard.kt`, `kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionModelsTest.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/TimeFormat.kt`, `kotlin/app/src/main/res/raw/timer_done.mp3` (copy)
- Generated: `ic_{pause,refresh,edit,fullscreen,check}.xml`

**Interfaces:**
- Produces: `com.workoutwarden.domain.formatClock(seconds: Int): String`; `WardenColors.alarm` (`#FF5252`, RN `digitsExpired`); drawables `ic_pause, ic_refresh, ic_edit, ic_fullscreen, ic_check`; raw resource `R.raw.timer_done`.

- [ ] **Step 1: Failing test** — in `test_fetch_icons.py` change `self.assertEqual(29, len(fi.ICONS))` to `self.assertEqual(34, len(fi.ICONS))`. In `SessionModelsTest.kt` add the import `import com.workoutwarden.domain.formatClock` (the test keeps asserting `formatClock(65) == "1:05"`).

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_fetch_icons.py'` → `FAILED` (`34 != 29`).
Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.session.SessionModelsTest'` → compile error (`Unresolved reference 'formatClock'` in `com.workoutwarden.domain`).

- [ ] **Step 2: Implement**

`fetch-icons.py` `ICONS` += `'pause': 'av', 'refresh': 'navigation', 'edit': 'image', 'fullscreen': 'navigation', 'check': 'navigation',`. Run `python3 kotlin/scripts/fetch-icons.py` (if it hangs: `rtk proxy python3 …`) → 34 `wrote` lines; fix any 404 by looking the icon up in the repo's `src/` tree.

`kotlin/app/src/main/java/com/workoutwarden/domain/TimeFormat.kt`:

```kotlin
package com.workoutwarden.domain

/** "1:30" (RN formatTime) — prescriptions, timer digits in the notification. */
fun formatClock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
```

In `SessionModels.kt` delete the `formatClock` function and its KDoc line `/** "1:30" (RN formatTime). */` and add `import com.workoutwarden.domain.formatClock`; add the same import to `ExerciseCard.kt`.

`WardenColors.kt`: after `val hintAccent = Color(0xFFFFC080)` add

```kotlin
    val alarm = Color(0xFFFF5252) // expired timer digits (RN InlineTimer digitsExpired)
```

and add `"alarm" to alarm` to `byName`.

Copy the sound: `cp android/app/src/main/res/raw/timer_done.mp3 kotlin/app/src/main/res/raw/timer_done.mp3` (create the `raw/` dir first).

- [ ] **Step 3: Verify**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'` → `OK`.
Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug` → `BUILD SUCCESSFUL` (ColorSchemeTest still green: `alarm` only widens the allowed set).

- [ ] **Step 4: Commit**

```bash
git add kotlin/scripts kotlin/app/src/main/res kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionModelsTest.kt
git commit -m "feat(kotlin): timer assets — icons, alarm sound, alarm colour, shared formatClock

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: TimerController (pure state machine)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/timer/TimerController.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/timer/TimerControllerTest.kt`

**Interfaces:**
- Produces: `enum class TimerStatus { IDLE, RUNNING, PAUSED, EXPIRED }`; `data class TimerSnapshot(status: TimerStatus = IDLE, target: Int = 0, remaining: Int = 0, ownerKey: String? = null, label: String? = null, endAtMillis: Long? = null)`; `class TimerController(scope: CoroutineScope, now: () -> Long = System::currentTimeMillis)` with `val state: StateFlow<TimerSnapshot>`, `start(durationSec: Int, owner: String, label: String? = null)`, `pause()`, `resume()`, `reset()`, `restart()`, `stop()`, `refresh()`, `onExpiryAlarm()`; `const val TICK_MS = 250L`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/timer/TimerControllerTest.kt`:

```kotlin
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
        assertEquals(1_000_000L + 400 + 30_000, endAt)
        advance(29_000)
        c.restart()
        assertEquals(30, c.state.value.remaining)
        advance(29_900)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        advance(200)
        assertEquals(TimerStatus.EXPIRED, c.state.value.status)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerControllerTest'`
Expected: compile errors (`Unresolved reference 'TimerController'`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerController.kt`:

```kotlin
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

    private fun remainingAt(endAt: Long): Int = max(0, ceil((endAt - now()) / 1000.0).toInt())

    fun start(durationSec: Int, owner: String, label: String? = null) {
        if (durationSec <= 0) return
        _state.value = TimerSnapshot(TimerStatus.RUNNING, durationSec, durationSec, owner, label, now() + durationSec * 1000L)
        startTick()
    }

    fun pause() {
        val s = _state.value
        if (s.status != TimerStatus.RUNNING) return
        stopTick()
        _state.value = s.copy(status = TimerStatus.PAUSED, remaining = remainingAt(s.endAtMillis!!), endAtMillis = null)
    }

    fun resume() {
        val s = _state.value
        if (s.status != TimerStatus.PAUSED) return
        _state.value = s.copy(status = TimerStatus.RUNNING, endAtMillis = now() + s.remaining * 1000L)
        startTick()
    }

    /** In-app RESET: idle at full duration, owner kept (the card shows its prescription). */
    fun reset() {
        stopTick()
        val s = _state.value
        _state.value = s.copy(status = TimerStatus.IDLE, remaining = s.target, endAtMillis = null)
    }

    /** Notification "Reset": run the same timer again from its full duration. */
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

    /** The exact alarm fired (Doze path) — expires only if the time really is up. */
    fun onExpiryAlarm() = refresh()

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
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerControllerTest'`
Expected: `BUILD SUCCESSFUL`, 12 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/timer/TimerController.kt kotlin/app/src/test/java/com/workoutwarden/timer/TimerControllerTest.kt
git commit -m "feat(kotlin): TimerController — wall-clock state machine with a refresh tick

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Timer models (pure)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/timer/TimerModels.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/timer/TimerModelsTest.kt`

**Interfaces:**
- Consumes: `TimerSnapshot`, `TimerStatus` (Task 2), `formatClock` (Task 1).
- Produces:
  - `sealed interface TimerCommand { data object StartService; data object StopService; data class ScheduleExpiry(atMillis: Long); data object CancelExpiry; data object StartAlarm; data object StopAlarm }`; `fun timerCommands(old: TimerSnapshot, new: TimerSnapshot): List<TimerCommand>`
  - `data class OwnedTimer(status: TimerStatus, remaining: Int?, target: Int?, isOwner: Boolean)`; `fun ownedTimer(s: TimerSnapshot, ownerKey: String): OwnedTimer`
  - `enum class TimerAction(val title: String, val intentAction: String) { PAUSE, RESUME, RESTART, STOP }`; `data class TimerNotificationContent(title: String, body: String?, progressMax: Int?, progressCurrent: Int?, actions: List<TimerAction>, expired: Boolean)`; `fun timerNotificationContent(s: TimerSnapshot): TimerNotificationContent?`
  - `fun timerDigits(seconds: Int): Pair<String, String>`; `fun timerProgress(remaining: Int, target: Int): Float`; `fun editedDuration(min: String, sec: String): Int`
  - `enum class TimerButton { START, PAUSE, RESUME, RESET }`; `data class InlineTimerUi(primary: TimerButton, showEdit: Boolean, showReset: Boolean, showProgress: Boolean, blinking: Boolean)`; `fun inlineTimerUi(status: TimerStatus): InlineTimerUi`; `fun countdownToggle(status: TimerStatus): TimerButton`
  - `class KeepAwakeCounter { fun acquire(): Boolean; fun release(): Boolean }`

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/timer/TimerModelsTest.kt`:

```kotlin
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

    // ----- commands: everything Android does is a diff of two snapshots -----

    @Test
    fun `start brings up the service and the exact alarm`() {
        assertEquals(listOf(ScheduleExpiry(100_000), StartService), timerCommands(idle, running()))
    }

    @Test
    fun `ticks change nothing on the platform`() {
        assertEquals(emptyList<TimerCommand>(), timerCommands(running(remaining = 30), running(remaining = 29)))
    }

    @Test
    fun `pause cancels the exact alarm, resume and restart reschedule it`() {
        assertEquals(listOf(CancelExpiry), timerCommands(running(), paused))
        assertEquals(listOf(ScheduleExpiry(200_000)), timerCommands(paused, running(endAt = 200_000)))
        assertEquals(listOf(ScheduleExpiry(300_000)), timerCommands(running(), running(endAt = 300_000)))
    }

    @Test
    fun `expiry rings, leaving expiry silences — whatever comes next`() {
        assertEquals(listOf(StartAlarm, CancelExpiry), timerCommands(running(), expired))
        assertEquals(listOf(StopAlarm, StopService), timerCommands(expired, idle))
        // Review focus 3: a new timer started while the old one rings.
        assertEquals(listOf(StopAlarm, ScheduleExpiry(100_000)), timerCommands(expired, running()))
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
        assertEquals("Reset", TimerAction.RESTART.title)
    }

    // ----- UI decisions (InlineTimer.tsx / CountdownTimer.tsx) -----

    @Test
    fun `digits, progress and the edited duration`() {
        assertEquals("01" to "30", timerDigits(90))
        assertEquals("00" to "00", timerDigits(-3))
        assertEquals(0.25f, timerProgress(remaining = 45, target = 60), 1e-6f)
        assertEquals(0f, timerProgress(remaining = 0, target = 0), 0f)
        assertEquals(125, editedDuration("2", "5"))
        assertEquals(179, editedDuration("2", "99"))
        assertEquals(30, editedDuration("", "30"))
        assertEquals(0, editedDuration("x", "y"))
    }

    @Test
    fun `buttons per status`() {
        assertEquals(InlineTimerUi(TimerButton.START, showEdit = true, showReset = false, showProgress = false, blinking = false), inlineTimerUi(IDLE))
        assertEquals(InlineTimerUi(TimerButton.PAUSE, showEdit = false, showReset = false, showProgress = true, blinking = false), inlineTimerUi(RUNNING))
        assertEquals(InlineTimerUi(TimerButton.RESUME, showEdit = false, showReset = true, showProgress = true, blinking = false), inlineTimerUi(PAUSED))
        assertEquals(InlineTimerUi(TimerButton.RESET, showEdit = false, showReset = false, showProgress = false, blinking = true), inlineTimerUi(EXPIRED))
        assertEquals(listOf(TimerButton.START, TimerButton.PAUSE, TimerButton.RESUME, TimerButton.RESET), listOf(IDLE, RUNNING, PAUSED, EXPIRED).map(::countdownToggle))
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
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerModelsTest'`
Expected: compile errors (`Unresolved reference 'timerCommands'`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerModels.kt`:

```kotlin
package com.workoutwarden.timer

import com.workoutwarden.domain.formatClock
import kotlin.math.max

// ----- platform commands -----

/** What Android must do when the timer state changes — derived, never pushed. */
sealed interface TimerCommand {
    data object StartService : TimerCommand

    data object StopService : TimerCommand

    data class ScheduleExpiry(val atMillis: Long) : TimerCommand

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
        if (old.status != TimerStatus.RUNNING || old.endAtMillis != new.endAtMillis) add(TimerCommand.ScheduleExpiry(new.endAtMillis!!))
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
    RESTART("Reset", "com.workoutwarden.timer.RESTART"),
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

/** Edit mode: whole minutes + seconds clamped to 0..59; garbage counts as 0. */
fun editedDuration(min: String, sec: String): Int {
    val m = max(0, min.trim().toIntOrNull() ?: 0)
    val s = (sec.trim().toIntOrNull() ?: 0).coerceIn(0, 59)
    return m * 60 + s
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

/** Fullscreen timer: one big toggle. */
fun countdownToggle(status: TimerStatus): TimerButton = when (status) {
    TimerStatus.IDLE -> TimerButton.START
    TimerStatus.RUNNING -> TimerButton.PAUSE
    TimerStatus.PAUSED -> TimerButton.RESUME
    TimerStatus.EXPIRED -> TimerButton.RESET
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
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerModelsTest'`
Expected: `BUILD SUCCESSFUL`, 11 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/timer/TimerModels.kt kotlin/app/src/test/java/com/workoutwarden/timer/TimerModelsTest.kt
git commit -m "feat(kotlin): timer models — command diff, owned view, notification content, UI decisions

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Platform — alarm, exact alarm, engine, receivers

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/timer/TimerPlatform.kt`, `TimerEngine.kt`, `TimerReceivers.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`, `kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`, `kotlin/app/src/main/AndroidManifest.xml`
- Test: `kotlin/app/src/test/java/com/workoutwarden/timer/TimerEngineTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/timer/TimerPlatformTest.kt`

**Interfaces:**
- Consumes: Tasks 2–3.
- Produces: `interface TimerPlatform { startService(); stopService(); scheduleExpiry(atMillis: Long); cancelExpiry(); startAlarm(); stopAlarm() }`; `class AndroidTimerPlatform(context: Context, alarm: TimerAlarm = TimerAlarm(context)) : TimerPlatform`; `class TimerAlarm(context: Context) { start(); stop() }`; `val ALARM_PATTERN: LongArray`; `class TimerEngine(controller: TimerController, platform: TimerPlatform) { fun start(scope: CoroutineScope): Job }`; `fun handleTimerAction(controller: TimerController, action: String?)`; `class TimerActionReceiver`, `class TimerExpiryReceiver`; `AppContainer.timer: TimerController`. Task 5 provides `TimerService` — `AndroidTimerPlatform.startService()` references it, so this task creates an empty `TimerService` stub that Task 5 replaces.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/timer/TimerEngineTest.kt`:

```kotlin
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

        override fun scheduleExpiry(atMillis: Long) { calls += "schedule@$atMillis" }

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
```

`kotlin/app/src/test/java/com/workoutwarden/timer/TimerPlatformTest.kt`:

```kotlin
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

    @Test
    fun `the expiry is an exact wake-up alarm at the timer's end`() {
        val platform = AndroidTimerPlatform(ctx)
        platform.scheduleExpiry(1_234_567L)
        val next = shadowOf(alarms).nextScheduledAlarm!!
        assertEquals(1_234_567L, next.triggerAtMs)
        assertEquals(AlarmManager.RTC_WAKEUP, next.type)
        assertEquals(TimerExpiryReceiver::class.java.name, shadowOf(next.operation).savedIntent.component!!.className)
        platform.cancelExpiry()
        assertNull(shadowOf(alarms).nextScheduledAlarm)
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
```

- [ ] **Step 2: Run to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerEngineTest' --tests 'com.workoutwarden.timer.TimerPlatformTest'`
Expected: compile errors (`TimerPlatform`, `TimerEngine`, `AndroidTimerPlatform`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerPlatform.kt`:

```kotlin
package com.workoutwarden.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.workoutwarden.R

/** Everything the timer needs from Android, as commands (see timerCommands). */
interface TimerPlatform {
    fun startService()

    fun stopService()

    fun scheduleExpiry(atMillis: Long)

    fun cancelExpiry()

    fun startAlarm()

    fun stopAlarm()
}

class AndroidTimerPlatform(
    private val context: Context,
    private val alarm: TimerAlarm = TimerAlarm(context),
) : TimerPlatform {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun startService() = ContextCompat.startForegroundService(context, Intent(context, TimerService::class.java))

    override fun stopService() {
        context.stopService(Intent(context, TimerService::class.java))
    }

    /** Doze belt-and-braces: fires at the end even if the process' tick stalled. */
    override fun scheduleExpiry(atMillis: Long) {
        val pending = expiryIntent(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }

    override fun cancelExpiry() = alarms.cancel(expiryIntent(context))

    override fun startAlarm() = alarm.start()

    override fun stopAlarm() = alarm.stop()
}

internal fun expiryIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
    context,
    0,
    Intent(context, TimerExpiryReceiver::class.java),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** [wait, buzz, wait, buzz, …] — the first element is a wait, so it must be 0. */
val ALARM_PATTERN = longArrayOf(0, 600, 250, 600, 250, 1200)

/** timerSound.ts + TimerSoundModule.kt: timer_done.mp3 once on the ALARM stream (alarm
 * volume, not muted by vibrate mode) plus repeating vibration until [stop]. A broken
 * player never blocks the vibration. */
class TimerAlarm(private val context: Context) {
    private var player: MediaPlayer? = null

    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }

    @Synchronized
    fun start() {
        vibrate()
        if (player != null) return // idempotent
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                context.resources.openRawResourceFd(R.raw.timer_done).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { mp ->
                    synchronized(this@TimerAlarm) { if (player === mp) player = null }
                    mp.release()
                }
                prepare()
                start()
            }
        }.getOrNull()
    }

    @Synchronized
    fun stop() {
        vibrator.cancel()
        val mp = player ?: return
        player = null
        runCatching { if (mp.isPlaying) mp.stop() }
        mp.release()
    }

    private fun vibrate() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                vibrator.vibrate(VibrationEffect.createWaveform(ALARM_PATTERN, 0), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    VibrationEffect.createWaveform(ALARM_PATTERN, 0),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
            else ->
                @Suppress("DEPRECATION")
                vibrator.vibrate(ALARM_PATTERN, 0)
        }
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerEngine.kt`:

```kotlin
package com.workoutwarden.timer

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Applies the platform side of every state change: diff → commands → platform. A
 * failing command (FGS start refused, notifications denied, no exact alarms) is logged
 * and skipped — the in-app timer and the alarm must keep working without it. */
class TimerEngine(private val controller: TimerController, private val platform: TimerPlatform) {
    fun start(scope: CoroutineScope): Job = scope.launch {
        var previous = controller.state.value
        controller.state.collect { current ->
            for (command in timerCommands(previous, current)) {
                runCatching { execute(command) }.onFailure { Log.w("TimerEngine", "$command failed", it) }
            }
            previous = current
        }
    }

    private fun execute(command: TimerCommand) = when (command) {
        TimerCommand.StartService -> platform.startService()
        TimerCommand.StopService -> platform.stopService()
        is TimerCommand.ScheduleExpiry -> platform.scheduleExpiry(command.atMillis)
        TimerCommand.CancelExpiry -> platform.cancelExpiry()
        TimerCommand.StartAlarm -> platform.startAlarm()
        TimerCommand.StopAlarm -> platform.stopAlarm()
    }
}
```

(`Log.w` in a JVM unit test: `TimerEngineTest` is plain JUnit — android.util.Log isn't mocked there. Gradle's `unitTests.isReturnDefaultValues` decides whether that throws; if the test fails with `Method w in android.util.Log not mocked`, replace the log call with `System.err.println("TimerEngine: $command failed: $it")` and ledger it.)

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerReceivers.kt`:

```kotlin
package com.workoutwarden.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.workoutwarden.WardenApplication

/** Notification buttons → the same controller methods the in-app buttons call. */
fun handleTimerAction(controller: TimerController, action: String?) {
    when (action) {
        TimerAction.PAUSE.intentAction -> controller.pause()
        TimerAction.RESUME.intentAction -> controller.resume()
        TimerAction.RESTART.intentAction -> controller.restart()
        TimerAction.STOP.intentAction -> controller.stop()
    }
}

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        handleTimerAction((context.applicationContext as WardenApplication).container.timer, intent.action)
}

/** The exact alarm at the timer's end (Doze path). */
class TimerExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        (context.applicationContext as WardenApplication).container.timer.onExpiryAlarm()
}
```

Stub for Task 5 — `kotlin/app/src/main/java/com/workoutwarden/timer/TimerService.kt`:

```kotlin
package com.workoutwarden.timer

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Replaced in Task 5. */
class TimerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
```

`AppContainer.kt` — add a constructor parameter after `io`:

```kotlin
    /** The one global workout timer (state only; TimerEngine applies its platform side). */
    val timer: TimerController = TimerController(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)),
```

with imports `com.workoutwarden.timer.TimerController`, `kotlinx.coroutines.CoroutineScope`, `kotlinx.coroutines.SupervisorJob`.

`WardenApplication.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.app.Application
import com.workoutwarden.data.WardenDb
import com.workoutwarden.timer.AndroidTimerPlatform
import com.workoutwarden.timer.TimerEngine
import kotlinx.coroutines.MainScope

class WardenApplication : Application() {
    val container: AppContainer by lazy { AppContainer(WardenDb(this)) }

    override fun onCreate() {
        super.onCreate()
        // Service, exact alarm and alarm sound follow the timer state from here on.
        TimerEngine(container.timer, AndroidTimerPlatform(this)).start(MainScope())
    }
}
```

`AndroidManifest.xml` — after the INTERNET permission:

```xml
    <!-- Workout timer (Phase 4) — the same set the RN app declares. -->
    <uses-permission android:name="android.permission.VIBRATE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.USE_EXACT_ALARM" />
    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" android:maxSdkVersion="32" />
```

and inside `<application>`, after the activity:

```xml
        <receiver android:name=".timer.TimerActionReceiver" android:exported="false" />
        <receiver android:name=".timer.TimerExpiryReceiver" android:exported="false" />
```

- [ ] **Step 4: Run to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: `BUILD SUCCESSFUL`; TimerEngineTest 2, TimerPlatformTest 3; everything else still green (AppContainer gained a defaulted parameter only). If Robolectric 4.17 names the `ScheduledAlarm` accessors differently (`triggerAtTime` field vs `getTriggerAtMs()`), use what it has and ledger it.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main kotlin/app/src/test/java/com/workoutwarden/timer
git commit -m "feat(kotlin): timer platform — exact expiry alarm, alarm sound + vibration, state-driven engine, receivers

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Foreground service and notification

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/timer/TimerNotifications.kt`
- Replace: `kotlin/app/src/main/java/com/workoutwarden/timer/TimerService.kt`
- Modify: `kotlin/app/src/main/AndroidManifest.xml` (service, `singleTask`), `kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt` (refresh on resume)
- Test: `kotlin/app/src/test/java/com/workoutwarden/timer/TimerServiceTest.kt`

**Interfaces:**
- Consumes: `timerNotificationContent`, `TimerAction` (Task 3), `AppContainer.timer` (Task 4).
- Produces: `object TimerNotifications { const val ID = 4711; const val CHANNEL_TIMER = "timer"; const val CHANNEL_EXPIRED = "timer-expired"; fun ensureChannels(context: Context); fun build(context: Context, content: TimerNotificationContent): Notification }`; `class TimerService : Service`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/timer/TimerServiceTest.kt`:

```kotlin
package com.workoutwarden.timer

import android.app.Notification
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.WardenApplication
import org.junit.Assert.assertEquals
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
        assertEquals(listOf("Pause", "Reset", "Stop"), running.actionTitles())

        // Review focus 2: a change from anywhere is what the notification shows.
        timer.pause()
        idleMain()
        val notifications = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        val paused = notifications.getNotification(TimerNotifications.ID)
        assertEquals(listOf("Resume", "Reset", "Stop"), paused.actionTitles())
        assertEquals("PAUSED · Plank", paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        timer.stop()
        idleMain()
        assertTrue(shadow.isStoppedBySelf)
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
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.timer.TimerServiceTest'`
Expected: compile error (`Unresolved reference 'TimerNotifications'`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerNotifications.kt`:

```kotlin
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
```

`kotlin/app/src/main/java/com/workoutwarden/timer/TimerService.kt` (replace the stub):

```kotlin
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
```

`AndroidManifest.xml` — `singleTask` on the activity (carry-over: the notification tap must return to the running task, not stack a second one): add `android:launchMode="singleTask"` to the `<activity>` element. After the two receivers add:

```xml
        <!-- Android 14+: a declared FGS type is mandatory, specialUse needs its subtype property. -->
        <service
            android:name=".timer.TimerService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Workout interval timer that keeps counting and rings while the screen is off" />
        </service>
```

`MainActivity.kt` — recompute when the app returns to the foreground; add to the class:

```kotlin
    override fun onResume() {
        super.onResume()
        (application as WardenApplication).container.timer.refresh()
    }
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`; TimerServiceTest 2/2.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main kotlin/app/src/test/java/com/workoutwarden/timer/TimerServiceTest.kt
git commit -m "feat(kotlin): timer foreground service — notification rendered from the timer state, singleTask

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Timer UI — InlineTimer, fullscreen countdown, keep-screen-on

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/timer/KeepScreenOn.kt`, `ui/timer/InlineTimer.kt`, `ui/timer/CountdownTimerDialog.kt`, `kotlin/app/src/main/res/values/ids.xml`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/session/ExerciseCard.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`

**Interfaces:**
- Consumes: Tasks 2–5, `LocalAppContainer`, `TacticalButton`, `NumberField`.
- Produces: `@Composable fun KeepScreenOn()`, `@Composable fun InlineTimer(durationSec: Int, ownerKey: String, label: String, onExpand: () -> Unit)`, `@Composable fun CountdownTimerDialog(durationSec: Int, ownerKey: String, label: String, onClose: () -> Unit)`.

No automated tests (composables; decisions in Task 3). Gate = compile + device check.

- [ ] **Step 1: Keep-screen-on**

`kotlin/app/src/main/res/values/ids.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <item name="keep_awake_counter" type="id" />
</resources>
```

`kotlin/app/src/main/java/com/workoutwarden/ui/timer/KeepScreenOn.kt`:

```kotlin
package com.workoutwarden.ui.timer

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.workoutwarden.R
import com.workoutwarden.timer.KeepAwakeCounter

/** FLAG_KEEP_SCREEN_ON while composed (useKeepAwake). Ref-counted per window view, so
 * one of several timer cards leaving doesn't turn it off for the others. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val counter = view.keepAwakeCounter()
        if (counter.acquire()) view.keepScreenOn = true
        onDispose { if (counter.release()) view.keepScreenOn = false }
    }
}

private fun View.keepAwakeCounter(): KeepAwakeCounter =
    (getTag(R.id.keep_awake_counter) as? KeepAwakeCounter) ?: KeepAwakeCounter().also { setTag(R.id.keep_awake_counter, it) }
```

- [ ] **Step 2: InlineTimer**

`kotlin/app/src/main/java/com/workoutwarden/ui/timer/InlineTimer.kt`:

```kotlin
package com.workoutwarden.ui.timer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.R
import com.workoutwarden.timer.TimerButton
import com.workoutwarden.timer.TimerController
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.timer.editedDuration
import com.workoutwarden.timer.inlineTimerUi
import com.workoutwarden.timer.ownedTimer
import com.workoutwarden.timer.timerDigits
import com.workoutwarden.timer.timerProgress
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** InlineTimer.tsx — the card's view of the global timer. Only the owning card shows
 * live state; edit mode only changes the duration the next START uses. */
@Composable
fun InlineTimer(durationSec: Int, ownerKey: String, label: String, onExpand: () -> Unit) {
    val timer = LocalAppContainer.current.timer
    val snapshot by timer.state.collectAsStateWithLifecycle()
    val owned = ownedTimer(snapshot, ownerKey)
    var target by rememberSaveable(durationSec) { mutableIntStateOf(durationSec) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editMin by rememberSaveable { mutableStateOf("") }
    var editSec by rememberSaveable { mutableStateOf("") }
    val ui = inlineTimerUi(owned.status)
    val timeLeft = owned.remaining ?: target
    val total = owned.target ?: target

    KeepScreenOn()
    // Spec: a card removed (collapsed, scrolled-away page, tab left) while its timer rings
    // silences it. A running timer keeps running.
    DisposableEffect(ownerKey) {
        onDispose {
            val s = timer.state.value
            if (s.ownerKey == ownerKey && s.status == TimerStatus.EXPIRED) timer.reset()
        }
    }

    fun onButton(button: TimerButton) = press(timer, button, target, ownerKey, label)

    Column(
        Modifier.fillMaxWidth().background(WardenColors.ink).padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (editing) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                EditField(editMin, "MIN", "Minutes") { editMin = it }
                Text(":", color = WardenColors.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                EditField(editSec, "SEC", "Seconds") { editSec = it }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("CANCEL", R.drawable.ic_close, Modifier.weight(1f)) { editing = false }
                PrimaryButton("SAVE", R.drawable.ic_check, Modifier.weight(1f)) {
                    target = editedDuration(editMin, editSec)
                    editing = false
                }
            }
            return@Column
        }

        val blink = if (ui.blinking) {
            val t = rememberInfiniteTransition(label = "blink")
            t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "alpha").value
        } else {
            1f
        }
        val (mm, ss) = timerDigits(timeLeft)
        val digitColor = if (owned.status == TimerStatus.EXPIRED) WardenColors.alarm else Color.White
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(blink)
                .clickable(enabled = owned.status == TimerStatus.IDLE, onClickLabel = "Edit duration") {
                    val (m, s) = timerDigits(target)
                    editMin = m.trimStart('0').ifEmpty { "0" }
                    editSec = s.trimStart('0').ifEmpty { "0" }
                    editing = true
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Digits(mm, digitColor)
            Text(":", color = WardenColors.primary, fontSize = 56.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
            Digits(ss, digitColor)
        }
        if (ui.showProgress) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.inkSoft)) {
                Box(Modifier.fillMaxWidth(timerProgress(timeLeft, total)).fillMaxHeight().background(WardenColors.primary))
            }
        }
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                ui.showEdit -> GhostButton("EDIT", R.drawable.ic_edit) {
                    val (m, s) = timerDigits(target)
                    editMin = m.trimStart('0').ifEmpty { "0" }
                    editSec = s.trimStart('0').ifEmpty { "0" }
                    editing = true
                }
                ui.showReset -> GhostButton("RESET", R.drawable.ic_refresh) { timer.reset() }
            }
            when (ui.primary) {
                TimerButton.START -> PrimaryButton("START", R.drawable.ic_play_arrow, Modifier.weight(1f)) { onButton(TimerButton.START) }
                TimerButton.PAUSE -> PrimaryButton("PAUSE", R.drawable.ic_pause, Modifier.weight(1f)) { onButton(TimerButton.PAUSE) }
                TimerButton.RESUME -> PrimaryButton("RESUME", R.drawable.ic_play_arrow, Modifier.weight(1f)) { onButton(TimerButton.RESUME) }
                TimerButton.RESET -> PrimaryButton("RESET", R.drawable.ic_refresh, Modifier.weight(1f)) { onButton(TimerButton.RESET) }
            }
            Box(
                Modifier.fillMaxHeight().border(1.dp, WardenColors.inkSoft).clickable(onClickLabel = "Open fullscreen timer", onClick = onExpand).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_fullscreen), contentDescription = "Open fullscreen timer", tint = WardenColors.faint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** The one place buttons turn into controller calls (shared with the fullscreen view). */
internal fun press(timer: TimerController, button: TimerButton, target: Int, ownerKey: String, label: String) {
    when (button) {
        TimerButton.START -> if (target > 0) timer.start(target, ownerKey, label)
        TimerButton.PAUSE -> timer.pause()
        TimerButton.RESUME -> timer.resume()
        TimerButton.RESET -> timer.reset()
    }
}

@Composable
private fun Digits(text: String, color: Color) {
    Text(text, color = color, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, style = TabularNums)
}

@Composable
private fun EditField(value: String, unit: String, description: String, onChange: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberField(value, description, modifier = Modifier.width(80.dp)) { onChange(it.take(2)) }
        Text(unit, color = WardenColors.faint, fontSize = 10.sp, letterSpacing = 1.6.sp)
    }
}

@Composable
private fun GhostButton(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 44.dp).border(1.dp, WardenColors.inkSoft).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = WardenColors.ghost, modifier = Modifier.size(18.dp))
        Text(text, color = WardenColors.ghost, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PrimaryButton(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 44.dp).background(WardenColors.primary).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(text, color = Color.White, fontSize = 12.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
    }
}
```

(Deviation from RN, deliberate: when expired RN showed RESET twice — ghost and primary. Here only the primary RESET; the left slot stays empty. `IntrinsicSize` is spelled out fully-qualified only to keep the import list short — import it if you prefer.)

- [ ] **Step 3: Fullscreen countdown**

`kotlin/app/src/main/java/com/workoutwarden/ui/timer/CountdownTimerDialog.kt`:

```kotlin
package com.workoutwarden.ui.timer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.R
import com.workoutwarden.domain.formatClock
import com.workoutwarden.timer.TimerButton
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.timer.countdownToggle
import com.workoutwarden.timer.editedDuration
import com.workoutwarden.timer.ownedTimer
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** CountdownTimer.tsx — fullscreen view over the SAME global timer as the card it was
 * opened from (same ownerKey); closing it doesn't stop the timer. */
@Composable
fun CountdownTimerDialog(durationSec: Int, ownerKey: String, label: String, onClose: () -> Unit) {
    val timer = LocalAppContainer.current.timer
    val snapshot by timer.state.collectAsStateWithLifecycle()
    val owned = ownedTimer(snapshot, ownerKey)
    var target by rememberSaveable(durationSec) { mutableIntStateOf(durationSec) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editMin by rememberSaveable { mutableStateOf("") }
    var editSec by rememberSaveable { mutableStateOf("") }
    val remaining = owned.remaining ?: target
    val toggle = countdownToggle(owned.status)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Box(Modifier.fillMaxSize().background(WardenColors.ink)) {
            Box(Modifier.align(Alignment.TopEnd).padding(20.dp).clickable(onClickLabel = "Close fullscreen timer", onClick = onClose)) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = WardenColors.primary, modifier = Modifier.size(30.dp))
            }
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val blink = if (owned.status == TimerStatus.EXPIRED) {
                    val t = rememberInfiniteTransition(label = "blink")
                    t.animateFloat(1f, 0f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha").value
                } else {
                    1f
                }
                Box(
                    Modifier
                        .size(200.dp)
                        .alpha(blink)
                        .background(WardenColors.secondary, CircleShape)
                        .clickable(enabled = !editing) { press(timer, toggle, target, ownerKey, label) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            NumberField(editMin, "Minutes", modifier = Modifier.width(64.dp)) { editMin = it.take(2) }
                            Text(":", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            NumberField(editSec, "Seconds", modifier = Modifier.width(64.dp)) { editSec = it.take(2) }
                        }
                    } else {
                        Text(formatClock(remaining), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = TabularNums)
                    }
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TacticalButton(
                        when (toggle) {
                            TimerButton.START -> "Start"
                            TimerButton.PAUSE -> "Pause"
                            TimerButton.RESUME -> "Resume"
                            TimerButton.RESET -> "Reset"
                        },
                        onClick = { press(timer, toggle, target, ownerKey, label) },
                        enabled = !editing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TacticalButton(
                        if (editing) "Done" else "Edit Time",
                        onClick = {
                            if (editing) {
                                target = editedDuration(editMin, editSec)
                            } else {
                                editMin = (target / 60).toString()
                                editSec = (target % 60).toString()
                            }
                            editing = !editing
                        },
                        variant = TacticalVariant.Dark,
                        enabled = owned.status == TimerStatus.IDLE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TacticalButton("Reset", onClick = { timer.reset() }, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
```

- [ ] **Step 4: Wire into the exercise card and ask for notifications**

`ExerciseCard.kt`: replace

```kotlin
                if (seconds != null) {
                    TimerPlaceholder(seconds)
                } else {
```

with

```kotlin
                if (seconds != null) {
                    InlineTimer(seconds, ownerKey = "se-${exercise.id}", label = exercise.exerciseName, onExpand = { fullscreen = true })
                } else {
```

add `var fullscreen by rememberSaveable { mutableStateOf(false) }` as the first line of `ExerciseCard`'s body, and after the outermost `Column { … }` of `ExerciseCard`:

```kotlin
    val timedSeconds = exercise.prescribedSeconds
    if (fullscreen && timedSeconds != null) {
        CountdownTimerDialog(timedSeconds, ownerKey = "se-${exercise.id}", label = exercise.exerciseName, onClose = { fullscreen = false })
    }
```

 Delete the private `TimerPlaceholder` composable and imports that become unused (`formatClock`, `ic_timer` usage stays in the notification). Imports to add: `com.workoutwarden.ui.timer.InlineTimer`, `com.workoutwarden.ui.timer.CountdownTimerDialog`, `androidx.compose.runtime.mutableStateOf`, `androidx.compose.runtime.saveable.rememberSaveable`, `androidx.compose.runtime.setValue`.

`WardenApp.kt` — POST_NOTIFICATIONS at the first timer start (RN `ensurePermission`, once per run); inside `WardenApp`, before `Scaffold`:

```kotlin
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val timerState by container.timer.state.collectAsStateWithLifecycle()
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(timerState.status) {
        if (!askedForNotifications && timerState.status == TimerStatus.RUNNING && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            // A denial only hides the notification — the timer and its alarm keep working.
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
```

imports: `android.Manifest`, `android.content.pm.PackageManager`, `android.os.Build`, `androidx.activity.compose.rememberLauncherForActivityResult`, `androidx.activity.result.contract.ActivityResultContracts`, `androidx.compose.runtime.LaunchedEffect`, `androidx.compose.runtime.mutableStateOf`, `androidx.compose.runtime.saveable.rememberSaveable`, `androidx.compose.runtime.setValue`, `androidx.compose.ui.platform.LocalContext`, `androidx.core.content.ContextCompat`, `androidx.lifecycle.compose.collectAsStateWithLifecycle`, `com.workoutwarden.timer.TimerStatus`.

- [ ] **Step 5: Build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, no new `w:` warnings. Fix Compose API mismatches with the smallest change and ledger each.

- [ ] **Step 6: Commit**

```bash
git add kotlin/app/src/main
git commit -m "feat(kotlin): InlineTimer and fullscreen countdown on the global timer; keep-screen-on; notification permission

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Device check + docs

**Files:**
- Modify: `kotlin/app/build.gradle.kts` (`versionCode = 44`, `versionName = "3.0.0-dev.5"`), `CLAUDE.md`, the spec

- [ ] **Step 1: Install** — `kotlin/gradlew -p kotlin :app:assembleDebug`, `adb -s 34061FDH2005AW install -r …`, `dumpsys package com.workoutwarden.kt | grep versionName` → `3.0.0-dev.5`. Phone must be unlocked (`dumpsys power` → not `Dozing`), else ask the user.

- [ ] **Step 2: On the device (adb taps + screenshots, then the user):**
  1. Sessions → a timed exercise (e.g. Backward Walking 5:00 → EDIT to 0:10) → START: digits count down, progress fills, notification "0:09 … Pause / Reset / Stop". Grant the notification permission when asked.
  2. Pause from the notification → card shows RESUME; Resume in the app → notification shows Pause again.
  3. Lock the phone with ~10 s left: alarm sound + vibration at 0, notification TIME'S UP with Stop. Stop from the lock screen silences it.
  4. Fullscreen view (⤢) mirrors the card; closing it keeps the timer running.
  5. Expired timer + swipe to another day → alarm stops (card removal). Screen stays on while a timer card is visible.
  `adb shell dumpsys alarm | grep com.workoutwarden.kt` while running shows the exact alarm; gone after Pause.

- [ ] **Step 3: Docs** — append to the "Kotlin rewrite (in progress)" section of `CLAUDE.md`:

```markdown
- Timer (`timer/`): `TimerController` is the only state (wall-clock, `StateFlow<TimerSnapshot>`); service, exact expiry alarm and alarm sound/vibration are **derived** from it — `TimerEngine` diffs snapshots into `TimerCommand`s, `TimerService` renders the notification from the current snapshot. Never call `TimerAlarm`/`AlarmManager`/the service directly from UI or controller code; change the state and let the diff do it. Notification and in-app buttons both call controller methods.
```

In the spec's carry-over list replace the "**Phase 4:** `launchMode=…`" bullet with `- **Phase 4:** done (2026-10-03) — state-derived timer platform (engine diff + service rendering), singleTask, keep-screen-on, alarm stops on card removal.`

- [ ] **Step 4: Full suite + commit**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` and `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'` — both green.

```bash
git add kotlin/app/build.gradle.kts CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md
git commit -m "docs: Phase 4 notes; version 3.0.0-dev.5

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
