# Kotlin Rewrite — Phase 3b: Sessions, Activities, Statistics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The last three tabs become real: Sessions (day pager + session detail route with exercises, sets, mark complete, finish day), Activities (log grouped by ISO week, weekly bars, add/edit sheet with run distance + pace) and Statistics (exercise chart drawn on `Canvas`, kcal totals) — the Kotlin app is then functionally equivalent to the RN app minus timer (Phase 4) and celebrations (Phase 5).

**Architecture:** Same pattern as Phase 3a: every decision in a pure `…Models.kt` (JUnit), every DB interaction in a `…ViewModel` (Robolectric on a real DB, only through `AppContainer.withDb`), composables only render. A session page is one `SessionViewModel` per (week, day) that serialises its DB writes through a `Mutex`, so keystrokes and MARK COMPLETE land in the order they were made and Finish Day sees all of them.

**Tech Stack:** Compose BOM 2026.09.00 (`HorizontalPager`, `ModalBottomSheet`, `Canvas` + `rememberTextMeasurer`), navigation-compose 2.10.2, Robolectric 4.17, generated Material icon drawables.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — "Data model" (distance/pace), "UI and navigation" (Sessions tab, session route, Statistics rule, day stepper, `performed_at` parsing), "Decisions" (charts hand-drawn on `Canvas`), carry-over "Phase 3b".

## Global Constraints

- Everything new in `kotlin/`; RN code stays unchanged (exceptions: `CLAUDE.md`, the spec).
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` (+ `:app:assembleDebug` for UI tasks). Composables have no automated tests; their decisions live in tested pure functions.
- **DB access only via `container.withDb { db -> … }`** (read side of the file lock, on IO). `container.db` is for tests only.
- ViewModels take `clock: () -> Clock = { Clock.systemDefaultZone() }` and ask it per load/action (the user travels; SQLite `'localtime'` follows the current zone).
- `performed_at` is a local `YYYY-MM-DD`: `LocalDate.parse`, never through a timestamp. `trained_at` is UTC: shown via `trainedAtLocalDay(…, zone)`.
- Colours: `WardenColors` tokens, `planColor(planId)`, `activityColor(slug)` — never by activity id, no new hex literals in components.
- **Phase boundaries:** timed exercises (`prescribed_seconds`) get only a static placeholder — `InlineTimer`/`CountdownTimer` are ported in Phase 4 together with `TimerController`. "Finish Day" and "new activity" show a toast where RN celebrates — Phase 5 replaces it.
- **Exercise videos** open externally (`Intent.ACTION_VIEW` on the YouTube watch URL → NewPipe/browser on the Google-free phone) from an in-app exercise info sheet; no embedded player.
- Copy texts verbatim from the RN screens (cited per task); ALL-CAPS labels, letter spacing 1.4–2 sp, square corners, 1 dp `rule` hairlines.
- Never install a `-Pcutover` build; device steps use `com.workoutwarden.kt`.
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (helper scripts for anything with variables, pipes or heredocs).
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **Fast typing in a set field** ("8" → "82" → "82,5") must leave the *last* value in the DB, never an earlier keystroke that committed late → pinned in Task 3 (200 edits on the real IO pool).
2. **MARK COMPLETE on the last exercise, then FINISH DAY at once** must finish the day, not answer "There are still exercises open" → pinned in Task 3.
3. **Comma decimals and garbage in number fields** ("82,5", "5,25", "abc", "1.2.3", "") — comma accepted, garbage never written (and blocks Save in the activity sheet), empty clears to NULL → pinned in Tasks 2, 3, 6, 7.
4. **Sessions tab on a plan without weeks, after a plan switch, after START** — opens (and if needed creates) the newest week of the *current* plan, never a stale week/day from an earlier visit → pinned in Tasks 1 and 4.
5. **Editing a run into a surf session** must drop the distance; the date stepper never goes past today and crosses month ends correctly → pinned in Tasks 6 and 7.

---

## File Structure

```
kotlin/scripts/fetch-icons.py (+7 icons), test_fetch_icons.py
kotlin/app/src/main/java/com/workoutwarden/
  domain/NumberInput.kt            # Parsed, parseWholeNumber, parseDecimal, plainNumber
  ui/nav/Navigation.kt             # Sessions tab never restores stale args
  ui/nav/WardenApp.kt              # wires the three screens + detail route
  ui/components/Fields.kt          # FieldLabel, ChoiceChip, NumberField, LineField (shared with ProfileSheet)
  ui/session/SessionModels.kt      # prescription, circuits, set parsing, progress, titles, video URL, pages
  ui/session/SessionViewModel.kt   # one day: load, edits (serialised), complete, finish
  ui/session/SessionsViewModel.kt  # tab: resolve week, plan days, initial page
  ui/session/ExerciseCard.kt, SessionContent.kt, ExerciseInfoSheet.kt, SessionsScreen.kt, SessionDetailScreen.kt
  ui/activities/ActivityModels.kt  # day label, stepper, form validation → draft/patch, row meta
  ui/activities/ActivitiesViewModel.kt
  ui/activities/ActivitiesScreen.kt, ActivitySheet.kt, WeeklyBarsCard.kt
  ui/statistics/StatisticsModels.kt  # series, ticks, x labels/positions
  ui/statistics/StatisticsViewModel.kt
  ui/statistics/StatisticsScreen.kt, StatsChart.kt, ExercisePickerSheet.kt
```

---

### Task 1: Icons and a Sessions tab that always opens fresh

**Files:**
- Modify: `kotlin/scripts/fetch-icons.py`, `kotlin/scripts/test_fetch_icons.py`, `kotlin/app/src/main/java/com/workoutwarden/ui/nav/Navigation.kt`
- Generated (committed): `kotlin/app/src/main/res/drawable/ic_{info_outline,flag,star,chevron_left,remove,timer,search}.xml`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/nav/NavigationTest.kt`

**Interfaces:**
- Produces: drawables `R.drawable.ic_info_outline, ic_flag, ic_star, ic_chevron_left, ic_remove, ic_timer, ic_search`; `goToTab(Tab.SESSIONS)` always lands on `weekId = -1, dayIndex = -1`.

- [ ] **Step 1: Write the failing tests**

In `kotlin/scripts/test_fetch_icons.py` change `self.assertEqual(22, len(fi.ICONS))` to `self.assertEqual(29, len(fi.ICONS))`.

Append to `NavigationTest` (inside the class):

```kotlin
    @Test
    fun `the Sessions tab always opens fresh — newest week, first open day`() {
        // After START (week 3, day 2) and a detour via Home, tapping the Sessions tab must
        // not restore that old page: a week created meanwhile would never show up.
        val nav = nav()
        nav.openSessionDay(weekId = 3, dayIndex = 2)
        nav.goToTab(Tab.HOME)
        nav.goToTab(Tab.SESSIONS)
        val args = nav.currentBackStackEntry!!.arguments!!
        assertEquals(-1L, args.getLong("weekId"))
        assertEquals(-1, args.getInt("dayIndex"))
    }
```

- [ ] **Step 2: Run to verify they fail**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_fetch_icons.py'` → Expected: `FAILED (failures=1)` (`29 != 22`).
Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.nav.NavigationTest'` → Expected: the new test FAILS (`expected:<-1> but was:<3>`).

- [ ] **Step 3: Implement**

`fetch-icons.py` — add to `ICONS` (category in google/material-design-icons `src/<category>/`):

```python
    'info_outline': 'action', 'flag': 'content', 'star': 'toggle', 'chevron_left': 'navigation',
    'remove': 'content', 'timer': 'image', 'search': 'action',
```

`Navigation.kt` — in `goToTab` replace `restoreState = true` with:

```kotlin
        // Sessions resolves "newest week, first open day" on entry; restoring a saved
        // page would bring back an old weekId/dayIndex (e.g. from START).
        restoreState = tab != Tab.SESSIONS
```

and extend the KDoc first line to `/** Tab switch like a bottom-nav app: keep each tab's state, one copy per tab (Sessions always opens fresh). */`.

- [ ] **Step 4: Fetch, run tests**

Run: `python3 kotlin/scripts/fetch-icons.py` (if it hangs: `rtk proxy python3 kotlin/scripts/fetch-icons.py`). Expected: 29 `wrote …` lines. A 404 means a wrong category — look the icon up in the repo's `src/` tree and fix the entry.
Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'` → `OK`.
Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug` → `BUILD SUCCESSFUL`, NavigationTest 4/4.

- [ ] **Step 5: Commit**

```bash
git add kotlin/scripts kotlin/app/src/main/res/drawable kotlin/app/src/main/java/com/workoutwarden/ui/nav/Navigation.kt kotlin/app/src/test/java/com/workoutwarden/ui/nav/NavigationTest.kt
git commit -m "feat(kotlin): icons for Phase 3b; Sessions tab always opens fresh

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Number input + session models (pure)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/NumberInput.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionModels.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/domain/NumberInputTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionModelsTest.kt`

**Interfaces:**
- Consumes: `ExerciseInstance`, `Week`, `PlanDay`, `Session` (data), `FinishOutcome` (celebration), `trainedAtLocalDay` (domain).
- Produces (domain): `sealed interface Parsed<out T> { data class Valid<out T>(val value: T?); data object Invalid }`, `fun parseWholeNumber(text: String, maxDigits: Int = 4): Parsed<Int>`, `fun parseDecimal(text: String, maxDecimals: Int = 2): Parsed<Double>`, `fun plainNumber(d: Double): String`.
- Produces (ui.session): `formatClock(seconds: Int): String`, `formatPrescription(ex: ExerciseInstance): String`, `data class ExerciseGroup(circuitRounds: Int?, exercises: List<ExerciseInstance>)`, `groupByCircuit(…): List<ExerciseGroup>`, `isPersonalRecord(weight: Double?, maxWeight: Double?): Boolean`, `data class SessionProgress(done: Int, total: Int, percent: Int)`, `sessionProgress(finished: Collection<Boolean>): SessionProgress`, `sessionWeekTitle(week: Week, zone: ZoneId): String`, `const val OPEN_EXERCISES`, `finishMessage(outcome: FinishOutcome): String`, `youtubeWatchUrl(video: String?): String?`, `dayTabLabel(day: PlanDay): String`, `initialDayPage(days: List<PlanDay>, week: Week, requestedDay: Int): Int`.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/domain/NumberInputTest.kt`:

```kotlin
package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputTest {
    @Test
    fun `whole numbers`() {
        assertEquals(Parsed.Valid(12), parseWholeNumber("12"))
        assertEquals(Parsed.Valid(12), parseWholeNumber(" 12 "))
        assertEquals(Parsed.Valid<Int>(null), parseWholeNumber(""))
        assertEquals(Parsed.Invalid, parseWholeNumber("1.5"))
        assertEquals(Parsed.Invalid, parseWholeNumber("abc"))
        assertEquals(Parsed.Invalid, parseWholeNumber("-3"))
        assertEquals(Parsed.Invalid, parseWholeNumber("12345"))
        assertEquals(Parsed.Valid(12345), parseWholeNumber("12345", maxDigits = 5))
    }

    @Test
    fun `decimals take a comma or a dot`() {
        assertEquals(Parsed.Valid(82.5), parseDecimal("82,5"))
        assertEquals(Parsed.Valid(82.5), parseDecimal("82.5"))
        assertEquals(Parsed.Valid(82.0), parseDecimal("82."))
        assertEquals(Parsed.Valid(82.0), parseDecimal("82"))
        assertEquals(Parsed.Valid<Double>(null), parseDecimal("  "))
        assertEquals(Parsed.Invalid, parseDecimal("1.2.3"))
        assertEquals(Parsed.Invalid, parseDecimal(",5"))
        assertEquals(Parsed.Invalid, parseDecimal("82,555"))
        assertEquals(Parsed.Invalid, parseDecimal("82kg"))
    }

    @Test
    fun `plain numbers drop a trailing zero fraction`() {
        assertEquals("82", plainNumber(82.0))
        assertEquals("82.5", plainNumber(82.5))
        assertEquals("0.1", plainNumber(0.1))
    }
}
```

`kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionModelsTest.kt`:

```kotlin
package com.workoutwarden.ui.session

import com.workoutwarden.celebration.FinishOutcome
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class SessionModelsTest {
    private fun ex(
        id: Long = 1,
        reps: Int? = null,
        seconds: Int? = null,
        sets: Int = 1,
        perSide: Boolean = false,
        asMax: Boolean = false,
        circuit: Int? = null,
        rounds: Int? = null,
    ) = ExerciseInstance(
        id = id, sessionId = 1, exerciseId = id, exerciseSlug = "e$id", exerciseName = "E$id",
        exerciseDescription = null, video = null, orderIndex = id.toInt(), circuitIndex = circuit,
        circuitRounds = rounds, prescribedReps = reps, prescribedSeconds = seconds, prescribedSets = sets,
        perSide = perSide, asMaximum = asMax, hint = null, finished = false, sets = emptyList(),
    )

    private fun session(day: Int, finished: Boolean, trainedAt: String? = null) =
        Session(day.toLong(), 7, day, null, "S$day", trainedAt, finished, null, null, emptyList())

    @Test
    fun `prescriptions read like the RN cards`() {
        assertEquals("3 × 5 / SIDE", formatPrescription(ex(reps = 5, sets = 3, perSide = true)))
        assertEquals("MAX 10", formatPrescription(ex(reps = 10, asMax = true)))
        assertEquals("45S / SIDE", formatPrescription(ex(seconds = 45, perSide = true)))
        assertEquals("2 × 1:30", formatPrescription(ex(seconds = 90, sets = 2)))
        assertEquals("", formatPrescription(ex()))
        assertEquals("1:05", formatClock(65))
    }

    @Test
    fun `consecutive rows of one circuit fold into one group`() {
        val rows = listOf(
            ex(1, reps = 5),
            ex(2, reps = 5, circuit = 1, rounds = 3),
            ex(3, reps = 5, circuit = 1, rounds = 3),
            ex(4, reps = 5, circuit = 2, rounds = 3),
            ex(5, reps = 5),
        )
        val groups = groupByCircuit(rows)
        assertEquals(listOf(null, 3, 3, null), groups.map { it.circuitRounds })
        assertEquals(listOf(listOf(1L), listOf(2L, 3L), listOf(4L), listOf(5L)), groups.map { g -> g.exercises.map { it.id } })
    }

    @Test
    fun `a PR beats every earlier weight`() {
        assertTrue(isPersonalRecord(82.5, 80.0))
        assertTrue(isPersonalRecord(20.0, null))
        assertFalse(isPersonalRecord(80.0, 80.0))
        assertFalse(isPersonalRecord(null, 80.0))
    }

    @Test
    fun `progress counts finished exercises`() {
        assertEquals(SessionProgress(3, 8, 38), sessionProgress(List(3) { true } + List(5) { false }))
        assertEquals(SessionProgress(0, 0, 0), sessionProgress(emptyList()))
    }

    @Test
    fun `week title uses local trained days`() {
        val bangkok = ZoneId.of("Asia/Bangkok")
        val week = Week(7, 1, "Surf", "2026-07-20 01:00:00", false, listOf(
            session(1, true, "2026-07-21 12:00:00"), session(2, true, "2026-07-22 18:30:00"), session(3, false),
        ))
        assertEquals("WEEK 7 · 21.07 – 23.07", sessionWeekTitle(week, bangkok))
        assertEquals("WEEK 7", sessionWeekTitle(week.copy(sessions = listOf(session(1, false))), ZoneOffset.UTC))
    }

    @Test
    fun `finish messages stand in for the Phase 5 celebrations`() {
        assertEquals("DAY UPDATED", finishMessage(FinishOutcome.UPDATED))
        assertEquals("DAY FINISHED", finishMessage(FinishOutcome.DAY))
        assertEquals("WEEK FINISHED", finishMessage(FinishOutcome.WEEK))
        assertEquals("There are still exercises open", OPEN_EXERCISES)
    }

    @Test
    fun `video links from every stored form`() {
        val url = "https://www.youtube.com/watch?v=abc123"
        assertEquals(url, youtubeWatchUrl("abc123"))
        assertEquals(url, youtubeWatchUrl("https://www.youtube.com/watch?v=abc123&t=10"))
        assertEquals(url, youtubeWatchUrl("https://youtube.com/shorts/abc123?feature=share"))
        assertEquals(url, youtubeWatchUrl("https://youtu.be/abc123"))
        assertNull(youtubeWatchUrl(null))
        assertNull(youtubeWatchUrl("  "))
    }

    @Test
    fun `day tabs and the page to open`() {
        val days = (1..5).map { PlanDay(it.toLong(), 1, 1, it, if (it == 1) "Mon" else null, "Day $it") }
        assertEquals("Day 1: Mon", dayTabLabel(days[0]))
        assertEquals("Day 2", dayTabLabel(days[1]))
        val week = Week(7, 1, "Surf", null, false, listOf(session(1, true), session(2, true), session(3, false), session(4, false), session(5, false)))
        assertEquals(3, initialDayPage(days, week, requestedDay = 4))
        assertEquals(2, initialDayPage(days, week, requestedDay = -1))
        assertEquals(2, initialDayPage(days, week, requestedDay = 99))
        assertEquals(0, initialDayPage(days, week.copy(sessions = week.sessions.map { it.copy(finished = true) }), requestedDay = -1))
    }
}
```

- [ ] **Step 2: Run to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.NumberInputTest' --tests 'com.workoutwarden.ui.session.SessionModelsTest'`
Expected: compile errors (`Unresolved reference 'Parsed'`, `'formatPrescription'`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/domain/NumberInput.kt`:

```kotlin
package com.workoutwarden.domain

// Typed text → number for the set, duration and distance fields. Invalid input stays on
// screen and is never written; empty means "cleared" (NULL), never 0.

sealed interface Parsed<out T> {
    data class Valid<out T>(val value: T?) : Parsed<T>

    data object Invalid : Parsed<Nothing>
}

fun parseWholeNumber(text: String, maxDigits: Int = 4): Parsed<Int> {
    val t = text.trim()
    if (t.isEmpty()) return Parsed.Valid(null)
    return if (Regex("^\\d{1,$maxDigits}$").matches(t)) Parsed.Valid(t.toInt()) else Parsed.Invalid
}

/** Comma or dot as decimal separator (German keyboards); "82." is 82 while typing. */
fun parseDecimal(text: String, maxDecimals: Int = 2): Parsed<Double> {
    val t = text.trim()
    if (t.isEmpty()) return Parsed.Valid(null)
    if (!Regex("^\\d{1,4}([.,]\\d{0,$maxDecimals})?$").matches(t)) return Parsed.Invalid
    return Parsed.Valid(t.replace(',', '.').toDouble())
}

/** 82.0 → "82", 82.5 → "82.5" — how stored numbers go back into a text field. */
fun plainNumber(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
```

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionModels.kt`:

```kotlin
package com.workoutwarden.ui.session

import com.workoutwarden.celebration.FinishOutcome
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Week
import com.workoutwarden.domain.trainedAtLocalDay
import java.time.ZoneId
import kotlin.math.roundToInt

// Everything the Session screens decide, ported from Session.tsx / Exercise.tsx /
// Youtube.tsx / Routes.tsx. The composables only render these.

/** "1:30" (RN formatTime). */
fun formatClock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** "3 × 5 / SIDE", "MAX 10 / SIDE", "1:30", "45S / SIDE" (Exercise.tsx formatPrescription). */
fun formatPrescription(ex: ExerciseInstance): String {
    val sets = if (ex.prescribedSets > 1) "${ex.prescribedSets} × " else ""
    val side = if (ex.perSide) " / SIDE" else ""
    ex.prescribedSeconds?.let { s ->
        val body = if (s >= 60) formatClock(s) else "${s}s"
        return "$sets$body$side".uppercase()
    }
    ex.prescribedReps?.let { r ->
        val reps = if (ex.asMaximum) "MAX $r" else "$r"
        return "$sets$reps$side".uppercase()
    }
    return ""
}

data class ExerciseGroup(val circuitRounds: Int?, val exercises: List<ExerciseInstance>)

/** Session.tsx groupByCircuit: consecutive rows sharing circuit_index (and rounds) fold
 * into one block; the DB keeps them as a flat ordered list. */
fun groupByCircuit(exercises: List<ExerciseInstance>): List<ExerciseGroup> {
    val out = mutableListOf<ExerciseGroup>()
    for (ex in exercises) {
        val last = out.lastOrNull()
        if (ex.circuitIndex != null && last != null && last.circuitRounds == ex.circuitRounds &&
            last.exercises.first().circuitIndex == ex.circuitIndex
        ) {
            out[out.lastIndex] = last.copy(exercises = last.exercises + ex)
        } else {
            out += ExerciseGroup(if (ex.circuitIndex != null) ex.circuitRounds else null, listOf(ex))
        }
    }
    return out
}

/** PR badge: heavier than anything logged for this exercise in *other* sessions. */
fun isPersonalRecord(weight: Double?, maxWeight: Double?): Boolean = weight != null && (maxWeight == null || weight > maxWeight)

data class SessionProgress(val done: Int, val total: Int, val percent: Int)

fun sessionProgress(finished: Collection<Boolean>): SessionProgress {
    val total = finished.size
    val done = finished.count { it }
    return SessionProgress(done, total, if (total == 0) 0 else (done * 100.0 / total).roundToInt())
}

/** "WEEK 7 · 21.07 – 23.07" from the local days its sessions were trained on. */
fun sessionWeekTitle(week: Week, zone: ZoneId): String {
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    if (days.isEmpty()) return "WEEK ${week.id}"
    return "WEEK ${week.id} · ${dm(days.first())} – ${dm(days.last())}"
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

const val OPEN_EXERCISES = "There are still exercises open"

/** Stand-in for the celebrations (Phase 5 shows Taro/Mochi and the week finale instead). */
fun finishMessage(outcome: FinishOutcome): String = when (outcome) {
    FinishOutcome.UPDATED -> "DAY UPDATED"
    FinishOutcome.DAY -> "DAY FINISHED"
    FinishOutcome.WEEK -> "WEEK FINISHED"
}

private val WATCH = Regex("[?&]v=([^&]+)")
private val SHORTS = Regex("shorts/([^?/]+)")
private val SHORT_LINK = Regex("youtu\\.be/([^?/]+)")

/** Youtube.tsx extractVideoId → a watch URL any video app (NewPipe) or browser opens. */
fun youtubeWatchUrl(video: String?): String? {
    val s = video?.trim().orEmpty()
    if (s.isEmpty()) return null
    val id = WATCH.find(s)?.groupValues?.get(1)
        ?: SHORTS.find(s)?.groupValues?.get(1)
        ?: SHORT_LINK.find(s)?.groupValues?.get(1)
        ?: s
    return "https://www.youtube.com/watch?v=$id"
}

/** Routes.tsx tab label: template name (+ ": weekday"). */
fun dayTabLabel(day: PlanDay): String = if (day.weekdayLabel != null) "${day.sessionTemplateName}: ${day.weekdayLabel}" else day.sessionTemplateName

/** The requested day's page; without one (or for a day the plan lacks) the first day
 * whose session is still open, else the first page. */
fun initialDayPage(days: List<PlanDay>, week: Week, requestedDay: Int): Int {
    if (requestedDay > 0) {
        val i = days.indexOfFirst { it.dayIndex == requestedDay }
        if (i >= 0) return i
    }
    val open = days.indexOfFirst { d -> week.sessions.firstOrNull { it.dayIndex == d.dayIndex }?.finished == false }
    return if (open >= 0) open else 0
}
```

- [ ] **Step 4: Run to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.NumberInputTest' --tests 'com.workoutwarden.ui.session.SessionModelsTest'`
Expected: `BUILD SUCCESSFUL`, 3 + 8 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/domain/NumberInput.kt kotlin/app/src/main/java/com/workoutwarden/ui/session kotlin/app/src/test/java/com/workoutwarden/domain/NumberInputTest.kt kotlin/app/src/test/java/com/workoutwarden/ui/session
git commit -m "feat(kotlin): number input parsing and session models

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: SessionViewModel (one day)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionViewModel.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionViewModelTest.kt`

**Interfaces:**
- Consumes: `AppContainer.withDb`, `fetchWeekById`, `fetchExerciseHistory`, `updateSet`, `setSessionExerciseFinished`, `finishSession`, `finishOutcome`, Task 2 models.
- Produces: `data class SetFields(reps: String, weight: String)`; `data class SessionUiState(loading, error: String?, week: Week?, session: Session?, history: Map<Long, ExerciseHistory>, finished: Map<Long, Boolean>, expanded: Map<Long, Boolean>, fields: Map<Long, SetFields>, busy, toast: String?, toastIsError, zone: ZoneId)`; `class SessionViewModel(container, weekId: Long, dayIndex: Int, clock: () -> Clock = …)` with `load()`, `onRepsChange(setId, text)`, `onWeightChange(setId, text)`, `toggleFinished(sessionExerciseId)`, `toggleExpanded(sessionExerciseId)`, `finishDay()`, `clearToast()`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.Opt
import com.workoutwarden.data.Session
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.updateSet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(name: String = "session.db", io: CoroutineDispatcher = dispatcher): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = io).also { runBlocking { it.initialize() } }
    }

    private fun newWeek(c: AppContainer) = createWeek(c.db, fetchActivePlanId(c.db)!!)

    private fun day(c: AppContainer, weekId: Long, dayIndex: Int): Session =
        fetchWeekById(c.db, weekId)!!.sessions.single { it.dayIndex == dayIndex }

    private fun repsExercise(s: Session) = s.exercises.first { it.prescribedSeconds == null && it.sets.isNotEmpty() }

    private fun dbSet(c: AppContainer, setId: Long): Pair<Int?, Double?> =
        c.db.rawQuery("SELECT reps, weight FROM sets WHERE id = ?", arrayOf(setId.toString())).use {
            it.moveToFirst()
            (if (it.isNull(0)) null else it.getInt(0)) to (if (it.isNull(1)) null else it.getDouble(1))
        }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    @Test
    fun `loads the day with its fields from the database`() {
        val c = container()
        val w = newWeek(c)
        val ex = repsExercise(day(c, w, 1))
        val set = ex.sets.first()
        updateSet(c.db, set.id, SetPatch(reps = Opt.Set(8), weight = Opt.Set(82.5)))
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        val s = vm.state.value
        assertEquals(1, s.session!!.dayIndex)
        assertEquals(SetFields("8", "82.5"), s.fields[set.id])
        assertEquals(false, s.finished[ex.id])
        assertEquals(true, s.expanded[ex.id])
    }

    @Test
    fun `a day the week doesn't have is reported, not a crash`() {
        val c = container()
        val vm = SessionViewModel(c, newWeek(c), 99)
        vm.load()
        assertEquals("Session not found", vm.state.value.error)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `typing writes valid values and keeps invalid text on screen only`() {
        val c = container()
        val w = newWeek(c)
        val set = repsExercise(day(c, w, 1)).sets.first()
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.onRepsChange(set.id, "1")
        vm.onRepsChange(set.id, "12")
        vm.onWeightChange(set.id, "82,5")
        assertEquals(12 to 82.5, dbSet(c, set.id))
        vm.onWeightChange(set.id, "82,5x")
        assertEquals("82,5x", vm.state.value.fields[set.id]!!.weight)
        assertEquals(12 to 82.5, dbSet(c, set.id))
        vm.onRepsChange(set.id, "")
        assertEquals(null to 82.5, dbSet(c, set.id))
    }

    @Test
    fun `rapid typing on the real IO pool ends with the last value`() {
        // Review focus 1: unserialised writes can commit out of order ("8" after "82").
        val c = container(name = "rapid.db", io = Dispatchers.IO)
        val w = newWeek(c)
        val set = repsExercise(day(c, w, 1)).sets.first()
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        waitFor("load") { vm.state.value.session != null }
        for (n in 1..200) vm.onRepsChange(set.id, n.toString())
        waitFor("last write") { dbSet(c, set.id).first == 200 }
        Thread.sleep(300) // a straggler committing after 200 would show up here
        assertEquals(200, dbSet(c, set.id).first)
    }

    @Test
    fun `marking complete collapses the card and persists`() {
        val c = container()
        val w = newWeek(c)
        val ex = repsExercise(day(c, w, 1))
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.toggleFinished(ex.id)
        assertEquals(true, vm.state.value.finished[ex.id])
        assertEquals(false, vm.state.value.expanded[ex.id])
        assertTrue(day(c, w, 1).exercises.single { it.id == ex.id }.finished)
        vm.toggleExpanded(ex.id)
        assertEquals(true, vm.state.value.expanded[ex.id])
    }

    @Test
    fun `finish is refused while exercises are open`() {
        val c = container()
        val w = newWeek(c)
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.finishDay()
        assertEquals(OPEN_EXERCISES, vm.state.value.toast)
        assertTrue(vm.state.value.toastIsError)
        assertFalse(day(c, w, 1).finished)
    }

    @Test
    fun `finish, update, and the week's last day`() {
        val c = container()
        val w = newWeek(c)
        c.db.execSQL("UPDATE session_exercises SET finished = 1 WHERE session_id IN (SELECT id FROM sessions WHERE week_id = $w)")
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = datetime('now') WHERE week_id = $w AND day_index > 2")
        val day1 = SessionViewModel(c, w, 1)
        day1.load()
        day1.finishDay()
        assertEquals("DAY FINISHED", day1.state.value.toast)
        assertFalse(day1.state.value.toastIsError)
        assertTrue(day1.state.value.session!!.finished)
        day1.finishDay()
        assertEquals("DAY UPDATED", day1.state.value.toast)
        val day2 = SessionViewModel(c, w, 2)
        day2.load()
        day2.finishDay()
        assertEquals("WEEK FINISHED", day2.state.value.toast)
    }

    @Test
    fun `finish right after the last MARK COMPLETE sees it`() {
        // Review focus 2: the finish must wait for the pending exercise write.
        val c = container(name = "race.db", io = Dispatchers.IO)
        val w = newWeek(c)
        val last = day(c, w, 1).exercises.last()
        c.db.execSQL("UPDATE session_exercises SET finished = 1 WHERE session_id = (SELECT id FROM sessions WHERE week_id = $w AND day_index = 1) AND id != ${last.id}")
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        waitFor("load") { vm.state.value.session != null }
        vm.toggleFinished(last.id)
        vm.finishDay()
        waitFor("finish") { vm.state.value.toast != null }
        assertEquals("DAY FINISHED", vm.state.value.toast)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.session.SessionViewModelTest'`
Expected: compile errors (`Unresolved reference 'SessionViewModel'`, `'SetFields'`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionViewModel.kt`:

```kotlin
package com.workoutwarden.ui.session

import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.celebration.finishOutcome
import com.workoutwarden.data.ExerciseHistory
import com.workoutwarden.data.Opt
import com.workoutwarden.data.Session
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.Week
import com.workoutwarden.data.fetchExerciseHistory
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.finishSession
import com.workoutwarden.data.setSessionExerciseFinished
import com.workoutwarden.data.updateSet
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.parseWholeNumber
import com.workoutwarden.domain.plainNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Year
import java.time.ZoneId

/** What the two text fields of one set show — may be a partial/invalid input. */
data class SetFields(val reps: String, val weight: String)

data class SessionUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val week: Week? = null,
    val session: Session? = null,
    val history: Map<Long, ExerciseHistory> = emptyMap(),
    /** sessionExerciseId → finished, live (ahead of its DB write). */
    val finished: Map<Long, Boolean> = emptyMap(),
    /** sessionExerciseId → card open. Finished cards collapse (RN Accordion closed={finished}). */
    val expanded: Map<Long, Boolean> = emptyMap(),
    /** setId → field texts. */
    val fields: Map<Long, SetFields> = emptyMap(),
    val busy: Boolean = false,
    val toast: String? = null,
    val toastIsError: Boolean = false,
    val zone: ZoneId,
)

/** One day of one week (Sessions pager page or the session detail route). */
class SessionViewModel(
    private val container: AppContainer,
    private val weekId: Long,
    private val dayIndex: Int,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(SessionUiState(zone = clock().zone))
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    /** Every DB access of this screen, in the order the user acted: a fast typist's "8"
     * must never commit after "82", and Finish must see the last MARK COMPLETE. Mutex
     * waiters are served first come, first served. */
    private val writes = Mutex()

    private fun fail(e: Exception) =
        _state.update { it.copy(busy = false, toast = e.message ?: e.javaClass.simpleName, toastIsError = true) }

    private fun write(block: (SQLiteDatabase) -> Unit) {
        viewModelScope.launch {
            try {
                writes.withLock { container.withDb(block) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.session == null, zone = clock().zone) }
            try {
                val (week, history) = writes.withLock {
                    container.withDb { db ->
                        val week = fetchWeekById(db, weekId)
                        val session = week?.sessions?.firstOrNull { it.dayIndex == dayIndex }
                        val history = session?.let { s -> fetchExerciseHistory(db, s.exercises.map { it.exerciseId }, s.id) }.orEmpty()
                        week to history
                    }
                }
                val session = week?.sessions?.firstOrNull { it.dayIndex == dayIndex }
                if (session == null) {
                    _state.update { it.copy(loading = false, error = "Session not found") }
                    return@launch
                }
                _state.update { s ->
                    s.copy(
                        loading = false,
                        error = null,
                        week = week,
                        session = session,
                        history = history,
                        finished = session.exercises.associate { it.id to it.finished },
                        expanded = session.exercises.associate { it.id to (s.expanded[it.id] ?: !it.finished) },
                        fields = session.exercises.flatMap { it.sets }.associate { set ->
                            set.id to SetFields(set.reps?.toString().orEmpty(), set.weight?.let(::plainNumber).orEmpty())
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private fun setFields(setId: Long, change: (SetFields) -> SetFields) =
        _state.update { s -> s.copy(fields = s.fields + (setId to change(s.fields[setId] ?: SetFields("", "")))) }

    fun onRepsChange(setId: Long, text: String) {
        setFields(setId) { it.copy(reps = text) }
        val parsed = parseWholeNumber(text)
        if (parsed is Parsed.Valid) write { updateSet(it, setId, SetPatch(reps = Opt.Set(parsed.value))) }
    }

    fun onWeightChange(setId: Long, text: String) {
        setFields(setId) { it.copy(weight = text) }
        val parsed = parseDecimal(text)
        if (parsed is Parsed.Valid) write { updateSet(it, setId, SetPatch(weight = Opt.Set(parsed.value))) }
    }

    fun toggleFinished(sessionExerciseId: Long) {
        val next = !(_state.value.finished[sessionExerciseId] ?: false)
        _state.update { it.copy(finished = it.finished + (sessionExerciseId to next), expanded = it.expanded + (sessionExerciseId to !next)) }
        write { setSessionExerciseFinished(it, sessionExerciseId, next) }
    }

    fun toggleExpanded(sessionExerciseId: Long) =
        _state.update { it.copy(expanded = it.expanded + (sessionExerciseId to !(it.expanded[sessionExerciseId] ?: true))) }

    /** Re-reads the session from the DB (behind every pending write) instead of trusting
     * the screen state, refuses while exercises are open, then finishes. */
    fun finishDay() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val outcome = writes.withLock {
                    container.withDb { db ->
                        val fresh = checkNotNull(fetchWeekById(db, weekId)?.sessions?.firstOrNull { it.id == sessionId }) { "Session not found" }
                        check(fresh.exercises.all { it.finished }) { OPEN_EXERCISES }
                        finishOutcome(fresh.finished, finishSession(db, sessionId, Year.now(clock()).value).weekFinished)
                    }
                }
                _state.update { it.copy(busy = false, toast = finishMessage(outcome), toastIsError = false) }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
```

- [ ] **Step 4: Run to verify it passes, plus the full suite**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: `BUILD SUCCESSFUL`, SessionViewModelTest 8/8. The two real-IO tests are race guards: if they pass *before* the `writes` mutex exists (a race doesn't always lose), record that in the ledger — they still pin the behaviour.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionViewModel.kt kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionViewModelTest.kt
git commit -m "feat(kotlin): SessionViewModel — serialised set edits, mark complete, finish day

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: SessionsViewModel (the tab)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionsViewModel.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionsViewModelTest.kt`

**Interfaces:**
- Consumes: `withDb`, `fetchWeekById`, `fetchWeeksByPlan`, `createWeek`, `fetchActivePlanId`, `fetchPlanDays`, Task 2 `initialDayPage`, `sessionWeekTitle`.
- Produces: `data class SessionsUiState(loading, error: String?, weekId: Long?, title: String, days: List<PlanDay>, initialPage: Int, generation: Int)`; `class SessionsViewModel(container, clock: () -> Clock = …)` with `fun load(requestedWeekId: Long, requestedDay: Int)`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionsViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.setActivePlanId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionsViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("sessions.db").delete()
        return AppContainer(WardenDb(ctx, "sessions.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `no week yet creates week 1 and opens its first day`() {
        val c = container()
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        val s = vm.state.value
        val week = fetchAllWeeks(c.db).single()
        assertEquals(week.id, s.weekId)
        assertEquals(5, s.days.size)
        assertEquals(0, s.initialPage)
        assertEquals("WEEK ${week.id}", s.title)
    }

    @Test
    fun `an explicit week and day open that page`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        val vm = SessionsViewModel(c)
        vm.load(w, 3)
        assertEquals(w, vm.state.value.weekId)
        assertEquals(2, vm.state.value.initialPage)
    }

    @Test
    fun `without a day the first open day is chosen`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1 WHERE week_id = $w AND day_index IN (1, 2)")
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        assertEquals(2, vm.state.value.initialPage)
    }

    @Test
    fun `a plan switch shows the new plan's newest week and days`() {
        val c = container()
        createWeek(c.db, fetchActivePlanId(c.db)!!)
        val strength = fetchPlans(c.db).single { it.slug == "strength" }
        setActivePlanId(c.db, strength.id)
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        assertEquals(fetchPlanDays(c.db, strength.id).map { it.dayIndex }, vm.state.value.days.map { it.dayIndex })
        assertEquals(strength.id, fetchAllWeeks(c.db).single { it.id == vm.state.value.weekId }.planId)
    }

    @Test
    fun `every load bumps the generation so the pager re-applies its page`() {
        val c = container()
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        val first = vm.state.value.generation
        vm.load(-1, -1)
        assertNotEquals(first, vm.state.value.generation)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.session.SessionsViewModelTest'`
Expected: compile error (`Unresolved reference 'SessionsViewModel'`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionsViewModel.kt`:

```kotlin
package com.workoutwarden.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.fetchWeeksByPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

data class SessionsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val weekId: Long? = null,
    val title: String = "",
    /** Pages: the plan days of the shown week's plan. */
    val days: List<PlanDay> = emptyList(),
    val initialPage: Int = 0,
    /** Bumped on every load — the screen re-creates its pager state, so new route args win. */
    val generation: Int = 0,
)

/** The Sessions tab: which week (requested, else the newest of the active plan — created
 * when the plan has none yet, like RN), which pages, which page first. */
class SessionsViewModel(
    private val container: AppContainer,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    fun load(requestedWeekId: Long, requestedDay: Int) {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.weekId == null) }
            try {
                val (week, days) = container.withDb { db ->
                    val week = if (requestedWeekId > 0) {
                        checkNotNull(fetchWeekById(db, requestedWeekId)) { "Week $requestedWeekId not found" }
                    } else {
                        val planId = checkNotNull(fetchActivePlanId(db)) { "No active plan" }
                        fetchWeeksByPlan(db, planId).firstOrNull() ?: checkNotNull(fetchWeekById(db, createWeek(db, planId)))
                    }
                    // Pages come from the week's own plan: a START into a week of a plan that
                    // was switched away meanwhile still shows that week's days.
                    week to fetchPlanDays(db, week.planId)
                }
                _state.update {
                    it.copy(
                        loading = false,
                        error = null,
                        weekId = week.id,
                        title = sessionWeekTitle(week, clock().zone),
                        days = days,
                        initialPage = initialDayPage(days, week, requestedDay),
                        generation = it.generation + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.session.SessionsViewModelTest'`
Expected: `BUILD SUCCESSFUL`, 5 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionsViewModel.kt kotlin/app/src/test/java/com/workoutwarden/ui/session/SessionsViewModelTest.kt
git commit -m "feat(kotlin): SessionsViewModel — newest week of the active plan, plan days, first open day

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Session UI — exercise cards, day pager, detail route

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/session/ExerciseCard.kt`, `SessionContent.kt`, `ExerciseInfoSheet.kt`, `SessionsScreen.kt`, `SessionDetailScreen.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`

**Interfaces:**
- Consumes: Tasks 1–4, `LocalAppContainer`, components (`TacticalButton`, `Toast`, `ErrorBanner`, `FullScreenLoading`, `LoadingOverlay`).
- Produces: `@Composable fun SessionsScreen(weekId: Long, dayIndex: Int)`, `@Composable fun SessionDetailScreen(weekId: Long, dayIndex: Int, onClose: () -> Unit)`.

No automated tests (composables). Gate = compile + Task 11 device check.

- [ ] **Step 1: Exercise card**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/ExerciseCard.kt`:

```kotlin
package com.workoutwarden.ui.session

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseHistory
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PrevSetValue
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.plainNumber
import com.workoutwarden.ui.theme.WardenColors

/** Exercise.tsx: ink header (rail, name, prescription, info, chevron); body with set rows
 * (or the timer placeholder) and MARK COMPLETE. The body is removed when collapsed. */
@Composable
fun ExerciseCard(
    exercise: ExerciseInstance,
    finished: Boolean,
    expanded: Boolean,
    fields: Map<Long, SetFields>,
    history: ExerciseHistory?,
    onToggleExpanded: () -> Unit,
    onToggleFinished: () -> Unit,
    onRepsChange: (setId: Long, text: String) -> Unit,
    onWeightChange: (setId: Long, text: String) -> Unit,
    onInfo: () -> Unit,
) {
    val accent = if (finished) WardenColors.secondary else WardenColors.primary
    val prescription = formatPrescription(exercise)
    val hasInfo = exercise.hint != null || exercise.exerciseDescription != null || exercise.video != null
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Column(Modifier.fillMaxWidth().border(1.dp, WardenColors.rule)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.ink).clickable(onClick = onToggleExpanded).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(
                Modifier.weight(1f).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Text(exercise.exerciseName.uppercase(), color = Color.White, fontSize = 15.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                if (prescription.isNotEmpty()) Text(prescription, color = WardenColors.hintAccent, fontSize = 11.sp, letterSpacing = 1.4.sp)
            }
            if (hasInfo) {
                Box(Modifier.clickable(onClick = onInfo).padding(8.dp)) {
                    Icon(painterResource(R.drawable.ic_info_outline), contentDescription = "Exercise details", tint = WardenColors.hintAccent, modifier = Modifier.size(20.dp))
                }
            }
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp).rotate(chevron))
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().background(WardenColors.paper).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val seconds = exercise.prescribedSeconds
                if (seconds != null) {
                    TimerPlaceholder(seconds)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exercise.sets.forEachIndexed { i, set ->
                            val f = fields[set.id] ?: SetFields("", "")
                            val weight = (parseDecimal(f.weight) as? Parsed.Valid)?.value
                            SetRow(
                                index = i + 1,
                                fields = f,
                                prev = history?.prevSetsByIndex?.get(set.setIndex),
                                isPr = isPersonalRecord(weight, history?.maxWeight),
                                onReps = { onRepsChange(set.id, it) },
                                onWeight = { onWeightChange(set.id, it) },
                            )
                        }
                    }
                }
                CompleteButton(finished, onToggleFinished)
            }
        }
    }
}

@Composable
private fun SetRow(index: Int, fields: SetFields, prev: PrevSetValue?, isPr: Boolean, onReps: (String) -> Unit, onWeight: (String) -> Unit) {
    val filled = fields.reps.isNotBlank() || fields.weight.isNotBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (filled) WardenColors.paper else WardenColors.cream)
            .border(1.dp, if (filled) WardenColors.ghost else WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("SET $index", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
        SetField(fields.reps, prev?.reps?.toString() ?: "–", "Set $index reps", KeyboardType.Number, onReps)
        UnitLabel("REPS")
        Text("×", color = WardenColors.faint, fontSize = 16.sp)
        SetField(fields.weight, prev?.weight?.let(::plainNumber) ?: "–", "Set $index weight in kilograms", KeyboardType.Decimal, onWeight)
        UnitLabel("KG")
        if (isPr) PrBadge()
    }
}

@Composable
private fun SetField(value: String, placeholder: String, description: String, keyboard: KeyboardType, onChange: (String) -> Unit) {
    val style = TextStyle(color = WardenColors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontFeatureSettings = "tnum")
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = style,
        modifier = Modifier
            .semantics { contentDescription = description }
            .size(width = 64.dp, height = 46.dp)
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.ghost),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = WardenColors.ghost))
                inner()
            }
        },
    )
}

@Composable
private fun UnitLabel(text: String) {
    Text(text, color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
}

@Composable
private fun PrBadge() {
    Row(
        Modifier.background(WardenColors.primary).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(painterResource(R.drawable.ic_star), contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Text("PR", color = Color.White, fontSize = 9.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
    }
}

/** Timed exercises get their InlineTimer in Phase 4 (TimerController + service). */
@Composable
private fun TimerPlaceholder(seconds: Int) {
    Row(
        Modifier.fillMaxWidth().background(WardenColors.cream).border(1.dp, WardenColors.rule).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_timer), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(22.dp))
        Text(formatClock(seconds), color = WardenColors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
        Text("TIMER COMES WITH PHASE 4", color = WardenColors.faint, fontSize = 10.sp, letterSpacing = 1.4.sp)
    }
}

@Composable
private fun CompleteButton(finished: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (finished) WardenColors.secondary else WardenColors.ink)
            .clickable(onClickLabel = if (finished) "Mark exercise incomplete" else "Mark exercise complete", onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            painterResource(if (finished) R.drawable.ic_check_circle else R.drawable.ic_radio_button_unchecked),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
        Text(if (finished) "COMPLETED" else "MARK COMPLETE", color = Color.White, fontSize = 13.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
    }
}
```

- [ ] **Step 2: Info sheet**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/ExerciseInfoSheet.kt`:

```kotlin
package com.workoutwarden.ui.session

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.theme.WardenColors

/** Youtube.tsx without the embedded player: prescription, ABOUT, HINT, and the video
 * opened in whatever app handles YouTube links (NewPipe on the Google-free phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseInfoSheet(exercise: ExerciseInstance, onClose: () -> Unit) {
    val context = LocalContext.current
    val videoUrl = youtubeWatchUrl(exercise.video)
    val prescription = formatPrescription(exercise)
    var videoFailed by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Row(Modifier.fillMaxWidth().background(WardenColors.ink).padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(
                exercise.exerciseName.uppercase(),
                color = Color.White,
                fontSize = 14.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(40.dp))
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (prescription.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(width = 4.dp, height = 24.dp).background(WardenColors.primary))
                    Text(prescription, color = WardenColors.primaryDeep, fontSize = 13.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                }
            }
            exercise.exerciseDescription?.let { about ->
                Column(
                    Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("ABOUT", color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                    Text(about, color = WardenColors.ink, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
            exercise.hint?.let { hint ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).border(1.dp, WardenColors.rule).background(WardenColors.paper)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.primary))
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("HINT", color = WardenColors.primary, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                        Text(hint, color = WardenColors.ink, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
            if (prescription.isEmpty() && exercise.hint == null && exercise.exerciseDescription == null) {
                Text(
                    "No additional notes for this exercise.",
                    color = WardenColors.muted,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            if (videoUrl != null) {
                TacticalButton(
                    "Watch video",
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(videoUrl)))
                        } catch (_: ActivityNotFoundException) {
                            videoFailed = true
                        }
                    },
                    icon = R.drawable.ic_play_arrow,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (videoFailed) Text("No app on this phone can open the video.", color = WardenColors.warn, fontSize = 12.sp)
            }
        }
        Box(Modifier.fillMaxWidth().background(WardenColors.primary).clickable(onClick = onClose).padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            Text("CLOSE", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
    }
}
```

- [ ] **Step 3: Session content (one day)**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionContent.kt`:

```kotlin
package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

/** Session.tsx body for one (week, day): progress pill, circuit groups, Finish/Update Day. */
@Composable
fun SessionContent(weekId: Long, dayIndex: Int, modifier: Modifier = Modifier, showWeekTitle: Boolean = false) {
    val container = LocalAppContainer.current
    val vm: SessionViewModel = viewModel(key = "session-$weekId-$dayIndex") { SessionViewModel(container, weekId, dayIndex) }
    val s by vm.state.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf<ExerciseInstance?>(null) }
    LaunchedEffect(vm) { vm.load() }
    val session = s.session
    Box(modifier.fillMaxSize().background(WardenColors.cream)) {
        when {
            s.loading -> FullScreenLoading()
            session == null -> Box(Modifier.padding(16.dp)) { ErrorBanner("Couldn't load the session", s.error ?: "Session not found") }
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                if (showWeekTitle) {
                    s.week?.let { Text(sessionWeekTitle(it, s.zone), color = WardenColors.ink, fontSize = 13.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold) }
                }
                ProgressPill(sessionProgress(session.exercises.map { s.finished[it.id] ?: it.finished }))
                for (group in groupByCircuit(session.exercises)) {
                    CircuitGroup(group.circuitRounds) {
                        for (ex in group.exercises) {
                            ExerciseCard(
                                exercise = ex,
                                finished = s.finished[ex.id] ?: ex.finished,
                                expanded = s.expanded[ex.id] ?: !ex.finished,
                                fields = s.fields,
                                history = s.history[ex.exerciseId],
                                onToggleExpanded = { vm.toggleExpanded(ex.id) },
                                onToggleFinished = { vm.toggleFinished(ex.id) },
                                onRepsChange = vm::onRepsChange,
                                onWeightChange = vm::onWeightChange,
                                onInfo = { info = ex },
                            )
                        }
                    }
                }
                TacticalButton(
                    if (session.finished) "Update Day" else "Finish Day",
                    onClick = vm::finishDay,
                    variant = if (session.finished) TacticalVariant.Green else TacticalVariant.Primary,
                    icon = if (session.finished) R.drawable.ic_check_circle else R.drawable.ic_flag,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        s.toast?.let { Toast(it, s.toastIsError, vm::clearToast, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) }
    }
    info?.let { ExerciseInfoSheet(it, onClose = { info = null }) }
    LoadingOverlay(s.busy)
}

@Composable
private fun ProgressPill(p: SessionProgress) {
    Box(Modifier.fillMaxWidth().background(WardenColors.ink)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxWidth(if (p.total == 0) 0f else p.done.toFloat() / p.total).fillMaxHeight().background(WardenColors.primary))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${p.done} / ${p.total} DONE", color = Color.White, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            Text("${p.percent}%", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, letterSpacing = 1.4.sp)
        }
    }
}

/** Circuit block: 3 dp primary rule on the left + "× N ROUNDS" badge (drawn, not measured
 * intrinsically — the cards inside hold text fields). */
@Composable
private fun CircuitGroup(rounds: Int?, content: @Composable ColumnScope.() -> Unit) {
    if (rounds == null || rounds <= 0) {
        Column(verticalArrangement = Arrangement.spacedBy(30.dp), content = content)
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(WardenColors.primary, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "× $rounds ROUNDS",
            color = Color.White,
            fontSize = 11.sp,
            letterSpacing = 1.4.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.background(WardenColors.primary).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        content()
    }
}
```

- [ ] **Step 4: Sessions tab + detail route**

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionsScreen.kt`:

```kotlin
package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.data.PlanDay
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.launch

/** Sessions tab: week title, one tab per plan day, a pager with one SessionContent per
 * day. weekId/dayIndex ≤ 0 = newest week of the active plan / first open day. */
@Composable
fun SessionsScreen(weekId: Long, dayIndex: Int) {
    val container = LocalAppContainer.current
    val vm: SessionsViewModel = viewModel { SessionsViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(weekId, dayIndex) { vm.load(weekId, dayIndex) }
    val week = s.weekId
    when {
        s.loading -> FullScreenLoading()
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner("Couldn't load sessions", s.error!!)
        }
        week == null || s.days.isEmpty() -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner(null, "This plan has no training days.")
        }
        else -> key(s.generation) {
            val pager = rememberPagerState(initialPage = s.initialPage) { s.days.size }
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize().background(WardenColors.cream)) {
                Text(
                    s.title,
                    color = Color.White,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().background(WardenColors.ink).padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
                DayTabs(s.days, pager.currentPage) { page -> scope.launch { pager.animateScrollToPage(page) } }
                HorizontalPager(pager, Modifier.weight(1f), key = { s.days[it].dayIndex }) { page ->
                    SessionContent(week, s.days[page].dayIndex)
                }
            }
        }
    }
}

/** Routes.tsx top tabs: scrollable, ink, primary label + 3 dp indicator on the active tab. */
@Composable
private fun DayTabs(days: List<PlanDay>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(WardenColors.ink).horizontalScroll(rememberScrollState())) {
        days.forEachIndexed { i, day ->
            val active = i == selected
            Column(Modifier.width(IntrinsicSize.Max).clickable { onSelect(i) }.padding(horizontal = 14.dp)) {
                Text(
                    dayTabLabel(day).uppercase(),
                    color = if (active) WardenColors.primary else WardenColors.faint,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (active) WardenColors.primary else Color.Transparent))
            }
        }
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionDetailScreen.kt`:

```kotlin
package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Any session of any week/plan (from the Weeks list) — RN's session modal as a route. */
@Composable
fun SessionDetailScreen(weekId: Long, dayIndex: Int, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(WardenColors.cream)) {
        SessionContent(weekId, dayIndex, Modifier.weight(1f), showWeekTitle = true)
        Box(
            Modifier.fillMaxWidth().background(WardenColors.primary).clickable(onClickLabel = "Close session", onClick = onClose).padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("CLOSE", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
    }
}
```

- [ ] **Step 5: Wire the routes**

In `WardenApp.kt` replace the Sessions placeholder lambda body

```kotlin
                ) { e ->
                    val day = e.arguments?.getInt("dayIndex") ?: -1
                    PhasePlaceholder("Sessions", if (day > 0) "Day $day — arrives in Phase 3b." else "Arrives in Phase 3b.")
                }
```

with

```kotlin
                ) { e ->
                    SessionsScreen(weekId = e.arguments?.getLong("weekId") ?: -1L, dayIndex = e.arguments?.getInt("dayIndex") ?: -1)
                }
```

and the Session placeholder lambda body

```kotlin
                ) { e ->
                    PhasePlaceholder("Session", "Week ${e.arguments?.getLong("weekId")} · day ${e.arguments?.getInt("dayIndex")} — arrives in Phase 3b.")
                }
```

with

```kotlin
                ) { e ->
                    SessionDetailScreen(
                        weekId = e.arguments?.getLong("weekId") ?: -1L,
                        dayIndex = e.arguments?.getInt("dayIndex") ?: -1,
                        onClose = { nav.popBackStack() },
                    )
                }
```

Imports: `com.workoutwarden.ui.session.SessionDetailScreen`, `com.workoutwarden.ui.session.SessionsScreen`.

- [ ] **Step 6: Build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, no new `w:` warnings. Fix Compose API mismatches with the smallest change and ledger each as a ruling.

- [ ] **Step 7: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/session kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt
git commit -m "feat(kotlin): Sessions tab and session detail — exercise cards, sets, PR, circuits, finish day

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Activity models (pure)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivityModels.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/activities/ActivityModelsTest.kt`

**Interfaces:**
- Consumes: `Activity`, `ActivitySession`, `ActivitySessionDraft`, `ActivitySessionPatch`, `Opt` (data); `splitNotes`, `joinNotes`, `formatPace`, `parseWholeNumber`, `parseDecimal`, `plainNumber`, `Parsed` (domain).
- Produces: `activityDayLabel(performedAt: String): String`; `stepDay(performedAt: String, delta: Long, today: LocalDate): String`; `const val RUN_SLUG = "run"`; `val DURATION_CHIPS: List<Int>`; `data class ActivityForm(activityId: Long, performedAt: String, duration: String = "", distance: String = "", spot: String = "", notes: List<String> = listOf(""), rating: Int? = null)` with `companion fun create(activities: List<Activity>, today: LocalDate)`, `companion fun edit(s: ActivitySession)`; `data class FormCheck(durationInvalid: Boolean, distanceInvalid: Boolean) { val ok: Boolean }`; `fun ActivityForm.check(runSelected: Boolean): FormCheck`; `fun ActivityForm.toDraft(runSelected: Boolean): ActivitySessionDraft?`; `fun ActivitySessionDraft.toPatch(): ActivitySessionPatch`; `fun activityRowMeta(s: ActivitySession): List<String>`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/activities/ActivityModelsTest.kt`:

```kotlin
package com.workoutwarden.ui.activities

import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.ActivitySessionDraft
import com.workoutwarden.data.ActivitySessionPatch
import com.workoutwarden.data.Opt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ActivityModelsTest {
    private val today = LocalDate.of(2026, 8, 3)
    private val activities = listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha"), Activity(181, "run", "Running"))

    private fun session(slug: String = "surf", duration: Int? = 45, distance: Double? = null, spot: String? = null, kcal: Int? = null, note: String? = null) =
        ActivitySession(9, 1, slug, "Surfing", "2026-07-20", duration, distance, spot, note, 4, kcal, null)

    @Test
    fun `day labels and the stepper are local dates`() {
        assertEquals("MON 20.07.", activityDayLabel("2026-07-20"))
        assertEquals("SUN 02.08.", activityDayLabel("2026-08-02"))
        assertEquals("2026-07-31", stepDay("2026-08-01", -1, today))
        assertEquals("2026-08-03", stepDay("2026-08-03", 1, today))
        assertEquals("2026-08-03", stepDay("2026-08-02", 1, today))
    }

    @Test
    fun `a new form starts on the first activity and today`() {
        assertEquals(ActivityForm(1, "2026-08-03"), ActivityForm.create(activities, today))
        assertEquals(ActivityForm(0, "2026-08-03"), ActivityForm.create(emptyList(), today))
    }

    @Test
    fun `editing seeds every field`() {
        val f = ActivityForm.edit(session(slug = "run", duration = 25, distance = 5.0, spot = "Park", note = "fast\nwarm"))
        assertEquals(ActivityForm(1, "2026-07-20", "25", "5", "Park", listOf("fast", "warm"), 4), f)
        assertEquals(listOf(""), ActivityForm.edit(session()).notes)
    }

    @Test
    fun `drafts trim, join notes and keep distance only for runs`() {
        val form = ActivityForm(181, "2026-08-03", "25", "5,25", "  Park ", listOf(" fast ", "", "warm"), 5)
        assertEquals(
            ActivitySessionDraft(181, "2026-08-03", 25, "Park", "fast\nwarm", 5, 5.3),
            form.toDraft(runSelected = true),
        )
        assertNull(form.copy(activityId = 1).toDraft(runSelected = false)!!.distanceKm)
        assertEquals(5.2, form.copy(distance = "5,15").toDraft(runSelected = true)!!.distanceKm!!, 0.0)
        assertNull(form.copy(distance = "").toDraft(runSelected = true)!!.distanceKm)
        assertNull(form.copy(duration = "", spot = " ").toDraft(runSelected = true)!!.durationMinutes)
    }

    @Test
    fun `garbage blocks the save instead of being saved as untimed`() {
        val form = ActivityForm(181, "2026-08-03")
        assertTrue(form.check(runSelected = true).ok)
        assertTrue(form.copy(duration = "abc").check(false).durationInvalid)
        assertTrue(form.copy(duration = "0").check(false).durationInvalid)
        assertTrue(form.copy(distance = "1.2.3").check(true).distanceInvalid)
        assertTrue(form.copy(distance = "0").check(true).distanceInvalid)
        assertFalse(form.copy(distance = "abc").check(false).distanceInvalid) // not a run: ignored
        assertNull(form.copy(duration = "abc").toDraft(false))
        assertNull(ActivityForm(0, "2026-08-03").toDraft(false))
    }

    @Test
    fun `a patch sets every column`() {
        val d = ActivitySessionDraft(2, "2026-08-03", null, null, null, null, null)
        assertEquals(
            ActivitySessionPatch(Opt.Set(2L), Opt.Set("2026-08-03"), Opt.Set(null), Opt.Set(null), Opt.Set(null), Opt.Set(null), Opt.Set(null)),
            d.toPatch(),
        )
    }

    @Test
    fun `row meta shows duration, distance, pace, spot and kcal`() {
        assertEquals(listOf("45 MIN", "UWE", "~300 KCAL"), activityRowMeta(session(spot = "Uwe", kcal = 300)))
        assertEquals(listOf("—"), activityRowMeta(session(duration = null)))
        assertEquals(listOf("25 MIN", "5.2 KM", "4:48 /KM"), activityRowMeta(session(slug = "run", duration = 25, distance = 5.2)))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.activities.ActivityModelsTest'`
Expected: compile errors (`Unresolved reference 'activityDayLabel'`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivityModels.kt`:

```kotlin
package com.workoutwarden.ui.activities

import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.ActivitySessionDraft
import com.workoutwarden.data.ActivitySessionPatch
import com.workoutwarden.data.Opt
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.formatPace
import com.workoutwarden.domain.joinNotes
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.parseWholeNumber
import com.workoutwarden.domain.plainNumber
import com.workoutwarden.domain.splitNotes
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

// Activities tab + ActivitySessionModal decisions (Activities.tsx, ActivitySessionModal.tsx).
// performed_at is a local YYYY-MM-DD: LocalDate.parse only, no time zone anywhere.

private val DAY_NAMES = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

/** "MON 20.07." */
fun activityDayLabel(performedAt: String): String {
    val d = LocalDate.parse(performedAt)
    return String.format(Locale.ROOT, "%s %02d.%02d.", DAY_NAMES[d.dayOfWeek.value - 1], d.dayOfMonth, d.monthValue)
}

/** Day stepper: ±1 day, never past [today] — backdating is the use case, not a date picker. */
fun stepDay(performedAt: String, delta: Long, today: LocalDate): String {
    val next = LocalDate.parse(performedAt).plusDays(delta)
    return (if (next.isAfter(today)) today else next).toString()
}

const val RUN_SLUG = "run"

val DURATION_CHIPS = listOf(30, 60, 90, 120)

data class ActivityForm(
    val activityId: Long,
    val performedAt: String,
    val duration: String = "",
    val distance: String = "",
    val spot: String = "",
    val notes: List<String> = listOf(""),
    val rating: Int? = null,
) {
    companion object {
        fun create(activities: List<Activity>, today: LocalDate) = ActivityForm(activities.firstOrNull()?.id ?: 0L, today.toString())

        fun edit(s: ActivitySession) = ActivityForm(
            activityId = s.activityId,
            performedAt = s.performedAt,
            duration = s.durationMinutes?.toString().orEmpty(),
            distance = s.distanceKm?.let(::plainNumber).orEmpty(),
            spot = s.spot.orEmpty(),
            notes = splitNotes(s.note).ifEmpty { listOf("") },
            rating = s.rating,
        )
    }
}

data class FormCheck(val durationInvalid: Boolean, val distanceInvalid: Boolean) {
    val ok: Boolean get() = !durationInvalid && !distanceInvalid
}

private fun ActivityForm.minutes(): Parsed<Int> = when (val p = parseWholeNumber(duration)) {
    is Parsed.Valid -> if (p.value == 0) Parsed.Invalid else p
    Parsed.Invalid -> Parsed.Invalid
}

/** Kilometres with one decimal (spec), rounded half-up from the typed text, > 0. */
private fun ActivityForm.kilometres(): Parsed<Double> = when (val p = parseDecimal(distance)) {
    is Parsed.Valid -> when {
        p.value == null -> p
        p.value <= 0.0 -> Parsed.Invalid
        else -> Parsed.Valid(BigDecimal(distance.trim().replace(',', '.')).setScale(1, RoundingMode.HALF_UP).toDouble())
    }
    Parsed.Invalid -> Parsed.Invalid
}

/** Typed garbage blocks Save (RN silently saved "abc" minutes as untimed). Distance only
 * counts for a run. */
fun ActivityForm.check(runSelected: Boolean) = FormCheck(
    durationInvalid = minutes() is Parsed.Invalid,
    distanceInvalid = runSelected && kilometres() is Parsed.Invalid,
)

/** Null while the form can't be saved. Switching a run to another activity drops the distance. */
fun ActivityForm.toDraft(runSelected: Boolean): ActivitySessionDraft? {
    if (activityId == 0L || !check(runSelected).ok) return null
    return ActivitySessionDraft(
        activityId = activityId,
        performedAt = performedAt,
        durationMinutes = (minutes() as Parsed.Valid).value,
        spot = spot.trim().ifEmpty { null },
        note = joinNotes(notes),
        rating = rating,
        distanceKm = if (runSelected) (kilometres() as Parsed.Valid).value else null,
    )
}

/** An edit rewrites every column — the sheet always shows all of them. */
fun ActivitySessionDraft.toPatch() = ActivitySessionPatch(
    activityId = Opt.Set(activityId),
    performedAt = Opt.Set(performedAt),
    durationMinutes = Opt.Set(durationMinutes),
    distanceKm = Opt.Set(distanceKm),
    spot = Opt.Set(spot),
    note = Opt.Set(note),
    rating = Opt.Set(rating),
)

/** "45 MIN" (or "—"), distance + pace for runs, spot, "~300 KCAL". */
fun activityRowMeta(s: ActivitySession): List<String> = buildList {
    add(s.durationMinutes?.let { "$it MIN" } ?: "—")
    val km = s.distanceKm
    if (km != null && km > 0) add("${plainNumber(km)} KM")
    formatPace(s.durationMinutes, s.distanceKm)?.let { add(it.uppercase(Locale.ROOT)) }
    s.spot?.let { add(it.uppercase(Locale.ROOT)) }
    s.kcal?.let { add("~$it KCAL") }
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.activities.ActivityModelsTest'`
Expected: `BUILD SUCCESSFUL`, 7 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/activities kotlin/app/src/test/java/com/workoutwarden/ui/activities
git commit -m "feat(kotlin): activity models — day stepper, form validation, run distance, row meta

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: ActivitiesViewModel

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesViewModel.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/activities/ActivitiesViewModelTest.kt`

**Interfaces:**
- Consumes: `withDb`, `fetchActivitySessions`, `fetchActivities`, `fetchRecentSpots`, `createActivitySession`, `updateActivitySession`, `deleteActivitySession`, Task 6.
- Produces: `data class ActivityEdit(editingId: Long?, form: ActivityForm)`; `data class ActivitiesUiState(loading, loadError, sessions, activities, recentSpots: Map<Long, List<String>>, edit: ActivityEdit?, sheetError: String?, saving: Boolean, today: LocalDate)` with `val slugOf: (Long) -> String?` and `val runSelected: Boolean`; `class ActivitiesViewModel(container, clock: () -> Clock = …)` with `load()`, `openCreate()`, `openEdit(session: ActivitySession)`, `updateForm(change: (ActivityForm) -> ActivityForm)`, `closeSheet()`, `save()`, `delete()`, `clearSheetError()`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/activities/ActivitiesViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.activities

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.fetchActivitySessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ActivitiesViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    // Mon 2026-08-03 08:00 in Bangkok.
    private val clock = Clock.fixed(Instant.parse("2026-08-03T01:00:00Z"), ZoneId.of("Asia/Bangkok"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("activities.db").delete()
        return AppContainer(WardenDb(ctx, "activities.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    private fun vm(c: AppContainer) = ActivitiesViewModel(c) { clock }.also { it.load() }

    @Test
    fun `loads the seeded activities and an empty log`() {
        val vm = vm(container())
        assertEquals(listOf("surf", "altinha", "run", "climb"), vm.state.value.activities.map { it.slug })
        assertTrue(vm.state.value.sessions.isEmpty())
    }

    @Test
    fun `logging a session adds it and closes the sheet`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        assertEquals("2026-08-03", vm.state.value.edit!!.form.performedAt)
        vm.updateForm { it.copy(duration = "45", spot = "Uluwatu") }
        vm.save()
        assertNull(vm.state.value.edit)
        val saved = fetchActivitySessions(c.db).single()
        assertEquals(45, saved.durationMinutes)
        assertEquals("Uluwatu", saved.spot)
        assertEquals(listOf(saved.id), vm.state.value.sessions.map { it.id })
        assertEquals(listOf("Uluwatu"), vm.state.value.recentSpots[saved.activityId])
    }

    @Test
    fun `a run keeps its distance, turning it into a surf drops it`() {
        val c = container()
        val vm = vm(c)
        val run = vm.state.value.activities.single { it.slug == "run" }
        val surf = vm.state.value.activities.single { it.slug == "surf" }
        vm.openCreate()
        vm.updateForm { it.copy(activityId = run.id, duration = "25", distance = "5,25") }
        assertTrue(vm.state.value.runSelected)
        vm.save()
        assertEquals(5.3, fetchActivitySessions(c.db).single().distanceKm!!, 0.0)
        vm.openEdit(vm.state.value.sessions.single())
        assertEquals("5.3", vm.state.value.edit!!.form.distance)
        vm.updateForm { it.copy(activityId = surf.id) }
        vm.save()
        assertNull(fetchActivitySessions(c.db).single().distanceKm)
    }

    @Test
    fun `garbage in a number field keeps the sheet open and saves nothing`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        vm.updateForm { it.copy(duration = "abc") }
        vm.save()
        assertNotNull(vm.state.value.edit)
        assertTrue(fetchActivitySessions(c.db).isEmpty())
    }

    @Test
    fun `deleting from the sheet removes the entry`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        vm.save()
        vm.openEdit(vm.state.value.sessions.single())
        vm.delete()
        assertNull(vm.state.value.edit)
        assertTrue(fetchActivitySessions(c.db).isEmpty())
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.activities.ActivitiesViewModelTest'`
Expected: compile error (`Unresolved reference 'ActivitiesViewModel'`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesViewModel.kt`:

```kotlin
package com.workoutwarden.ui.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.createActivitySession
import com.workoutwarden.data.deleteActivitySession
import com.workoutwarden.data.fetchActivities
import com.workoutwarden.data.fetchActivitySessions
import com.workoutwarden.data.fetchRecentSpots
import com.workoutwarden.data.updateActivitySession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.Year

/** The open sheet: [editingId] null = a new entry. */
data class ActivityEdit(val editingId: Long?, val form: ActivityForm)

data class ActivitiesUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val sessions: List<ActivitySession> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val recentSpots: Map<Long, List<String>> = emptyMap(),
    val edit: ActivityEdit? = null,
    /** Shown inside the sheet (an error behind an open sheet would be invisible). */
    val sheetError: String? = null,
    val saving: Boolean = false,
    val today: LocalDate,
) {
    val slugOf: (Long) -> String? = activities.associate { it.id to it.slug }::get
    val runSelected: Boolean get() = edit?.let { slugOf(it.form.activityId) } == RUN_SLUG
}

class ActivitiesViewModel(
    private val container: AppContainer,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState(today = LocalDate.now(clock())))
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()

    private suspend fun reload() {
        val (sessions, activities, spots) = container.withDb { db ->
            Triple(fetchActivitySessions(db), fetchActivities(db), fetchRecentSpots(db))
        }
        _state.update { it.copy(sessions = sessions, activities = activities, recentSpots = spots, today = LocalDate.now(clock())) }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.activities.isEmpty()) }
            try {
                reload()
                _state.update { it.copy(loading = false, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun openCreate() = _state.update {
        val today = LocalDate.now(clock())
        it.copy(today = today, edit = ActivityEdit(null, ActivityForm.create(it.activities, today)), sheetError = null)
    }

    fun openEdit(session: ActivitySession) = _state.update {
        it.copy(today = LocalDate.now(clock()), edit = ActivityEdit(session.id, ActivityForm.edit(session)), sheetError = null)
    }

    fun updateForm(change: (ActivityForm) -> ActivityForm) =
        _state.update { s -> s.edit?.let { s.copy(edit = it.copy(form = change(it.form))) } ?: s }

    fun closeSheet() = _state.update { it.copy(edit = null, sheetError = null) }

    fun clearSheetError() = _state.update { it.copy(sheetError = null) }

    private fun sheetAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, sheetError = null) }
            try {
                block()
                _state.update { it.copy(saving = false, edit = null) }
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, sheetError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Only a *new* entry will celebrate in Phase 5 — edits never do. */
    fun save() {
        val s = _state.value
        val edit = s.edit ?: return
        val draft = edit.form.toDraft(s.runSelected) ?: return
        val year = Year.now(clock()).value
        sheetAction {
            container.withDb { db ->
                if (edit.editingId == null) createActivitySession(db, draft, year) else updateActivitySession(db, edit.editingId, draft.toPatch(), year)
            }
        }
    }

    fun delete() {
        val id = _state.value.edit?.editingId ?: return
        sheetAction { container.withDb { deleteActivitySession(it, id) } }
    }
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.activities.*'`
Expected: `BUILD SUCCESSFUL`; ActivityModelsTest 7, ActivitiesViewModelTest 5.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesViewModel.kt kotlin/app/src/test/java/com/workoutwarden/ui/activities/ActivitiesViewModelTest.kt
git commit -m "feat(kotlin): ActivitiesViewModel — log, create/edit/delete sheet, errors inside the sheet

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Activities UI (+ shared form fields)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/components/Fields.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesScreen.kt`, `ActivitySheet.kt`, `WeeklyBarsCard.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/home/ProfileSheet.kt` (use the shared fields), `kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`

**Interfaces:**
- Consumes: Tasks 6–7, `activityColor(slug)`, `weeklyBarData`, `groupByIsoWeek`, `formatTotals`, `ratingEmoji`, `splitNotes`, `RATING_EMOJIS`, components.
- Produces: `FieldLabel(text)`, `ChoiceChip(text, selected, modifier = Modifier, onClick)`, `NumberField(value, description, decimal = false, placeholder = "", modifier = Modifier, onChange)`, `LineField(value, description, placeholder, modifier = Modifier, onChange)`; `@Composable fun ActivitiesScreen()`.

No automated tests (composables). Gate = compile + device check.

- [ ] **Step 1: Shared form fields (moved out of ProfileSheet)**

`kotlin/app/src/main/java/com/workoutwarden/ui/components/Fields.kt`:

```kotlin
package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Small ALL-CAPS label above a sheet field. */
@Composable
fun FieldLabel(text: String) {
    Text(text.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = WardenColors.faint, modifier = Modifier.padding(top = 8.dp))
}

/** Square chip: paper + rule, primary when selected. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .background(if (selected) WardenColors.primary else WardenColors.paper)
            .border(1.dp, if (selected) WardenColors.primary else WardenColors.rule)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else WardenColors.muted)
    }
}

/** Numeric field without the Android clipping quirk (Compose has none). */
@Composable
fun NumberField(
    value: String,
    description: String,
    decimal: Boolean = false,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 15.sp, fontFeatureSettings = "tnum"),
        modifier = modifier
            .semantics { contentDescription = description }
            .widthIn(min = 64.dp)
            .height(40.dp)
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = WardenColors.ghost, fontSize = 15.sp)
                inner()
            }
        },
    )
}

/** One-line text field (spot, notes). */
@Composable
fun LineField(value: String, description: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 14.sp),
        modifier = modifier
            .semantics { contentDescription = description }
            .fillMaxWidth()
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = WardenColors.ghost, fontSize = 14.sp)
                inner()
            }
        },
    )
}
```

In `ProfileSheet.kt`: delete the three private composables `FieldLabel`, `Chip` and `NumField` (everything from the line `@Composable\nprivate fun FieldLabel` to the end of the file); replace the calls `Chip(` → `ChoiceChip(` and `NumField(` → `NumberField(`; add imports `com.workoutwarden.ui.components.ChoiceChip`, `com.workoutwarden.ui.components.FieldLabel`, `com.workoutwarden.ui.components.NumberField`; remove imports that become unused (`BasicTextField`, `KeyboardOptions`, `KeyboardType`, `TextStyle`, `semantics`, `contentDescription`, `widthIn`, `Color` if unused — let the compiler's unused-import warnings guide you). The trailing-lambda calls (`ChoiceChip("MALE", form.sex == Sex.Male) { … }`, `NumberField(form.weight, "Weight in kilograms", decimal = true) { … }`) keep working: `onClick`/`onChange` are the last parameters.

Run: `kotlin/gradlew -p kotlin :app:compileDebugKotlin` → `BUILD SUCCESSFUL`, no `w:` lines for ProfileSheet.kt.

- [ ] **Step 2: Weekly bars**

`kotlin/app/src/main/java/com/workoutwarden/ui/activities/WeeklyBarsCard.kt`:

```kotlin
package com.workoutwarden.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.WeekBar
import com.workoutwarden.domain.activityColor
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import java.util.Locale

private val BAR_AREA = 96.dp

/** ActivityWeeklyBars.tsx: last 8 ISO weeks, stacked minutes per activity (coloured by
 * slug), timed hours above, "W30" below. Untimed sessions add a plinth (weeklyBarData). */
@Composable
fun WeeklyBarsCard(bars: List<WeekBar>, slugOf: (Long) -> String?) {
    val max = maxOf(bars.maxOfOrNull { it.totalMinutes } ?: 0, 1)
    WardenCard {
        SectionLabel("Hours / week")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            for (bar in bars) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.BottomCenter) {
                        if (bar.timedMinutes > 0) {
                            Text(String.format(Locale.ROOT, "%.1f", bar.timedMinutes / 60.0), fontSize = 9.sp, color = WardenColors.muted, fontFeatureSettings = "tnum")
                        }
                    }
                    Column(Modifier.fillMaxWidth().height(BAR_AREA), verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.Bottom)) {
                        for (seg in bar.segments) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height((BAR_AREA * (seg.minutes.toFloat() / max)).coerceAtLeast(2.dp))
                                    .background(activityColor(slugOf(seg.activityId)).fg),
                            )
                        }
                    }
                    Text(bar.label, fontSize = 8.sp, color = WardenColors.faint, letterSpacing = 0.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
```

- [ ] **Step 3: The sheet**

`kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitySheet.kt`:

```kotlin
package com.workoutwarden.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Activity
import com.workoutwarden.domain.RATING_EMOJIS
import com.workoutwarden.domain.activityColor
import com.workoutwarden.ui.components.ChoiceChip
import com.workoutwarden.ui.components.FieldLabel
import com.workoutwarden.ui.components.LineField
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import java.util.Locale

/** ActivitySessionModal.tsx — create/edit one entry. The form lives in the ViewModel
 * (survives rotation); errors render inside the sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivitySheet(
    edit: ActivityEdit,
    activities: List<Activity>,
    recentSpots: List<String>,
    runSelected: Boolean,
    today: LocalDate,
    error: String?,
    saving: Boolean,
    onChange: ((ActivityForm) -> ActivityForm) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    onClearError: () -> Unit,
) {
    val form = edit.form
    val check = form.check(runSelected)
    val atToday = form.performedAt >= today.toString()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (edit.editingId != null) "EDIT ACTIVITY" else "LOG ACTIVITY", fontSize = 13.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)

            FieldLabel("Activity")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (a in activities) {
                    val c = activityColor(a.slug)
                    val selected = a.id == form.activityId
                    Box(
                        Modifier
                            .background(if (selected) c.fg else Color.Transparent)
                            .border(1.5.dp, c.fg)
                            .clickable { onChange { it.copy(activityId = a.id) } }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(a.name.uppercase(Locale.ROOT), fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else c.fg)
                    }
                }
            }

            FieldLabel("Date")
            Row(Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable { onChange { it.copy(performedAt = stepDay(it.performedAt, -1, today)) } }.padding(12.dp)) {
                    Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Previous day", tint = WardenColors.ink, modifier = Modifier.size(24.dp))
                }
                Text(
                    activityDayLabel(form.performedAt),
                    fontSize = 14.sp,
                    letterSpacing = 1.4.sp,
                    color = WardenColors.ink,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Box(
                    Modifier
                        .alpha(if (atToday) 0.3f else 1f)
                        .clickable(enabled = !atToday) { onChange { it.copy(performedAt = stepDay(it.performedAt, 1, today)) } }
                        .padding(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Next day", tint = WardenColors.ink, modifier = Modifier.size(24.dp))
                }
            }

            FieldLabel("Rating")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RATING_EMOJIS.forEachIndexed { i, emoji ->
                    val value = i + 1
                    val selected = form.rating == value
                    Box(
                        Modifier
                            .background(WardenColors.paper)
                            .border(if (selected) 1.5.dp else 1.dp, if (selected) WardenColors.primary else WardenColors.rule)
                            .clickable { onChange { it.copy(rating = if (selected) null else value) } }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(emoji, fontSize = 22.sp, modifier = Modifier.alpha(if (selected) 1f else 0.35f))
                    }
                }
            }

            FieldLabel("Duration (min)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in DURATION_CHIPS) {
                    val selected = form.duration == m.toString()
                    ChoiceChip(m.toString(), selected) { onChange { it.copy(duration = if (selected) "" else m.toString()) } }
                }
                NumberField(form.duration, "Duration in minutes", placeholder = "—") { text -> onChange { it.copy(duration = text) } }
            }
            if (check.durationInvalid) Text("Minutes must be a whole number above 0.", color = WardenColors.warn, fontSize = 12.sp)

            if (runSelected) {
                FieldLabel("Distance (km)")
                NumberField(form.distance, "Distance in kilometers", decimal = true, placeholder = "—") { text -> onChange { it.copy(distance = text) } }
                if (check.distanceInvalid) Text("Distance like 5,2 — above 0, one decimal.", color = WardenColors.warn, fontSize = 12.sp)
            }

            FieldLabel("Spot")
            LineField(form.spot, "Spot", "e.g. Uluwatu / Praia do Forte") { text -> onChange { it.copy(spot = text) } }
            if (recentSpots.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (spot in recentSpots) {
                        val selected = form.spot.trim() == spot
                        ChoiceChip(spot.uppercase(Locale.ROOT), selected) { onChange { it.copy(spot = if (selected) "" else spot) } }
                    }
                }
            }

            FieldLabel("Notes")
            form.notes.forEachIndexed { i, note ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineField(note, "Note ${i + 1}", "Conditions, people, how it went…", Modifier.weight(1f)) { text ->
                        onChange { f -> f.copy(notes = f.notes.mapIndexed { j, n -> if (j == i) text else n }) }
                    }
                    Box(
                        Modifier
                            .background(WardenColors.paper)
                            .border(1.dp, WardenColors.rule)
                            .clickable { onChange { f -> f.copy(notes = f.notes.filterIndexed { j, _ -> j != i }.ifEmpty { listOf("") }) } }
                            .padding(9.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = "Remove note ${i + 1}", tint = WardenColors.ink, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(
                Modifier.clickable { onChange { it.copy(notes = it.notes + "") } }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(18.dp))
                Text("ADD NOTE", fontSize = 11.sp, color = WardenColors.primary, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            }

            if (error != null) {
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg).clickable(onClick = onClearError)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
                    Text(error, color = WardenColors.warn, fontSize = 12.sp, letterSpacing = 0.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                }
            }

            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Save", onClick = onSave, enabled = form.activityId != 0L && check.ok && !saving, loading = saving, modifier = Modifier.fillMaxWidth())
                if (edit.editingId != null) {
                    TacticalButton("Delete", onClick = onDelete, variant = TacticalVariant.Dark, icon = R.drawable.ic_delete_outline, enabled = !saving, modifier = Modifier.fillMaxWidth())
                }
                TacticalButton("Cancel", onClick = onClose, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
```

(Replace the fully-qualified `androidx.compose.ui.text.style.TextAlign.Center` by an import if you prefer — it is only spelled out to keep the import list above exact.)

- [ ] **Step 4: The screen**

`kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesScreen.kt`:

```kotlin
@file:OptIn(ExperimentalFoundationApi::class)

package com.workoutwarden.ui.activities

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.formatTotals
import com.workoutwarden.domain.groupByIsoWeek
import com.workoutwarden.domain.ratingEmoji
import com.workoutwarden.domain.splitNotes
import com.workoutwarden.domain.weeklyBarData
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import java.util.Locale

/** Activities.tsx: weekly bars, entries grouped by ISO week with totals, FAB, sheet. */
@Composable
fun ActivitiesScreen() {
    val container = LocalAppContainer.current
    val vm: ActivitiesViewModel = viewModel { ActivitiesViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    when {
        s.loading -> FullScreenLoading()
        s.loadError != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner("Couldn't load activities", s.loadError!!)
        }
        else -> Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
            if (s.sessions.isEmpty()) {
                EmptyState(vm::openCreate)
            } else {
                val groups = groupByIsoWeek(s.sessions)
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "bars") { WeeklyBarsCard(weeklyBarData(s.sessions, s.today), s.slugOf) }
                    for (g in groups) {
                        stickyHeader(key = "w-${g.key}") {
                            Column(Modifier.fillMaxWidth().background(WardenColors.cream).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(g.label, fontSize = 11.sp, color = WardenColors.faint, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                                Text(formatTotals(g.totals), fontSize = 10.sp, color = WardenColors.muted, letterSpacing = 1.sp, fontFeatureSettings = "tnum")
                            }
                        }
                        items(g.sessions, key = { it.id }) { session -> ActivityRow(session) { vm.openEdit(session) } }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(56.dp)
                        .background(WardenColors.primary, CircleShape)
                        .clickable(onClickLabel = "Log activity", onClick = vm::openCreate),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Log activity", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
    s.edit?.let { edit ->
        ActivitySheet(
            edit = edit,
            activities = s.activities,
            recentSpots = s.recentSpots[edit.form.activityId].orEmpty(),
            runSelected = s.runSelected,
            today = s.today,
            error = s.sheetError,
            saving = s.saving,
            onChange = vm::updateForm,
            onSave = vm::save,
            onDelete = vm::delete,
            onClose = vm::closeSheet,
            onClearError = vm::clearSheetError,
        )
    }
}

@Composable
private fun ActivityRow(session: ActivitySession, onClick: () -> Unit) {
    val c = activityColor(session.activitySlug)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable(onClick = onClick)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(c.fg))
        Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(session.activityName.uppercase(Locale.ROOT), fontSize = 12.sp, letterSpacing = 1.4.sp, color = c.fg, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                ratingEmoji(session.rating)?.let { Text(it, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp)) }
                Text(activityDayLabel(session.performedAt), fontSize = 11.sp, color = WardenColors.muted, letterSpacing = 1.sp, fontFeatureSettings = "tnum")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (meta in activityRowMeta(session)) Text(meta, fontSize = 11.sp, color = WardenColors.muted, letterSpacing = 1.sp)
            }
            for (line in splitNotes(session.note)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("–", fontSize = 13.sp, color = WardenColors.muted, lineHeight = 18.sp)
                    Text(line, fontSize = 13.sp, color = WardenColors.ink, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onCreate: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp).background(WardenColors.warnBg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_surfing), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(32.dp))
            }
            Text("NO ACTIVITIES YET", fontSize = 14.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "Surf sessions, runs, climbs and altinha games live here — logged free-form, no plan attached.",
                fontSize = 13.sp,
                color = WardenColors.muted,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            TacticalButton("Log Your First Session", onClick = onCreate, icon = R.drawable.ic_add, modifier = Modifier.fillMaxWidth())
        }
    }
}
```

(The empty-state copy names run and climb — RN's "Surf sessions and altinha games…" predates them.)

- [ ] **Step 5: Wire the route**

In `WardenApp.kt` replace `composable(Tab.ACTIVITIES.route) { PhasePlaceholder("Activities", "Arrives in Phase 3b.") }` with `composable(Tab.ACTIVITIES.route) { ActivitiesScreen() }` and import `com.workoutwarden.ui.activities.ActivitiesScreen`.

- [ ] **Step 6: Build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, no new `w:` warnings.

- [ ] **Step 7: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/components/Fields.kt kotlin/app/src/main/java/com/workoutwarden/ui/home/ProfileSheet.kt kotlin/app/src/main/java/com/workoutwarden/ui/activities kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt
git commit -m "feat(kotlin): Activities tab — weekly bars, ISO-week log, log/edit sheet with run distance

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Statistics models (pure)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatisticsModels.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/statistics/StatisticsModelsTest.kt`

**Interfaces:**
- Consumes: `StatsPoint` (data), `plainNumber` (domain).
- Produces: `enum class Metric(val suffix: String) { WEIGHT("kg"), REPS("reps") }`; `data class ChartPoint(date: LocalDate, value: Double)`; `data class ChartSeries(metric: Metric, points: List<ChartPoint>)`; `chartSeries(stats: List<StatsPoint>): ChartSeries`; `yTicks(max: Double): List<Double>`; `yLabel(value: Double, metric: Metric): String`; `xFraction(date, first, last): Float`; `formatXLabel(date, first, last): String`; `xLabelDates(points: List<ChartPoint>, maxLabels: Int = 4): List<LocalDate>`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/statistics/StatisticsModelsTest.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatisticsModelsTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun `weight is charted when present, reps otherwise, never nulls`() {
        val weighted = chartSeries(listOf(StatsPoint("2026-07-20", 80.0, 5), StatsPoint("2026-07-22", null, 6), StatsPoint("2026-07-24", 82.5, 5)))
        assertEquals(Metric.WEIGHT, weighted.metric)
        assertEquals(listOf(ChartPoint(d("2026-07-20"), 80.0), ChartPoint(d("2026-07-24"), 82.5)), weighted.points)
        val bodyweight = chartSeries(listOf(StatsPoint("2026-07-20", null, 12), StatsPoint("2026-07-21", null, null)))
        assertEquals(ChartSeries(Metric.REPS, listOf(ChartPoint(d("2026-07-20"), 12.0))), bodyweight)
        assertEquals(ChartSeries(Metric.REPS, emptyList()), chartSeries(listOf(StatsPoint("garbage", 80.0, 5))))
    }

    @Test
    fun `y ticks are round steps from zero covering the max`() {
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0), yTicks(82.5))
        assertEquals(listOf(0.0, 5.0, 10.0, 15.0), yTicks(12.0))
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0), yTicks(100.0))
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0), yTicks(0.0))
        assertEquals("82.5 kg", yLabel(82.5, Metric.WEIGHT))
        assertEquals("15 reps", yLabel(15.0, Metric.REPS))
    }

    @Test
    fun `x positions follow elapsed time`() {
        assertEquals(0f, xFraction(d("2026-07-01"), d("2026-07-01"), d("2026-07-11")), 0f)
        assertEquals(0.5f, xFraction(d("2026-07-06"), d("2026-07-01"), d("2026-07-11")), 0f)
        assertEquals(0.5f, xFraction(d("2026-07-01"), d("2026-07-01"), d("2026-07-01")), 0f)
    }

    @Test
    fun `x labels switch to month-year beyond four months`() {
        assertEquals("21.07", formatXLabel(d("2026-07-21"), d("2026-06-01"), d("2026-08-01")))
        assertEquals("07/26", formatXLabel(d("2026-07-21"), d("2026-01-01"), d("2026-08-01")))
    }

    @Test
    fun `at most four x labels, first and last always`() {
        val pts = (1..10).map { ChartPoint(d("2026-07-01").plusDays(it.toLong()), 1.0) }
        assertEquals(listOf(pts[0].date, pts[3].date, pts[6].date, pts[9].date), xLabelDates(pts))
        assertEquals(listOf(pts[0].date, pts[1].date), xLabelDates(pts.take(2)))
        assertEquals(emptyList<LocalDate>(), xLabelDates(emptyList()))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.statistics.StatisticsModelsTest'`
Expected: compile errors (`Unresolved reference 'chartSeries'`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatisticsModels.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsPoint
import com.workoutwarden.domain.plainNumber
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class Metric(val suffix: String) { WEIGHT("kg"), REPS("reps") }

data class ChartPoint(val date: LocalDate, val value: Double)

data class ChartSeries(val metric: Metric, val points: List<ChartPoint>)

/** Statistics.tsx: max weight per day when any exists, else max reps (bodyweight
 * exercises) — only non-null points, unparseable dates skipped. */
fun chartSeries(stats: List<StatsPoint>): ChartSeries {
    val weight = mutableListOf<ChartPoint>()
    val reps = mutableListOf<ChartPoint>()
    for (p in stats) {
        val date = try {
            LocalDate.parse(p.date)
        } catch (_: DateTimeParseException) {
            continue
        }
        p.maxWeight?.let { weight += ChartPoint(date, it) }
        p.maxReps?.let { reps += ChartPoint(date, it.toDouble()) }
    }
    return if (weight.isNotEmpty()) ChartSeries(Metric.WEIGHT, weight) else ChartSeries(Metric.REPS, reps)
}

/** 0 up to the first "nice" step multiple (1/2/2.5/5 × 10ⁿ) covering [max], ~4 steps. */
fun yTicks(max: Double): List<Double> {
    val top = if (max <= 0.0) 4.0 else max
    val raw = top / 4
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.first { it >= raw - 1e-9 }
    val count = ceil(top / step - 1e-9).toInt()
    return (0..count).map { it * step }
}

fun yLabel(value: Double, metric: Metric): String = "${plainNumber(value)} ${metric.suffix}"

/** Position on the time axis (points spaced by elapsed days, not by index). */
fun xFraction(date: LocalDate, first: LocalDate, last: LocalDate): Float {
    val span = ChronoUnit.DAYS.between(first, last)
    if (span <= 0) return 0.5f
    return ChronoUnit.DAYS.between(first, date).toFloat() / span
}

private const val LONG_SPAN_DAYS = 120L

/** "dd.MM" for short ranges, "MM/yy" beyond ~4 months (Statistics.tsx makeFormatXLabel). */
fun formatXLabel(date: LocalDate, first: LocalDate, last: LocalDate): String =
    if (ChronoUnit.DAYS.between(first, last) > LONG_SPAN_DAYS) {
        String.format(Locale.ROOT, "%02d/%02d", date.monthValue, date.year % 100)
    } else {
        String.format(Locale.ROOT, "%02d.%02d", date.dayOfMonth, date.monthValue)
    }

fun xLabelDates(points: List<ChartPoint>, maxLabels: Int = 4): List<LocalDate> {
    if (points.isEmpty()) return emptyList()
    if (points.size <= maxLabels) return points.map { it.date }.distinct()
    return (0 until maxLabels).map { i -> points[i * (points.size - 1) / (maxLabels - 1)].date }.distinct()
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.statistics.StatisticsModelsTest'`
Expected: `BUILD SUCCESSFUL`, 5 tests.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/statistics kotlin/app/src/test/java/com/workoutwarden/ui/statistics
git commit -m "feat(kotlin): statistics models — series, ticks, time axis labels

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Statistics ViewModel + screen

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatisticsViewModel.kt`, `StatisticsScreen.kt`, `StatsChart.kt`, `ExercisePickerSheet.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`
- Delete: `kotlin/app/src/main/java/com/workoutwarden/ui/nav/Placeholders.kt` (no users left)
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/statistics/StatisticsViewModelTest.kt`

**Interfaces:**
- Consumes: `withDb`, `fetchAllExerciseSlugs`, `fetchKcalTotals`, `fetchExerciseStats`, Task 9, `formatKcal`, `LineField` (Task 8).
- Produces: `data class StatisticsUiState(loading, error, exercises: List<ExerciseRef>, kcal: KcalTotals?, selected: ExerciseRef?, series: ChartSeries?)`; `class StatisticsViewModel(container)` with `load()`, `select(ref: ExerciseRef)`; `@Composable fun StatisticsScreen()`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/statistics/StatisticsViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.data.Opt
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.updateSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StatisticsViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("stats.db").delete()
        return AppContainer(WardenDb(ctx, "stats.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `lists the catalogue and the kcal totals`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00', kcal = 300 WHERE week_id = $w AND day_index = 1")
        val vm = StatisticsViewModel(c)
        vm.load()
        assertTrue(vm.state.value.exercises.size > 50)
        assertEquals(300, vm.state.value.kcal!!.total)
        assertEquals(null, vm.state.value.selected)
    }

    @Test
    fun `a bodyweight exercise charts reps, a weighted one charts kg`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        val session = fetchWeekById(c.db, w)!!.sessions.single { it.dayIndex == 1 }
        // Not per-side: fetchExerciseStats doubles per-side reps.
        val ex = session.exercises.first { it.prescribedSeconds == null && !it.perSide && it.sets.isNotEmpty() }
        updateSet(c.db, ex.sets.first().id, SetPatch(reps = Opt.Set(10)))
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00' WHERE id = ${session.id}")
        val vm = StatisticsViewModel(c)
        vm.load()
        val ref = ExerciseRef(ex.exerciseSlug, ex.exerciseName)
        vm.select(ref)
        assertEquals(ref, vm.state.value.selected)
        assertEquals(ChartSeries(Metric.REPS, listOf(ChartPoint(LocalDate.of(2026, 7, 20), 10.0))), vm.state.value.series)
        updateSet(c.db, ex.sets.first().id, SetPatch(weight = Opt.Set(50.0)))
        vm.select(ref)
        assertEquals(Metric.WEIGHT, vm.state.value.series!!.metric)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.statistics.StatisticsViewModelTest'`
Expected: compile error (`Unresolved reference 'StatisticsViewModel'`).

- [ ] **Step 3: Implement the ViewModel**

`kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatisticsViewModel.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.data.KcalTotals
import com.workoutwarden.data.fetchAllExerciseSlugs
import com.workoutwarden.data.fetchExerciseStats
import com.workoutwarden.data.fetchKcalTotals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StatisticsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val exercises: List<ExerciseRef> = emptyList(),
    val kcal: KcalTotals? = null,
    val selected: ExerciseRef? = null,
    val series: ChartSeries? = null,
)

class StatisticsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(StatisticsUiState())
    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Every entry: kcal totals change whenever a session/activity is saved (RN refreshed
     * them on focus for exactly that reason); the selected chart is re-read too. */
    fun load() = guarded {
        val selected = _state.value.selected
        val (exercises, kcal, stats) = container.withDb { db ->
            Triple(fetchAllExerciseSlugs(db), fetchKcalTotals(db), selected?.let { fetchExerciseStats(db, it.slug) })
        }
        _state.update { it.copy(loading = false, error = null, exercises = exercises, kcal = kcal, series = stats?.let(::chartSeries) ?: it.series) }
    }

    fun select(ref: ExerciseRef) = guarded {
        val stats = container.withDb { fetchExerciseStats(it, ref.slug) }
        _state.update { it.copy(selected = ref, series = chartSeries(stats)) }
    }
}
```

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.statistics.*'` → `BUILD SUCCESSFUL`, StatisticsViewModelTest 2/2.

- [ ] **Step 4: Chart**

`kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatsChart.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import kotlin.math.min

/** Hand-drawn chart (spec: Canvas, no chart library): bars per training day in primary,
 * an ink line + dots across their tops, y from 0 with round ticks, x by elapsed time. */
@Composable
fun StatsChart(series: ChartSeries, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = WardenColors.muted, fontSize = 10.sp)
    val points = series.points
    val first = points.first().date
    val last = points.last().date
    val ticks = yTicks(points.maxOf { it.value })
    val top = ticks.last()
    Canvas(modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(12.dp)) {
        val yLabels = ticks.map { measurer.measure(yLabel(it, series.metric), labelStyle) }
        val axisWidth = yLabels.maxOf { it.size.width } + 8.dp.toPx()
        val edge = 16.dp.toPx() // keeps the first/last bar off the axis and the border
        val plotLeft = axisWidth + edge
        val plotRight = size.width - edge
        val plotTop = 8.dp.toPx()
        val plotBottom = size.height - 20.dp.toPx()
        fun y(v: Double) = plotBottom - (v / top).toFloat() * (plotBottom - plotTop)
        fun x(d: LocalDate) = plotLeft + xFraction(d, first, last) * (plotRight - plotLeft)

        ticks.forEachIndexed { i, t ->
            val ty = y(t)
            drawLine(WardenColors.rule, Offset(axisWidth, ty), Offset(size.width, ty), strokeWidth = 1.dp.toPx())
            val label = yLabels[i]
            drawText(label, topLeft = Offset(axisWidth - 8.dp.toPx() - label.size.width, ty - label.size.height / 2f))
        }
        val barWidth = min(14.dp.toPx(), (plotRight - plotLeft) / points.size * 0.6f).coerceAtLeast(2.dp.toPx())
        for (p in points) {
            val by = y(p.value)
            drawRect(WardenColors.primary, topLeft = Offset(x(p.date) - barWidth / 2, by), size = Size(barWidth, plotBottom - by))
        }
        if (points.size > 1) {
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.date), y(p.value)) else path.lineTo(x(p.date), y(p.value)) }
            drawPath(path, WardenColors.ink, style = Stroke(width = 2.dp.toPx()))
        }
        for (p in points) drawCircle(WardenColors.ink, radius = 3.dp.toPx(), center = Offset(x(p.date), y(p.value)))
        for (d in xLabelDates(points)) {
            val label = measurer.measure(formatXLabel(d, first, last), labelStyle)
            val lx = (x(d) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(lx, plotBottom + 4.dp.toPx()))
        }
    }
}
```

- [ ] **Step 5: Picker sheet + screen**

`kotlin/app/src/main/java/com/workoutwarden/ui/statistics/ExercisePickerSheet.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.ui.components.LineField
import com.workoutwarden.ui.theme.WardenColors

/** RN AppPicker as a full-height sheet — with a search field, the catalogue has 150+ entries. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(exercises: List<ExerciseRef>, selected: ExerciseRef?, onSelect: (ExerciseRef) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = exercises.filter { it.name.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Column(Modifier.imePadding()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = WardenColors.muted, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                LineField(query, "Search exercises", "Search exercises", Modifier.weight(1f)) { query = it }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
            LazyColumn {
                items(shown, key = { it.slug }) { ref ->
                    val active = ref == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (active) WardenColors.warnBg else WardenColors.cream)
                            .clickable { onSelect(ref) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ref.name, color = WardenColors.ink, fontSize = 15.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        if (active) Icon(painterResource(R.drawable.ic_check_circle), contentDescription = "Selected", tint = WardenColors.primary, modifier = Modifier.size(20.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                }
            }
        }
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/statistics/StatisticsScreen.kt`:

```kotlin
package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.domain.formatKcal
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

/** Statistics.tsx: exercise picker, kcal totals card, chart of max weight (or reps). */
@Composable
fun StatisticsScreen() {
    val container = LocalAppContainer.current
    val vm: StatisticsViewModel = viewModel { StatisticsViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.load() }
    when {
        s.loading -> FullScreenLoading()
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load statistics", s.error!!) }
        else -> Column(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable { picking = true }.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    s.selected?.name ?: "SELECT AN EXERCISE",
                    color = if (s.selected == null) WardenColors.faint else WardenColors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (s.selected == null) 1.4.sp else 0.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Choose exercise", tint = WardenColors.primary, modifier = Modifier.size(20.dp))
            }
            s.kcal?.takeIf { it.total > 0 }?.let { k ->
                Column(Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("TOTAL BURNED", fontSize = 11.sp, letterSpacing = 2.sp, color = WardenColors.faint, modifier = Modifier.weight(1f))
                        Text("~${formatKcal(k.total)} KCAL", fontSize = 13.sp, letterSpacing = 1.4.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text("TRAINING ~${formatKcal(k.training)}", fontSize = 10.sp, letterSpacing = 1.sp, color = WardenColors.muted, fontFeatureSettings = "tnum", modifier = Modifier.weight(1f))
                        Text("ACTIVITIES ~${formatKcal(k.activities)}", fontSize = 10.sp, letterSpacing = 1.sp, color = WardenColors.muted, fontFeatureSettings = "tnum")
                    }
                }
            }
            val series = s.series
            when {
                s.selected != null && (series == null || series.points.isEmpty()) -> Text(
                    "No data recorded for this exercise yet.",
                    color = WardenColors.muted,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
                series != null && series.points.isNotEmpty() -> StatsChart(series, Modifier.weight(1f))
            }
        }
    }
    if (picking) {
        ExercisePickerSheet(
            exercises = s.exercises,
            selected = s.selected,
            onSelect = {
                vm.select(it)
                picking = false
            },
            onClose = { picking = false },
        )
    }
}
```

- [ ] **Step 6: Wire the route, drop the placeholders**

In `WardenApp.kt` replace `composable(Tab.STATISTICS.route) { PhasePlaceholder("Statistics", "Arrives in Phase 3b.") }` with `composable(Tab.STATISTICS.route) { StatisticsScreen() }`, import `com.workoutwarden.ui.statistics.StatisticsScreen`. `PhasePlaceholder` has no callers left → `git rm kotlin/app/src/main/java/com/workoutwarden/ui/nav/Placeholders.kt`.

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, no new warnings.

- [ ] **Step 7: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/statistics kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt kotlin/app/src/test/java/com/workoutwarden/ui/statistics
git rm -q kotlin/app/src/main/java/com/workoutwarden/ui/nav/Placeholders.kt
git commit -m "feat(kotlin): Statistics tab — searchable exercise picker, kcal totals, Canvas chart

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Device check + docs

**Files:**
- Modify: `kotlin/app/build.gradle.kts` (`versionCode = 43`, `versionName = "3.0.0-dev.4"`), `CLAUDE.md`, the spec

- [ ] **Step 1: Install over the copy of the real data**

```bash
kotlin/gradlew -p kotlin :app:assembleDebug
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/debug/app-debug.apk </dev/null
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden.kt </dev/null | grep versionName
```

Expected: `versionName=3.0.0-dev.4`.

- [ ] **Step 2: Screenshots (phone unlocked)** — `adb exec-out screencap -p` of: Sessions tab (one day, one card expanded with sets), Activities (bars + list), the activity sheet for a run, Statistics with a chart. Read each and compare with the RN app (`com.workoutwarden`) on the same phone. If the display is off/locked (`dumpsys power` → `mWakefulness=Dozing`), ask the user to unlock instead of guessing from a black image.

- [ ] **Step 3: User checks (report in the final message)** — Sessions: swipe between days, type reps/weights (comma), PR badge, MARK COMPLETE collapses, Finish Day refuses with open exercises then succeeds, Update Day; Home START opens the right day; Weeks → session detail + CLOSE; info sheet + "Watch video" opens NewPipe/browser; Activities: log a run with distance (pace shown), edit it into a surf (distance gone), delete, date stepper stops at today; Statistics: search, pick a weighted and a bodyweight exercise, kcal card.

- [ ] **Step 4: Docs** — append to the "Kotlin rewrite (in progress)" section of `CLAUDE.md`:

```markdown
- Screens: `ui/session/` (Sessions tab = pager over the week's plan days; `session/{weekId}/{dayIndex}` for any week), `ui/activities/`, `ui/statistics/` (chart drawn on `Canvas`). A session page writes through one `Mutex` per `SessionViewModel` — keystrokes and MARK COMPLETE commit in order and Finish Day waits for them; keep new writes on that path. Number fields parse via `domain/NumberInput.kt` (comma decimals, invalid text never written). The Sessions tab never restores a saved page (`goToTab`): it always resolves newest week + first open day.
- Phase boundaries still open: timed exercises show a static placeholder until Phase 4 (timer); finish/new-activity show toasts until Phase 5 (celebrations). Exercise videos open externally (`ACTION_VIEW`), no embedded player.
```

In the spec's carry-over list replace the "**Phase 3b:** …" bullet with `- **Phase 3b:** done (2026-10-03) — Sessions/Activities/Statistics; Sessions tab always opens fresh; serialised session writes; videos via intent; timed-exercise placeholder until Phase 4.`

- [ ] **Step 5: Full suite + commit**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` and `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'` — both green.

```bash
git add kotlin/app/build.gradle.kts CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md
git commit -m "docs: Phase 3b notes; version 3.0.0-dev.4

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
