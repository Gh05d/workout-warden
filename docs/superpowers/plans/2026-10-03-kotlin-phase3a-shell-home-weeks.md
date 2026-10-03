# Kotlin Rewrite — Phase 3a: Shell, Home, Weeks, Backup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Kotlin app gets its real UI shell (Tactical top bar, five bottom tabs, Navigation Compose), a complete Home screen and Weeks screen on the real data, and backup export/import through the system file picker — Activities, Sessions and Statistics stay placeholders for Phase 3b.

**Architecture:** One `NavHost` inside a `Scaffold` (ink top bar + ink bottom bar). Each screen = `XxxScreen` composable + `XxxViewModel` (`StateFlow<UiState>`, DB work on `AppContainer.io`). Everything that decides *what* to show (next-up card, week-strip cell styling, heatmap grid, legend, profile form validation, month grouping, date labels) is a pure function in `ui/<screen>/*Models.kt` with JUnit tests; composables only render those models. `AppContainer` now owns the `SQLiteOpenHelper`, so backup import can close, replace and reopen `warden.db`.

**Tech Stack:** Compose BOM 2026.09.00 (Material 3), `androidx.navigation:navigation-compose` 2.10.2, Robolectric 4.17 (ViewModel + DB tests), `ActivityResultContracts.CreateDocument`/`OpenDocument` (SAF), `HttpURLConnection` for the decorative dog image (no image library), Material icons as generated vector drawables (no `material-icons-extended`).

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — sections "UI and navigation", "Icon and splash", "Decisions" (backup via SAF), "Carry-overs" (Phase 3 items).

## Global Constraints

- Everything new in `kotlin/`; RN code stays unchanged (exceptions: `CLAUDE.md`, the spec).
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`. Composables have **no** automated tests (spec: manual smoke test per phase); their decisions live in tested pure functions.
- **Offline rule:** the dog-image fetch lives only in `VibeCard`, has a 5 s connect+read timeout, never touches startup, failure = card without image.
- **Home loads in one function** (`HomeViewModel.load()`), including the self-heal path (`summary == null` → `container.reinitialize()` → load again). No second fetch list.
- **Errors inside sheets** are shown inside the sheet (profile save error), never as a toast behind it.
- Look: `WardenColors` only, square corners, 1 dp `rule` hairlines, ALL-CAPS labels with letter spacing 1.4–2 sp, `TacticalButton` for buttons. Plan colours via `planColor(planId)`, activity colours via `activityColor(slug)`; multi-source cells via `diagonalBandsBrush` over a `bands[0]` plain background.
- Dates shown to the user are **local** days: `sessions.trained_at`/`weeks.created_at` are UTC (`datetime('now')`) → `trainedAtLocalDay(…, zone)`; `today = LocalDate.now(clock)` with the **same** `clock.zone` (carry-over). ViewModels take `clock: Clock = Clock.systemDefaultZone()`.
- Copy texts verbatim from the RN screens (cited per task).
- Backup file format = the raw SQLite file, as in RN; `WardenDb` runs with WAL **disabled** (journal mode DELETE like the RN plugin) so the raw file is always complete.
- Never install a `-Pcutover` build; device steps use `com.workoutwarden.kt`.
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (helper scripts for anything with variables/pipes).
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **Importing a wrong file** (photo, v1 export, truncated DB) must leave the live database untouched and show a readable error → pinned in Task 2.
2. **After a successful import every screen reads the new data** — no stale/closed connection (the RN app replaced the file under an open handle) → pinned in Task 2 (`container.db` is re-fetched per call) and Task 6 (VM import → reload).
3. **An imported DB without `active_plan_id`/seeds** must still open Home (self-heal), not a dead error screen → pinned in Task 6.
4. **UTC+7 dates on Home and Weeks:** a session finished at 18:30 UTC shows the next local day in the week-strip ✓, the progress date range, the Weeks date range and the month section → pinned in Tasks 5, 6 and 9 (Asia/Bangkok zones/clocks).
5. **Legacy rows with NULL `created_at` or an unparseable `trained_at`** must not crash Home/Weeks/heatmap → pinned in Task 1 (data) and Task 9 (month grouping fallback).

---

## File Structure

```
kotlin/scripts/fetch-icons.py, kotlin/scripts/test_fetch_icons.py       # SVG → vector drawable (committed outputs)
kotlin/app/src/main/res/drawable/ic_*.xml                                # 22 generated Material icons
kotlin/app/src/main/java/com/workoutwarden/
  AppContainer.kt            # owns SQLiteOpenHelper; db getter; reinitialize/export/import
  WardenApplication.kt
  MainActivity.kt            # system bar style, WardenApp() after the splash
  data/Backup.kt             # exportDb / importDb / validateImport / ImportRejected
  data/WardenDb.kt           # WAL disabled
  data/Rows.kt, PlansDao.kt, StatsDao.kt, ActivitiesDao.kt   # nullable createdAt, NULL-date rows skipped
  ui/theme/Theme.kt          # every M3 colour role mapped to tokens
  ui/components/TacticalButton.kt (+ icon), Toast.kt, Cards.kt (WardenCard, SectionLabel, Pill, ErrorBanner, LoadingOverlay)
  ui/splash/FullSplash.kt    # consumes pointer input, no semantics
  ui/nav/Routes.kt           # Tab enum + route builders
  ui/nav/WardenApp.kt        # Scaffold + top/bottom bar + NavHost + LocalAppContainer
  ui/nav/Placeholders.kt     # Activities / Sessions / Statistics / Session detail until 3b
  ui/home/HomeModels.kt      # pure: NextUp, dates, strip cells, heatmap grid/legend, ProfileForm, puppy parsing
  ui/home/HomeViewModel.kt
  ui/home/HomeScreen.kt, HomeCards.kt, WeekStripCard.kt, HeatmapCard.kt, VibeCard.kt, PlanSwitcherSheet.kt, ProfileSheet.kt, Quotes.kt
  ui/weeks/WeeksModels.kt    # pure: month sections, week card summary
  ui/weeks/WeeksViewModel.kt
  ui/weeks/WeeksScreen.kt
```

---

### Task 1: Data — nullable `created_at`, NULL-safe date rows

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/data/Rows.kt`, `PlansDao.kt`, `StatsDao.kt`, `ActivitiesDao.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/LegacyRowsTest.kt`

**Interfaces:**
- Produces: `Week.createdAt: String?`, `ActivitySession.createdAt: String?` (everything else unchanged); `fetchExerciseStats` skips rows whose `DATE()` is NULL. (`fetchHeatmapData` already drops them: its `DATE(…, 'localtime') >= ?` is NULL for an unparseable value — the test pins that as a regression guard, no code change.)

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/data/LegacyRowsTest.kt`:

```kotlin
package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Rows the v1 importer (scripts/import-legacy.ts) could write: weeks.created_at NULL,
 * trained_at strings SQLite's DATE() can't parse. Reads must survive them (spec
 * carry-over from the Phase 1 review). */
@RunWith(AndroidJUnit4::class)
class LegacyRowsTest {
    private fun legacyDb() = TestDb.fixture().also { db ->
        db.execSQL("INSERT INTO weeks (id, plan_id, created_at) VALUES (1, 1, NULL)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished, trained_at) VALUES
                 (10, 1, 1, 'A', 1, 'garbage'), (11, 1, 2, 'B', 1, '2026-07-20 12:00:00')""",
        )
        db.execSQL("INSERT INTO exercises (id, slug, name) VALUES (1, 'squat', 'Squat')")
        db.execSQL("INSERT INTO session_exercises (id, session_id, exercise_id, order_index, prescribed_sets) VALUES (100, 10, 1, 1, 1), (101, 11, 1, 1, 1)")
        db.execSQL("INSERT INTO sets (session_exercise_id, set_index, weight, reps) VALUES (100, 1, 50, 5), (101, 1, 60, 5)")
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, created_at) VALUES (1, 1, '2026-07-20', NULL)")
    }

    @Test
    fun `weeks with NULL created_at are readable`() {
        val db = legacyDb()
        assertNull(fetchAllWeeks(db).single().createdAt)
        assertNull(fetchWeeksByPlan(db, 1).single().createdAt)
        assertNull(fetchHomeSummary(db)!!.currentWeek!!.createdAt)
    }

    @Test
    fun `activity sessions with NULL created_at are readable`() {
        assertNull(fetchActivitySessions(legacyDb()).single().createdAt)
    }

    @Test
    fun `unparseable trained_at rows are skipped by date aggregates`() {
        val db = legacyDb()
        assertEquals(listOf("2026-07-20"), fetchHeatmapData(db, "2000-01-01").keys.toList())
        assertEquals(listOf("2026-07-20"), fetchExerciseStats(db, "squat").map { it.date })
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.LegacyRowsTest'`
Expected: 3 failures — `NullPointerException` from `Cursor.str("created_at")` (weeks, activity sessions) and `str("date")` (exercise stats; the heatmap assertion in the same test already holds).

- [ ] **Step 3: Implement**

`Rows.kt`: change `val createdAt: String,` to `val createdAt: String?,` in **both** `Week` and `ActivitySession` (keep the KDoc of `ActivitySession.createdAt` absent — it had none).

`PlansDao.kt` (`hydrateWeeks`): `c.str("created_at")` → `c.strOrNull("created_at")`.

`StatsDao.kt`:
- `fetchHomeSummary`: `var createdAt = ""` → `var createdAt: String? = null`; `createdAt = c.str("created_at")` → `createdAt = c.strOrNull("created_at")`.
- `fetchExerciseStats`: in the SQL, replace the line `AND s_day.trained_at IS NOT NULL` with

```sql
            AND DATE(s_day.trained_at) IS NOT NULL  -- also drops unparseable legacy values
```

(`DATE(NULL)` is NULL, so this subsumes the old check; the `StatsPoint(it.str("date"), …)` mapping stays.)
- `fetchHeatmapData`: unchanged (see Interfaces).

`ActivitiesDao.kt` (`fetchActivitySessions`): `createdAt = c.str("created_at")` → `createdAt = c.strOrNull("created_at")`.

- [ ] **Step 4: Run to verify it passes, plus the full suite**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, LegacyRowsTest 3/3, nothing else broken (Phase 2's `ActivityStatsTest` builds `ActivitySession` with a String — still compiles).

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data kotlin/app/src/test/java/com/workoutwarden/data/LegacyRowsTest.kt
git commit -m "fix(kotlin): legacy rows with NULL created_at or unparseable trained_at no longer crash reads

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: AppContainer owns the helper; WAL off; backup export/import

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/data/Backup.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/data/WardenDb.kt`, `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`, `kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`, `kotlin/app/src/test/java/com/workoutwarden/AppContainerTest.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/BackupTest.kt`

**Interfaces:**
- Consumes: `initDB`, `WardenDb`, DAO functions (Phase 1).
- Produces: `class AppContainer(helper: SQLiteOpenHelper, runInit: (SQLiteDatabase) -> Unit = { initDB(it) }, val io: CoroutineDispatcher = Dispatchers.IO)` with `val db: SQLiteDatabase` (getter — fresh `helper.writableDatabase` each call), `suspend fun initialize()`, `suspend fun reinitialize()`, `suspend fun exportDatabase(out: OutputStream)`, `suspend fun importDatabase(input: InputStream)`; `class ImportRejected(message: String) : Exception(message)`.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/data/BackupTest.kt`:

```kotlin
package com.workoutwarden.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    private fun container(name: String): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = Dispatchers.Unconfined).also { runBlocking { it.initialize() } }
    }

    private fun exportBytes(c: AppContainer): ByteArray =
        ByteArrayOutputStream().also { runBlocking { c.exportDatabase(it) } }.toByteArray()

    @Test
    fun `WardenDb runs without WAL, like the RN plugin`() {
        val c = container("journal.db")
        val mode = c.db.rawQuery("PRAGMA journal_mode", null).use { it.moveToFirst(); it.getString(0) }
        assertEquals("delete", mode.lowercase())
    }

    @Test
    fun `export then import carries the user's data across`() {
        val source = container("source.db")
        val planId = fetchActivePlanId(source.db)!!
        val weekId = createWeek(source.db, planId)
        val bytes = exportBytes(source)

        val target = container("target.db")
        assertEquals(0, fetchAllWeeks(target.db).size)
        runBlocking { target.importDatabase(ByteArrayInputStream(bytes)) }
        // The getter hands out the reopened connection — no stale/closed handle.
        assertEquals(listOf(weekId), fetchAllWeeks(target.db).map { it.id })
    }

    @Test
    fun `a garbage file is rejected and the live database stays untouched`() {
        val c = container("garbage.db")
        createWeek(c.db, fetchActivePlanId(c.db)!!)
        val e = assertThrows(ImportRejected::class.java) {
            runBlocking { c.importDatabase(ByteArrayInputStream(ByteArray(4096) { 0x42 })) }
        }
        assertTrue(e.message!!, e.message!!.contains("Workout Warden"))
        assertEquals(1, fetchAllWeeks(c.db).size)
        assertEquals(3, fetchPlans(c.db).size)
    }

    @Test
    fun `a v1 export (no plans or templates tables) is rejected`() {
        val v1 = ctx.getDatabasePath("v1.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(v1, null).use {
            it.execSQL("CREATE TABLE training_days (id INTEGER PRIMARY KEY, day TEXT)")
        }
        val c = container("live.db")
        assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(v1.inputStream()) } }
        assertEquals(3, fetchPlans(c.db).size)
    }

    @Test
    fun `an imported DB without seeds or active plan is repaired by initDB`() {
        val bare = ctx.getDatabasePath("bare.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(bare, null).use { applySchema(it) }
        val c = container("heal.db")
        runBlocking { c.importDatabase(bare.inputStream()) }
        assertEquals(3, fetchPlans(c.db).size)
        assertNotNull(fetchActivePlanId(c.db))
    }
}
```

Replace `kotlin/app/src/test/java/com/workoutwarden/AppContainerTest.kt` with (same five behaviours as Phase 1, new constructor):

```kotlin
package com.workoutwarden

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.fetchPlans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** name = null → in-memory database. */
    private fun helper() = WardenDb(ctx, null)

    @Test
    fun `initialize seeds the database with the real initDB`() = runBlocking {
        val container = AppContainer(helper())
        container.initialize()
        assertEquals(listOf("surf", "surf-2", "strength"), fetchPlans(container.db).map { it.slug })
    }

    @Test
    fun `concurrent callers share one init run`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(helper(), runInit = {
            runs.incrementAndGet()
            Thread.sleep(150)
        })
        (1..2).map { async(Dispatchers.Default) { container.initialize() } }.awaitAll()
        assertEquals(1, runs.get())
    }

    @Test
    fun `initialize is a no-op after success`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(helper(), runInit = { runs.incrementAndGet() })
        container.initialize()
        container.initialize()
        assertEquals(1, runs.get())
    }

    @Test
    fun `a failed init runs again on retry`() {
        val runs = AtomicInteger()
        val container = AppContainer(helper(), runInit = { if (runs.incrementAndGet() == 1) error("disk full") })
        assertThrows(IllegalStateException::class.java) { runBlocking { container.initialize() } }
        runBlocking { container.initialize() }
        assertEquals(2, runs.get())
    }

    @Test
    fun `init runs off the calling thread, reinitialize always runs`() = runBlocking {
        val caller = Thread.currentThread()
        var initThread: Thread? = null
        val runs = AtomicInteger()
        val container = AppContainer(helper(), runInit = {
            initThread = Thread.currentThread()
            runs.incrementAndGet()
        })
        container.initialize()
        assertNotEquals(caller, initThread)
        container.reinitialize()
        assertEquals(2, runs.get())
    }
}
```

- [ ] **Step 2: Run to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.BackupTest' --tests 'com.workoutwarden.AppContainerTest'`
Expected: compile errors (`AppContainer(helper)` constructor, `exportDatabase`, `ImportRejected`).

- [ ] **Step 3: Implement**

`WardenDb.kt` — add an `init` block to the class (directly after the class header line):

```kotlin
    init {
        // The RN plugin used journal mode DELETE; Android 9+ would otherwise switch the
        // same file to "compatibility WAL", and a raw-file backup could then miss writes
        // still sitting in warden.db-wal. DELETE keeps the main file complete at all times.
        setWriteAheadLoggingEnabled(false)
    }
```

`kotlin/app/src/main/java/com/workoutwarden/data/Backup.kt`:

```kotlin
package com.workoutwarden.data

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** The picked file is not a v2 Workout Warden database. The live DB is untouched. */
class ImportRejected(message: String) : Exception(message)

private val REQUIRED_TABLES = setOf("session_exercises", "plans", "session_templates")

/** Backup = the raw SQLite file, exactly like the RN app's warden-exported.db. */
internal fun exportDb(helper: SQLiteOpenHelper, out: OutputStream) {
    val db = helper.writableDatabase
    // No-op in journal mode DELETE; keeps a WAL-mode file complete just in case.
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
    File(db.path).inputStream().use { it.copyTo(out) }
}

/** Copies [input] next to the live DB, validates it, then swaps it in atomically
 * (rename) and runs [runInit] — schema/seed repair for files missing pieces. A
 * rejected or failing import never touches the live file. */
internal fun importDb(helper: SQLiteOpenHelper, input: InputStream, runInit: (SQLiteDatabase) -> Unit) {
    val live = File(helper.writableDatabase.path)
    val tmp = File(live.parentFile, "${live.name}.import-tmp")
    try {
        input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
        validateImport(tmp)
        helper.close()
        for (suffix in listOf("-wal", "-shm", "-journal")) File(live.path + suffix).delete()
        check(tmp.renameTo(live)) { "Could not replace the database file" }
        runInit(helper.writableDatabase)
    } finally {
        tmp.delete()
    }
}

private object KeepFile : DatabaseErrorHandler {
    override fun onCorruption(dbObj: SQLiteDatabase) = Unit
}

internal fun validateImport(file: File) {
    val tables = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, KeepFile).use { db ->
            db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
        }
    } catch (e: SQLiteException) {
        throw ImportRejected("Not a Workout Warden database (${e.message}).")
    }
    if (!tables.containsAll(REQUIRED_TABLES)) {
        throw ImportRejected(
            "This file is not a Workout Warden database from this app version " +
                "(v1 exports need the CLI legacy importer first).",
        )
    }
}
```

`AppContainer.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.workoutwarden.data.exportDb
import com.workoutwarden.data.importDb
import com.workoutwarden.data.initDB
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed to
 * hold the splash screen — never add network calls, the app must start offline.
 */
class AppContainer(
    private val helper: SQLiteOpenHelper,
    private val runInit: (SQLiteDatabase) -> Unit = { initDB(it) },
    /** Where every blocking DB call runs (ViewModels use it too). */
    val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** The current connection. Always fetch it per operation: an import closes and
     * reopens the helper, so a cached reference would point at a closed database. */
    val db: SQLiteDatabase get() = helper.writableDatabase

    private val initLock = Mutex()

    @Volatile
    private var initialized = false

    /** Single-flight: concurrent callers (a StartupViewModel recreated during the
     * splash) wait for the one running init instead of starting a second seedDB.
     * No-op after success; a failure leaves it uninitialized, so retry runs again.
     * The blocking SQLite work runs on [io], never on the caller's (main) thread. */
    suspend fun initialize() {
        if (initialized) return
        initLock.withLock {
            if (initialized) return
            withContext(io) { runInit(db) }
            initialized = true
        }
    }

    /** Self-heal (Home): re-runs initDB even after a successful start. */
    suspend fun reinitialize() {
        initLock.withLock {
            withContext(io) { runInit(db) }
            initialized = true
        }
    }

    suspend fun exportDatabase(out: OutputStream) {
        initLock.withLock { withContext(io) { exportDb(helper, out) } }
    }

    /** Throws [com.workoutwarden.data.ImportRejected] for a wrong file (live DB untouched). */
    suspend fun importDatabase(input: InputStream) {
        initLock.withLock {
            withContext(io) { importDb(helper, input, runInit) }
            initialized = true
        }
    }
}
```

`WardenApplication.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.app.Application
import com.workoutwarden.data.WardenDb

class WardenApplication : Application() {
    val container: AppContainer by lazy { AppContainer(WardenDb(this)) }
}
```

- [ ] **Step 4: Run to verify they pass, plus the full suite**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: `BUILD SUCCESSFUL`; BackupTest 5/5, AppContainerTest 5/5. If `WardenDb runs without WAL` passes *before* the `init` block existed (Robolectric may not enable compatibility WAL), record that in the ledger — the device check in Task 10 verifies it on the phone.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden
git commit -m "feat(kotlin): backup export/import of the raw DB file, WAL off, container owns the helper

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Theme roles, system bars, splash input blocking

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/theme/Theme.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/splash/FullSplash.kt`, `kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/theme/ColorSchemeTest.kt`

**Interfaces:**
- Produces: `internal val WardenColorScheme: ColorScheme` (every role mapped to a Warden token, white, black or transparent).

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/theme/ColorSchemeTest.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSchemeTest {
    /** Every Color-valued role of ColorScheme via reflection (value class → long getter),
     * so a role added by a future Material release can't slip through as baseline purple. */
    private fun roles(scheme: ColorScheme): Map<String, Color> =
        ColorScheme::class.java.methods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == java.lang.Long.TYPE }
            .associate { it.name.removePrefix("get").substringBefore('-') to Color((it.invoke(scheme) as Long).toULong()) }

    @Test
    fun `every Material role is a Warden token`() {
        val allowed = WardenColors.byName.values.toSet() + setOf(Color.White, Color.Black, Color.Transparent)
        val r = roles(WardenColorScheme)
        assertTrue("reflection found only ${r.size} roles", r.size >= 30)
        val off = r.filterValues { it !in allowed }
        assertTrue("roles left on Material defaults: ${off.keys}", off.isEmpty())
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.theme.ColorSchemeTest'`
Expected: compile error `Unresolved reference 'WardenColorScheme'` (it is `private`). After making it `internal` in Step 3 *without* the new roles, it fails listing `PrimaryContainer`, `Tertiary`, `SurfaceVariant`, `SurfaceContainer…` etc. — do that intermediate run to see the real RED.

- [ ] **Step 3: Implement**

In `Theme.kt` replace the `private val WardenColorScheme = lightColorScheme(…)` block with:

```kotlin
/** Every role mapped to a Warden token — sheets, text fields, switches and dialogs must
 * never fall back to Material's baseline lavender (spec: "Material 3 only where it can be
 * fully recolored"). ColorSchemeTest guards this by reflection. */
internal val WardenColorScheme = lightColorScheme(
    primary = WardenColors.primary,
    onPrimary = Color.White,
    primaryContainer = WardenColors.warnBg,
    onPrimaryContainer = WardenColors.ink,
    inversePrimary = WardenColors.hintAccent,
    secondary = WardenColors.secondary,
    onSecondary = Color.White,
    secondaryContainer = WardenColors.cream,
    onSecondaryContainer = WardenColors.ink,
    tertiary = WardenColors.primaryDeep,
    onTertiary = Color.White,
    tertiaryContainer = WardenColors.warnBg,
    onTertiaryContainer = WardenColors.ink,
    background = WardenColors.cream,
    onBackground = WardenColors.ink,
    surface = WardenColors.paper,
    onSurface = WardenColors.ink,
    surfaceVariant = WardenColors.cream,
    onSurfaceVariant = WardenColors.muted,
    surfaceTint = Color.Transparent,
    inverseSurface = WardenColors.ink,
    inverseOnSurface = WardenColors.paper,
    error = WardenColors.warn,
    onError = Color.White,
    errorContainer = WardenColors.warnBg,
    onErrorContainer = WardenColors.warn,
    outline = WardenColors.rule,
    outlineVariant = WardenColors.rule,
    scrim = Color.Black,
    surfaceBright = WardenColors.paper,
    surfaceDim = WardenColors.cream,
    surfaceContainer = WardenColors.paper,
    surfaceContainerHigh = WardenColors.paper,
    surfaceContainerHighest = WardenColors.cream,
    surfaceContainerLow = WardenColors.cream,
    surfaceContainerLowest = WardenColors.paper,
)
```

If the test then still names roles (a newer Material release may add e.g. `primaryFixed`), map each named role to the closest token (`*Fixed` → the matching container token, `on*Fixed` → `ink`) via the corresponding `lightColorScheme` parameter and re-run.

`FullSplash.kt` — the outer `Box` modifier chain becomes (taps/TalkBack must not reach the app drawn underneath):

```kotlin
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .clearAndSetSemantics {}
            .graphicsLayer { alpha = splashAlpha.value }
            .background(WardenColors.ink),
    ) {
```

with imports `androidx.compose.ui.input.pointer.pointerInput` and `androidx.compose.ui.semantics.clearAndSetSemantics`.

`MainActivity.kt` — replace `enableEdgeToEdge()` with ink system bars + light icons (RN: `light-content` on an ink status bar; the bottom bar is ink too):

```kotlin
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WardenColors.ink.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WardenColors.ink.toArgb()),
        )
```

with imports `androidx.activity.SystemBarStyle`, `androidx.compose.ui.graphics.toArgb`, `com.workoutwarden.ui.theme.WardenColors`.

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, ColorSchemeTest 1/1, no new `w:` warnings.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden/ui/theme/ColorSchemeTest.kt
git commit -m "feat(kotlin): every M3 colour role on Warden tokens, ink system bars, splash swallows input

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Icons (generated vector drawables) + TacticalButton icon

**Files:**
- Create: `kotlin/scripts/fetch-icons.py`, `kotlin/scripts/test_fetch_icons.py`
- Generated (committed): `kotlin/app/src/main/res/drawable/ic_<name>.xml` (22 files)
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/components/TacticalButton.kt`

**Interfaces:**
- Produces: drawables `R.drawable.ic_home, ic_save_as, ic_surfing, ic_fitness_center, ic_bar_chart, ic_swap_horiz, ic_add_circle, ic_play_arrow, ic_close, ic_check_circle, ic_file_upload, ic_file_download, ic_person, ic_volume_up, ic_volume_off, ic_expand_less, ic_expand_more, ic_radio_button_unchecked, ic_chevron_right, ic_delete_outline, ic_calendar_today, ic_add`; `TacticalButton(…, @DrawableRes icon: Int? = null, …)`.

- [ ] **Step 1: Write the failing test**

`kotlin/scripts/test_fetch_icons.py`:

```python
"""Run: python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'"""
import importlib.util
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('fetch_icons', HERE / 'fetch-icons.py')
fi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fi)


class SvgToVectorTest(unittest.TestCase):
    def test_paths_become_path_data_and_invisible_shapes_are_dropped(self):
        svg = ('<svg xmlns="http://www.w3.org/2000/svg" height="24" viewBox="0 0 24 24" width="24">'
               '<path d="M0 0h24v24H0z" fill="none"/><rect fill="none" height="24" width="24"/>'
               '<path d="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"/></svg>')
        xml = fi.svg_to_vector(svg)
        self.assertIn('android:viewportWidth="24"', xml)
        self.assertIn('android:pathData="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"', xml)
        self.assertNotIn('M0 0h24v24H0z', xml)
        self.assertEqual(1, xml.count('<path '))

    def test_circles_are_converted_to_arcs(self):
        svg = '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="3"/></svg>'
        xml = fi.svg_to_vector(svg)
        self.assertIn('android:pathData="M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0"', xml)

    def test_unknown_visible_elements_fail_loudly(self):
        with self.assertRaises(ValueError):
            fi.svg_to_vector('<svg viewBox="0 0 24 24"><polygon points="0,0 1,1"/></svg>')

    def test_every_icon_has_a_category(self):
        self.assertEqual(22, len(fi.ICONS))
        self.assertTrue(all(cat for cat in fi.ICONS.values()))


if __name__ == '__main__':
    unittest.main()
```

- [ ] **Step 2: Run to verify it fails**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_fetch_icons.py'`
Expected: `FileNotFoundError … fetch-icons.py`.

- [ ] **Step 3: Implement the converter + fetch**

`kotlin/scripts/fetch-icons.py`:

```python
#!/usr/bin/env python3
"""Fetches the Material icons the app uses (Apache-2.0, google/material-design-icons)
and converts them to Android vector drawables in kotlin/app/src/main/res/drawable/.
Replaces the RN @react-native-vector-icons font without pulling material-icons-extended
(megabytes, and R8 is off). Re-run after adding a name to ICONS; commit the XML.

Usage (repo root): python3 kotlin/scripts/fetch-icons.py
Network goes through the proxy: rtk proxy python3 … if a plain run hangs.
"""
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

# name → category in google/material-design-icons (src/<category>/<name>/materialicons/24px.svg)
ICONS = {
    'home': 'action', 'save_as': 'content', 'surfing': 'social', 'fitness_center': 'places',
    'bar_chart': 'editor', 'swap_horiz': 'action', 'add_circle': 'content', 'play_arrow': 'av',
    'close': 'navigation', 'check_circle': 'action', 'file_upload': 'file', 'file_download': 'file',
    'person': 'social', 'volume_up': 'av', 'volume_off': 'av', 'expand_less': 'navigation',
    'expand_more': 'navigation', 'radio_button_unchecked': 'toggle', 'chevron_right': 'navigation',
    'delete_outline': 'action', 'calendar_today': 'action', 'add': 'content',
}
URL = 'https://raw.githubusercontent.com/google/material-design-icons/master/src/{cat}/{name}/materialicons/24px.svg'
OUT = Path('kotlin/app/src/main/res/drawable')


def _tag(el):
    return el.tag.split('}')[-1]


def svg_to_vector(svg: str) -> str:
    root = ET.fromstring(svg)
    vb = root.get('viewBox', '0 0 24 24').split()
    w, h = vb[2], vb[3]
    paths = []
    for el in root.iter():
        tag = _tag(el)
        if tag in ('svg', 'g'):
            continue
        if el.get('fill') == 'none':
            continue  # bounding boxes, never painted
        if tag == 'path':
            paths.append(el.get('d'))
        elif tag == 'circle':
            cx, cy, r = (float(el.get(k)) for k in ('cx', 'cy', 'r'))
            fmt = lambda v: ('%g' % v)
            paths.append(f'M{fmt(cx - r)},{fmt(cy)}a{fmt(r)},{fmt(r)} 0 1,0 {fmt(2 * r)},0'
                         f'a{fmt(r)},{fmt(r)} 0 1,0 {fmt(-2 * r)},0')
        else:
            raise ValueError(f'unsupported visible SVG element <{tag}>')
    body = '\n'.join(f'    <path android:fillColor="@android:color/white" android:pathData="{d}" />' for d in paths)
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<!-- Material icon (Apache-2.0, google/material-design-icons), generated by kotlin/scripts/fetch-icons.py -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp"\n'
        f'    android:viewportWidth="{w}" android:viewportHeight="{h}">\n'
        f'{body}\n</vector>\n'
    )


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    for name, cat in ICONS.items():
        svg = urllib.request.urlopen(URL.format(cat=cat, name=name), timeout=30).read().decode()
        (OUT / f'ic_{name}.xml').write_text(svg_to_vector(svg))
        print('wrote', OUT / f'ic_{name}.xml')
    return 0


if __name__ == '__main__':
    sys.exit(main())
```

(The white fill is tinted at use site via `Icon(tint = …)`.)

- [ ] **Step 4: Run the test, then fetch**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'`
Expected: `OK` — the 4 new tests plus the existing `test_make_icons.py` ones.

Run: `python3 kotlin/scripts/fetch-icons.py` (if it hangs: `rtk proxy python3 kotlin/scripts/fetch-icons.py`)
Expected: 22 `wrote …` lines; `ls kotlin/app/src/main/res/drawable/ic_*.xml | wc -l` → 22.

- [ ] **Step 5: TacticalButton icon**

In `TacticalButton.kt` add the parameter `@DrawableRes icon: Int? = null,` after `variant` and render it left of the label (RN: `MaterialIcons size 18`, gap 8). Replace the `else` branch of `if (loading)` with:

```kotlin
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) {
                    Icon(painter = painterResource(icon), contentDescription = null, tint = variant.fg, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title.uppercase(),
                    color = variant.fg,
                    fontSize = 13.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
```

Imports: `androidx.annotation.DrawableRes`, `androidx.compose.foundation.layout.Arrangement`, `androidx.compose.foundation.layout.Row`, `androidx.compose.material3.Icon`, `androidx.compose.ui.res.painterResource`.

While loading, the label is replaced by a spinner, so TalkBack would announce nothing (spec carry-over). Append to the `Box` modifier chain, directly after `.clickable(…)`:

```kotlin
            .semantics { if (loading) contentDescription = title }
```

(imports `androidx.compose.ui.semantics.semantics`, `androidx.compose.ui.semantics.contentDescription`).

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL` (aapt accepts all 22 drawables).

- [ ] **Step 6: Commit**

```bash
git add kotlin/scripts/fetch-icons.py kotlin/scripts/test_fetch_icons.py kotlin/app/src/main/res/drawable kotlin/app/src/main/java/com/workoutwarden/ui/components/TacticalButton.kt
git commit -m "feat(kotlin): Material icons as generated vector drawables; TacticalButton icon

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Home models (pure)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeModels.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeModelsTest.kt`

**Interfaces:**
- Consumes: Phase 1 rows (`HomeSummary`, `Week`, `Session`, `Plan`, `Activity`, `HeatmapDatum`, `ActivityDayEntry`), Phase 2 (`trainedAtLocalDay`, `currentWeekCells`, `WeekDayCell`, `DaySources`, `dayPaintBands`, `dayTotalCount`, `currentWeekStreak`, `daysInLast`, `startOfWeek`, `planColor`, `activityColor`, `Palette`), `UserProfile`, `Sex`.
- Produces:
  - `fun shortLocalDate(utc: String?, zone: ZoneId): String?` ("dd.MM", null when missing/unparseable)
  - `sealed interface NextUp { data class NewWeek(title: String, meta: String); data class Start(title: String, meta: String, weekId: Long, dayIndex: Int); data object Missing }`; `fun nextUp(summary: HomeSummary): NextUp`
  - `data class WeekProgress(done: Int, total: Int, fraction: Float, dateRange: String)`; `fun weekProgress(week: Week, zone: ZoneId): WeekProgress`
  - `data class StripCell(label: String, isToday: Boolean, background: Color, border: Color, fill: List<Color>, rail: List<Color>, labelColor: Color, mark: String, markColor: Color)`; `data class StripModel(cells: List<StripCell>, counter: String?, progress: Float?, accent: Color)`; `fun stripModel(today: LocalDate, heat: Map<String, HeatmapDatum>, activityHeat: Map<String, List<ActivityDayEntry>>, scheduled: Set<Int>, completed: Set<Int>, activePlanId: Long?, slugOf: (Long) -> String?, sessionsDone: Int?, sessionsTotal: Int?): StripModel`
  - `const val HEATMAP_WEEKS = 16`; `val HEAT_EMPTY: Color`; `data class HeatCell(key: String, isToday: Boolean, isFuture: Boolean, colors: List<Color>)`; `data class LegendEntry(name: String, color: Color)`; `data class HeatmapModel(rows: List<List<HeatCell>>, isEmpty: Boolean, streak: Int, last30: Int, legend: List<LegendEntry>)`; `fun heatmapModel(today: LocalDate, heat: Map<String, HeatmapDatum>, activityHeat: Map<String, List<ActivityDayEntry>>, plans: List<Plan>, activities: List<Activity>): HeatmapModel`; `fun heatmapFrom(today: LocalDate): LocalDate`
  - `data class ProfileForm(weight: String, height: String, birthYear: String, sex: Sex?, sessionMinutes: String)` with `fun toProfile(currentYear: Int): UserProfile?` and `companion fun from(p: UserProfile?): ProfileForm`
  - `fun parsePuppyUrl(json: String): String?`

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeModelsTest.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.theme.WardenColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HomeModelsTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok")
    private val plan = Plan(1, "surf", "Surf", "5-day plan")

    private fun session(id: Long, dayIndex: Int, finished: Boolean, trainedAt: String? = null, label: String? = null, name: String = "Lower") =
        Session(id, 1, dayIndex, label, name, trainedAt, finished, null, null, emptyList())

    private fun week(id: Long, finished: Boolean, vararg sessions: Session) = Week(id, 1, "Surf", "2026-07-20 08:00:00", finished, sessions.toList())

    // ----- dates -----

    @Test
    fun `short dates are local days`() {
        assertEquals("22.07", shortLocalDate("2026-07-22 12:00:00", utc))
        assertEquals("23.07", shortLocalDate("2026-07-22 18:30:00", bangkok))
        assertNull(shortLocalDate(null, utc))
        assertNull(shortLocalDate("garbage", utc))
    }

    // ----- next up (NextSessionCard.tsx) -----

    @Test
    fun `no week yet prompts week 1`() {
        assertEquals(NextUp.NewWeek("Ready to start?", "Tap to start Week 1"), nextUp(HomeSummary(plan, null, null)))
    }

    @Test
    fun `a finished week prompts the next one`() {
        val w = week(7, true, session(1, 1, true))
        assertEquals(NextUp.NewWeek("Week 7 done!", "Tap to start Week 8"), nextUp(HomeSummary(plan, w, null)))
    }

    @Test
    fun `an open week starts its next session`() {
        val s = session(2, 2, false, label = "Tue", name = "Upper")
        val w = week(3, false, session(1, 1, true), s, session(3, 3, false))
        assertEquals(NextUp.Start("Upper: Tue", "Week 3 • day 2/3", weekId = 3, dayIndex = 2), nextUp(HomeSummary(plan, w, s)))
    }

    @Test
    fun `an open week without a next session renders safely`() {
        assertEquals(NextUp.Missing, nextUp(HomeSummary(plan, week(3, false, session(1, 1, true)), null)))
    }

    // ----- progress card (ProgressCard.tsx) -----

    @Test
    fun `progress shows first trained day and last only when done`() {
        val open = week(1, false, session(1, 1, true, "2026-07-21 12:00:00"), session(2, 2, true, "2026-07-20 12:00:00"), session(3, 3, false))
        assertEquals(WeekProgress(2, 3, 2 / 3f, "20.07 – ?"), weekProgress(open, utc))
        val done = week(1, true, session(1, 1, true, "2026-07-21 12:00:00"), session(2, 2, true, "2026-07-22 18:30:00"))
        assertEquals("21.07 – 23.07", weekProgress(done, bangkok).dateRange)
        assertEquals("", weekProgress(week(1, false, session(1, 1, false)), utc).dateRange)
        assertEquals(0f, weekProgress(week(1, false), utc).fraction, 0f)
    }

    // ----- week strip (CurrentWeekStrip.tsx) -----

    private val wed = LocalDate.of(2026, 7, 22) // Mon 07-20 .. Sun 07-26
    private val slugs = mapOf(1L to "surf", 2L to "altinha")

    @Test
    fun `scheduled days are a checklist, unscheduled days paint what was logged`() {
        val m = stripModel(
            today = wed,
            heat = mapOf("2026-07-25" to HeatmapDatum(1, 1)),
            activityHeat = mapOf("2026-07-25" to listOf(ActivityDayEntry(1, 1)), "2026-07-26" to listOf(ActivityDayEntry(2, 1))),
            scheduled = setOf(0, 1, 2, 3, 4),
            completed = setOf(0, 2),
            activePlanId = 1,
            slugOf = slugs::get,
            sessionsDone = 2,
            sessionsTotal = 5,
        )
        val p = planColor(1)
        // Mon: scheduled + done → plan colours, ✓
        assertEquals(StripCell("MO", false, p.bg, p.fg, emptyList(), emptyList(), p.fg, "✓", p.fg), m.cells[0])
        // Tue: scheduled, open → quiet dot in the accent, muted label, empty paper cell
        assertEquals(StripCell("TU", false, WardenColors.paper, WardenColors.rule, emptyList(), emptyList(), WardenColors.muted, "•", p.fg), m.cells[1])
        // Wed is today
        assertTrue(m.cells[2].isToday)
        // Sat: unscheduled, plan + surf → banded bg fill and fg rail, first band is the representative colour
        val s = activityColor("surf")
        assertEquals(StripCell("SA", false, p.bg, p.fg, listOf(p.bg, s.bg), listOf(p.fg, s.fg), p.fg, "✓", p.fg), m.cells[5])
        // Sun: unscheduled, altinha only → single colour, no bands
        val a = activityColor("altinha")
        assertEquals(StripCell("SU", false, a.bg, a.fg, listOf(a.bg), listOf(a.fg), a.fg, "✓", a.fg), m.cells[6])
        // progress counts scheduled days only: 2 of 5
        assertEquals(0.4f, m.progress!!, 1e-6f)
        assertEquals("2/5", m.counter)
    }

    @Test
    fun `a plan without weekday labels has no progress bar and rest-day cells`() {
        val m = stripModel(wed, emptyMap(), emptyMap(), emptySet(), emptySet(), 1, slugs::get, null, null)
        assertNull(m.progress)
        assertNull(m.counter)
        assertEquals(StripCell("MO", false, WardenColors.paper, WardenColors.rule, emptyList(), emptyList(), WardenColors.ghost, " ", Color.Transparent), m.cells[0])
    }

    // ----- heatmap (HeatmapCard.tsx) -----

    @Test
    fun `grid is 7 rows by 16 weeks ending this week, window starts 15 weeks before this Monday`() {
        val m = heatmapModel(wed, emptyMap(), emptyMap(), listOf(plan), emptyList())
        assertEquals(7, m.rows.size)
        assertTrue(m.rows.all { it.size == HEATMAP_WEEKS })
        assertEquals("2026-04-06", m.rows[0][0].key)
        assertEquals("2026-07-26", m.rows[6][15].key)
        assertTrue(m.rows[2][15].isToday)
        assertTrue(m.rows[3][15].isFuture)
        assertEquals(LocalDate.of(2026, 4, 6), heatmapFrom(wed))
        assertTrue(m.isEmpty)
        assertEquals(0, m.streak)
    }

    @Test
    fun `cells use bg for one entry, fg from two, bands for several sources`() {
        val heat = mapOf("2026-07-20" to HeatmapDatum(count = 1, planId = 1), "2026-07-21" to HeatmapDatum(count = 2, planId = 1))
        val act = mapOf("2026-07-20" to listOf(ActivityDayEntry(1, 1)))
        val m = heatmapModel(wed, heat, act, listOf(plan), listOf(Activity(1, "surf", "Surfing")))
        assertEquals(listOf(planColor(1).fg, activityColor("surf").fg), m.rows[0][15].colors) // 2 entries → fg bands
        assertEquals(listOf(planColor(1).fg), m.rows[1][15].colors) // count 2 → fg
        assertEquals(emptyList<Color>(), m.rows[3][14].colors)
        assertEquals(listOf(LegendEntry("SURF", planColor(1).fg), LegendEntry("SURFING", activityColor("surf").fg)), m.legend)
        assertEquals(1, m.streak)
        assertEquals(2, m.last30)
    }

    // ----- profile form (ProfileModal.tsx) -----

    @Test
    fun `profile form validates like the RN sheet`() {
        val ok = ProfileForm("82,5", "180", "1990", Sex.Male, "75")
        assertEquals(UserProfile(82.5, 180.0, 1990, Sex.Male, 75), ok.toProfile(2026))
        assertNull(ok.copy(weight = "19").toProfile(2026))
        assertNull(ok.copy(height = "251").toProfile(2026))
        assertNull(ok.copy(birthYear = "2027").toProfile(2026))
        assertNull(ok.copy(birthYear = "1919").toProfile(2026))
        assertNull(ok.copy(sex = null).toProfile(2026))
        assertNull(ok.copy(sessionMinutes = "0").toProfile(2026))
        assertNull(ok.copy(sessionMinutes = "").toProfile(2026))
        assertEquals(ProfileForm("", "", "", null, "60"), ProfileForm.from(null))
        assertEquals(ProfileForm("80", "180", "1990", Sex.Male, "60"), ProfileForm.from(UserProfile(80.0, 180.0, 1990, Sex.Male, 60)))
    }

    // ----- vibe card -----

    @Test
    fun `puppy url comes only from a success response`() {
        assertEquals(
            "https://images.dog.ceo/breeds/hound-afghan/n02088094_1003.jpg",
            parsePuppyUrl("""{"message":"https:\/\/images.dog.ceo\/breeds\/hound-afghan\/n02088094_1003.jpg","status":"success"}"""),
        )
        assertNull(parsePuppyUrl("""{"message":"nope","status":"error"}"""))
        assertNull(parsePuppyUrl("not json"))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.home.HomeModelsTest'`
Expected: compile errors (`nextUp`, `stripModel`, …).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeModels.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import com.workoutwarden.domain.DaySources
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.currentWeekCells
import com.workoutwarden.domain.currentWeekStreak
import com.workoutwarden.domain.dayPaintBands
import com.workoutwarden.domain.dayTotalCount
import com.workoutwarden.domain.daysInLast
import com.workoutwarden.domain.planColor
import com.workoutwarden.domain.startOfWeek
import com.workoutwarden.domain.trainedAtLocalDay
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import java.time.ZoneId

// Everything the Home screen decides, as pure functions (ported from the RN Home
// components). The composables only render these models.

/** "dd.MM" of a UTC SQLite timestamp in the device zone, null when missing/unparseable.
 * (RN sliced the UTC string — at UTC+7 an evening session showed the previous day.) */
fun shortLocalDate(utc: String?, zone: ZoneId): String? {
    val day = utc?.let { trainedAtLocalDay(it, zone) } ?: return null
    return "${day.substring(8, 10)}.${day.substring(5, 7)}"
}

private fun sessionLabel(s: Session) = if (s.weekdayLabel != null) "${s.sessionName}: ${s.weekdayLabel}" else s.sessionName

/** NextSessionCard.tsx: what the NEXT UP card shows. */
sealed interface NextUp {
    data class NewWeek(val title: String, val meta: String) : NextUp

    data class Start(val title: String, val meta: String, val weekId: Long, val dayIndex: Int) : NextUp

    data object Missing : NextUp
}

fun nextUp(summary: HomeSummary): NextUp {
    val week = summary.currentWeek
    if (week == null || week.finished) {
        return if (week == null) {
            NextUp.NewWeek("Ready to start?", "Tap to start Week 1")
        } else {
            NextUp.NewWeek("Week ${week.id} done!", "Tap to start Week ${week.id + 1}")
        }
    }
    val next = summary.nextSession ?: return NextUp.Missing
    return NextUp.Start(sessionLabel(next), "Week ${week.id} • day ${next.dayIndex}/${week.sessions.size}", week.id, next.dayIndex)
}

/** ProgressCard.tsx. "Last" date only once the whole week is done, else "?". */
data class WeekProgress(val done: Int, val total: Int, val fraction: Float, val dateRange: String)

fun weekProgress(week: Week, zone: ZoneId): WeekProgress {
    val total = week.sessions.size
    val done = week.sessions.count { it.finished }
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    val first = days.firstOrNull()
    val range = if (first == null) "" else "${dm(first)} – ${if (done == total) dm(days.last()) else "?"}"
    return WeekProgress(done, total, if (total == 0) 0f else done.toFloat() / total, range)
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

// ----- week strip -----

/** One box of the THIS WEEK strip. [fill]/[rail] carry the band colours: empty for
 * scheduled cells (pure checklist), one entry = plain colour, two+ = diagonal bands. */
data class StripCell(
    val label: String,
    val isToday: Boolean,
    val background: Color,
    val border: Color,
    val fill: List<Color>,
    val rail: List<Color>,
    val labelColor: Color,
    val mark: String,
    val markColor: Color,
)

data class StripModel(val cells: List<StripCell>, val counter: String?, val progress: Float?, val accent: Color)

/** CurrentWeekStrip.tsx semantics (see CLAUDE.md "Home This Week strip"): scheduled
 * days are a checklist (✓ = that weekday's session finished, plan colour; • = open);
 * unscheduled days paint whatever was logged (plan and/or activities, bands for
 * several sources). Progress counts scheduled days only. */
fun stripModel(
    today: LocalDate,
    heat: Map<String, HeatmapDatum>,
    activityHeat: Map<String, List<ActivityDayEntry>>,
    scheduled: Set<Int>,
    completed: Set<Int>,
    activePlanId: Long?,
    slugOf: (Long) -> String?,
    sessionsDone: Int?,
    sessionsTotal: Int?,
): StripModel {
    val accent = activePlanId?.let { planColor(it).fg } ?: WardenColors.faint
    val cells = currentWeekCells(heat, today, scheduled).mapIndexed { i, cell ->
        val bands = if (cell.scheduled) emptyList() else dayPaintBands(DaySources(heat[cell.key], activityHeat[cell.key].orEmpty()), slugOf)
        val done = if (cell.scheduled) i in completed else bands.isNotEmpty()
        val c = if (cell.scheduled) planColor(activePlanId ?: -1).takeIf { done && activePlanId != null } else bands.firstOrNull()
        StripCell(
            label = cell.label,
            isToday = cell.isToday,
            background = c?.bg ?: WardenColors.paper,
            border = c?.fg ?: WardenColors.rule,
            fill = bands.map { it.bg },
            rail = bands.map { it.fg },
            labelColor = c?.fg ?: if (cell.scheduled) WardenColors.muted else WardenColors.ghost,
            mark = if (done) "✓" else if (cell.scheduled) "•" else " ",
            markColor = c?.fg ?: if (cell.scheduled) accent else Color.Transparent,
        )
    }
    val scheduledCount = scheduled.count { it in 0..6 }
    val progress = if (scheduledCount == 0) null else scheduled.count { it in completed }.toFloat() / scheduledCount
    val counter = if (sessionsTotal != null && sessionsTotal > 0) "$sessionsDone/$sessionsTotal" else null
    return StripModel(cells, counter, progress, accent)
}

// ----- heatmap -----

const val HEATMAP_WEEKS = 16

/** Empty-day tint (HeatmapCard.tsx CELL_EMPTY — local to the heatmap, like in RN). */
val HEAT_EMPTY = Color(0xFFEDEAE4)

data class HeatCell(val key: String, val isToday: Boolean, val isFuture: Boolean, val colors: List<Color>)

data class LegendEntry(val name: String, val color: Color)

data class HeatmapModel(
    val rows: List<List<HeatCell>>,
    val isEmpty: Boolean,
    val streak: Int,
    val last30: Int,
    val legend: List<LegendEntry>,
)

/** First day of the 16-week window: 15 full weeks before this Monday. */
fun heatmapFrom(today: LocalDate): LocalDate = startOfWeek(today).minusWeeks(HEATMAP_WEEKS - 1L)

/** rows[weekday][week], oldest week first. A day's colours: one per source (plan
 * first, activities by id), bg for a single entry, fg from two entries up; empty
 * list = no training (render HEAT_EMPTY). Streak/last-30 run over plan ∪ activity days. */
fun heatmapModel(
    today: LocalDate,
    heat: Map<String, HeatmapDatum>,
    activityHeat: Map<String, List<ActivityDayEntry>>,
    plans: List<Plan>,
    activities: List<Activity>,
): HeatmapModel {
    val slugOf = activities.associate { it.id to it.slug }::get
    val from = heatmapFrom(today)
    val rows = (0 until 7).map { d ->
        (0 until HEATMAP_WEEKS).map { w ->
            val date = from.plusWeeks(w.toLong()).plusDays(d.toLong())
            val key = date.toString()
            val sources = DaySources(heat[key], activityHeat[key].orEmpty())
            val bands = dayPaintBands(sources, slugOf)
            val strong = dayTotalCount(sources) >= 2
            HeatCell(key, date == today, date.isAfter(today), bands.map { if (strong) it.fg else it.bg })
        }
    }
    val isEmpty = heat.isEmpty() && activityHeat.isEmpty()
    val trained = heat.keys + activityHeat.keys
    val planIds = heat.values.map { it.planId }.toSet()
    val activityIds = activityHeat.values.flatten().map { it.activityId }.toSet()
    val legend = plans.filter { it.id in planIds }.map { LegendEntry(it.name.uppercase(), planColor(it.id).fg) } +
        activities.filter { it.id in activityIds }.map { LegendEntry(it.name.uppercase(), activityColor(it.slug).fg) }
    return HeatmapModel(
        rows = rows,
        isEmpty = isEmpty,
        streak = if (isEmpty) 0 else currentWeekStreak(trained, today),
        last30 = if (isEmpty) 0 else daysInLast(30, trained, today),
        legend = legend,
    )
}

// ----- profile form -----

/** ProfileModal.tsx state + validation (weight 20–300 kg with comma decimals, height
 * 100–250 cm, birth year 1920–this year, sex chosen, minutes > 0). */
data class ProfileForm(
    val weight: String,
    val height: String,
    val birthYear: String,
    val sex: Sex?,
    val sessionMinutes: String,
) {
    fun toProfile(currentYear: Int): UserProfile? {
        val w = weight.replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..300.0 } ?: return null
        val h = height.trim().toIntOrNull()?.takeIf { it in 100..250 } ?: return null
        val y = birthYear.trim().toIntOrNull()?.takeIf { it in 1920..currentYear } ?: return null
        val s = sex ?: return null
        val m = sessionMinutes.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        return UserProfile(w, h.toDouble(), y, s, m)
    }

    companion object {
        fun from(p: UserProfile?): ProfileForm = ProfileForm(
            weight = p?.weightKg?.let(::plain).orEmpty(),
            height = p?.heightCm?.let(::plain).orEmpty(),
            birthYear = p?.birthYear?.toString().orEmpty(),
            sex = p?.sex,
            sessionMinutes = (p?.sessionMinutes ?: 60).toString(),
        )

        private fun plain(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    }
}

// ----- vibe card -----

private val PUPPY_MESSAGE = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"")
private val PUPPY_SUCCESS = Regex("\"status\"\\s*:\\s*\"success\"")

/** dog.ceo answers {"message": "<url>", "status": "success"}; anything else → null. */
fun parsePuppyUrl(json: String): String? {
    if (!PUPPY_SUCCESS.containsMatchIn(json)) return null
    return PUPPY_MESSAGE.find(json)?.groupValues?.get(1)?.replace("\\/", "/")
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.home.HomeModelsTest'`
Expected: `BUILD SUCCESSFUL`, 12 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeModels.kt kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeModelsTest.kt
git commit -m "feat(kotlin): Home models — next up, progress, week strip, heatmap, profile form

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: HomeViewModel

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeViewModel.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeViewModelTest.kt`

**Interfaces:**
- Consumes: `AppContainer` (Task 2), Task 5 models, DAO functions.
- Produces: `data class HomeUiState(...)` (fields below); `class HomeViewModel(container: AppContainer, clock: Clock = Clock.systemDefaultZone()) : ViewModel` with `val state: StateFlow<HomeUiState>`, `val events: Flow<HomeEvent>`, `fun load()`, `fun selectPlan(planId: Long)`, `fun createNextWeek()`, `fun saveProfile(profile: UserProfile)`, `fun clearProfileError()`, `fun toggleSound()`, `fun exportBackup(open: () -> OutputStream)`, `fun importBackup(open: () -> InputStream)`, `fun clearToast()`; `sealed interface HomeEvent { data class OpenSessions(weekId: Long, dayIndex: Int); data object ProfileSaved; data object PlanSwitched }`; `const val SOUND_SETTING_KEY = "sound_enabled"`; `fun soundEnabledFromSetting(value: String?): Boolean`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.getSetting
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class HomeViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    // Wed 2026-07-22 09:00 in Bangkok (UTC+7).
    private val clock = Clock.fixed(Instant.parse("2026-07-22T02:00:00Z"), ZoneId.of("Asia/Bangkok"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(name: String = "home.db"): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `load fills the state from the database`() {
        val vm = HomeViewModel(container(), clock)
        vm.load()
        val s = vm.state.value
        assertFalse(s.loading)
        assertNull(s.error)
        assertEquals("surf", s.summary!!.activePlan.slug)
        assertEquals(3, s.plans.size)
        assertEquals(5, s.planDays.size)
        assertTrue(s.soundOn)
        assertEquals(0, s.todayKcal)
        assertEquals(java.time.LocalDate.of(2026, 7, 22), s.today)
    }

    @Test
    fun `a database without active plan heals itself`() {
        val c = container()
        c.db.execSQL("DELETE FROM settings WHERE key = 'active_plan_id'")
        val vm = HomeViewModel(c, clock)
        vm.load()
        assertNotNull(vm.state.value.summary)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `selecting a plan switches and reloads`() {
        val c = container()
        val vm = HomeViewModel(c, clock)
        vm.load()
        val strength = fetchPlans(c.db).single { it.slug == "strength" }
        vm.selectPlan(strength.id)
        assertEquals("strength", vm.state.value.summary!!.activePlan.slug)
        assertEquals(strength.id, fetchActivePlanId(c.db))
    }

    @Test
    fun `creating the next week opens its first session`() = runBlocking {
        val c = container()
        val vm = HomeViewModel(c, clock)
        vm.load()
        vm.createNextWeek()
        val event = vm.events.first()
        val week = fetchAllWeeks(c.db).single()
        assertEquals(HomeEvent.OpenSessions(week.id, 1), event)
        assertEquals(week.id, vm.state.value.summary!!.currentWeek!!.id)
    }

    @Test
    fun `a session finished early Monday in Bangkok counts for this week`() {
        val c = container()
        val weekId = createWeek(c.db, fetchActivePlanId(c.db)!!)
        // Monday's session (day 1, "Mon") finished Mon 2026-07-20 05:00 Bangkok = Sun 07-19
        // 22:00 UTC. Read in UTC it would fall into last week and the ✓ would be missing.
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-19 22:00:00' WHERE week_id = $weekId AND day_index = 1")
        val vm = HomeViewModel(c, clock)
        vm.load()
        assertEquals(setOf(0), vm.state.value.completedWeekdays)
    }

    @Test
    fun `saving a profile emits ProfileSaved, failures stay in the sheet`() = runBlocking {
        val vm = HomeViewModel(container(), clock)
        vm.load()
        vm.saveProfile(UserProfile(80.0, 180.0, 1990, Sex.Male, 60))
        assertEquals(HomeEvent.ProfileSaved, vm.events.first())
        assertEquals(80.0, vm.state.value.profile!!.weightKg, 0.0)
        assertNull(vm.state.value.profileError)
    }

    @Test
    fun `sound toggles and persists`() {
        val c = container()
        val vm = HomeViewModel(c, clock)
        vm.load()
        vm.toggleSound()
        assertFalse(vm.state.value.soundOn)
        assertEquals("0", getSetting(c.db, SOUND_SETTING_KEY))
        vm.toggleSound()
        assertEquals("1", getSetting(c.db, SOUND_SETTING_KEY))
        assertTrue(soundEnabledFromSetting(null))
        assertFalse(soundEnabledFromSetting("0"))
    }

    @Test
    fun `import replaces data and reloads, a wrong file becomes a toast`() {
        val source = container("src.db")
        createWeek(source.db, fetchActivePlanId(source.db)!!)
        val bytes = ByteArrayOutputStream().also { runBlocking { source.exportDatabase(it) } }.toByteArray()
        val vm = HomeViewModel(container("dst.db"), clock)
        vm.load()
        assertNull(vm.state.value.summary!!.currentWeek)
        vm.importBackup { ByteArrayInputStream(bytes) }
        assertNotNull(vm.state.value.summary!!.currentWeek)
        assertEquals("Database imported", vm.state.value.toast)
        vm.importBackup { ByteArrayInputStream(ByteArray(64) { 7 }) }
        assertTrue(vm.state.value.toast!!.startsWith("Import failed"))
        assertNotNull(vm.state.value.summary!!.currentWeek)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.home.HomeViewModelTest'`
Expected: compile errors (`HomeViewModel`, `HomeEvent`, `SOUND_SETTING_KEY`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeViewModel.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivities
import com.workoutwarden.data.fetchActivityHeatmapData
import com.workoutwarden.data.fetchHeatmapData
import com.workoutwarden.data.fetchHomeSummary
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.fetchProfile
import com.workoutwarden.data.fetchTodayKcal
import com.workoutwarden.data.getSetting
import com.workoutwarden.data.setActivePlanId
import com.workoutwarden.data.setSetting
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.completedScheduledWeekdays
import com.workoutwarden.domain.weekdaySetFromLabels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.Year
import com.workoutwarden.data.saveProfile as saveProfileRows

const val SOUND_SETTING_KEY = "sound_enabled"

/** The switch defaults to on: nothing stored yet means sound (sound.ts). */
fun soundEnabledFromSetting(value: String?): Boolean = value != "0"

data class HomeUiState(
    val loading: Boolean = true,
    /** Banner text: load failure or "no active plan". */
    val error: String? = null,
    val summary: HomeSummary? = null,
    val plans: List<Plan> = emptyList(),
    val heat: Map<String, HeatmapDatum> = emptyMap(),
    val planDays: List<PlanDay> = emptyList(),
    val activityHeat: Map<String, List<ActivityDayEntry>> = emptyMap(),
    val activities: List<Activity> = emptyList(),
    val profile: UserProfile? = null,
    val todayKcal: Int = 0,
    val soundOn: Boolean = true,
    val today: LocalDate,
    val zone: ZoneId,
    val scheduledWeekdays: Set<Int> = emptySet(),
    val completedWeekdays: Set<Int> = emptySet(),
    val busy: Boolean = false,
    val toast: String? = null,
    val profileError: String? = null,
) {
    val slugOf: (Long) -> String? get() = activities.associate { it.id to it.slug }::get
}

sealed interface HomeEvent {
    data class OpenSessions(val weekId: Long, val dayIndex: Int) : HomeEvent

    data object ProfileSaved : HomeEvent

    data object PlanSwitched : HomeEvent
}

private const val NO_PLAN =
    "No active plan found. The database might be missing its 'active_plan_id' setting — " +
        "try re-importing your data below, or close and re-open the app to re-seed."

class HomeViewModel(
    private val container: AppContainer,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState(today = LocalDate.now(clock), zone = clock.zone))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _events = Channel<HomeEvent>(Channel.BUFFERED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    private data class Snapshot(
        val summary: HomeSummary?,
        val plans: List<Plan>,
        val heat: Map<String, HeatmapDatum>,
        val activityHeat: Map<String, List<ActivityDayEntry>>,
        val activities: List<Activity>,
        val profile: UserProfile?,
        val todayKcal: Int,
        val planDays: List<PlanDay>,
        val soundOn: Boolean,
    )

    private fun read(today: LocalDate): Snapshot {
        val db = container.db
        val from = heatmapFrom(today).toString()
        val summary = fetchHomeSummary(db)
        return Snapshot(
            summary = summary,
            plans = fetchPlans(db),
            heat = fetchHeatmapData(db, from),
            activityHeat = fetchActivityHeatmapData(db, from),
            activities = fetchActivities(db),
            profile = fetchProfile(db),
            todayKcal = fetchTodayKcal(db, today.toString()),
            planDays = summary?.let { fetchPlanDays(db, it.activePlan.id) }.orEmpty(),
            soundOn = soundEnabledFromSetting(getSetting(db, SOUND_SETTING_KEY)),
        )
    }

    /** The one Home fetch — also the self-heal path: an imported DB missing its
     * active_plan_id or seeds gets initDB re-run once, then is read again. */
    fun load() {
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            _state.update { it.copy(loading = it.summary == null, today = today, zone = clock.zone) }
            try {
                var snap = withContext(container.io) { read(today) }
                if (snap.summary == null) {
                    container.reinitialize()
                    snap = withContext(container.io) { read(today) }
                }
                val scheduled = weekdaySetFromLabels(snap.planDays.map { it.weekdayLabel })
                val completed = completedScheduledWeekdays(snap.summary?.currentWeek?.sessions.orEmpty(), snap.planDays, today, clock.zone)
                _state.update {
                    it.copy(
                        loading = false,
                        error = if (snap.summary == null) NO_PLAN else null,
                        summary = snap.summary,
                        plans = snap.plans,
                        heat = snap.heat,
                        planDays = snap.planDays,
                        activityHeat = snap.activityHeat,
                        activities = snap.activities,
                        profile = snap.profile,
                        todayKcal = snap.todayKcal,
                        soundOn = snap.soundOn,
                        scheduledWeekdays = scheduled,
                        completedWeekdays = completed,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "Couldn't load Home: ${e.message}") }
            }
        }
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.message ?: e.javaClass.simpleName, busy = false) }
            }
        }
    }

    fun selectPlan(planId: Long) = act {
        withContext(container.io) { setActivePlanId(container.db, planId) }
        _events.send(HomeEvent.PlanSwitched)
        load()
    }

    /** Creates the next week of the active plan and opens its first session. */
    fun createNextWeek() = act {
        val planId = _state.value.summary?.activePlan?.id ?: return@act
        val summary = withContext(container.io) {
            createWeek(container.db, planId)
            fetchHomeSummary(container.db)
        }
        load()
        val week = summary?.currentWeek
        val next = summary?.nextSession
        if (week != null && next != null) _events.send(HomeEvent.OpenSessions(week.id, next.dayIndex))
    }

    /** Errors stay inside the open profile sheet ([HomeUiState.profileError]). */
    fun saveProfile(profile: UserProfile) {
        viewModelScope.launch {
            _state.update { it.copy(profileError = null) }
            try {
                withContext(container.io) { saveProfileRows(container.db, profile, Year.now(clock).value) }
                _events.send(HomeEvent.ProfileSaved)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(profileError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun clearProfileError() = _state.update { it.copy(profileError = null) }

    fun toggleSound() = act {
        val next = !_state.value.soundOn
        _state.update { it.copy(soundOn = next) }
        withContext(container.io) { setSetting(container.db, SOUND_SETTING_KEY, if (next) "1" else "0") }
    }

    fun exportBackup(open: () -> OutputStream) = act {
        _state.update { it.copy(busy = true) }
        try {
            open().use { container.exportDatabase(it) }
            _state.update { it.copy(busy = false, toast = "Database exported") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, toast = "Export failed: ${e.message}") }
        }
    }

    /** A wrong file ([ImportRejected]) and an I/O failure both end as a toast; the
     * live database is untouched in both cases. */
    fun importBackup(open: () -> InputStream) = act {
        _state.update { it.copy(busy = true) }
        try {
            container.importDatabase(open())
            _state.update { it.copy(busy = false, toast = "Database imported") }
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, toast = "Import failed: ${e.message}") }
        }
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.home.HomeViewModelTest'`
Expected: `BUILD SUCCESSFUL`, 8 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeViewModel.kt kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeViewModelTest.kt
git commit -m "feat(kotlin): HomeViewModel — one load incl. self-heal, plan switch, next week, profile, sound, backup

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: App shell — navigation, top/bottom bars, placeholders

**Files:**
- Modify: `kotlin/gradle/libs.versions.toml`, `kotlin/app/build.gradle.kts`, `kotlin/app/src/main/AndroidManifest.xml` (INTERNET permission), `kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/nav/Routes.kt`, `ui/nav/WardenApp.kt`, `ui/nav/Placeholders.kt`, `ui/components/Cards.kt`, `ui/components/Toast.kt`
- Delete: `kotlin/app/src/main/java/com/workoutwarden/ui/home/PlaceholderHome.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/nav/RoutesTest.kt`

**Interfaces:**
- Produces: `enum class Tab(val route: String, val title: String, @DrawableRes val icon: Int) { HOME, WEEKS, ACTIVITIES, SESSIONS, STATISTICS }`; `object Routes { SESSIONS_PATTERN, SESSION_DETAIL_PATTERN, fun sessions(weekId: Long? = null, dayIndex: Int? = null): String, fun sessionDetail(weekId: Long, dayIndex: Int): String, fun titleFor(route: String?): String }`; `val LocalAppContainer: ProvidableCompositionLocal<AppContainer>`; `@Composable fun WardenApp(container: AppContainer)`; components `WardenCard`, `SectionLabel`, `Pill`, `ErrorBanner`, `LoadingOverlay`, `Toast`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/nav/RoutesTest.kt`:

```kotlin
package com.workoutwarden.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutesTest {
    @Test
    fun `five tabs in the RN order with their titles`() {
        assertEquals(listOf("Home", "Weeks", "Activities", "Sessions", "Statistics"), Tab.entries.map { it.title })
    }

    @Test
    fun `sessions route carries optional week and day`() {
        assertEquals("sessions", Routes.sessions())
        assertEquals("sessions?weekId=3&dayIndex=2", Routes.sessions(3, 2))
        assertEquals("sessions?dayIndex=2", Routes.sessions(dayIndex = 2))
    }

    @Test
    fun `session detail route is week and day`() {
        assertEquals("session/7/4", Routes.sessionDetail(7, 4))
    }

    @Test
    fun `titles resolve for tabs, patterns and the detail screen`() {
        assertEquals("Home", Routes.titleFor("home"))
        assertEquals("Sessions", Routes.titleFor(Routes.SESSIONS_PATTERN))
        assertEquals("Session", Routes.titleFor(Routes.SESSION_DETAIL_PATTERN))
        assertEquals("Workout Warden", Routes.titleFor(null))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.nav.RoutesTest'`
Expected: compile errors (`Tab`, `Routes`).

- [ ] **Step 3: Dependency, permission, routes**

`libs.versions.toml`: `[versions]` add `navigation = "2.10.2"`; `[libraries]` add `androidx-navigation-compose = { module = "androidx.navigation:navigation-compose", version.ref = "navigation" }`. `app/build.gradle.kts`: `implementation(libs.androidx.navigation.compose)`.

`AndroidManifest.xml`: add before `<application`:

```xml
    <!-- Decorative dog image on Home only (VibeCard) — never on the startup path. -->
    <uses-permission android:name="android.permission.INTERNET" />
```

`kotlin/app/src/main/java/com/workoutwarden/ui/nav/Routes.kt`:

```kotlin
package com.workoutwarden.ui.nav

import androidx.annotation.DrawableRes
import com.workoutwarden.R

/** Bottom tabs, in the RN order (Routes.tsx). */
enum class Tab(val route: String, val title: String, @DrawableRes val icon: Int) {
    HOME("home", "Home", R.drawable.ic_home),
    WEEKS("weeks", "Weeks", R.drawable.ic_save_as),
    ACTIVITIES("activities", "Activities", R.drawable.ic_surfing),
    SESSIONS(Routes.SESSIONS_PATTERN, "Sessions", R.drawable.ic_fitness_center),
    STATISTICS("statistics", "Statistics", R.drawable.ic_bar_chart),
}

object Routes {
    /** Sessions tab; optional args pick the week and day page (Phase 3b). Replaces RN's
     * navigate('Sessions', {screen: <label>}) — no route name to go stale. */
    const val SESSIONS_PATTERN = "sessions?weekId={weekId}&dayIndex={dayIndex}"

    /** Any session of any plan/week (Weeks list → detail), no tab involved. */
    const val SESSION_DETAIL_PATTERN = "session/{weekId}/{dayIndex}"

    fun sessions(weekId: Long? = null, dayIndex: Int? = null): String {
        val q = listOfNotNull(weekId?.let { "weekId=$it" }, dayIndex?.let { "dayIndex=$it" })
        return if (q.isEmpty()) "sessions" else "sessions?" + q.joinToString("&")
    }

    fun sessionDetail(weekId: Long, dayIndex: Int): String = "session/$weekId/$dayIndex"

    fun titleFor(route: String?): String = when {
        route == null -> "Workout Warden"
        route == SESSION_DETAIL_PATTERN -> "Session"
        else -> Tab.entries.firstOrNull { it.route == route }?.title ?: "Workout Warden"
    }
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.nav.RoutesTest'`
Expected: `BUILD SUCCESSFUL`, 4 tests.

- [ ] **Step 5: Shared components**

`kotlin/app/src/main/java/com/workoutwarden/ui/components/Cards.kt`:

```kotlin
package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.workoutwarden.ui.theme.WardenColors

/** Paper card with a 1 dp rule border — the Tactical Logbook card. */
@Composable
fun WardenCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    gap: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/** ALL-CAPS card label (fontSize 11, letterSpacing 1.4, faint). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = WardenColors.faint) {
    Text(text = text.uppercase(), color = color, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

/** Plan tag pill — same shape on Home, Weeks and the plan switcher. */
@Composable
fun Pill(text: String, bg: Color, fg: Color, fontSize: Int = 10) {
    Box(Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text = text.uppercase(), color = fg, fontSize = fontSize.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

/** warnBg banner with a 4 dp warn left rule (Home/Weeks load errors). The two text
 * colours are the RN banner's own (#bf360c, #5d4037) — banner-local, as in RN. */
@Composable
fun ErrorBanner(title: String?, body: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, color = Color(0xFFBF360C), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Color(0xFF5D4037), fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** Modal spinner while a long DB operation runs (RN LoadingModal). */
@Composable
fun LoadingOverlay(visible: Boolean) {
    if (!visible) return
    Dialog(onDismissRequest = {}) {
        Box(Modifier.background(WardenColors.paper).padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = WardenColors.primary)
        }
    }
}

@Composable
fun FullScreenLoading() {
    Box(Modifier.fillMaxSize().background(WardenColors.cream), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = WardenColors.primary)
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/components/Toast.kt`:

```kotlin
package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.delay

/** RN Toast: ink strip with a coloured rail, auto-dismiss after 3 s, tap to close.
 * Place it inside the screen's Box at the bottom; never use it for errors of an open
 * sheet (it would sit behind the sheet). */
@Composable
fun Toast(message: String, isError: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) {
        delay(3000)
        onClose()
    }
    Row(
        modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(WardenColors.ink)
            .clickable(onClick = onClose),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(if (isError) Color(0xFFE53935) else WardenColors.secondary))
        Text(message, color = Color.White, fontSize = 13.sp, letterSpacing = 0.6.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
    }
}
```

(`#E53935` is the RN toast's error rail — toast-local.)

- [ ] **Step 6: Shell + placeholders**

`kotlin/app/src/main/java/com/workoutwarden/ui/nav/Placeholders.kt`:

```kotlin
package com.workoutwarden.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Stand-in for screens that arrive in Phase 3b. */
@Composable
fun PhasePlaceholder(title: String, detail: String) {
    Column(
        Modifier.fillMaxSize().background(WardenColors.cream).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title.uppercase(), color = WardenColors.ink, fontSize = 14.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = WardenColors.muted, fontSize = 13.sp)
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`:

```kotlin
package com.workoutwarden.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.workoutwarden.AppContainer
import com.workoutwarden.ui.home.HomeScreen
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.weeks.WeeksScreen

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }

private val INACTIVE = Color(0xFF9A9A9A) // RN tabBarInactiveTintColor

@Composable
fun WardenApp(container: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    CompositionLocalProvider(LocalAppContainer provides container) {
        Scaffold(
            containerColor = WardenColors.cream,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { TopBar(Routes.titleFor(route)) },
            bottomBar = { BottomBar(route) { tab -> nav.goToTab(tab) } },
        ) { padding ->
            NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding)) {
                composable(Tab.HOME.route) {
                    HomeScreen(
                        openWeeks = { nav.goToTab(Tab.WEEKS) },
                        openSessions = { weekId, dayIndex -> nav.navigate(Routes.sessions(weekId, dayIndex)) { launchSingleTop = true } },
                    )
                }
                composable(Tab.WEEKS.route) {
                    WeeksScreen(openSession = { weekId, dayIndex -> nav.navigate(Routes.sessionDetail(weekId, dayIndex)) })
                }
                composable(Tab.ACTIVITIES.route) { PhasePlaceholder("Activities", "Arrives in Phase 3b.") }
                composable(
                    Routes.SESSIONS_PATTERN,
                    arguments = listOf(
                        navArgument("weekId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("dayIndex") { type = NavType.IntType; defaultValue = -1 },
                    ),
                ) { e ->
                    val day = e.arguments?.getInt("dayIndex") ?: -1
                    PhasePlaceholder("Sessions", if (day > 0) "Day $day — arrives in Phase 3b." else "Arrives in Phase 3b.")
                }
                composable(Tab.STATISTICS.route) { PhasePlaceholder("Statistics", "Arrives in Phase 3b.") }
                composable(
                    Routes.SESSION_DETAIL_PATTERN,
                    arguments = listOf(navArgument("weekId") { type = NavType.LongType }, navArgument("dayIndex") { type = NavType.IntType }),
                ) { e ->
                    PhasePlaceholder("Session", "Week ${e.arguments?.getLong("weekId")} · day ${e.arguments?.getInt("dayIndex")} — arrives in Phase 3b.")
                }
            }
        }
    }
}

/** Tab switch like a bottom-nav app: keep each tab's state, one copy per tab. */
private fun NavHostController.goToTab(tab: Tab) {
    navigate(if (tab == Tab.SESSIONS) Routes.sessions() else tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TopBar(title: String) {
    Box(
        Modifier.fillMaxWidth().background(WardenColors.ink).statusBarsPadding().height(56.dp).padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
    }
}

@Composable
private fun BottomBar(route: String?, onSelect: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(WardenColors.ink).navigationBarsPadding().height(64.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (tab in Tab.entries) {
            val selected = route == tab.route
            val tint = if (selected) WardenColors.primary else INACTIVE
            Column(
                Modifier.weight(1f).clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(tab.icon), contentDescription = tab.title, tint = tint, modifier = Modifier.size(24.dp))
                Text(tab.title.uppercase(), color = tint, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
```

`MainActivity.kt` — in the `StartupState.Ready` branch replace `PlaceholderHome()` with `WardenApp((application as WardenApplication).container)` and change the import `com.workoutwarden.ui.home.PlaceholderHome` to `com.workoutwarden.ui.nav.WardenApp`. Delete `ui/home/PlaceholderHome.kt`.

`HomeScreen` and `WeeksScreen` do not exist yet — to keep this task buildable, add temporary stubs that Tasks 8 and 9 replace in full:

`kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeScreen.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.runtime.Composable
import com.workoutwarden.ui.nav.PhasePlaceholder

@Composable
fun HomeScreen(openWeeks: () -> Unit, openSessions: (weekId: Long, dayIndex: Int) -> Unit) {
    PhasePlaceholder("Home", "Task 8")
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksScreen.kt`:

```kotlin
package com.workoutwarden.ui.weeks

import androidx.compose.runtime.Composable
import com.workoutwarden.ui.nav.PhasePlaceholder

@Composable
fun WeeksScreen(openSession: (weekId: Long, dayIndex: Int) -> Unit) {
    PhasePlaceholder("Weeks", "Task 9")
}
```

- [ ] **Step 7: Build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, no `w:` warnings in the new files (unused stub parameters may warn — acceptable until Tasks 8/9 replace the stubs; note them in the ledger if they appear).

- [ ] **Step 8: Commit**

```bash
git add kotlin/gradle/libs.versions.toml kotlin/app/build.gradle.kts kotlin/app/src/main kotlin/app/src/test/java/com/workoutwarden/ui/nav/RoutesTest.kt
git rm -q kotlin/app/src/main/java/com/workoutwarden/ui/home/PlaceholderHome.kt
git commit -m "feat(kotlin): app shell — ink top bar, five bottom tabs, NavHost with session routes

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Home screen

**Files:**
- Replace: `kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeScreen.kt`
- Create: `ui/home/HomeCards.kt`, `ui/home/WeekStripCard.kt`, `ui/home/HeatmapCard.kt`, `ui/home/VibeCard.kt`, `ui/home/PlanSwitcherSheet.kt`, `ui/home/ProfileSheet.kt`, `ui/home/Quotes.kt`

**Interfaces:**
- Consumes: Task 5 models, Task 6 `HomeViewModel`, Task 7 components + `LocalAppContainer`, Task 4 icons, Phase 2 `diagonalBandsBrush`, `planColor`.
- Produces: `@Composable fun HomeScreen(openWeeks: () -> Unit, openSessions: (weekId: Long, dayIndex: Int) -> Unit)`; `val DEMOTIVATIONAL_QUOTES: List<String>`.

No automated tests (composables; every decision is in Task 5/6). TDD gate for this task = compile + the Task 10 device check.

- [ ] **Step 1: Quotes (generated once from the RN list)**

Write `.superpowers/sdd/gen-quotes.ts`:

```ts
import {writeFileSync} from 'node:fs';
import {DEMOTIVATIONAL_QUOTES} from '../../src/common/quotes';

const kstr = (s: string) => JSON.stringify(s).replace(/\$/g, '\\$');
writeFileSync(
  'kotlin/app/src/main/java/com/workoutwarden/ui/home/Quotes.kt',
  '// Copied from src/common/quotes.ts (Phase 3a). Edit here from now on.\n' +
    'package com.workoutwarden.ui.home\n\n' +
    '/** Picked at random on Home (VibeCard). */\n' +
    'val DEMOTIVATIONAL_QUOTES: List<String> = listOf(\n' +
    DEMOTIVATIONAL_QUOTES.map(q => `    ${kstr(q)},`).join('\n') +
    '\n)\n',
);
console.log(DEMOTIVATIONAL_QUOTES.length, 'quotes');
```

Run: `node_modules/.bin/tsx .superpowers/sdd/gen-quotes.ts`
Expected: `<n> quotes` (n ≈ 65) and the Kotlin file written.

- [ ] **Step 2: Cards**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeCards.kt`:

```kotlin
package com.workoutwarden.ui.home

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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Week
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import java.time.ZoneId

/** PlanCard.tsx: active plan with its colour rail; tap opens the switcher. */
@Composable
fun PlanCard(plan: Plan, onClick: () -> Unit) {
    val c = planColor(plan.id)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable(onClick = onClick)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
        Column(Modifier.padding(16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Active plan", c.bg, c.fg)
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_swap_horiz), contentDescription = "Switch plan", tint = WardenColors.primary, modifier = Modifier.size(22.dp))
            }
            Text(plan.name, color = c.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            plan.description?.let { Text(it, color = WardenColors.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** NextSessionCard.tsx. */
@Composable
fun NextUpCard(next: NextUp, onStart: (NextUp.Start) -> Unit, onNewWeek: () -> Unit) {
    val click = when (next) {
        is NextUp.Start -> Modifier.clickable { onStart(next) }
        is NextUp.NewWeek -> Modifier.clickable(onClick = onNewWeek)
        NextUp.Missing -> Modifier
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).then(click)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.primary))
        Column(Modifier.padding(16.dp).weight(1f)) {
            SectionLabel("Next up", Modifier.padding(bottom = 4.dp))
            when (next) {
                NextUp.Missing -> Text("No next session found", fontStyle = FontStyle.Italic, color = WardenColors.ink)
                is NextUp.NewWeek -> {
                    Text(next.title, color = Color(0xFF222222), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(next.meta, color = WardenColors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Icon(painterResource(R.drawable.ic_add_circle), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(28.dp))
                    }
                }
                is NextUp.Start -> {
                    Text(next.title, color = Color(0xFF222222), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(next.meta, color = WardenColors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Row(
                            Modifier.background(WardenColors.primary).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("START", color = Color.White, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                            Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/** ProgressCard.tsx: sessions-finished bar of the current week; tap opens Weeks. */
@Composable
fun ProgressCard(week: Week, zone: ZoneId, onClick: () -> Unit) {
    val p = weekProgress(week, zone)
    WardenCard(Modifier.clickable(onClick = onClick), gap = 8.dp) {
        SectionLabel("Week ${week.id}")
        Box(Modifier.fillMaxWidth().height(28.dp).background(Color(0xFFEEEEEE))) {
            Box(Modifier.fillMaxWidth(p.fraction).fillMaxHeight().background(WardenColors.primary))
            Text(
                "${p.done}/${p.total}",
                color = Color(0xFF222222),
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (p.dateRange.isNotEmpty()) Text(p.dateRange, color = WardenColors.muted, fontSize = 13.sp)
    }
}

/** Home "BURNED TODAY" line — only when something was burned today. */
@Composable
fun KcalTodayRow(kcal: Int) {
    Row(
        Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("BURNED TODAY", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("~$kcal KCAL", color = WardenColors.ink, fontSize = 13.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}
```

- [ ] **Step 3: Week strip**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/WeekStripCard.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.theme.diagonalBandsBrush

/** CurrentWeekStrip.tsx — renders a [StripModel] (all decisions live in stripModel()). */
@Composable
fun WeekStripCard(model: StripModel) {
    WardenCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("This week", Modifier.weight(1f))
            model.counter?.let { Text(it, color = WardenColors.muted, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (cell in model.cells) {
                    val fillBrush = diagonalBandsBrush(cell.fill)
                    val railBrush = diagonalBandsBrush(cell.rail)
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(cell.background)
                            .then(if (fillBrush != null) Modifier.background(fillBrush) else Modifier)
                            .border(if (cell.isToday) 1.5.dp else 1.dp, if (cell.isToday) WardenColors.ink else cell.border),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (cell.rail.isNotEmpty() || cell.mark == "✓") {
                            Box(
                                Modifier.align(Alignment.CenterStart).width(3.dp).fillMaxHeight()
                                    .background(cell.border)
                                    .then(if (railBrush != null) Modifier.background(railBrush) else Modifier),
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(cell.label, color = cell.labelColor, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                            Text(cell.mark, color = cell.markColor, fontSize = 12.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            model.progress?.let { pct ->
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.rule)) {
                    Box(Modifier.fillMaxWidth(pct).fillMaxHeight().background(model.accent))
                }
            }
        }
    }
}
```

- [ ] **Step 4: Heatmap**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/HeatmapCard.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.WEEKDAY_LABELS
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.theme.diagonalBandsBrush

private val GAP = 2.dp
private val AXIS_WIDTH = 20.dp
private val AXIS_GAP = 6.dp

/** HeatmapCard.tsx — renders a [HeatmapModel]. The cell size comes from the measured
 * inner width (BoxWithConstraints), so no chrome constant can be forgotten. The RN
 * left-to-right stagger is one shared progress clock instead of 112 animations. */
@Composable
fun HeatmapCard(model: HeatmapModel) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(model.rows.first().first().key) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(675, easing = LinearEasing))
    }
    WardenCard {
        SectionLabel("Activity")
        if (model.isEmpty) {
            Text(
                "No training logged yet — your heatmap will grow as you go.",
                color = WardenColors.muted,
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        } else {
            Row(Modifier.fillMaxWidth()) {
                Stat("Current streak", "${model.streak} ${if (model.streak == 1) "week" else "weeks"}", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(40.dp).background(WardenColors.rule))
                Stat("Last 30 days", "${model.last30} / 30", Modifier.weight(1f).padding(start = 12.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = ((maxWidth - AXIS_WIDTH - AXIS_GAP - GAP * (HEATMAP_WEEKS - 1)) / HEATMAP_WEEKS).coerceAtLeast(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(AXIS_GAP)) {
                Column(Modifier.width(AXIS_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    for (label in WEEKDAY_LABELS) {
                        Box(Modifier.size(AXIS_WIDTH, cell), contentAlignment = Alignment.CenterEnd) {
                            Text(label, color = WardenColors.faint, fontSize = 8.sp, letterSpacing = 0.5.sp)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                    model.rows.forEachIndexed { rowIdx, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                            row.forEachIndexed { weekIdx, c ->
                                val delay = weekIdx * 25f + rowIdx * 3f
                                val alpha = ((progress.value * 675f - delay) / 280f).coerceIn(0f, 1f)
                                val brush = diagonalBandsBrush(c.colors)
                                Box(
                                    Modifier
                                        .size(cell)
                                        .graphicsLayer { this.alpha = alpha }
                                        .then(
                                            when {
                                                c.isFuture -> Modifier
                                                brush != null -> Modifier.background(c.colors.first()).background(brush)
                                                else -> Modifier.background(c.colors.firstOrNull() ?: HEAT_EMPTY)
                                            },
                                        )
                                        .then(if (c.isToday) Modifier.border(1.5.dp, WardenColors.ink) else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (model.legend.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                for (e in model.legend) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(12.dp).background(e.color))
                        Text(e.name, color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
        Text(value, color = WardenColors.ink, fontSize = 22.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Bold)
    }
}
```

(`FlowRow` may need `@OptIn(ExperimentalLayoutApi::class)` on older foundation versions; add the opt-in only if the compiler asks for it.)

- [ ] **Step 5: Vibe card (decorative network image)**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/VibeCard.kt`:

```kotlin
package com.workoutwarden.ui.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private const val PUPPY_TIMEOUT_MS = 5000

/** Purely decorative: fetched here, where it renders (never on the startup path), bounded
 * by a 5 s connect + read timeout; offline/slow/failing = the flat card. */
private fun fetchPuppy(): ImageBitmap? = runCatching {
    fun get(url: String): ByteArray = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = PUPPY_TIMEOUT_MS
        readTimeout = PUPPY_TIMEOUT_MS
        try {
            inputStream.use { it.readBytes() }
        } finally {
            disconnect()
        }
    }
    val url = parsePuppyUrl(String(get("https://dog.ceo/api/breeds/image/random"))) ?: return null
    val bytes = get(url)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

@Composable
fun VibeCard() {
    val quote = remember { DEMOTIVATIONAL_QUOTES.random() }
    var puppy by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) { puppy = withContext(Dispatchers.IO) { fetchPuppy() } }
    Box(Modifier.fillMaxWidth().height(220.dp).background(WardenColors.ink), contentAlignment = Alignment.BottomStart) {
        puppy?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("TODAY'S VIBE", color = Color(0xFFFFB060), fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text("“$quote”", color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontStyle = FontStyle.Italic)
        }
    }
}
```

(`#FFB060` is the RN vibe label colour — card-local.)

- [ ] **Step 6: Sheets**

`kotlin/app/src/main/java/com/workoutwarden/ui/home/PlanSwitcherSheet.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Plan
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.theme.WardenColors

/** PlanSwitcherModal.tsx as a full-height sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanSwitcherSheet(plans: List<Plan>, activePlanId: Long?, onSelect: (Long) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.paper,
        dragHandle = null,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Switch Plan", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = WardenColors.ink, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = WardenColors.muted, modifier = Modifier.size(24.dp).clickable(onClick = onClose))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in plans) {
                val active = p.id == activePlanId
                val c = planColor(p.id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(if (active) Color(0xFFFFF8EE) else WardenColors.cream)
                        .then(if (active) Modifier.border(1.dp, WardenColors.primary) else Modifier)
                        .clickable { if (active) onClose() else onSelect(p.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
                    Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(p.name, c.bg, c.fg, fontSize = 11)
                        p.description?.let { Text(it, color = WardenColors.muted, fontSize = 13.sp) }
                    }
                    if (active) {
                        Icon(painterResource(R.drawable.ic_check_circle), contentDescription = "Active", tint = WardenColors.primary, modifier = Modifier.padding(end = 12.dp).size(24.dp))
                    }
                }
            }
            if (plans.size == 1) {
                Text("Only one plan installed.", fontSize = 12.sp, color = WardenColors.faint, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        }
    }
}
```

(`#FFF8EE` = RN active-row tint, sheet-local. The RN hint "Edit src/seeds/plans/ to add more" pointed at the TS sources — dropped.)

`kotlin/app/src/main/java/com/workoutwarden/ui/home/ProfileSheet.kt`:

```kotlin
package com.workoutwarden.ui.home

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.theme.WardenColors
import java.time.Year

private val SESSION_CHIPS = listOf(45, 60, 75, 90)

/** ProfileModal.tsx. The parent owns visibility and [error]; the sheet seeds its form
 * from [initial] each time it opens. Errors render here, inside the sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSheet(initial: UserProfile?, error: String?, onSave: (UserProfile) -> Unit, onClose: () -> Unit, onClearError: () -> Unit) {
    // remember, not rememberSaveable: ProfileForm isn't Bundle-saveable. Rotation keeps
    // the sheet open (parent's saveable flag) but re-seeds the form from [initial].
    var form by remember(initial) { mutableStateOf(ProfileForm.from(initial)) }
    val profile = form.toProfile(Year.now().value)
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("PROFILE", fontSize = 13.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "Drives the ~kcal approximation (MET × BMR). Saving fills in estimates for past entries that have none.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = WardenColors.muted,
            )
            FieldLabel("Weight (kg)")
            NumField(form.weight, "Weight in kilograms", decimal = true) { form = form.copy(weight = it) }
            FieldLabel("Height (cm)")
            NumField(form.height, "Height in centimeters") { form = form.copy(height = it) }
            FieldLabel("Birth year")
            NumField(form.birthYear, "Birth year") { form = form.copy(birthYear = it) }
            FieldLabel("Sex")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("MALE", form.sex == Sex.Male) { form = form.copy(sex = Sex.Male) }
                Chip("FEMALE", form.sex == Sex.Female) { form = form.copy(sex = Sex.Female) }
            }
            FieldLabel("Workout duration (min) — flat estimate per plan session")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in SESSION_CHIPS) Chip(m.toString(), form.sessionMinutes == m.toString()) { form = form.copy(sessionMinutes = m.toString()) }
                NumField(form.sessionMinutes, "Workout duration in minutes") { form = form.copy(sessionMinutes = it) }
            }
            if (error != null) {
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg).clickable(onClick = onClearError)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
                    Text(error, color = WardenColors.warn, fontSize = 12.sp, letterSpacing = 0.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                }
            }
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Save", onClick = { profile?.let(onSave) }, enabled = profile != null, modifier = Modifier.fillMaxWidth())
                TacticalButton("Cancel", onClick = onClose, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = WardenColors.faint, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (selected) WardenColors.primary else WardenColors.paper)
            .border(1.dp, if (selected) WardenColors.primary else WardenColors.rule)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else WardenColors.muted)
    }
}

/** Numeric field: no clipping (the RN Android TextInput quirk doesn't exist in Compose). */
@Composable
private fun NumField(value: String, description: String, decimal: Boolean = false, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 15.sp),
        modifier = Modifier
            .semantics { contentDescription = description }
            .widthIn(min = 64.dp)
            .height(40.dp)
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { inner() } },
    )
}
```

- [ ] **Step 7: Home screen**

Replace `kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeScreen.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

@Composable
fun HomeScreen(openWeeks: () -> Unit, openSessions: (weekId: Long, dayIndex: Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var switcherOpen by rememberSaveable { mutableStateOf(false) }
    var profileOpen by rememberSaveable { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver

    // Reload whenever Home enters composition (tab re-selected) — RN useFocusEffect.
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is HomeEvent.OpenSessions -> openSessions(e.weekId, e.dayIndex)
                HomeEvent.ProfileSaved -> profileOpen = false
                HomeEvent.PlanSwitched -> switcherOpen = false
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportBackup { requireNotNull(resolver.openOutputStream(uri)) { "Cannot write $uri" } }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup { requireNotNull(resolver.openInputStream(uri)) { "Cannot read $uri" } }
    }

    if (s.loading) {
        FullScreenLoading()
        return
    }
    Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                s.error?.let { ErrorBanner("Something went wrong", it) }
                s.summary?.let { summary ->
                    PlanCard(summary.activePlan) { switcherOpen = true }
                    NextUpCard(nextUp(summary), onStart = { openSessions(it.weekId, it.dayIndex) }, onNewWeek = vm::createNextWeek)
                    summary.currentWeek?.let { ProgressCard(it, s.zone, openWeeks) }
                    if (s.todayKcal > 0) KcalTodayRow(s.todayKcal)
                    WeekStripCard(
                        stripModel(
                            today = s.today,
                            heat = s.heat,
                            activityHeat = s.activityHeat,
                            scheduled = s.scheduledWeekdays,
                            completed = s.completedWeekdays,
                            activePlanId = summary.activePlan.id,
                            slugOf = s.slugOf,
                            sessionsDone = summary.currentWeek?.sessions?.count { it.finished },
                            sessionsTotal = summary.currentWeek?.sessions?.size,
                        ),
                    )
                    HeatmapCard(heatmapModel(s.today, s.heat, s.activityHeat, s.plans, s.activities))
                }
                VibeCard()
            }
            DataSection(
                busy = s.busy,
                soundOn = s.soundOn,
                onExport = { exportLauncher.launch("warden-exported.db") },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onProfile = { profileOpen = true },
                onToggleSound = vm::toggleSound,
            )
        }
        s.toast?.let {
            Toast(it, isError = it.startsWith("Import failed") || it.startsWith("Export failed"), onClose = vm::clearToast, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
    if (switcherOpen) PlanSwitcherSheet(s.plans, s.summary?.activePlan?.id, onSelect = vm::selectPlan, onClose = { switcherOpen = false })
    if (profileOpen) {
        ProfileSheet(
            initial = s.profile,
            error = s.profileError,
            onSave = vm::saveProfile,
            onClose = {
                profileOpen = false
                vm.clearProfileError()
            },
            onClearError = vm::clearProfileError,
        )
    }
    LoadingOverlay(s.busy)
}

@Composable
private fun DataSection(busy: Boolean, soundOn: Boolean, onExport: () -> Unit, onImport: () -> Unit, onProfile: () -> Unit, onToggleSound: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(WardenColors.cream)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DATA MANAGEMENT", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Export", onClick = onExport, variant = TacticalVariant.Dark, icon = R.drawable.ic_file_upload, enabled = !busy, loading = busy, modifier = Modifier.weight(1f))
                TacticalButton("Import", onClick = onImport, icon = R.drawable.ic_file_download, enabled = !busy, modifier = Modifier.weight(1f))
                TacticalButton("Profile", onClick = onProfile, variant = TacticalVariant.Outline, icon = R.drawable.ic_person, enabled = !busy, modifier = Modifier.weight(1f))
            }
            TacticalButton(
                if (soundOn) "Sound: On" else "Sound: Off",
                onClick = onToggleSound,
                variant = if (soundOn) TacticalVariant.Dark else TacticalVariant.Outline,
                icon = if (soundOn) R.drawable.ic_volume_up else R.drawable.ic_volume_off,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
```

- [ ] **Step 8: Build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`. Fix compile issues against the real Compose API (e.g. an import that is a scope member) by the smallest change and ledger each as a ruling.

- [ ] **Step 9: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/home
git commit -m "feat(kotlin): Home screen — plan, next up, progress, week strip, heatmap, vibe, sheets, data section

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Weeks screen

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksModels.kt`, `ui/weeks/WeeksViewModel.kt`
- Replace: `kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksScreen.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/weeks/WeeksModelsTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/ui/weeks/WeeksViewModelTest.kt`

**Interfaces:**
- Consumes: `shortLocalDate` (Task 5), `AppContainer` (Task 2), Task 7 components, DAO functions.
- Produces: `data class MonthSection(title: String, weeks: List<Week>)`; `fun groupWeeksByMonth(weeks: List<Week>, zone: ZoneId): List<MonthSection>`; `data class WeekCardModel(dateRange: String, done: Int, total: Int, fraction: Float)`; `fun weekCardModel(week: Week, zone: ZoneId): WeekCardModel`; `fun currentWeekId(weeks: List<Week>): Long?`; `class WeeksViewModel(container: AppContainer, clock: Clock = Clock.systemDefaultZone())` with `state: StateFlow<WeeksUiState>`, `load()`, `addWeek()`, `deleteWeek(id: Long)`, `refresh()`, `clearToast()`.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/ui/weeks/WeeksModelsTest.kt`:

```kotlin
package com.workoutwarden.ui.weeks

import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class WeeksModelsTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok")

    private fun s(id: Long, finished: Boolean, trainedAt: String?) = Session(id, 1, id.toInt(), null, "S", trainedAt, finished, null, null, emptyList())

    private fun w(id: Long, createdAt: String?, finished: Boolean = false, vararg sessions: Session) = Week(id, 1, "Surf", createdAt, finished, sessions.toList())

    @Test
    fun `weeks group by the month of their first training, else creation, newest first kept`() {
        val weeks = listOf(
            w(3, "2026-08-01 10:00:00", false, s(1, true, "2026-08-02 12:00:00")),
            w(2, "2026-07-20 10:00:00", true, s(2, true, "2026-07-31 18:30:00")), // Bangkok: Aug 1st
            w(1, "2026-07-01 10:00:00"),
        )
        assertEquals(listOf("AUGUST 2026" to listOf(3L, 2L), "JULY 2026" to listOf(1L)), groupWeeksByMonth(weeks, bangkok).map { it.title to it.weeks.map { w -> w.id } })
        assertEquals(listOf("AUGUST 2026" to listOf(3L), "JULY 2026" to listOf(2L, 1L)), groupWeeksByMonth(weeks, utc).map { it.title to it.weeks.map { w -> w.id } })
    }

    @Test
    fun `legacy weeks without any date land in an undated section instead of crashing`() {
        assertEquals(listOf("UNDATED"), groupWeeksByMonth(listOf(w(1, null), w(2, "garbage")), utc).map { it.title })
    }

    @Test
    fun `card shows trained range or creation date and progress`() {
        val wk = w(5, "2026-07-20 01:00:00", false, s(1, true, "2026-07-21 12:00:00"), s(2, true, "2026-07-22 18:30:00"), s(3, false, null))
        assertEquals(WeekCardModel("21.07 – 23.07", 2, 3, 2 / 3f), weekCardModel(wk, bangkok))
        assertEquals("created 20.07", weekCardModel(w(6, "2026-07-20 01:00:00"), utc).dateRange)
        assertEquals("", weekCardModel(w(7, null), utc).dateRange)
    }

    @Test
    fun `the current week is the newest unfinished one`() {
        assertEquals(2L, currentWeekId(listOf(w(3, "x", true), w(2, "x"), w(1, "x"))))
        assertNull(currentWeekId(listOf(w(1, "x", true))))
    }
}
```

`kotlin/app/src/test/java/com/workoutwarden/ui/weeks/WeeksViewModelTest.kt`:

```kotlin
package com.workoutwarden.ui.weeks

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.fetchAllWeeks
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
class WeeksViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("weeks.db").delete()
        return AppContainer(WardenDb(ctx, "weeks.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `starts empty, adding a week shows it with a toast`() {
        val c = container()
        val vm = WeeksViewModel(c)
        vm.load()
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.sections.isEmpty())
        vm.addWeek()
        assertEquals(1, vm.state.value.sections.single().weeks.size)
        assertEquals("Added new week", vm.state.value.toast)
        assertEquals(fetchAllWeeks(c.db).single().id, vm.state.value.currentWeekId)
    }

    @Test
    fun `deleting a week removes it`() {
        val c = container()
        val vm = WeeksViewModel(c)
        vm.load()
        vm.addWeek()
        vm.addWeek()
        val newest = fetchAllWeeks(c.db).first().id
        vm.deleteWeek(newest)
        assertEquals(1, fetchAllWeeks(c.db).size)
        assertTrue(vm.state.value.sections.flatMap { it.weeks }.none { it.id == newest })
    }
}
```

- [ ] **Step 2: Run to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.weeks.*'`
Expected: compile errors (`groupWeeksByMonth`, `WeeksViewModel`).

- [ ] **Step 3: Implement models + ViewModel**

`kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksModels.kt`:

```kotlin
package com.workoutwarden.ui.weeks

import com.workoutwarden.data.Week
import com.workoutwarden.domain.trainedAtLocalDay
import com.workoutwarden.ui.home.shortLocalDate
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class MonthSection(val title: String, val weeks: List<Week>)

/** Weeks.tsx monthKey: the month of the first trained session (local day), else of the
 * row's creation; legacy rows without any parseable date go to "UNDATED" instead of
 * crashing. Input order (newest first) is kept inside and across sections. */
fun groupWeeksByMonth(weeks: List<Week>, zone: ZoneId): List<MonthSection> {
    val map = LinkedHashMap<String, MutableList<Week>>()
    for (w in weeks) {
        val firstTrained = w.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.minOrNull()
        val day = firstTrained ?: w.createdAt?.let { trainedAtLocalDay(it, zone) }
        val key = day?.let {
            val d = LocalDate.parse(it)
            "${d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).uppercase(Locale.ROOT)} ${d.year}"
        } ?: "UNDATED"
        map.getOrPut(key) { mutableListOf() } += w
    }
    return map.map { (title, list) -> MonthSection(title, list) }
}

data class WeekCardModel(val dateRange: String, val done: Int, val total: Int, val fraction: Float)

/** WeekStrip.tsx header: trained range, else "created dd.MM". */
fun weekCardModel(week: Week, zone: ZoneId): WeekCardModel {
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    val range = if (days.isNotEmpty()) {
        "${dm(days.first())} – ${dm(days.last())}"
    } else {
        shortLocalDate(week.createdAt, zone)?.let { "created $it" } ?: ""
    }
    val total = week.sessions.size
    val done = week.sessions.count { it.finished }
    return WeekCardModel(range, done, total, if (total == 0) 0f else done.toFloat() / total)
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

/** The youngest open week is the "current" anchor (weeks arrive newest first). */
fun currentWeekId(weeks: List<Week>): Long? = weeks.firstOrNull { !it.finished }?.id
```

`kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksViewModel.kt`:

```kotlin
package com.workoutwarden.ui.weeks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.ZoneId
import com.workoutwarden.data.deleteWeek as deleteWeekRows

data class WeeksUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val activePlanId: Long? = null,
    val sections: List<MonthSection> = emptyList(),
    val currentWeekId: Long? = null,
    val updating: Boolean = false,
    val refreshing: Boolean = false,
    val toast: String? = null,
    val toastIsError: Boolean = false,
    val zone: ZoneId,
)

class WeeksViewModel(
    private val container: AppContainer,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val _state = MutableStateFlow(WeeksUiState(zone = clock.zone))
    val state: StateFlow<WeeksUiState> = _state.asStateFlow()

    private suspend fun reloadWeeks() {
        val (planId, weeks) = withContext(container.io) { fetchActivePlanId(container.db) to fetchAllWeeks(container.db) }
        _state.update {
            it.copy(
                activePlanId = planId,
                sections = groupWeeksByMonth(weeks, clock.zone),
                currentWeekId = currentWeekId(weeks),
            )
        }
    }

    /** Runs a user action; a failure becomes an error toast and clears the spinners. */
    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                _state.update { it.copy(toast = msg, toastIsError = true, updating = false, refreshing = false) }
            }
        }
    }

    /** Called on every (re)entry of the tab; the spinner only shows on the first load. */
    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.sections.isEmpty() && it.activePlanId == null) }
            try {
                reloadWeeks()
                _state.update { it.copy(loading = false, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun refresh() = act {
        _state.update { it.copy(refreshing = true) }
        reloadWeeks()
        _state.update { it.copy(refreshing = false) }
    }

    fun addWeek() = act {
        val planId = _state.value.activePlanId ?: return@act
        _state.update { it.copy(updating = true) }
        withContext(container.io) { createWeek(container.db, planId) }
        reloadWeeks()
        _state.update { it.copy(updating = false, toast = "Added new week", toastIsError = false) }
    }

    fun deleteWeek(id: Long) = act {
        withContext(container.io) { deleteWeekRows(container.db, id) }
        reloadWeeks()
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
```

- [ ] **Step 4: Run to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.weeks.*'`
Expected: `BUILD SUCCESSFUL`; WeeksModelsTest 4, WeeksViewModelTest 2.

- [ ] **Step 5: Weeks screen**

Replace `kotlin/app/src/main/java/com/workoutwarden/ui/weeks/WeeksScreen.kt`:

```kotlin
@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.workoutwarden.ui.weeks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.Week
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.home.shortLocalDate
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import java.time.ZoneId

@Composable
fun WeeksScreen(openSession: (weekId: Long, dayIndex: Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: WeeksViewModel = viewModel { WeeksViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { vm.load() }

    when {
        s.loading -> FullScreenLoading()
        s.loadError != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load weeks", s.loadError!!) }
        else -> Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
            if (s.sections.isEmpty()) {
                EmptyState(onAddWeek = vm::addWeek, enabled = s.activePlanId != null, submitting = s.updating)
            } else {
                PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh) {
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (section in s.sections) {
                            stickyHeader(key = "h-${section.title}") {
                                Text(
                                    section.title,
                                    color = WardenColors.faint,
                                    fontSize = 11.sp,
                                    letterSpacing = 2.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.fillMaxWidth().background(WardenColors.cream).padding(vertical = 8.dp),
                                )
                            }
                            items(section.weeks, key = { it.id }) { week ->
                                WeekCard(week, s.zone, isCurrent = week.id == s.currentWeekId, onOpenSession = { day -> openSession(week.id, day) }, onDelete = { confirmDelete = week.id })
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(56.dp)
                        .alpha(if (s.updating || s.activePlanId == null) 0.45f else 1f)
                        .background(WardenColors.primary, CircleShape)
                        .clickable(enabled = !s.updating && s.activePlanId != null, onClick = vm::addWeek),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Add new week", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            s.toast?.let { Toast(it, s.toastIsError, vm::clearToast, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp)) }
        }
    }
    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete Week") },
            text = { Text("Delete Week $id? Logged sets will be lost.") },
            confirmButton = { TextButton(onClick = { vm.deleteWeek(id); confirmDelete = null }) { Text("Delete", color = WardenColors.warn) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
    LoadingOverlay(s.updating)
}

/** WeekStrip.tsx: header (rail, WEEK n, plan pill, CURRENT tag, range, progress), tap
 * expands the session list; each session opens the detail route; DELETE WEEK at the end. */
@Composable
private fun WeekCard(week: Week, zone: ZoneId, isCurrent: Boolean, onOpenSession: (Int) -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable(week.id) { mutableStateOf(false) }
    val c = planColor(week.planId)
    val m = weekCardModel(week, zone)
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (week.finished) Color(0xFFF6FAF6) else WardenColors.paper)
            .border(1.dp, if (week.finished) Color(0xFFD8E5D8) else WardenColors.rule),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable { open = !open }) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
            Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("WEEK ${week.id}", fontSize = 13.sp, color = WardenColors.ink, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                    Pill(week.planName, c.bg, c.fg)
                    Spacer(Modifier.weight(1f))
                    if (isCurrent) {
                        Text("CURRENT", color = Color.White, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(WardenColors.primary).padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(m.dateRange, fontSize = 12.sp, color = WardenColors.muted, modifier = Modifier.weight(1f))
                    Text("${m.done}/${m.total}", fontSize = 12.sp, color = WardenColors.muted, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFFEEEEEE))) {
                    Box(Modifier.fillMaxWidth(m.fraction).fillMaxHeight().background(if (week.finished) WardenColors.secondary else c.fg))
                }
            }
            Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more), contentDescription = null, tint = WardenColors.faint, modifier = Modifier.size(22.dp))
            }
        }
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                if (week.sessions.isEmpty()) {
                    Text("No sessions in this week.", color = WardenColors.muted, fontStyle = FontStyle.Italic, modifier = Modifier.padding(12.dp))
                }
                for (session in week.sessions) {
                    Row(
                        Modifier.fillMaxWidth().alpha(if (session.finished) 0.7f else 1f).clickable { onOpenSession(session.dayIndex) }.padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painterResource(if (session.finished) R.drawable.ic_check_circle else R.drawable.ic_radio_button_unchecked),
                            contentDescription = null,
                            tint = if (session.finished) WardenColors.secondary else WardenColors.faint,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(session.sessionName, fontSize = 14.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
                            session.weekdayLabel?.let { Text(it, fontSize = 11.sp, color = WardenColors.faint, letterSpacing = 0.5.sp) }
                        }
                        shortLocalDate(session.trainedAt, zone)?.let { Text(it, fontSize = 12.sp, color = WardenColors.muted) }
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = WardenColors.faint, modifier = Modifier.size(20.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onDelete).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_delete_outline), contentDescription = null, tint = WardenColors.muted, modifier = Modifier.size(16.dp))
                    Text("DELETE WEEK", fontSize = 10.sp, color = WardenColors.muted, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onAddWeek: () -> Unit, enabled: Boolean, submitting: Boolean) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp).background(WardenColors.warnBg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_calendar_today), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(32.dp))
            }
            Text("NO WEEKS YET", fontSize = 14.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "A week bundles the sessions of your active plan. Start your first one to begin logging sets, reps and weight.",
                fontSize = 13.sp,
                color = WardenColors.muted,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            TacticalButton("Start Your First Week", onClick = onAddWeek, icon = R.drawable.ic_play_arrow, enabled = enabled, loading = submitting, modifier = Modifier.fillMaxWidth())
        }
    }
}
```

(`#F6FAF6`/`#D8E5D8` = RN finished-week tints, card-local.)

- [ ] **Step 6: Build + tests**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`, all tests green.

- [ ] **Step 7: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui/weeks kotlin/app/src/test/java/com/workoutwarden/ui/weeks
git commit -m "feat(kotlin): Weeks screen — month sections, expandable week cards, add/delete, pull to refresh

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Device check + docs

**Files:**
- Modify: `kotlin/app/build.gradle.kts` (versionName `3.0.0-dev.3`), `CLAUDE.md`, the spec

- [ ] **Step 1: Install over the Phase 1 copy of the real data**

The `.kt` app on the phone still holds the copy of the real DB from Phase 1 (Task 10). Bump `versionName = "3.0.0-dev.3"`, then:

```bash
kotlin/gradlew -p kotlin :app:assembleDebug
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/debug/app-debug.apk </dev/null
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden.kt </dev/null | grep versionName
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell am start -W -n com.workoutwarden.kt/com.workoutwarden.MainActivity </dev/null
```

Expected: `versionName=3.0.0-dev.3`; Home opens on the real data.

- [ ] **Step 2: Screenshots for the record** — capture Home (top + scrolled to heatmap) and Weeks (one card expanded) with `adb exec-out screencap -p`, look at them (Read tool), compare against the RN app on the same phone (`com.workoutwarden`): same cards/texts/colours, week strip ✓ marks plausible for today, heatmap shows the history, legend names plans + activities.

- [ ] **Step 3: Journal mode on the device** — `run-as com.workoutwarden.kt ls databases` shows **no** `warden.db-wal` while the app is running.

- [ ] **Step 4: User checks (non-blocking, report in the final message)** — tap during the splash does nothing; plan switch; Start → Sessions placeholder shows the day; Weeks: expand, open a session (placeholder), delete confirm dialog (Cancel); Export (save to Downloads via the system dialog) + Import of that file; Profile sheet save; Sound toggle; rotate the phone on Home.

- [ ] **Step 5: Docs** — append to the "Kotlin rewrite (in progress)" section of `CLAUDE.md`:

```markdown
- UI pattern: `ui/<screen>/<Screen>Models.kt` holds every decision as pure, JUnit-tested functions; `<Screen>ViewModel` (Robolectric-tested on a real DB, `io` = test dispatcher, fixed `Clock`) loads and acts; composables only render. `AppContainer.db` is a getter — never cache the connection (backup import closes and reopens it). Icons are generated vector drawables (`python3 kotlin/scripts/fetch-icons.py`), not `material-icons-extended`.
- Backup = raw SQLite file via SAF (`CreateDocument`/`OpenDocument`); `WardenDb` disables WAL so the file is always complete; import validates into `warden.db.import-tmp` and swaps by rename — a wrong file never touches the live DB.
```

In the spec's "Carry-overs" list, delete these four bullets — "**Phase 3 (from the Phase 1 review):**" (WAL/`created_at`), "**Before/in Phase 3:**" (M3 roles, FullSplash, TacticalButton, status bar), "**Phase 3 (from Phase 2):**" (`slugOf`, heatmap fill) and "**Phase 3 (from the Phase 2 review):**" (`today`) — and add in their place:

```markdown
- **Phase 3a:** done (2026-10-03) — WAL disabled + SAF raw-file backup with validated, rename-swapped import; nullable `created_at`, NULL `DATE()` rows skipped; every M3 role on Warden tokens (reflection test); FullSplash swallows input/semantics; TacticalButton icon + loading description; ink system bars; Home/Weeks take `today` and `zone` from one injected `Clock`; `slugOf` built from `fetchActivities`.
- **Phase 3b:** Activities/Statistics heat views reuse `dayPaintBands(…, slugOf)` the same way (`HomeUiState.slugOf`); Sessions consumes `Routes.SESSIONS_PATTERN` args (`weekId`, `dayIndex`, `-1` = newest week of the active plan / first open day) and `Routes.SESSION_DETAIL_PATTERN` replaces the placeholders in `ui/nav/WardenApp.kt`.
```

- [ ] **Step 6: Full suite + commit**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` and `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'`
Expected: both green.

```bash
git add kotlin/app/build.gradle.kts CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md
git commit -m "docs: Phase 3a notes; version 3.0.0-dev.3

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
