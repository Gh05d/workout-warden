# Statistics Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the picker-plus-chart Statistics tab with a dashboard (range switch, four tiles with deltas, stacked bars over plans and activities, records, activity and exercise lists) and three detail screens.

**Architecture:** One query loads a raw snapshot (`fetchStatsSnapshot`). `statsData()` normalises it to local days; every tile, bar, record and row is a pure function of `(StatsData, range, today)` in `ui/statistics/*.kt`, JUnit-tested. One Activity-scoped `StatisticsViewModel` holds the data, the range and the chart unit and is shared by the dashboard and the detail routes. Composables only render.

**Tech Stack:** Kotlin, Jetpack Compose (Canvas charts, no library), Navigation Compose, JUnit + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-06-statistics-dashboard-design.md`

## Global Constraints

- Work on a branch `statistics-dashboard`, not on `master`.
- No schema change, no seed change, no `SEED_REVISION` bump, no network, no chart library.
- Only finished sessions with a parseable `trained_at` count. A session's day is `trainedAtLocalDay(trained_at, zone)`; an activity's day is `LocalDate.parse(performed_at)`.
- Colours only from `WardenColors`, `planColor(planId)`, `activityColor(slug)`; no new hex literals; no blended colours.
- Look: `cream` background, `paper` cards with 1 dp `rule` border, square corners, ALL-CAPS labels with wide letter spacing, numbers with `style = TabularNums`.
- UI text is English. Estimated values carry `~`. Minus sign in deltas is `−` (U+2212), arrows `▲` `▼`.
- Number formats: grouped ints with a space (`18 400`), hours one decimal (`31.5`), pace via `formatPace` upper-cased (`4:46 /KM`).
- Package for all new pure code and tests: `com.workoutwarden.ui.statistics`. Main sources under `app/src/main/java/com/workoutwarden/`, tests under `app/src/test/java/com/workoutwarden/`.
- Single test class: `./gradlew :app:testDebugUnitTest --tests '<fqcn>'`. Full check: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`.
- Commits end with `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>`.

## Review Focus

1. A session finished before 07:00 at UTC+7 has a UTC `trained_at` on the previous day; it must count on the local day everywhere (Task 2 test).
2. An activity without duration counts as a day and a session, adds 0 hours, and never yields a pace or a "longest session" record (Tasks 3, 5 tests).
3. A set with weight 0, or with weight but no reps, must not create a `0 KG` record or NaN tonnage (Tasks 3, 5 tests).
4. A period with no data while other periods have data: tiles show 0 without deltas, no division by zero, lists empty (Tasks 3, 6 tests).
5. `ALL` over many months: bars stay drawable and labels do not overlap (Task 4 `barLabelStep` test).

---

### Task 1: Snapshot query

**Files:**
- Modify: `data/Rows.kt`, `data/StatsDao.kt`, `domain/UserProfile.kt`
- Test: `data/StatsDaoTest.kt`

**Interfaces — Produces:**

```kotlin
// domain/UserProfile.kt
const val DEFAULT_SESSION_MINUTES = 60   // also use it in fetchProfile instead of the literal

// data/Rows.kt
data class StatsSessionRow(val id: Long, val planId: Long, val trainedAt: String, val kcal: Int?)
data class StatsSetRow(val sessionId: Long, val exerciseSlug: String, val exerciseName: String, val perSide: Boolean, val weight: Double?, val reps: Int?)
data class StatsSnapshot(
    val sessions: List<StatsSessionRow>,
    val sets: List<StatsSetRow>,
    val activitySessions: List<ActivitySession>,
    val plans: List<Plan>,
    val sessionMinutes: Int,
)

// data/StatsDao.kt
fun fetchStatsSnapshot(db: SQLiteDatabase): StatsSnapshot
```

Rules: `sessions` = `finished = 1 AND trained_at IS NOT NULL`, joined to `weeks` for `plan_id`, ordered by id. `sets` = sets of exactly those sessions where `weight IS NOT NULL OR reps IS NOT NULL` (join `session_exercises`, `exercises`). `activitySessions` = `fetchActivitySessions(db)`. `plans` = `fetchPlans(db)`. `sessionMinutes` = `fetchProfile(db)?.sessionMinutes ?: DEFAULT_SESSION_MINUTES`.

- [ ] **Step 1: Failing test** in `StatsDaoTest` (use the file's existing DB helper and the `createWeek`/`updateSet` pattern of `StatisticsViewModelTest`): `` `snapshot holds finished sessions, their logged sets, activities, plans and the session minutes` `` — create a week, finish day 1 with `trained_at = '2026-07-20 10:00:00', kcal = 300`, log `weight 80, reps 5` on one set of it and `reps 9` on a set of an unfinished day, insert one activity session. Assert: `sessions.size == 1` with `kcal == 300` and the week's plan id; `sets.size == 1` with `weight == 80.0, reps == 5`; `activitySessions.size == 1`; `plans == fetchPlans(db)`; `sessionMinutes == 60`.
- [ ] **Step 2:** Run `--tests 'com.workoutwarden.data.StatsDaoTest'` → FAIL (unresolved `fetchStatsSnapshot`).
- [ ] **Step 3:** Implement the rows, the constant and `fetchStatsSnapshot`.
- [ ] **Step 4:** Run again → PASS.
- [ ] **Step 5:** Commit `feat: statistics snapshot query`.

### Task 2: Local-day data model, periods and buckets

**Files:**
- Create: `ui/statistics/StatsData.kt`, `ui/statistics/StatsPeriod.kt`
- Test: `ui/statistics/StatsFixtures.kt` (test helpers), `ui/statistics/StatsDataTest.kt`, `ui/statistics/StatsPeriodTest.kt`

**Interfaces — Consumes:** Task 1 rows. **Produces:**

```kotlin
// StatsData.kt
data class StrengthSession(val id: Long, val planId: Long, val day: LocalDate, val kcal: Int)
/** reps are effective reps: already doubled for per-side exercises. */
data class LoggedSet(val day: LocalDate, val exerciseSlug: String, val exerciseName: String, val weight: Double?, val reps: Int?)
data class ActivityEntry(val activityId: Long, val slug: String, val name: String, val day: LocalDate, val minutes: Int?, val km: Double?, val spot: String?, val rating: Int?, val kcal: Int)
data class StatsData(val sessions: List<StrengthSession>, val sets: List<LoggedSet>, val activities: List<ActivityEntry>, val planNames: Map<Long, String>, val sessionMinutes: Int) {
    val isEmpty: Boolean get() = sessions.isEmpty() && activities.isEmpty()
    val earliest: LocalDate?   // earliest session or activity day
    val trainingDays: Set<LocalDate>   // session days ∪ activity days
}
fun statsData(snapshot: StatsSnapshot, zone: ZoneId): StatsData

// StatsPeriod.kt
enum class StatsRange(val label: String) { W4("4W"), W12("12W"), YEAR("YEAR"), ALL("ALL") }
data class Period(val start: LocalDate, val end: LocalDate) { operator fun contains(d: LocalDate): Boolean }
data class Bucket(val start: LocalDate, val end: LocalDate, val label: String)   // end inclusive
fun currentPeriod(range: StatsRange, today: LocalDate, earliest: LocalDate?): Period
fun previousPeriod(range: StatsRange, today: LocalDate): Period?
fun buckets(range: StatsRange, period: Period): List<Bucket>
```

Rules for `statsData`: a session whose `trainedAt` does not parse is dropped together with its sets; null kcal → 0; activity `durationMinutes <= 0` → null minutes, `distanceKm <= 0` → null km, unparseable `performedAt` dropped; all lists ascending by day.

Rules for periods (N = 4 or 12): `W4/W12` current = `startOfWeek(today).minusWeeks(N-1) .. today`, previous = both ends `minusWeeks(N)`; `YEAR` current = `today.withDayOfMonth(1).minusMonths(11) .. today`, previous = both ends `minusMonths(12)`; `ALL` current = `(earliest ?: today).withDayOfMonth(1) .. today`, previous = null. Buckets: ISO weeks labelled `W<isoWeekNumber>` for W4/W12; calendar months labelled with the three-letter upper-case English month (`DEC`) for YEAR/ALL; every bucket spans its whole week/month even when the period ends earlier.

Test fixtures (`StatsFixtures.kt`, used by all later tests):

```kotlin
fun day(s: String): LocalDate = LocalDate.parse(s)
fun sess(d: String, planId: Long = 1, kcal: Int = 150, id: Long = 0) = StrengthSession(id, planId, day(d), kcal)
fun set(d: String, weight: Double?, reps: Int?, slug: String = "bench", name: String = "Bench Press") = LoggedSet(day(d), slug, name, weight, reps)
private val ACT = mapOf("surf" to (1L to "Surfing"), "altinha" to (2L to "Altinha"), "run" to (181L to "Running"), "climb" to (182L to "Climbing"))
fun act(d: String, slug: String = "surf", minutes: Int? = null, km: Double? = null, spot: String? = null, rating: Int? = null, kcal: Int = 0) =
    ActivityEntry(ACT.getValue(slug).first, slug, ACT.getValue(slug).second, day(d), minutes, km, spot, rating, kcal)
fun data(sessions: List<StrengthSession> = emptyList(), sets: List<LoggedSet> = emptyList(), activities: List<ActivityEntry> = emptyList()) =
    StatsData(sessions, sets, activities, mapOf(1L to "Surf Plan", 2L to "Gym"), sessionMinutes = 30)
```

- [ ] **Step 1: Failing tests.**

```kotlin
// StatsDataTest — zone = ZoneId.of("Asia/Bangkok")
@Test fun `an early-morning session counts on the local day`() {
    val snap = StatsSnapshot(
        sessions = listOf(StatsSessionRow(1, 1, "2026-11-30 23:30:00", null), StatsSessionRow(2, 1, "garbage", 100)),
        sets = listOf(StatsSetRow(1, "lunge", "Lunge", perSide = true, weight = 20.0, reps = 6), StatsSetRow(2, "bench", "Bench", false, 80.0, 5)),
        activitySessions = emptyList(), plans = listOf(Plan(1, "surf", "Surf Plan", null)), sessionMinutes = 30)
    val d = statsData(snap, zone)
    assertEquals(listOf(StrengthSession(1, 1, day("2026-12-01"), 0)), d.sessions)
    assertEquals(listOf(LoggedSet(day("2026-12-01"), "lunge", "Lunge", 20.0, 12)), d.sets)   // per side doubled, garbage session's set dropped
    assertEquals(mapOf(1L to "Surf Plan"), d.planNames)
}

// StatsPeriodTest — today = 2026-12-02 (a Wednesday)
@Test fun `week ranges start on a Monday and the previous period ends on the same weekday`() {
    assertEquals(Period(day("2026-11-09"), day("2026-12-02")), currentPeriod(StatsRange.W4, today, null))
    assertEquals(Period(day("2026-10-12"), day("2026-11-04")), previousPeriod(StatsRange.W4, today))
    assertEquals(Period(day("2026-09-14"), day("2026-12-02")), currentPeriod(StatsRange.W12, today, null))
}
@Test fun `year and all use calendar months`() {
    assertEquals(Period(day("2026-01-01"), day("2026-12-02")), currentPeriod(StatsRange.YEAR, today, null))
    assertEquals(Period(day("2025-01-01"), day("2025-12-02")), previousPeriod(StatsRange.YEAR, today))
    assertEquals(Period(day("2026-05-01"), day("2026-12-02")), currentPeriod(StatsRange.ALL, today, day("2026-05-17")))
    assertEquals(Period(day("2026-12-01"), day("2026-12-02")), currentPeriod(StatsRange.ALL, today, null))
    assertEquals(null, previousPeriod(StatsRange.ALL, today))
}
@Test fun `buckets are whole weeks or months, oldest first`() {
    val w = buckets(StatsRange.W4, currentPeriod(StatsRange.W4, today, null))
    assertEquals(listOf("W46", "W47", "W48", "W49"), w.map { it.label })
    assertEquals(Bucket(day("2026-11-30"), day("2026-12-06"), "W49"), w.last())
    val m = buckets(StatsRange.YEAR, currentPeriod(StatsRange.YEAR, today, null))
    assertEquals(12, m.size)
    assertEquals(Bucket(day("2026-12-01"), day("2026-12-31"), "DEC"), m.last())
}
```

- [ ] **Step 2:** Run both test classes → FAIL (unresolved).
- [ ] **Step 3:** Implement `StatsData.kt` and `StatsPeriod.kt` (reuse `startOfWeek`, `isoWeekNumber`, `trainedAtLocalDay`).
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: statistics local-day data model and periods`.

### Task 3: Totals and tiles

**Files:**
- Create: `ui/statistics/DashboardModels.kt`
- Test: `ui/statistics/DashboardModelsTest.kt`

**Interfaces — Produces:**

```kotlin
data class Totals(val days: Int, val minutes: Int, val kcal: Int, val movedKg: Double)
fun totals(data: StatsData, period: Period): Totals
data class Tile(val label: String, val value: String, val delta: String?, val up: Boolean)
fun tiles(current: Totals, previous: Totals?): List<Tile>   // TRAINING DAYS, HOURS, KCAL, MOVED in this order
fun groupedInt(n: Int): String        // 18400 -> "18 400"
fun hoursText(minutes: Int): String   // 1890 -> "31.5"
```

Rules: `days` = distinct days in the period with a session or an activity; `minutes` = Σ activity minutes (null = 0) + sessions × `sessionMinutes`; `kcal` = Σ both; `movedKg` = Σ `weight × reps` over sets where both are non-null and > 0. Tile values: `"41"`, `"~52.0"`, `"~28 400"`, `"64.2 T"` from 1000 kg else `"850 KG"` (rounded). Delta: days absolute (`▲ +6`, `▼ −6`), the others rounded percent (`▲ +12 %`, `▼ −3 %`); null when `previous == null`, the previous value is 0, or the delta rounds to 0.

- [ ] **Step 1: Failing tests.**

```kotlin
private val period = Period(day("2026-11-09"), day("2026-12-02"))
@Test fun `totals count days, hours, kcal and tonnage inside the period`() {
    val d = data(
        sessions = listOf(sess("2026-11-01"), sess("2026-11-10"), sess("2026-11-12")),
        sets = listOf(set("2026-11-01", 100.0, 10), set("2026-11-10", 80.0, 5), set("2026-11-10", 0.0, 8), set("2026-11-10", 50.0, null), set("2026-11-10", null, 12)),
        activities = listOf(act("2026-11-12", minutes = 90, kcal = 600), act("2026-11-20", slug = "run")))
    assertEquals(Totals(days = 3, minutes = 150, kcal = 900, movedKg = 400.0), totals(d, period))
}
@Test fun `an empty period is all zero`() = assertEquals(Totals(0, 0, 0, 0.0), totals(data(sessions = listOf(sess("2026-01-05"))), period))
@Test fun `tiles format values and deltas`() {
    val t = tiles(Totals(41, 3120, 28400, 64200.0), Totals(35, 2786, 26055, 66186.0))
    assertEquals(listOf("TRAINING DAYS", "HOURS", "KCAL", "MOVED"), t.map { it.label })
    assertEquals(listOf("41", "~52.0", "~28 400", "64.2 T"), t.map { it.value })
    assertEquals(listOf("▲ +6", "▲ +12 %", "▲ +9 %", "▼ −3 %"), t.map { it.delta })
    assertEquals(listOf(true, true, true, false), t.map { it.up })
}
@Test fun `no delta without a previous period, from zero, or when unchanged`() {
    assertEquals(listOf(null, null, null, null), tiles(Totals(3, 150, 900, 400.0), null).map { it.delta })
    assertEquals(listOf(null, null, null, null), tiles(Totals(3, 150, 900, 400.0), Totals(0, 0, 0, 0.0)).map { it.delta })
    assertEquals(listOf(null, null, null, null), tiles(Totals(3, 150, 900, 400.0), Totals(3, 150, 900, 400.0)).map { it.delta })
    assertEquals("850 KG", tiles(Totals(1, 30, 150, 850.4), null)[3].value)
}
```

- [ ] **Step 2:** Run `DashboardModelsTest` → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: statistics totals and tiles`.

### Task 4: Stacked chart model

**Files:**
- Modify: `ui/statistics/DashboardModels.kt`
- Test: `ui/statistics/DashboardModelsTest.kt`

**Interfaces — Produces:**

```kotlin
enum class ChartUnit(val label: String) { HOURS("HRS"), KCAL("KCAL") }
sealed interface Source {
    data class PlanSource(val planId: Long) : Source
    data class ActivitySource(val activityId: Long, val slug: String) : Source
}
data class StackSegment(val source: Source, val value: Double)       // minutes or kcal
data class StackBar(val label: String, val segments: List<StackSegment>, val total: Double, val summary: String)
data class LegendEntry(val source: Source, val label: String)
data class StackChart(val bars: List<StackBar>, val legend: List<LegendEntry>, val max: Double)
fun stackChart(data: StatsData, buckets: List<Bucket>, unit: ChartUnit): StackChart
/** Every [step]-th bar gets a label, counted from the newest bar. */
fun barLabelStep(count: Int, maxLabels: Int = 12): Int   // ceil(count / maxLabels), at least 1
```

Rules: one bar per bucket (empty ones included, no segments, total 0). Segment order: plans by id, then activities by activity id; zero-value segments omitted. Legend: the sources present in any bar, same order, label = plan name / activity name upper-cased (unknown plan id → `PLAN <id>`). Summary: `<label> · <NAME> <n>×[ / <h.h>H] · … · ~<kcal> KCAL` — the hours part only for activities with timed minutes, the kcal part only when > 0, sources in segment order but counted independently of the unit; a bucket with nothing: `<label> · NOTHING LOGGED`.

- [ ] **Step 1: Failing tests.**

```kotlin
private val two = listOf(Bucket(day("2026-11-23"), day("2026-11-29"), "W48"), Bucket(day("2026-11-30"), day("2026-12-06"), "W49"))
private val mixed = data(
    sessions = listOf(sess("2026-11-24"), sess("2026-11-26"), sess("2026-12-01", planId = 2)),
    activities = listOf(act("2026-11-25", minutes = 120, kcal = 800), act("2026-11-28"), act("2026-12-01", slug = "run", minutes = 30, km = 5.0, kcal = 300)))
@Test fun `bars stack plans first, then activities, in hours`() {
    val c = stackChart(mixed, two, ChartUnit.HOURS)
    assertEquals(listOf(StackSegment(Source.PlanSource(1), 60.0), StackSegment(Source.ActivitySource(1, "surf"), 120.0)), c.bars[0].segments)
    assertEquals(listOf(StackSegment(Source.PlanSource(2), 30.0), StackSegment(Source.ActivitySource(181, "run"), 30.0)), c.bars[1].segments)
    assertEquals(180.0, c.max, 0.0)
    assertEquals(listOf("SURF PLAN", "GYM", "SURFING", "RUNNING"), c.legend.map { it.label })
}
@Test fun `kcal unit and the summary line`() {
    val c = stackChart(mixed, two, ChartUnit.KCAL)
    assertEquals(1100.0, c.bars[0].total, 0.0)
    assertEquals("W48 · SURF PLAN 2× · SURFING 2× / 2.0H · ~1 100 KCAL", c.bars[0].summary)
    assertEquals("W49 · NOTHING LOGGED", stackChart(data(), two, ChartUnit.HOURS).bars[1].summary)
}
@Test fun `label step thins many bars`() {
    assertEquals(1, barLabelStep(12)); assertEquals(2, barLabelStep(13)); assertEquals(3, barLabelStep(36)); assertEquals(1, barLabelStep(0))
}
```

- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: statistics stacked chart model`.

### Task 5: Records

**Files:**
- Create: `ui/statistics/RecordModels.kt`
- Test: `ui/statistics/RecordModelsTest.kt`

**Interfaces — Produces:**

```kotlin
enum class RecordTarget { EXERCISE, ACTIVITY, NONE }
data class Record(val title: String, val value: String, val date: LocalDate, val isNew: Boolean, val target: RecordTarget, val slug: String?)
fun records(data: StatsData, today: LocalDate): List<Record>
/** Longest run of consecutive ISO weeks with a training day, and the last training day in it; the most recent on a tie. */
fun longestWeekStreak(days: Set<LocalDate>): Pair<Int, LocalDate>?
const val NEW_RECORD_DAYS = 14L
```

Rules:
- Exercise (one per slug, title = name upper-cased, target EXERCISE): highest weight over sets with weight > 0 → `"82.5 KG"` (`plainNumber`); only if the exercise never had such a set, most reps over sets with reps > 0 → `"24 REPS"`. Date = first day the value was reached.
- Activity (target ACTIVITY, title prefix = name upper-cased): `<NAME> · LONGEST SESSION` = max minutes → `"3.0 H"` (omitted when never timed); `<NAME> · LONGEST DISTANCE` = max km → `"8.4 KM"` (one decimal, `.0` dropped; omitted without distances); `<NAME> · FASTEST PACE` = lowest seconds per km over entries with minutes and km ≥ 1.0 → `formatPace(...)` upper-cased.
- `LONGEST WEEK STREAK` over `data.trainingDays` → `"6 WEEKS"` / `"1 WEEK"`, target NONE, slug null, never new.
- `isNew` = `date > today.minusDays(NEW_RECORD_DAYS)` and an entry of the same kind exists on an earlier day than `date`.
- Order: new first, then date descending, then title.

- [ ] **Step 1: Failing tests** (`today = 2026-12-02`).

```kotlin
@Test fun `exercise records take weight, else reps, and flag only beaten values as new`() {
    val r = records(data(sets = listOf(
        set("2026-11-01", 80.0, 5), set("2026-11-25", 82.5, 3), set("2026-11-30", 82.5, 4), set("2026-11-30", 0.0, 20),
        set("2026-10-01", null, 10, slug = "pullup", name = "Pull-up"),
        set("2026-12-01", 100.0, 5, slug = "squat", name = "Squat"))), today)
    val by = r.associateBy { it.title }
    assertEquals(Record("BENCH PRESS", "82.5 KG", day("2026-11-25"), true, RecordTarget.EXERCISE, "bench"), by["BENCH PRESS"])
    assertEquals("10 REPS", by.getValue("PULL-UP").value)
    assertEquals(false, by.getValue("SQUAT").isNew)            // first ever entry
    assertEquals(listOf("BENCH PRESS", "SQUAT", "PULL-UP"), r.map { it.title })   // new first, then newest
}
@Test fun `activity records need a duration, and pace needs at least one km`() {
    val r = records(data(activities = listOf(
        act("2026-11-14", "run", minutes = 30, km = 6.0), act("2026-11-29", "run", minutes = 40, km = 8.4),
        act("2026-11-30", "run", minutes = 2, km = 0.5), act("2026-11-20", "altinha"))), today).associateBy { it.title }
    assertEquals("8.4 KM", r.getValue("RUNNING · LONGEST DISTANCE").value)
    assertEquals(Record("RUNNING · FASTEST PACE", "4:46 /KM", day("2026-11-29"), true, RecordTarget.ACTIVITY, "run"), r["RUNNING · FASTEST PACE"])
    assertEquals("0.7 H", r.getValue("RUNNING · LONGEST SESSION").value)
    assertEquals(null, r["ALTINHA · LONGEST SESSION"])
}
@Test fun `longest week streak and its last day`() {
    val days = listOf("2026-10-05", "2026-10-14", "2026-10-25", "2026-11-10", "2026-11-20").map(::day).toSet()
    assertEquals(3 to day("2026-10-25"), longestWeekStreak(days))
    assertEquals(null, longestWeekStreak(emptySet()))
    assertEquals("3 WEEKS", records(data(activities = days.map { act(it.toString()) }), today).single { it.title == "LONGEST WEEK STREAK" }.value)
}
@Test fun `no data, no records`() = assertEquals(emptyList<Record>(), records(data(), today))
```

- [ ] **Step 2:** Run `RecordModelsTest` → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: statistics records`.

### Task 6: Activity rows, exercise rows, the dashboard

**Files:**
- Modify: `ui/statistics/DashboardModels.kt`
- Test: `ui/statistics/DashboardModelsTest.kt`

**Interfaces — Consumes:** Tasks 2–5. **Produces:**

```kotlin
data class ActivityRow(val slug: String, val name: String, val detail: String)
fun activityRows(data: StatsData, period: Period): List<ActivityRow>
data class ExerciseRow(val slug: String, val name: String, val value: String, val delta: String?, val up: Boolean)
fun exerciseRows(data: StatsData, period: Period): List<ExerciseRow>
data class Dashboard(val tiles: List<Tile>, val chartTitle: String, val chart: StackChart, val activities: List<ActivityRow>, val exercises: List<ExerciseRow>)
fun dashboard(data: StatsData, range: StatsRange, unit: ChartUnit, today: LocalDate): Dashboard
```

Rules:
- Activity rows: activities with an entry in the period, by activity id, name upper-cased. Detail without distances: `14× · 22.0 H · ★ 4.1` (hours part omitted when nothing timed, rating = average of given ratings with one decimal, omitted when none). With any distance in the period: `6× · 31 KM · Ø 5:02 /KM` (km summed, one decimal with `.0` dropped; pace = Σ minutes / Σ km over entries having both, omitted when none).
- Exercise rows: exercises with a set in the period that has weight > 0 or reps > 0; metric = weight if any such weighted set in the period, else reps; value = period maximum (`82.5 KG` / `24 REPS`); delta = maximum on the last training day minus maximum on the first training day in the period (`▲ +5`, `▼ −2.5`, via `plainNumber`), null when 0 or only one day; ordered by last training day descending, then name; name upper-cased.
- `dashboard`: `chartTitle` = `PER WEEK` for W4/W12, `PER MONTH` otherwise; periods and buckets from Task 2 with `data.earliest`.

- [ ] **Step 1: Failing tests.**

```kotlin
@Test fun `activity rows show count, hours and rating, runs show distance and pace`() {
    val rows = activityRows(data(activities = listOf(
        act("2026-11-10", minutes = 120, rating = 4), act("2026-11-12", minutes = 90, rating = 5), act("2026-11-13"),
        act("2026-11-14", "run", minutes = 30, km = 6.0), act("2026-11-29", "run", minutes = 40, km = 8.0), act("2026-11-30", "run", km = 2.5),
        act("2026-11-20", "altinha"), act("2026-10-01", "climb", minutes = 60))), period)
    assertEquals(listOf(
        ActivityRow("surf", "SURFING", "3× · 3.5 H · ★ 4.5"),
        ActivityRow("altinha", "ALTINHA", "1×"),
        ActivityRow("run", "RUNNING", "3× · 16.5 KM · Ø 5:00 /KM")), rows)
}
@Test fun `exercise rows show the period best and the change from first to last day`() {
    val rows = exerciseRows(data(sets = listOf(
        set("2026-10-01", 120.0, 1),                                   // outside the period
        set("2026-11-10", 80.0, 5), set("2026-11-20", 85.0, 3), set("2026-11-30", 82.5, 5),
        set("2026-11-12", null, 10, "pullup", "Pull-up"), set("2026-12-01", null, 12, "pullup", "Pull-up"),
        set("2026-11-11", 100.0, 5, "squat", "Squat"))), period)
    assertEquals(listOf(
        ExerciseRow("pullup", "PULL-UP", "12 REPS", "▲ +2", true),
        ExerciseRow("bench", "BENCH PRESS", "85 KG", "▲ +2.5", true),
        ExerciseRow("squat", "SQUAT", "100 KG", null, true)), rows)
}
@Test fun `a dashboard over an empty period has zero tiles and empty lists`() {
    val d = dashboard(data(sessions = listOf(sess("2026-01-05"))), StatsRange.W4, ChartUnit.HOURS, day("2026-12-02"))
    assertEquals(listOf("0", "~0.0", "~0", "0 KG"), d.tiles.map { it.value })
    assertEquals(listOf(null, null, null, null), d.tiles.map { it.delta })
    assertEquals("PER WEEK", d.chartTitle); assertEquals(4, d.chart.bars.size)
    assertEquals(emptyList<ActivityRow>(), d.activities); assertEquals(emptyList<ExerciseRow>(), d.exercises)
    assertEquals("PER MONTH", dashboard(data(), StatsRange.ALL, ChartUnit.HOURS, day("2026-12-02")).chartTitle)
}
```

- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: statistics activity and exercise rows, dashboard model`.

### Task 7: Detail models and chart units

**Files:**
- Create: `ui/statistics/DetailModels.kt`
- Modify: `ui/statistics/StatisticsModels.kt` (`Metric`, `yLabel`), `ui/statistics/StatsChart.kt` (whole steps per metric)
- Test: `ui/statistics/DetailModelsTest.kt`, `ui/statistics/StatisticsModelsTest.kt`

**Interfaces — Produces:**

```kotlin
// StatisticsModels.kt — replace the enum
enum class Metric(val suffix: String, val wholeSteps: Boolean) {
    WEIGHT("kg", false), REPS("reps", true), MINUTES("min", true), KM("km", false), PACE("/km", false), RATING("★", true)
}
// yLabel: PACE renders the value (seconds per km) as formatClock(seconds) + " /km"; the others stay "<plainNumber> <suffix>".
// StatsChart: use series.metric.wholeSteps instead of comparing with Metric.REPS.

// DetailModels.kt
data class ExerciseDetail(val name: String, val record: String?, val series: ChartSeries)
fun exerciseDetail(data: StatsData, slug: String, today: LocalDate): ExerciseDetail?    // null for an unknown slug
enum class ActivityMetric(val label: String) { DURATION("DURATION"), DISTANCE("DISTANCE"), PACE("PACE"), RATING("RATING") }
data class SpotRow(val name: String, val count: Int, val rating: String?)
data class ActivityDetail(val name: String, val header: String, val metrics: List<ActivityMetric>, val spots: List<SpotRow>)
fun activityDetail(data: StatsData, slug: String): ActivityDetail?
fun activitySeries(data: StatsData, slug: String, metric: ActivityMetric): ChartSeries
```

Rules:
- `exerciseDetail`: series = per local day the max weight (sets with weight > 0) as `Metric.WEIGHT`, or if none exist the max reps as `Metric.REPS`; `record` = `"RECORD 82.5 KG · 25.11.2026"` from that exercise's record in `records(data, today)`, null without one; name upper-cased.
- `activityDetail`: header `14 SESSIONS · 22.0 H · ~6 200 KCAL`, plus ` · 31 KM` when any distance; the hours and kcal parts are omitted when 0. `metrics` = DURATION if any minutes, DISTANCE and PACE if any km (PACE needs an entry with both), RATING if any rating. Spots: grouped by `trim().lowercase()`, blank ignored, shown trimmed in the most recent spelling (on the same day the later entry wins), ordered by count descending then name, top 5, rating `★ 4.1` or null.
- `activitySeries`, one point per day: DURATION = Σ minutes (`MINUTES`), DISTANCE = Σ km (`KM`), PACE = Σ seconds / Σ km over entries with both (`PACE`), RATING = average (`RATING`); days without the value are skipped.

- [ ] **Step 1: Failing tests.**

```kotlin
// DetailModelsTest, today = 2026-12-02
@Test fun `exercise detail charts the daily best and names the record`() {
    val d = exerciseDetail(data(sets = listOf(set("2026-11-01", 80.0, 5), set("2026-11-01", 70.0, 8), set("2026-11-25", 82.5, 3))), "bench", today)!!
    assertEquals(ChartSeries(Metric.WEIGHT, listOf(ChartPoint(day("2026-11-01"), 80.0), ChartPoint(day("2026-11-25"), 82.5))), d.series)
    assertEquals("RECORD 82.5 KG · 25.11.2026", d.record)
    assertEquals(null, exerciseDetail(data(), "bench", today))
}
@Test fun `activity detail sums up, offers only metrics with data and ranks spots`() {
    val runs = data(activities = listOf(
        act("2026-11-14", "run", minutes = 30, km = 6.0, spot = "Beach Road", rating = 4, kcal = 300),
        act("2026-11-14", "run", minutes = 30, km = 4.0, spot = "beach road ", kcal = 300),
        act("2026-11-29", "run", km = 2.0, spot = "Hill", rating = 5)))
    val d = activityDetail(runs, "run")!!
    assertEquals("RUNNING", d.name)
    assertEquals("3 SESSIONS · 1.0 H · ~600 KCAL · 12 KM", d.header)
    assertEquals(listOf(ActivityMetric.DURATION, ActivityMetric.DISTANCE, ActivityMetric.PACE, ActivityMetric.RATING), d.metrics)
    assertEquals(listOf(SpotRow("beach road", 2, "★ 4.0"), SpotRow("Hill", 1, "★ 5.0")), d.spots)
    assertEquals(ChartSeries(Metric.PACE, listOf(ChartPoint(day("2026-11-14"), 360.0))), activitySeries(runs, "run", ActivityMetric.PACE))
    assertEquals(listOf(10.0, 2.0), activitySeries(runs, "run", ActivityMetric.DISTANCE).points.map { it.value })
    assertEquals(listOf(ActivityMetric.DURATION), activityDetail(data(activities = listOf(act("2026-11-10", minutes = 60))), "surf")!!.metrics)
}
// StatisticsModelsTest
@Test fun `pace labels read as minutes and seconds`() = assertEquals("4:46 /km", yLabel(286.0, Metric.PACE))
```

- [ ] **Step 2:** Run both classes → FAIL. **Step 3:** Implement. **Step 4:** Run both plus the existing `StatisticsModelsTest` cases → PASS.
- [ ] **Step 5:** Commit `feat: statistics detail models`.

### Task 8: ViewModel and the dashboard screen

**Files:**
- Rewrite: `ui/statistics/StatisticsViewModel.kt`, `ui/statistics/StatisticsScreen.kt`
- Create: `ui/statistics/DashboardCards.kt`, `ui/statistics/StackedBarChart.kt`
- Delete: `ui/statistics/ExercisePickerSheet.kt`
- Modify: `ui/nav/WardenApp.kt` (call site), `data/StatsDao.kt` and `data/Rows.kt` (remove `fetchExerciseStats`, `fetchKcalTotals`, `StatsPoint`, `KcalTotals`; remove `fetchAllExerciseSlugs`/`ExerciseRef` only if nothing else uses them), `ui/statistics/StatisticsModels.kt` (remove `chartSeries(stats)`)
- Test: rewrite `ui/statistics/StatisticsViewModelTest.kt`; drop the removed functions' cases from `data/StatsDaoTest.kt`, `data/LegacyRowsTest.kt`, `ui/statistics/StatisticsModelsTest.kt` (the legacy "unparseable trained_at" case is now covered by Task 2)

**Interfaces — Produces:**

```kotlin
data class StatisticsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val today: LocalDate,
    val data: StatsData? = null,
    val range: StatsRange = StatsRange.W12,
    val unit: ChartUnit = ChartUnit.HOURS,
    val selectedBar: Int? = null,
    val dashboard: Dashboard? = null,
    val records: List<Record> = emptyList(),
)
class StatisticsViewModel(private val container: AppContainer, private val clock: () -> Clock = { Clock.systemDefaultZone() }) : ViewModel() {
    val state: StateFlow<StatisticsUiState>
    fun load()                    // re-reads the snapshot; keeps range and unit; clears selectedBar
    fun setRange(range: StatsRange)   // recomputes the dashboard, clears selectedBar
    fun setUnit(unit: ChartUnit)      // recomputes the dashboard, keeps selectedBar
    fun toggleBar(index: Int)         // same index again deselects
}
/** Activity-scoped, so the dashboard and its detail routes share one instance and the range survives tab switches. */
@Composable fun statisticsViewModel(): StatisticsViewModel
@Composable fun StatisticsScreen(openExercise: (String) -> Unit, openActivity: (String) -> Unit, openRecords: () -> Unit)
@Composable fun StackedBarChart(chart: StackChart, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier)
```

`statisticsViewModel()` = `viewModel(viewModelStoreOwner = LocalActivity.current as ComponentActivity) { StatisticsViewModel(container) }`. Zone and today come from `clock()` on every `load()`.

Screen, top to bottom in a scrolling column with 16 dp padding and 12 dp gaps (reference: mockup variant A in `.superpowers/brainstorm/615096-1796562401/content/stats-varianten.html`, if present):
1. Range switch: four equal segments, selected = `ink` background with `primary` text.
2. When `data.isEmpty`: one centred muted line `Nothing logged yet.` and nothing else.
3. Tiles 2 × 2: label, large bold value, delta in `secondary` (up) or `warn` (down).
4. Chart card: title from `dashboard.chartTitle`, `HRS | KCAL` chips, `StackedBarChart` (about 110 dp high; segment colour `planColor(id).fg` / `activityColor(slug).fg`; unselected bars at reduced alpha while one is selected; labels thinned with `barLabelStep`), the selected bar's `summary` line, the legend.
5. RECORDS card with an `ALL-TIME` tag: `records.take(5)` (a `NEW` chip in `primary` for new ones), footer `ALL <n> RECORDS ›` → `openRecords`; rows with target EXERCISE/ACTIVITY call `openExercise`/`openActivity`. Hidden when there are no records.
6. ACTIVITIES card (hidden when empty): colour rail, name, detail, `›` → `openActivity(slug)`.
7. EXERCISES card (hidden when empty): name, value, delta, `›` → `openExercise(slug)`.

In this task `WardenApp` passes empty lambdas; Task 9 wires them.

- [ ] **Step 1: Failing ViewModel tests** (keep the file's `container()` helper; fixed clock `Clock.fixed(Instant.parse("2026-07-22T05:00:00Z"), ZoneId.of("Asia/Bangkok"))`):

```kotlin
@Test fun `loads the dashboard for the default range`() {
    val c = container()
    val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
    c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00', kcal = 300 WHERE week_id = $w AND day_index = 1")
    val vm = StatisticsViewModel(c) { clock }
    vm.load()
    val s = vm.state.value
    assertEquals(false, s.loading); assertEquals(StatsRange.W12, s.range); assertEquals(LocalDate.parse("2026-07-22"), s.today)
    assertEquals("1", s.dashboard!!.tiles[0].value); assertEquals("~300", s.dashboard!!.tiles[2].value)
    assertEquals(12, s.dashboard!!.chart.bars.size)
}
@Test fun `range, unit and bar selection`() {
    val vm = StatisticsViewModel(container()) { clock }
    vm.load()
    vm.toggleBar(2); assertEquals(2, vm.state.value.selectedBar)
    vm.setUnit(ChartUnit.KCAL); assertEquals(2, vm.state.value.selectedBar)
    vm.toggleBar(2); assertEquals(null, vm.state.value.selectedBar)
    vm.toggleBar(1); vm.setRange(StatsRange.W4)
    assertEquals(null, vm.state.value.selectedBar); assertEquals(4, vm.state.value.dashboard!!.chart.bars.size)
    vm.load(); assertEquals(StatsRange.W4, vm.state.value.range)   // a reload keeps the range
}
@Test fun `an empty database loads without error`() {
    val vm = StatisticsViewModel(container()) { clock }
    vm.load()
    assertEquals(null, vm.state.value.error); assertEquals(true, vm.state.value.data!!.isEmpty)
}
```

- [ ] **Step 2:** Run `StatisticsViewModelTest` → FAIL.
- [ ] **Step 3:** Rewrite the ViewModel (keep the `guarded` error handling), then the screen, cards and bar chart; delete the picker and the unused DAO functions/tests; adjust the `WardenApp` call site.
- [ ] **Step 4:** Run `./gradlew :app:testDebugUnitTest :app:assembleDebug` → all green.
- [ ] **Step 5:** Commit `feat: statistics dashboard screen`.

### Task 9: Detail screens, routes, docs

**Files:**
- Create: `ui/statistics/ExerciseDetailScreen.kt`, `ui/statistics/ActivityDetailScreen.kt`, `ui/statistics/RecordsScreen.kt`
- Modify: `ui/nav/Routes.kt`, `ui/nav/WardenApp.kt`, `CLAUDE.md`
- Test: `ui/nav/RoutesTest.kt`

**Interfaces — Consumes:** Task 7 models, Task 8 `statisticsViewModel()`. **Produces:**

```kotlin
// Routes
const val STATS_EXERCISE_PATTERN = "statistics/exercise/{slug}"
const val STATS_ACTIVITY_PATTERN = "statistics/activity/{slug}"
const val STATS_RECORDS = "statistics/records"
fun statsExercise(slug: String): String
fun statsActivity(slug: String): String
// tabFor(...) returns Tab.STATISTICS for all three; titleFor(...) returns "Exercise", "Activity", "Records".

@Composable fun ExerciseDetailScreen(slug: String)
@Composable fun ActivityDetailScreen(slug: String)
@Composable fun RecordsScreen(openExercise: (String) -> Unit, openActivity: (String) -> Unit)
```

Screens read `statisticsViewModel().state`, call `vm.load()` in a `LaunchedEffect(Unit)` when `data == null` (process restore straight into a detail route), and derive their model with `remember(data, slug, …)`:
- Exercise: name as heading, the `record` line, `StatsChart(series, Modifier.weight(1f))`; with no points the existing text `No data recorded for this exercise yet.`
- Activity: name, header line, metric chips (selection in `rememberSaveable`, default the first offered metric), `StatsChart(activitySeries(...))` about 260 dp high, then a `SPOTS` card (name, `<n>×`, rating); the chips and chart are hidden when `metrics` is empty, the card when `spots` is empty.
- Records: every record in a `LazyColumn`, same row as the dashboard card.
- An unknown slug (model null) shows `No data.`

`WardenApp`: three `composable(...)` destinations with a `NavType.StringType` `slug` argument; the Statistics tab's lambdas call `nav.navigate(Routes.statsExercise(slug))` etc.; system back returns to the dashboard.

`CLAUDE.md`: in "Behavior that comes from bug lessons", replace the Statistics line with: `Statistics: everything derives from one snapshot (fetchStatsSnapshot → statsData) bucketed by local day; records are all-time, NEW only when an earlier value was beaten within 14 days; exercise charts show weight when any was logged, else reps.` In "Architecture → UI pattern" nothing changes.

- [ ] **Step 1: Failing test** in `RoutesTest`:

```kotlin
@Test fun `statistics detail routes stay on the statistics tab`() {
    assertEquals("statistics/exercise/bench-press", Routes.statsExercise("bench-press"))
    assertEquals("statistics/activity/run", Routes.statsActivity("run"))
    for (r in listOf(Routes.STATS_EXERCISE_PATTERN, Routes.STATS_ACTIVITY_PATTERN, Routes.STATS_RECORDS)) assertEquals(Tab.STATISTICS, Routes.tabFor(r))
    assertEquals("Exercise", Routes.titleFor(Routes.STATS_EXERCISE_PATTERN))
    assertEquals("Activity", Routes.titleFor(Routes.STATS_ACTIVITY_PATTERN))
    assertEquals("Records", Routes.titleFor(Routes.STATS_RECORDS))
}
```

- [ ] **Step 2:** Run `RoutesTest` → FAIL. **Step 3:** Implement routes, screens, wiring, CLAUDE.md.
- [ ] **Step 4:** Full check: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` → green. Also confirm `NavigationTest` still passes (tab switching away from a detail route and back).
- [ ] **Step 5:** Commit `feat: statistics detail screens and routes`.

---

## After the last task

Not part of the plan's tasks, and only on the user's word: version bump (`python3 scripts/bump-version.py minor`), release build and sideload to the Pixel for the visual check on real data.
