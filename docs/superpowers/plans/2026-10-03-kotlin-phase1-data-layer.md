# Kotlin Rewrite — Phase 1: Data Layer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Kotlin app opens the existing `warden.db` (or creates a fresh one), runs schema + seeds exactly like the RN app (plus `distance_km`, Running, Climbing), and exposes every DB function the RN screens use — proven by ported tests and by running against a copy of the real device DB.

**Architecture:** `data/` holds `WardenDb` (`SQLiteOpenHelper`, FKs on), the DDL, `initDB`/`seedDB` and the DB functions as top-level functions with `db: SQLiteDatabase` as the first parameter (1:1 SQL ports from `src/common/databaseService.ts`). `domain/` holds pure logic (calories, notes). `seeds/` holds the seed data — generated once from the TS seeds by a script, guarded by a parity test until the cutover. `AppContainer.initialize()` runs `initDB` single-flight on `Dispatchers.IO`.

**Tech Stack:** Kotlin 2.4.20, Android `SQLiteOpenHelper`/`SQLiteDatabase`, JUnit 4, Robolectric 4.17 (native SQLite 3.44, `sdk=35`), kotlinx-coroutines 1.11.0, `tsx` (already in `node_modules`) for the one-shot seed generator.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` (sections "Data model", "Architecture", "Tests and verification", "Carry-overs from the Phase 0 review").

## Global Constraints

- Everything in `kotlin/`; RN code (`src/`, `android/`, `__tests__/`) stays **unchanged**. Exceptions: root `.gitignore`, `CLAUDE.md`, the spec.
- Gradle from the repo root: `kotlin/gradlew -p kotlin <task>`; the full test command is `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`.
- Robolectric runs with `sdk=35` (`kotlin/app/src/test/resources/robolectric.properties`): SDK 36 sandboxes need Java 21, the machine has Java 17 (verified 2026-10-03). Every test that touches `SQLiteDatabase`/`org.json` is `@RunWith(AndroidJUnit4::class)`; pure tests are plain JUnit.
- SQL is ported **verbatim** from `src/common/databaseService.ts` (same statements, same column aliases, same ordering) — deviations only where this plan says so explicitly.
- IDs are `Long`; `BOOLEAN` columns are mapped to `Boolean`; nullable columns to nullable Kotlin types; dates stay `String` exactly as SQLite returns them.
- Schema stays v2 + additive `activity_sessions.distance_km REAL` (CREATE DDL **and** idempotent `ALTER`).
- Activities: `surf`/"Surfing", `altinha`/"Altinha", `run`/"Running", `climb`/"Climbing" (in this order). MET: surf 4.0, altinha 5.0, run 8.0, climb 7.5. `SEED_REVISION` stays **3** (no prescription changes).
- `slugify` is **not** ported (only `scripts/import-legacy.ts` uses it, which the spec drops).
- Never install a `-Pcutover` build. The device step in Task 10 uses the debug app `com.workoutwarden.kt` only; RN app `com.workoutwarden` is read-only for us (export via its own UI).
- Phone: `~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW`; always `</dev/null` on adb in loops.
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model). In an EnterWorktree session call `/usr/bin/git` (the rtk-rewritten `git` is refused there).

## Review Focus

1. **The real device DB** gets its templates rewritten, user rows changed or existing activity IDs shifted by `initDB` → pinned in Task 10 (compatibility test against a fresh export + on-device run of the `.kt` app on a copy).
2. **A crash mid-seed** leaves a half-seeded DB (e.g. exercises upserted, plans missing) → pinned in Task 5 (`initDB` is one transaction; a `CHECK` violation mid-seed leaves the tables empty).
3. **Numbers written to `settings` by Kotlin** come back as `"80.0"` → still parseable, but noisy and diverging from RN's `"80"` → pinned in Task 4 (stored string is `"80"` / `"82.5"`).
4. **Two `initialize()` calls racing** (activity recreated during the splash) run `seedDB` twice concurrently → pinned in Task 9 (single-flight test).
5. **`finishSession` on an unknown/deleted session** reports `weekFinished = true` (RN bug: 0 total == 0 done) and would fire the week finale → pinned in Task 6 (returns `false`).

---

## File Structure

```
kotlin/
  scripts/gen-seeds.ts                    # one-shot: src/seeds → Kotlin seeds + parity fixture (deleted in Phase 6)
  app/build.gradle.kts                    # + robolectric, androidx.test, coroutines
  gradle/libs.versions.toml
  app/src/main/java/com/workoutwarden/
    AppContainer.kt                       # single-flight initialize() on IO
    WardenApplication.kt                  # wires WardenDb into AppContainer
    data/
      WardenDb.kt                         # SQLiteOpenHelper, FKs on, no-op onCreate
      Schema.kt                           # DDL (v2 + distance_km), applySchema()
      Sql.kt                              # typed bind/insert/exec/query + cursor getters + inTransaction
      Rows.kt                             # row types + Opt (partial-update marker)
      Seeding.kt                          # initDB(), seedDB()
      SettingsDao.kt                      # settings, profile (+ backfill)
      ActivitiesDao.kt                    # activity catalogue + activity_sessions
      PlansDao.kt                         # plans, plan_days, weeks, sessions, sets
      StatsDao.kt                         # heatmap, stats, kcal aggregates, home summary
    domain/
      UserProfile.kt                      # UserProfile, Sex
      Calories.kt                         # BMR/MET estimate, MET table, formatKcal
      ActivityLog.kt                      # notes list + rating helpers, legacy-note normaliser
    seeds/
      SeedTypes.kt, SeedValidator.kt, Activities.kt, Seeds.kt
      Exercises.kt, plans/Surf.kt, plans/Surf2.kt, plans/Strength.kt   # generated
    startup/StartupViewModel.kt           # catch Throwable
    ui/startup/StartupErrorScreen.kt      # scrollable
  app/src/test/
    resources/robolectric.properties
    resources/seeds/rn-seeds.json         # generated parity fixture
    resources/compat/warden-device.db     # device export — git-ignored, never committed
    java/com/workoutwarden/data/TestDb.kt + *Test.kt, domain/*Test.kt, seeds/*Test.kt
```

---

### Task 1: Robolectric, schema, SQL helpers, WardenDb

**Files:**
- Modify: `kotlin/gradle/libs.versions.toml`, `kotlin/app/build.gradle.kts`
- Create: `kotlin/app/src/test/resources/robolectric.properties`, `kotlin/app/src/main/java/com/workoutwarden/data/Schema.kt`, `kotlin/app/src/main/java/com/workoutwarden/data/Sql.kt`, `kotlin/app/src/main/java/com/workoutwarden/data/WardenDb.kt`, `kotlin/app/src/test/java/com/workoutwarden/data/TestDb.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/SchemaTest.kt`

**Interfaces:**
- Produces: `val SCHEMA: List<String>`, `fun applySchema(db: SQLiteDatabase)`; internal helpers `SQLiteDatabase.insert(sql, vararg Any?): Long`, `SQLiteDatabase.exec(sql, vararg Any?): Int`, `SQLiteDatabase.query(sql, vararg Any, mapRow: (Cursor) -> T): List<T>`, `SQLiteDatabase.forEachRow(sql, vararg Any, block: (Cursor) -> Unit)`, `SQLiteDatabase.inTransaction(block: () -> T): T`, `Cursor.long/int/str/bool(col)`, `Cursor.strOrNull/intOrNull/longOrNull/doubleOrNull(col)`; `class WardenDb(context: Context, name: String? = WardenDb.DB_NAME) : SQLiteOpenHelper`; test helpers `TestDb.empty()`, `TestDb.fixture()`, `SQLiteDatabase.scalarLong(sql)`, `SQLiteDatabase.scalarString(sql)`, `SQLiteDatabase.columns(table)`.

- [ ] **Step 1: Test dependencies**

In `kotlin/gradle/libs.versions.toml` add under `[versions]`:

```toml
robolectric = "4.17"
androidxTestCore = "1.7.0"
androidxTestJunit = "1.3.0"
```

and under `[libraries]`:

```toml
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
androidx-test-core = { module = "androidx.test:core", version.ref = "androidxTestCore" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit", version.ref = "androidxTestJunit" }
```

In `kotlin/app/build.gradle.kts` add inside `android { … }` (before `buildFeatures`):

```kotlin
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
```

and in `dependencies { … }`:

```kotlin
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
```

`kotlin/app/src/test/resources/robolectric.properties`:

```properties
# SDK 36 sandboxes need Java 21; this machine runs Java 17. SQLite behaviour is identical.
sdk=35
```

- [ ] **Step 2: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/data/TestDb.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

/** In-memory databases for Robolectric tests (native SQLite). */
object TestDb {
    /** Real schema, foreign keys on, no seeds. */
    fun empty(): SQLiteDatabase =
        SQLiteDatabase.create(null).also { db ->
            db.setForeignKeyConstraintsEnabled(true)
            applySchema(db)
        }

    /** Mirrors the RN tests' makeDb(): plan 1 'surf', activities 1 surf / 2 altinha,
     * active_plan_id = 1. No seeds. */
    fun fixture(): SQLiteDatabase =
        empty().also { db ->
            db.execSQL("INSERT INTO plans (id, slug, name, description) VALUES (1, 'surf', 'Surf', '5-day plan')")
            db.execSQL("INSERT INTO activities (id, slug, name) VALUES (1, 'surf', 'Surfing'), (2, 'altinha', 'Altinha')")
            db.execSQL("INSERT INTO settings (key, value) VALUES ('active_plan_id', '1')")
        }
}

fun SQLiteDatabase.scalarLong(sql: String): Long? =
    rawQuery(sql, null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

fun SQLiteDatabase.scalarString(sql: String): String? =
    rawQuery(sql, null).use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }

fun SQLiteDatabase.columns(table: String): List<String> =
    rawQuery("PRAGMA table_info($table)", null).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
    }
```

`kotlin/app/src/test/java/com/workoutwarden/data/SchemaTest.kt`:

```kotlin
package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SchemaTest {
    @Test
    fun `creates all twelve tables`() {
        val db = TestDb.empty()
        val tables = db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name") { it.str("name") }
        assertEquals(
            listOf(
                "activities", "activity_sessions", "exercises", "plan_days", "plans", "session_exercises",
                "session_template_exercises", "session_templates", "sessions", "sets", "settings", "weeks",
            ),
            tables,
        )
    }

    @Test
    fun `activity_sessions has distance_km`() {
        assertTrue(TestDb.empty().columns("activity_sessions").contains("distance_km"))
    }

    @Test
    fun `applying the schema twice is a no-op`() {
        val db = TestDb.empty()
        applySchema(db)
        assertEquals(0L, db.scalarLong("SELECT COUNT(*) FROM plans"))
    }

    @Test(expected = SQLiteConstraintException::class)
    fun `foreign keys are enforced`() {
        TestDb.empty().exec("INSERT INTO sessions (week_id, day_index, session_name) VALUES (?, ?, ?)", 999L, 1, "Orphan")
    }

    @Test
    fun `typed binding round-trips null, double, boolean and text`() {
        val db = TestDb.fixture()
        val id = db.insert(
            "INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, distance_km, spot, note) VALUES (?, ?, ?, ?, ?, ?)",
            1L, "2026-10-03", null, 10.5, "Uluwatu", null,
        )
        val row = db.query("SELECT duration_minutes, distance_km, spot, note FROM activity_sessions WHERE id = ?", id) {
            listOf(it.intOrNull("duration_minutes"), it.doubleOrNull("distance_km"), it.strOrNull("spot"), it.strOrNull("note"))
        }.single()
        assertEquals(listOf(null, 10.5, "Uluwatu", null), row)
        db.exec("UPDATE weeks SET finished = ? WHERE plan_id = ?", true, 1L)
    }

    @Test
    fun `WardenDb opens an RN-created file in place with foreign keys on`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val file = ctx.getDatabasePath("rn-made.db").also { it.parentFile!!.mkdirs(); it.delete() }
        // What react-native-sqlite-storage leaves behind: user_version 0, our tables, user rows.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { rn ->
            rn.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT)")
            rn.execSQL("INSERT INTO settings (key, value) VALUES ('active_plan_id', '2')")
        }
        WardenDb(ctx, "rn-made.db").use { helper ->
            val db = helper.writableDatabase
            assertEquals("2", db.scalarString("SELECT value FROM settings WHERE key = 'active_plan_id'"))
            assertEquals(1L, db.scalarLong("PRAGMA foreign_keys"))
        }
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SchemaTest'`
Expected: compile errors `Unresolved reference 'applySchema'`, `'query'`, `'WardenDb'`.

- [ ] **Step 4: Implement**

`kotlin/app/src/main/java/com/workoutwarden/data/Schema.kt` (DDL verbatim from `databaseService.ts:SCHEMA`, plus `distance_km`):

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

/** v2 schema, verbatim from the RN app (databaseService.ts:SCHEMA) plus
 * activity_sessions.distance_km. Every statement is IF NOT EXISTS: it runs on
 * every start, on fresh installs and on the RN-created warden.db alike. */
val SCHEMA: List<String> = listOf(
    """CREATE TABLE IF NOT EXISTS plans (
         id          INTEGER PRIMARY KEY AUTOINCREMENT,
         slug        TEXT NOT NULL UNIQUE,
         name        TEXT NOT NULL,
         description TEXT,
         created_at  DATETIME DEFAULT (datetime('now'))
       )""",
    """CREATE TABLE IF NOT EXISTS session_templates (
         id   INTEGER PRIMARY KEY AUTOINCREMENT,
         slug TEXT NOT NULL UNIQUE,
         name TEXT NOT NULL
       )""",
    """CREATE TABLE IF NOT EXISTS plan_days (
         id                  INTEGER PRIMARY KEY AUTOINCREMENT,
         plan_id             INTEGER NOT NULL REFERENCES plans(id) ON DELETE CASCADE,
         session_template_id INTEGER NOT NULL REFERENCES session_templates(id),
         day_index           INTEGER NOT NULL,
         weekday_label       TEXT,
         UNIQUE(plan_id, day_index)
       )""",
    """CREATE TABLE IF NOT EXISTS exercises (
         id          INTEGER PRIMARY KEY AUTOINCREMENT,
         slug        TEXT NOT NULL UNIQUE,
         name        TEXT NOT NULL,
         video       TEXT,
         description TEXT
       )""",
    """CREATE TABLE IF NOT EXISTS session_template_exercises (
         id                  INTEGER PRIMARY KEY AUTOINCREMENT,
         session_template_id INTEGER NOT NULL REFERENCES session_templates(id) ON DELETE CASCADE,
         exercise_id         INTEGER NOT NULL REFERENCES exercises(id),
         order_index         INTEGER NOT NULL,
         circuit_index       INTEGER,
         circuit_rounds      INTEGER,
         prescribed_reps     INTEGER,
         prescribed_seconds  INTEGER,
         prescribed_sets     INTEGER NOT NULL DEFAULT 1 CHECK(prescribed_sets >= 1),
         per_side            BOOLEAN NOT NULL DEFAULT 0,
         as_maximum          BOOLEAN NOT NULL DEFAULT 0,
         hint                TEXT,
         UNIQUE(session_template_id, order_index)
       )""",
    """CREATE TABLE IF NOT EXISTS weeks (
         id         INTEGER PRIMARY KEY AUTOINCREMENT,
         plan_id    INTEGER NOT NULL REFERENCES plans(id),
         created_at DATETIME DEFAULT (datetime('now')),
         finished   BOOLEAN NOT NULL DEFAULT 0
       )""",
    """CREATE TABLE IF NOT EXISTS sessions (
         id            INTEGER PRIMARY KEY AUTOINCREMENT,
         week_id       INTEGER NOT NULL REFERENCES weeks(id) ON DELETE CASCADE,
         day_index     INTEGER NOT NULL,
         weekday_label TEXT,
         session_name  TEXT NOT NULL,
         trained_at    DATETIME,
         finished      BOOLEAN NOT NULL DEFAULT 0,
         notes         TEXT,
         kcal          INTEGER
       )""",
    """CREATE TABLE IF NOT EXISTS session_exercises (
         id                 INTEGER PRIMARY KEY AUTOINCREMENT,
         session_id         INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
         exercise_id        INTEGER NOT NULL REFERENCES exercises(id),
         order_index        INTEGER NOT NULL,
         circuit_index      INTEGER,
         circuit_rounds     INTEGER,
         prescribed_reps    INTEGER,
         prescribed_seconds INTEGER,
         prescribed_sets    INTEGER NOT NULL DEFAULT 1 CHECK(prescribed_sets >= 1),
         per_side           BOOLEAN NOT NULL DEFAULT 0,
         as_maximum         BOOLEAN NOT NULL DEFAULT 0,
         hint               TEXT,
         finished           BOOLEAN NOT NULL DEFAULT 0
       )""",
    """CREATE TABLE IF NOT EXISTS sets (
         id                  INTEGER PRIMARY KEY AUTOINCREMENT,
         session_exercise_id INTEGER NOT NULL REFERENCES session_exercises(id) ON DELETE CASCADE,
         set_index           INTEGER NOT NULL,
         weight              REAL,
         reps                INTEGER,
         seconds             INTEGER,
         UNIQUE(session_exercise_id, set_index)
       )""",
    """CREATE TABLE IF NOT EXISTS settings (
         key   TEXT PRIMARY KEY,
         value TEXT
       )""",
    """CREATE TABLE IF NOT EXISTS activities (
         id   INTEGER PRIMARY KEY AUTOINCREMENT,
         slug TEXT NOT NULL UNIQUE,
         name TEXT NOT NULL
       )""",
    """CREATE TABLE IF NOT EXISTS activity_sessions (
         id               INTEGER PRIMARY KEY AUTOINCREMENT,
         activity_id      INTEGER NOT NULL REFERENCES activities(id),
         performed_at     TEXT NOT NULL,
         duration_minutes INTEGER,
         distance_km      REAL,
         spot             TEXT,
         note             TEXT,
         rating           INTEGER,
         kcal             INTEGER,
         created_at       DATETIME DEFAULT (datetime('now'))
       )""",
    "CREATE INDEX IF NOT EXISTS idx_plan_days_plan   ON plan_days(plan_id, day_index)",
    "CREATE INDEX IF NOT EXISTS idx_ste_template     ON session_template_exercises(session_template_id, order_index)",
    "CREATE INDEX IF NOT EXISTS idx_sessions_week    ON sessions(week_id, day_index)",
    "CREATE INDEX IF NOT EXISTS idx_sessions_trained ON sessions(trained_at)",
    "CREATE INDEX IF NOT EXISTS idx_se_session       ON session_exercises(session_id, order_index)",
    "CREATE INDEX IF NOT EXISTS idx_se_exercise      ON session_exercises(exercise_id)",
    "CREATE INDEX IF NOT EXISTS idx_sets_se          ON sets(session_exercise_id, set_index)",
    "CREATE INDEX IF NOT EXISTS idx_actsess_date     ON activity_sessions(performed_at)",
    "CREATE INDEX IF NOT EXISTS idx_actsess_activity ON activity_sessions(activity_id, performed_at)",
)

fun applySchema(db: SQLiteDatabase) {
    for (stmt in SCHEMA) db.execSQL(stmt)
}
```

`kotlin/app/src/main/java/com/workoutwarden/data/Sql.kt`:

```kotlin
package com.workoutwarden.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement

/** Typed binding: Long/Int/Boolean → INTEGER, Double → REAL, String → TEXT, null → NULL. */
internal fun SQLiteStatement.bindAll(args: Array<out Any?>) {
    args.forEachIndexed { i, a ->
        val idx = i + 1
        when (a) {
            null -> bindNull(idx)
            is Long -> bindLong(idx, a)
            is Int -> bindLong(idx, a.toLong())
            is Boolean -> bindLong(idx, if (a) 1L else 0L)
            is Double -> bindDouble(idx, a)
            is String -> bindString(idx, a)
            else -> throw IllegalArgumentException("unsupported bind type ${a.javaClass.simpleName}")
        }
    }
}

/** INSERT; returns the new rowid. */
internal fun SQLiteDatabase.insert(sql: String, vararg args: Any?): Long =
    compileStatement(sql).use { st ->
        st.bindAll(args)
        st.executeInsert()
    }

/** UPDATE/DELETE/upsert; returns the number of affected rows. DDL goes through execSQL. */
internal fun SQLiteDatabase.exec(sql: String, vararg args: Any?): Int =
    compileStatement(sql).use { st ->
        st.bindAll(args)
        st.executeUpdateDelete()
    }

/** SELECT. Android binds query args as TEXT; SQLite applies the column's INTEGER
 * affinity before comparing, so `id = ?` with "3" matches 3 (also inside IN (…)).
 * Reads never bind NULL or REAL — writes do, and those go through [exec]/[insert]. */
internal inline fun <T> SQLiteDatabase.query(sql: String, vararg args: Any, mapRow: (Cursor) -> T): List<T> =
    rawQuery(sql, Array(args.size) { args[it].toString() }).use { c ->
        val out = ArrayList<T>(c.count)
        while (c.moveToNext()) out += mapRow(c)
        out
    }

internal inline fun SQLiteDatabase.forEachRow(sql: String, vararg args: Any, block: (Cursor) -> Unit) {
    rawQuery(sql, Array(args.size) { args[it].toString() }).use { c ->
        while (c.moveToNext()) block(c)
    }
}

/** Nests: Android turns an inner begin/end into part of the outer transaction. */
internal inline fun <T> SQLiteDatabase.inTransaction(block: () -> T): T {
    beginTransaction()
    try {
        val result = block()
        setTransactionSuccessful()
        return result
    } finally {
        endTransaction()
    }
}

internal fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))

internal fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))

internal fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col))

internal fun Cursor.bool(col: String): Boolean = getInt(getColumnIndexOrThrow(col)) != 0

internal fun Cursor.strOrNull(col: String): String? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getString(it) }

internal fun Cursor.intOrNull(col: String): Int? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getInt(it) }

internal fun Cursor.longOrNull(col: String): Long? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }

internal fun Cursor.doubleOrNull(col: String): Double? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getDouble(it) }
```

`kotlin/app/src/main/java/com/workoutwarden/data/WardenDb.kt`:

```kotlin
package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Opens warden.db in the standard databases/ dir — the same file the RN app
 * wrote (/data/data/com.workoutwarden/databases/warden.db). Schema and seeds are
 * applied by [initDB] on every start, exactly like the RN app did; the RN file
 * has user_version 0, so onCreate also runs once on it and must stay a no-op.
 */
class WardenDb(context: Context, name: String? = DB_NAME) : SQLiteOpenHelper(context, name, null, VERSION) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) = Unit

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object {
        const val DB_NAME = "warden.db"
        private const val VERSION = 1
    }
}
```

- [ ] **Step 5: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SchemaTest'`
Expected: `BUILD SUCCESSFUL`, 6 tests, 0 failures (check `kotlin/app/build/test-results/testDebugUnitTest/TEST-com.workoutwarden.data.SchemaTest.xml`).

- [ ] **Step 6: Commit**

```bash
git add kotlin/gradle/libs.versions.toml kotlin/app/build.gradle.kts kotlin/app/src/test/resources/robolectric.properties kotlin/app/src/main/java/com/workoutwarden/data kotlin/app/src/test/java/com/workoutwarden/data
git commit -m "feat(kotlin): v2 schema with distance_km, typed SQL helpers, WardenDb

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Domain — profile, calories, activity log

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/UserProfile.kt`, `kotlin/app/src/main/java/com/workoutwarden/domain/Calories.kt`, `kotlin/app/src/main/java/com/workoutwarden/domain/ActivityLog.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/domain/CaloriesTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/domain/ActivityLogTest.kt`

**Interfaces:**
- Produces: `enum class Sex(val key: String) { Male("male"), Female("female"); companion object { fun fromKey(key: String?): Sex? } }`; `data class UserProfile(val weightKg: Double, val heightCm: Double, val birthYear: Int, val sex: Sex, val sessionMinutes: Int)`; `val ACTIVITY_MET: Map<String, Double>`, `const val DEFAULT_ACTIVITY_MET`, `const val STRENGTH_MET`, `fun activityMet(slug: String): Double`, `fun bmrKcalPerDay(profile: UserProfile, currentYear: Int): Double`, `fun estimateKcal(met: Double, minutes: Int?, profile: UserProfile?, currentYear: Int): Int?`, `fun formatKcal(n: Int): String`; `val RATING_EMOJIS: List<String>`, `fun splitNotes(note: String?): List<String>`, `fun joinNotes(notes: List<String>): String?`, `fun normalizeLegacyNote(note: String): String`, `fun ratingEmoji(rating: Int?): String?`.

- [ ] **Step 1: Write the failing tests** (ported 1:1 from `__tests__/calories.test.ts` and `__tests__/activityLog.test.ts`)

`kotlin/app/src/test/java/com/workoutwarden/domain/CaloriesTest.kt`:

```kotlin
package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaloriesTest {
    private val male = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val female = UserProfile(weightKg = 60.0, heightCm = 165.0, birthYear = 1992, sex = Sex.Female, sessionMinutes = 60)

    @Test
    fun `bmr male 80kg 180cm age 36`() {
        // 88.362 + 13.397*80 + 4.799*180 - 5.677*36
        assertEquals(1819.57, bmrKcalPerDay(male, 2026), 0.005)
    }

    @Test
    fun `bmr female 60kg 165cm age 34`() {
        // 447.593 + 9.247*60 + 3.098*165 - 4.330*34
        assertEquals(1366.36, bmrKcalPerDay(female, 2026), 0.005)
    }

    @Test
    fun `MET 4 for 90 min male is 455`() {
        // 4.0 * (1819.57/24) * 1.5 = 454.89…
        assertEquals(455, estimateKcal(4.0, 90, male, 2026))
    }

    @Test
    fun `MET 5 for 60 min female is 285`() {
        assertEquals(285, estimateKcal(5.0, 60, female, 2026))
    }

    @Test
    fun `null without a profile`() {
        assertNull(estimateKcal(4.0, 90, null, 2026))
    }

    @Test
    fun `null without a duration`() {
        assertNull(estimateKcal(4.0, null, male, 2026))
        assertNull(estimateKcal(4.0, 0, male, 2026))
    }

    @Test
    fun `null for an implausible profile that drives BMR negative`() {
        val nonsense = UserProfile(weightKg = 1.0, heightCm = 1.0, birthYear = 1900, sex = Sex.Male, sessionMinutes = 60)
        assertNull(estimateKcal(4.0, 60, nonsense, 2026))
    }

    @Test
    fun `MET table has the four activities and a fallback`() {
        assertEquals(mapOf("surf" to 4.0, "altinha" to 5.0, "run" to 8.0, "climb" to 7.5), ACTIVITY_MET)
        assertEquals(DEFAULT_ACTIVITY_MET, activityMet("spikeball"), 0.0)
        assertEquals(4.0, activityMet("surf"), 0.0)
        assertTrue(STRENGTH_MET > 0)
    }

    @Test
    fun `formatKcal renders small totals verbatim and compacts from 10k`() {
        assertEquals("455", formatKcal(455))
        assertEquals("9999", formatKcal(9999))
        assertEquals("123.5K", formatKcal(123456))
        assertEquals("10.0K", formatKcal(10000))
    }

    @Test
    fun `sex keys round-trip`() {
        assertEquals(Sex.Male, Sex.fromKey("male"))
        assertEquals(Sex.Female, Sex.fromKey("female"))
        assertNull(Sex.fromKey("other"))
        assertNull(Sex.fromKey(null))
    }
}
```

`kotlin/app/src/test/java/com/workoutwarden/domain/ActivityLogTest.kt`:

```kotlin
package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityLogTest {
    @Test
    fun `splitNotes returns empty for null`() = assertEquals(emptyList<String>(), splitNotes(null))

    @Test
    fun `splitNotes splits newline-joined entries`() {
        assertEquals(
            listOf("Ultra High Tide", "super leer", "Strong Current"),
            splitNotes("Ultra High Tide\nsuper leer\nStrong Current"),
        )
        assertEquals(listOf("Pretty tired at the end"), splitNotes("Pretty tired at the end"))
    }

    @Test
    fun `joinNotes trims and drops empties`() {
        assertEquals("No skills\nFeet bleeding", joinNotes(listOf(" No skills ", "", "Feet bleeding")))
        assertNull(joinNotes(emptyList()))
        assertNull(joinNotes(listOf("", "   ")))
    }

    @Test
    fun `normalizeLegacyNote strips dash bullets`() {
        assertEquals(
            "Tons of people\nlongboard\nmaybe 4 waves surfed",
            normalizeLegacyNote("- Tons of people\n- longboard\n- maybe 4 waves surfed"),
        )
    }

    @Test
    fun `normalizeLegacyNote leaves plain notes and dash-without-space alone`() {
        assertEquals(
            "With indo boys and one tourist before. Easy",
            normalizeLegacyNote("With indo boys and one tourist before. Easy"),
        )
        assertEquals("-5 degrees this morning", normalizeLegacyNote("-5 degrees this morning"))
    }

    @Test
    fun `normalizeLegacyNote handles en-dash bullets, CRLF and blank lines`() {
        assertEquals("one\ntwo", normalizeLegacyNote("– one\n\n- two"))
        assertEquals("one\ntwo", normalizeLegacyNote("- one\r\n- two"))
    }

    @Test
    fun `ratingEmoji maps 1 to 5 and rejects the rest`() {
        assertEquals(5, RATING_EMOJIS.size)
        assertEquals(RATING_EMOJIS[0], ratingEmoji(1))
        assertEquals(RATING_EMOJIS[4], ratingEmoji(5))
        assertNull(ratingEmoji(null))
        assertNull(ratingEmoji(0))
        assertNull(ratingEmoji(6))
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.*'`
Expected: compile errors `Unresolved reference 'UserProfile'`, `'estimateKcal'`, `'splitNotes'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/domain/UserProfile.kt`:

```kotlin
package com.workoutwarden.domain

enum class Sex(val key: String) {
    Male("male"),
    Female("female"),
    ;

    companion object {
        fun fromKey(key: String?): Sex? = entries.firstOrNull { it.key == key }
    }
}

/** Body profile driving calorie estimation. Stored as settings rows (profile_*
 * keys); birthYear instead of age so it never goes stale. */
data class UserProfile(
    val weightKg: Double,
    val heightCm: Double,
    val birthYear: Int,
    val sex: Sex,
    /** Flat duration assumed for one finished plan workout. Default 60. */
    val sessionMinutes: Int,
)
```

`kotlin/app/src/main/java/com/workoutwarden/domain/Calories.kt`:

```kotlin
package com.workoutwarden.domain

import java.util.Locale

// Pure calorie approximation: BMR-corrected MET formula, ported from calories.ts.
// kcal = MET × (BMR / 24) × hours — one hour at MET 1 equals one hour of resting
// metabolism. BMR via revised Harris-Benedict (Roza & Shizgal 1984). Rendered
// values carry a ~ prefix: this is an approximation by design.

/** MET per activity slug. Constants, not a seed column: kcal is computed at write
 * time. SeedsTest keeps this map in sync with the activity seed. */
val ACTIVITY_MET: Map<String, Double> = mapOf(
    "surf" to 4.0,
    "altinha" to 5.0,
    "run" to 8.0,
    "climb" to 7.5,
)

const val DEFAULT_ACTIVITY_MET = 4.0

/** Resistance training including rests between sets. */
const val STRENGTH_MET = 4.0

fun activityMet(slug: String): Double = ACTIVITY_MET[slug] ?: DEFAULT_ACTIVITY_MET

fun bmrKcalPerDay(profile: UserProfile, currentYear: Int): Double {
    val age = currentYear - profile.birthYear
    return if (profile.sex == Sex.Male) {
        88.362 + 13.397 * profile.weightKg + 4.799 * profile.heightCm - 5.677 * age
    } else {
        447.593 + 9.247 * profile.weightKg + 3.098 * profile.heightCm - 4.33 * age
    }
}

/** Rounded kcal for [minutes] at [met], or null when profile/duration is missing or
 * the estimate is not positive (an implausible profile can drive BMR negative) —
 * NULL means "unknown", never 0 or negative. Java's Math.round rounds ties up, like JS Math.round. */
fun estimateKcal(met: Double, minutes: Int?, profile: UserProfile?, currentYear: Int): Int? {
    if (profile == null || minutes == null || minutes <= 0) return null
    val kcal = Math.round(met * bmrKcalPerDay(profile, currentYear) / 24 * (minutes / 60.0))
    return if (kcal > 0) kcal.toInt() else null
}

/** '455' or '123.5K' — compact display for large totals. */
fun formatKcal(n: Int): String = if (n >= 10000) String.format(Locale.ROOT, "%.1fK", n / 1000.0) else n.toString()
```

`kotlin/app/src/main/java/com/workoutwarden/domain/ActivityLog.kt`:

```kotlin
package com.workoutwarden.domain

// Notes are stored newline-joined in activity_sessions.note with no bullet
// prefixes — the renderer adds the bullets. Ported from activityLog.ts.

/** 1..5 scale, worst → best. Index = rating - 1. */
val RATING_EMOJIS: List<String> = listOf("😖", "😕", "😐", "🙂", "🤩")

/** One stored note → list of entries. NULL means no notes. */
fun splitNotes(note: String?): List<String> = note?.split("\n") ?: emptyList()

/** Entry list → stored form: trimmed, empties dropped, newline-joined. */
fun joinNotes(notes: List<String>): String? =
    notes.map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.joinToString("\n")

// A bullet is a dash FOLLOWED BY whitespace — "-5 degrees" stays untouched.
private val LEGACY_BULLET = Regex("^\\s*[-–—]\\s+")

/** One-shot migration for notes hand-written as "- item" lines in the old multiline
 * field: strip the bullets, drop blank lines. Plain notes pass through unchanged. */
fun normalizeLegacyNote(note: String): String =
    note.split(Regex("\r?\n"))
        .map { it.replaceFirst(LEGACY_BULLET, "").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

fun ratingEmoji(rating: Int?): String? = rating?.let { RATING_EMOJIS.getOrNull(it - 1) }
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.*'`
Expected: `BUILD SUCCESSFUL`; CaloriesTest 10, ActivityLogTest 7, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/domain kotlin/app/src/test/java/com/workoutwarden/domain
git commit -m "feat(kotlin): calories (incl. run/climb MET) and activity-log helpers

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Seeds — types, validator, generated data, parity

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/seeds/SeedTypes.kt`, `kotlin/app/src/main/java/com/workoutwarden/seeds/SeedValidator.kt`, `kotlin/app/src/main/java/com/workoutwarden/seeds/Activities.kt`, `kotlin/app/src/main/java/com/workoutwarden/seeds/Seeds.kt`, `kotlin/scripts/gen-seeds.ts`
- Generated (committed): `kotlin/app/src/main/java/com/workoutwarden/seeds/Exercises.kt`, `kotlin/app/src/main/java/com/workoutwarden/seeds/plans/{Surf,Surf2,Strength}.kt`, `kotlin/app/src/test/resources/seeds/rn-seeds.json`
- Test: `kotlin/app/src/test/java/com/workoutwarden/seeds/SeedValidatorTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/seeds/SeedsTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/seeds/SeedParityTest.kt`

**Interfaces:**
- Consumes: `ACTIVITY_MET` (Task 2, for SeedsTest).
- Produces: `data class ExerciseSeed(slug, name, video: String? = null, description: String? = null)`; `data class ExercisePrescription(exerciseSlug: String, orderIndex: Int, prescribedSets: Int, prescribedReps: Int? = null, prescribedSeconds: Int? = null, perSide: Boolean = false, asMaximum: Boolean = false, circuitIndex: Int? = null, circuitRounds: Int? = null, hint: String? = null)`; `data class SessionTemplateSeed(slug, name, exercises: List<ExercisePrescription>)`; `data class PlanDaySeed(dayIndex: Int, sessionTemplateSlug: String, weekdayLabel: String? = null)`; `data class PlanSeed(slug, name, description: String? = null, sessionTemplates: List<SessionTemplateSeed>, days: List<PlanDaySeed>)`; `data class ActivitySeed(slug, name)`; `data class SeedBundle(exercises, plans, activities) { companion object { val DEFAULT } }`; `fun validateSeed(bundle: SeedBundle)` (throws `IllegalStateException`); `val EXERCISES`, `val PLANS`, `val ACTIVITIES`, `const val SEED_REVISION = 3`.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/seeds/SeedValidatorTest.kt` (rules from `seedValidator.ts`, one test per rule):

```kotlin
package com.workoutwarden.seeds

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedValidatorTest {
    private val ex = listOf(ExerciseSeed("squat", "Squat"), ExerciseSeed("plank", "Plank"))
    private fun tpl(vararg rows: ExercisePrescription) = SessionTemplateSeed("t1", "T1", rows.toList())
    private fun plan(t: SessionTemplateSeed, days: List<PlanDaySeed> = listOf(PlanDaySeed(1, "t1", "Mon"))) =
        PlanSeed("p1", "P1", sessionTemplates = listOf(t), days = days)
    private fun bundle(vararg plans: PlanSeed, exercises: List<ExerciseSeed> = ex, activities: List<ActivitySeed> = emptyList()) =
        SeedBundle(exercises, plans.toList(), activities)
    private fun rejects(fragment: String, b: SeedBundle) {
        val e = assertThrows(IllegalStateException::class.java) { validateSeed(b) }
        assertTrue("'${e.message}' should mention '$fragment'", e.message!!.contains(fragment))
    }

    @Test
    fun `accepts a valid bundle`() {
        validateSeed(bundle(plan(tpl(
            ExercisePrescription("squat", orderIndex = 1, prescribedSets = 3, prescribedReps = 5),
            ExercisePrescription("plank", orderIndex = 2, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 1, circuitRounds = 2),
        ))))
    }

    @Test
    fun `rejects unknown exercise slug`() =
        rejects("not in catalogue", bundle(plan(tpl(ExercisePrescription("nope", 1, 3, prescribedReps = 5)))))

    @Test
    fun `rejects prescription without reps or seconds`() =
        rejects("must set prescribed_reps OR prescribed_seconds", bundle(plan(tpl(ExercisePrescription("squat", 1, 3)))))

    @Test
    fun `rejects prescription with both reps and seconds`() =
        rejects("cannot set both", bundle(plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5, prescribedSeconds = 30)))))

    @Test
    fun `rejects mismatched circuit rounds within one circuit`() =
        rejects("inconsistent circuit_rounds", bundle(plan(tpl(
            ExercisePrescription("squat", 1, 1, prescribedReps = 5, circuitIndex = 1, circuitRounds = 2),
            ExercisePrescription("plank", 2, 1, prescribedSeconds = 30, circuitIndex = 1, circuitRounds = 3),
        ))))

    @Test
    fun `rejects non-dense order index`() =
        rejects("order_index must be dense", bundle(plan(tpl(
            ExercisePrescription("squat", 1, 3, prescribedReps = 5),
            ExercisePrescription("plank", 3, 1, prescribedSeconds = 30),
        ))))

    @Test
    fun `rejects unknown session template slug in days`() =
        rejects("not defined in plan", bundle(plan(
            tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5)),
            days = listOf(PlanDaySeed(1, "missing")),
        )))

    @Test
    fun `rejects duplicate exercise slugs`() =
        rejects("duplicate exercise slug", bundle(exercises = ex + ExerciseSeed("squat", "Squat again")))

    @Test
    fun `rejects duplicate plan slugs`() {
        val p = plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5)))
        rejects("duplicate plan slug", bundle(p, p))
    }

    @Test
    fun `rejects circuit index without rounds`() =
        rejects("circuit_index requires circuit_rounds", bundle(plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5, circuitIndex = 1)))))

    @Test
    fun `rejects duplicate activity slugs`() =
        rejects("duplicate activity slug", bundle(activities = listOf(ActivitySeed("surf", "Surfing"), ActivitySeed("surf", "Surf"))))
}
```

`kotlin/app/src/test/java/com/workoutwarden/seeds/SeedsTest.kt` (ported from `__tests__/seeds.test.ts`, activities extended):

```kotlin
package com.workoutwarden.seeds

import com.workoutwarden.domain.ACTIVITY_MET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedsTest {
    @Test
    fun `the shipped bundle validates`() = validateSeed(SeedBundle.DEFAULT)

    @Test
    fun `surf plan has five days, Mon and Fri share a template`() {
        val surf = PLANS.single { it.slug == "surf" }
        assertEquals(5, surf.days.size)
        val mon = surf.days.single { it.weekdayLabel == "Mon" }
        val fri = surf.days.single { it.weekdayLabel == "Fri" }
        assertEquals(mon.sessionTemplateSlug, fri.sessionTemplateSlug)
    }

    @Test
    fun `plans are surf, surf-2, strength in that order`() =
        assertEquals(listOf("surf", "surf-2", "strength"), PLANS.map { it.slug })

    @Test
    fun `activities are surf, altinha, run, climb with distinct legend names`() {
        assertEquals(
            listOf(
                ActivitySeed("surf", "Surfing"),
                ActivitySeed("altinha", "Altinha"),
                ActivitySeed("run", "Running"),
                ActivitySeed("climb", "Climbing"),
            ),
            ACTIVITIES,
        )
        // Activity names share legend space with plan names ("Surf", "Surf 2.0", "Strength").
        val planNames = PLANS.map { it.name }.toSet()
        assertTrue(ACTIVITIES.none { it.name in planNames })
    }

    @Test
    fun `every activity has a MET value`() {
        for (a in ACTIVITIES) assertTrue("MET for ${a.slug}", (ACTIVITY_MET[a.slug] ?: 0.0) > 0)
    }

    @Test
    fun `seed revision stays at 3`() = assertEquals(3, SEED_REVISION)
}
```

`kotlin/app/src/test/java/com/workoutwarden/seeds/SeedParityTest.kt` (Robolectric for the real `org.json`; deleted in Phase 6 together with the generator):

```kotlin
package com.workoutwarden.seeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Until the Phase 6 cutover the RN seeds (src/seeds) stay the production data.
 * rn-seeds.json is written by kotlin/scripts/gen-seeds.ts from them; this test
 * fails as soon as the Kotlin seeds and the RN seeds diverge. */
@RunWith(AndroidJUnit4::class)
class SeedParityTest {
    private val json = JSONObject(javaClass.getResource("/seeds/rn-seeds.json")!!.readText())

    @Test
    fun `revision matches RN`() = assertEquals(json.getInt("seedRevision"), SEED_REVISION)

    @Test
    fun `exercise catalogue matches RN`() {
        val rn = json.getJSONArray("exercises").objects().map {
            ExerciseSeed(it.getString("slug"), it.getString("name"), it.strOrNull("video"), it.strOrNull("description"))
        }
        assertEquals(rn, EXERCISES)
    }

    @Test
    fun `plans match RN`() {
        val rn = json.getJSONArray("plans").objects().map { p ->
            PlanSeed(
                slug = p.getString("slug"),
                name = p.getString("name"),
                description = p.strOrNull("description"),
                sessionTemplates = p.getJSONArray("session_templates").objects().map { t ->
                    SessionTemplateSeed(
                        t.getString("slug"),
                        t.getString("name"),
                        t.getJSONArray("exercises").objects().map { e ->
                            ExercisePrescription(
                                exerciseSlug = e.getString("exercise_slug"),
                                orderIndex = e.getInt("order_index"),
                                prescribedSets = e.getInt("prescribed_sets"),
                                prescribedReps = e.intOrNull("prescribed_reps"),
                                prescribedSeconds = e.intOrNull("prescribed_seconds"),
                                perSide = e.optBoolean("per_side", false),
                                asMaximum = e.optBoolean("as_maximum", false),
                                circuitIndex = e.intOrNull("circuit_index"),
                                circuitRounds = e.intOrNull("circuit_rounds"),
                                hint = e.strOrNull("hint"),
                            )
                        },
                    )
                },
                days = p.getJSONArray("days").objects().map { d ->
                    PlanDaySeed(d.getInt("day_index"), d.getString("session_template_slug"), d.strOrNull("weekday_label"))
                },
            )
        }
        assertEquals(rn, PLANS)
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun JSONObject.strOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.intOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.seeds.*'`
Expected: compile errors `Unresolved reference 'ExerciseSeed'`, `'validateSeed'`, `'PLANS'`.

- [ ] **Step 3: Types, validator, activities, bundle**

`kotlin/app/src/main/java/com/workoutwarden/seeds/SeedTypes.kt`:

```kotlin
package com.workoutwarden.seeds

data class ExerciseSeed(
    val slug: String,
    val name: String,
    val video: String? = null,
    val description: String? = null,
)

/** One prescription row. Exactly one of [prescribedReps] / [prescribedSeconds]. */
data class ExercisePrescription(
    val exerciseSlug: String,
    val orderIndex: Int,
    val prescribedSets: Int,
    val prescribedReps: Int? = null,
    val prescribedSeconds: Int? = null,
    val perSide: Boolean = false,
    val asMaximum: Boolean = false,
    val circuitIndex: Int? = null,
    val circuitRounds: Int? = null,
    val hint: String? = null,
)

data class SessionTemplateSeed(
    val slug: String,
    val name: String,
    val exercises: List<ExercisePrescription>,
)

data class PlanDaySeed(
    val dayIndex: Int,
    val sessionTemplateSlug: String,
    val weekdayLabel: String? = null,
)

data class PlanSeed(
    val slug: String,
    val name: String,
    val description: String? = null,
    val sessionTemplates: List<SessionTemplateSeed>,
    val days: List<PlanDaySeed>,
)

data class ActivitySeed(val slug: String, val name: String)
```

`kotlin/app/src/main/java/com/workoutwarden/seeds/SeedValidator.kt`:

```kotlin
package com.workoutwarden.seeds

// Validates a seed bundle for internal consistency. Throws on the first
// inconsistency so seed drift fails fast at startup, before any rows are written.
// Ported from seedValidator.ts (messages kept, snake_case names included).

fun validateSeed(bundle: SeedBundle) {
    val activitySlugs = HashSet<String>()
    for (act in bundle.activities) {
        check(activitySlugs.add(act.slug)) { "duplicate activity slug '${act.slug}'" }
    }
    val slugs = HashSet<String>()
    for (ex in bundle.exercises) {
        check(slugs.add(ex.slug)) { "duplicate exercise slug '${ex.slug}'" }
    }
    val planSlugs = HashSet<String>()
    for (plan in bundle.plans) {
        check(planSlugs.add(plan.slug)) { "duplicate plan slug '${plan.slug}'" }
        val templateSlugs = plan.sessionTemplates.map { it.slug }.toSet()
        for (day in plan.days) {
            check(day.sessionTemplateSlug in templateSlugs) {
                "plan '${plan.slug}' day_index ${day.dayIndex}: session_template_slug '${day.sessionTemplateSlug}' not defined in plan"
            }
        }
        for (tpl in plan.sessionTemplates) validateTemplate(plan.slug, tpl, slugs)
    }
}

private fun validateTemplate(planSlug: String, tpl: SessionTemplateSeed, catalogue: Set<String>) {
    val where = "plan '$planSlug' template '${tpl.slug}'"
    tpl.exercises.sortedBy { it.orderIndex }.forEachIndexed { i, ex ->
        check(ex.orderIndex == i + 1) {
            "$where: order_index must be dense 1..N (got ${ex.orderIndex} at position ${i + 1})"
        }
    }
    for (ex in tpl.exercises) {
        check(ex.exerciseSlug in catalogue) { "$where: exercise_slug '${ex.exerciseSlug}' not in catalogue" }
        val hasReps = ex.prescribedReps != null
        val hasSecs = ex.prescribedSeconds != null
        check(hasReps || hasSecs) { "$where order ${ex.orderIndex}: must set prescribed_reps OR prescribed_seconds" }
        check(!(hasReps && hasSecs)) { "$where order ${ex.orderIndex}: cannot set both prescribed_reps and prescribed_seconds" }
        check(ex.circuitIndex == null || ex.circuitRounds != null) {
            "$where order ${ex.orderIndex}: circuit_index requires circuit_rounds"
        }
    }
    val circuits = HashMap<Int, Int?>()
    for (ex in tpl.exercises) {
        val idx = ex.circuitIndex ?: continue
        if (idx in circuits) {
            check(circuits[idx] == ex.circuitRounds) {
                "$where: circuit_index $idx has inconsistent circuit_rounds (${circuits[idx]} vs ${ex.circuitRounds})"
            }
        }
        circuits[idx] = ex.circuitRounds
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/seeds/Activities.kt`:

```kotlin
package com.workoutwarden.seeds

/** Free-form activity catalogue. Upserted by slug on every start: grows, never
 * shrinks, no SEED_REVISION interplay. List order = id order on a fresh install;
 * an upgraded device appends new entries after its existing ids. Names share legend
 * space with plan names — keep them distinct ("Surfing", not "Surf"). */
val ACTIVITIES: List<ActivitySeed> = listOf(
    ActivitySeed("surf", "Surfing"),
    ActivitySeed("altinha", "Altinha"),
    ActivitySeed("run", "Running"),
    ActivitySeed("climb", "Climbing"),
)
```

`kotlin/app/src/main/java/com/workoutwarden/seeds/Seeds.kt`:

```kotlin
package com.workoutwarden.seeds

import com.workoutwarden.seeds.plans.STRENGTH
import com.workoutwarden.seeds.plans.SURF
import com.workoutwarden.seeds.plans.SURF2

val PLANS: List<PlanSeed> = listOf(SURF, SURF2, STRENGTH)

// Bump this whenever a plan's *prescriptions* change — exercise selection, sets,
// reps, order, circuits or hints — or a plan's `days` (day→template mapping,
// weekday_label). session_templates are otherwise write-once: an already-seeded
// device keeps the old prescriptions forever. On a bump, seedDB rewrites
// session_template_exercises and plan_days for every plan; user data is NOT touched
// (weeks/sessions/sets hang off session_exercises, a copy taken at week creation).
// Not needed for exercise name/video/description — those upsert on every start.
//
// 1 = initial v2 schema · 2 = Surf 2.0 corrections (mobility spread, single-leg RDL
//     instead of Nordic, execution hints) · 3 = Strength gains Mon–Fri weekday labels
const val SEED_REVISION = 3

data class SeedBundle(
    val exercises: List<ExerciseSeed>,
    val plans: List<PlanSeed>,
    val activities: List<ActivitySeed>,
) {
    companion object {
        val DEFAULT = SeedBundle(EXERCISES, PLANS, ACTIVITIES)
    }
}
```

- [ ] **Step 4: Generator script**

`kotlin/scripts/gen-seeds.ts`:

```ts
// One-shot generator: RN seeds (src/seeds) → Kotlin seed sources + parity fixture.
// Run from the repo root:  node_modules/.bin/tsx kotlin/scripts/gen-seeds.ts
// Until the Phase 6 cutover the RN seeds are production data: change src/seeds, re-run
// this script, commit both. SeedParityTest fails if they diverge. Phase 6 deletes this
// script, the fixture and SeedParityTest; the Kotlin files become the source of truth.
import {existsSync, mkdirSync, writeFileSync} from 'node:fs';
import {dirname, resolve} from 'node:path';
import {EXERCISES, PLANS, SEED_REVISION} from '../../src/seeds';
import type {ExercisePrescription, PlanSeed} from '../../src/common/types';

if (!existsSync('kotlin/settings.gradle.kts')) {
  throw new Error('run from the repo root');
}
const SRC = resolve('kotlin/app/src/main/java/com/workoutwarden/seeds');
const FIXTURE = resolve('kotlin/app/src/test/resources/seeds/rn-seeds.json');

const PLAN_FILES: Record<string, [file: string, val: string, from: string]> = {
  surf: ['Surf.kt', 'SURF', 'src/seeds/plans/surf.ts'],
  'surf-2': ['Surf2.kt', 'SURF2', 'src/seeds/plans/surf-2.ts'],
  strength: ['Strength.kt', 'STRENGTH', 'src/seeds/plans/strength.ts'],
};

const header = (from: string) =>
  `// GENERATED from ${from} by kotlin/scripts/gen-seeds.ts — do not edit by hand until\n` +
  `// the Phase 6 cutover: change the RN seed, re-run the script (SeedParityTest guards parity).\n` +
  `// After the cutover this file is the source of truth. Rationale comments: see the RN file.\n`;

// Kotlin string literal: JSON escaping + "$" (string templates).
const kstr = (s: string) => JSON.stringify(s).replace(/\$/g, '\\$');

function write(path: string, text: string) {
  mkdirSync(dirname(path), {recursive: true});
  writeFileSync(path, text);
  console.log('wrote', path);
}

function prescription(p: ExercisePrescription, slugWidth: number): string {
  const head = `${kstr(p.exercise_slug)},`.padEnd(slugWidth + 2);
  const rest = [`orderIndex = ${p.order_index}`, `prescribedSets = ${p.prescribed_sets}`];
  if (p.prescribed_reps !== undefined) rest.push(`prescribedReps = ${p.prescribed_reps}`);
  if (p.prescribed_seconds !== undefined) rest.push(`prescribedSeconds = ${p.prescribed_seconds}`);
  if (p.per_side) rest.push('perSide = true');
  if (p.as_maximum) rest.push('asMaximum = true');
  if (p.circuit_index !== undefined) rest.push(`circuitIndex = ${p.circuit_index}`);
  if (p.circuit_rounds !== undefined) rest.push(`circuitRounds = ${p.circuit_rounds}`);
  if (p.hint !== undefined) rest.push(`hint = ${kstr(p.hint)}`);
  return `ExercisePrescription(${head}${rest.join(', ')})`;
}

function planFile(p: PlanSeed, valName: string, from: string): string {
  const width = Math.max(...p.session_templates.flatMap(t => t.exercises.map(e => kstr(e.exercise_slug).length)));
  const templates = p.session_templates
    .map(
      t =>
        `        SessionTemplateSeed(\n` +
        `            slug = ${kstr(t.slug)},\n` +
        `            name = ${kstr(t.name)},\n` +
        `            exercises = listOf(\n` +
        t.exercises.map(e => `                ${prescription(e, width)},`).join('\n') +
        `\n            ),\n        ),`,
    )
    .join('\n');
  const days = p.days
    .map(
      d =>
        `        PlanDaySeed(dayIndex = ${d.day_index}, sessionTemplateSlug = ${kstr(d.session_template_slug)}` +
        (d.weekday_label !== undefined ? `, weekdayLabel = ${kstr(d.weekday_label)}` : '') +
        `),`,
    )
    .join('\n');
  return (
    `${header(from)}\npackage com.workoutwarden.seeds.plans\n\n` +
    `import com.workoutwarden.seeds.ExercisePrescription\n` +
    `import com.workoutwarden.seeds.PlanDaySeed\n` +
    `import com.workoutwarden.seeds.PlanSeed\n` +
    `import com.workoutwarden.seeds.SessionTemplateSeed\n\n` +
    `val ${valName} = PlanSeed(\n` +
    `    slug = ${kstr(p.slug)},\n` +
    `    name = ${kstr(p.name)},\n` +
    (p.description !== undefined ? `    description = ${kstr(p.description)},\n` : '') +
    `    sessionTemplates = listOf(\n${templates}\n    ),\n` +
    `    days = listOf(\n${days}\n    ),\n)\n`
  );
}

const exerciseEntries = EXERCISES.map(e => {
  const fields = [`slug = ${kstr(e.slug)}`, `name = ${kstr(e.name)}`];
  if (e.video !== undefined) fields.push(`video = ${kstr(e.video)}`);
  if (e.description !== undefined) fields.push(`description = ${kstr(e.description)}`);
  return `    ExerciseSeed(\n${fields.map(f => `        ${f},`).join('\n')}\n    ),`;
}).join('\n');
write(
  `${SRC}/Exercises.kt`,
  `${header('src/seeds/exercises.ts')}\npackage com.workoutwarden.seeds\n\n` +
    `/** Exercise catalogue — upserted by slug on every start (grows, never shrinks). */\n` +
    `val EXERCISES: List<ExerciseSeed> = listOf(\n${exerciseEntries}\n)\n`,
);

for (const p of PLANS) {
  const target = PLAN_FILES[p.slug];
  if (!target) throw new Error(`no Kotlin file mapped for plan '${p.slug}'`);
  const [file, val, from] = target;
  write(`${SRC}/plans/${file}`, planFile(p, val, from));
}

write(FIXTURE, JSON.stringify({seedRevision: SEED_REVISION, exercises: EXERCISES, plans: PLANS}, null, 2) + '\n');
```

- [ ] **Step 5: Generate**

Run: `node_modules/.bin/tsx kotlin/scripts/gen-seeds.ts`
Expected: five `wrote …` lines (`Exercises.kt`, `Surf.kt`, `Surf2.kt`, `Strength.kt`, `rn-seeds.json`). Spot-check: `grep -c 'ExerciseSeed(' kotlin/app/src/main/java/com/workoutwarden/seeds/Exercises.kt` → 49; `head -20 kotlin/app/src/main/java/com/workoutwarden/seeds/plans/Surf2.kt` shows one column-aligned `ExercisePrescription(…)` per line.

- [ ] **Step 6: Run the tests to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.seeds.*'`
Expected: `BUILD SUCCESSFUL`; SeedValidatorTest 11, SeedsTest 6, SeedParityTest 3, 0 failures.

Prove the parity test can fail: in the generated `Surf2.kt` change one `prescribedSets = 4` to `5`, run `--tests 'com.workoutwarden.seeds.SeedParityTest'` → FAIL `plans match RN`; then re-run the generator (restores the file) and confirm `git diff --stat kotlin/app/src/main/java/com/workoutwarden/seeds/plans` is empty.

- [ ] **Step 7: Commit**

```bash
git add kotlin/scripts/gen-seeds.ts kotlin/app/src/main/java/com/workoutwarden/seeds kotlin/app/src/test/java/com/workoutwarden/seeds kotlin/app/src/test/resources/seeds
git commit -m "feat(kotlin): seed types, validator, generated seed data with RN parity test, run/climb activities

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Row types, settings, profile, activity catalogue

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/data/Rows.kt`, `kotlin/app/src/main/java/com/workoutwarden/data/SettingsDao.kt`, `kotlin/app/src/main/java/com/workoutwarden/data/ActivitiesDao.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/SettingsDaoTest.kt`

**Interfaces:**
- Consumes: SQL helpers, `TestDb` (Task 1); `UserProfile`, `Sex`, `bmrKcalPerDay`, `activityMet`, `estimateKcal`, `STRENGTH_MET` (Task 2).
- Produces (all in `com.workoutwarden.data`): `sealed interface Opt<out T> { data object Unset; data class Set<T>(val value: T) }`; row types `Plan(id: Long, slug, name, description: String?)`, `PlanDay(id, planId, sessionTemplateId, dayIndex: Int, weekdayLabel: String?, sessionTemplateName: String)`, `SetLog(id, sessionExerciseId, setIndex: Int, weight: Double?, reps: Int?, seconds: Int?)`, `ExerciseInstance(id, sessionId, exerciseId, exerciseSlug, exerciseName, exerciseDescription: String?, video: String?, orderIndex: Int, circuitIndex: Int?, circuitRounds: Int?, prescribedReps: Int?, prescribedSeconds: Int?, prescribedSets: Int, perSide: Boolean, asMaximum: Boolean, hint: String?, finished: Boolean, sets: List<SetLog>)`, `Session(id, weekId, dayIndex: Int, weekdayLabel: String?, sessionName: String, trainedAt: String?, finished: Boolean, notes: String?, kcal: Int?, exercises: List<ExerciseInstance>)`, `Week(id, planId, planName, createdAt: String, finished: Boolean, sessions: List<Session>)`, `Activity(id, slug, name)`, `ActivitySession(id, activityId, activitySlug, activityName, performedAt: String, durationMinutes: Int?, distanceKm: Double?, spot: String?, note: String?, rating: Int?, kcal: Int?, createdAt: String)`, `ActivitySessionDraft(activityId: Long, performedAt: String, durationMinutes: Int?, spot: String?, note: String?, rating: Int? = null, distanceKm: Double? = null)`, `ActivitySessionPatch(activityId: Opt<Long> = Opt.Unset, performedAt: Opt<String> = Opt.Unset, durationMinutes: Opt<Int?> = Opt.Unset, distanceKm: Opt<Double?> = Opt.Unset, spot: Opt<String?> = Opt.Unset, note: Opt<String?> = Opt.Unset, rating: Opt<Int?> = Opt.Unset)`, `SetPatch(weight: Opt<Double?> = Opt.Unset, reps: Opt<Int?> = Opt.Unset, seconds: Opt<Int?> = Opt.Unset)`, `WeekRecap(planName, weekNumber: Int, sessionsDone: Int, sessionsTotal: Int, activityCount: Int, kcal: Int?)`, `HomeSummary(activePlan: Plan, currentWeek: Week?, nextSession: Session?)`, `StatsPoint(date: String, maxWeight: Double?, maxReps: Int?)`, `HeatmapDatum(count: Int, planId: Long)`, `ActivityDayEntry(activityId: Long, count: Int)`, `KcalTotals(training: Int, activities: Int, total: Int)`, `PrevSetValue(reps: Int?, weight: Double?)`, `ExerciseHistory(prevSetsByIndex: Map<Int, PrevSetValue>, maxWeight: Double?)`, `ExerciseRef(slug, name)`, `FinishResult(weekFinished: Boolean)`; functions `getSetting(db, key): String?`, `setSetting(db, key, value: String)`, `fetchActivePlanId(db): Long?`, `setActivePlanId(db, planId: Long)`, `fetchProfile(db): UserProfile?`, `saveProfile(db, profile, currentYear: Int = Year.now().value)`, `fetchActivities(db): List<Activity>`; `object ProfileKeys { WEIGHT_KG, HEIGHT_CM, BIRTH_YEAR, SEX, SESSION_MINUTES }`.

- [ ] **Step 1: Write the failing test** (ported from `__tests__/profileService.test.ts`: settings helpers, fetchProfile/saveProfile, backfill)

`kotlin/app/src/test/java/com/workoutwarden/data/SettingsDaoTest.kt`:

```kotlin
package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.ACTIVITY_MET
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class SettingsDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    @Test
    fun `getSetting is null for a missing key`() = assertNull(getSetting(TestDb.fixture(), "nope"))

    @Test
    fun `setSetting round-trips and overwrites`() {
        val db = TestDb.fixture()
        setSetting(db, "profile_weight_kg", "80")
        assertEquals("80", getSetting(db, "profile_weight_kg"))
        setSetting(db, "profile_weight_kg", "82.5")
        assertEquals("82.5", getSetting(db, "profile_weight_kg"))
    }

    @Test
    fun `active plan id reads RN-written settings and writes back`() {
        val db = TestDb.fixture()
        assertEquals(1L, fetchActivePlanId(db))
        setActivePlanId(db, 3L)
        assertEquals("3", getSetting(db, "active_plan_id"))
    }

    @Test
    fun `fetchProfile is null when nothing or only part is stored`() {
        val db = TestDb.fixture()
        assertNull(fetchProfile(db))
        setSetting(db, ProfileKeys.WEIGHT_KG, "80")
        setSetting(db, ProfileKeys.HEIGHT_CM, "180")
        assertNull(fetchProfile(db))
    }

    @Test
    fun `saveProfile round-trips`() {
        val db = TestDb.fixture()
        saveProfile(db, profile)
        assertEquals(profile, fetchProfile(db))
    }

    @Test
    fun `numbers are stored the way RN stored them`() {
        // A rollback to the RN app (and the RN-written device values) use "80", not "80.0".
        val db = TestDb.fixture()
        saveProfile(db, profile.copy(weightKg = 82.5))
        assertEquals("82.5", getSetting(db, ProfileKeys.WEIGHT_KG))
        assertEquals("180", getSetting(db, ProfileKeys.HEIGHT_CM))
        assertEquals("1990", getSetting(db, ProfileKeys.BIRTH_YEAR))
        assertEquals("male", getSetting(db, ProfileKeys.SEX))
        assertEquals("60", getSetting(db, ProfileKeys.SESSION_MINUTES))
    }

    @Test
    fun `sessionMinutes defaults to 60 when the key is missing`() {
        val db = TestDb.fixture()
        setSetting(db, ProfileKeys.WEIGHT_KG, "80")
        setSetting(db, ProfileKeys.HEIGHT_CM, "180")
        setSetting(db, ProfileKeys.BIRTH_YEAR, "1990")
        setSetting(db, ProfileKeys.SEX, "male")
        assertEquals(60, fetchProfile(db)!!.sessionMinutes)
    }

    @Test
    fun `fetchProfile rejects an unknown sex and non-positive numbers`() {
        val db = TestDb.fixture()
        saveProfile(db, profile)
        setSetting(db, ProfileKeys.SEX, "x")
        assertNull(fetchProfile(db))
        setSetting(db, ProfileKeys.SEX, "female")
        setSetting(db, ProfileKeys.WEIGHT_KG, "0")
        assertNull(fetchProfile(db))
    }

    @Test
    fun `saveProfile fills timed activity rows without kcal, per activity MET`() {
        val db = TestDb.fixture()
        db.execSQL(
            """INSERT INTO activity_sessions (id, activity_id, performed_at, duration_minutes, kcal) VALUES
                 (1, 1, '2026-08-01', 90, NULL),
                 (2, 2, '2026-08-02', 60, NULL),
                 (3, 1, '2026-08-03', NULL, NULL),
                 (4, 1, '2026-08-04', 60, 999)""",
        )
        saveProfile(db, profile, year)
        val kcal = db.query("SELECT kcal FROM activity_sessions ORDER BY id") { it.intOrNull("kcal") }
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 90, profile, year), kcal[0])
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("altinha"), 60, profile, year), kcal[1])
        assertNull(kcal[2]) // untimed stays unknown
        assertEquals(999, kcal[3]) // existing snapshot untouched
    }

    @Test
    fun `saveProfile fills finished plan sessions with the flat estimate, skips unfinished`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished, kcal) VALUES
                 (10, 1, 1, 'Lower', 1, NULL),
                 (11, 1, 2, 'Upper', 0, NULL),
                 (12, 1, 3, 'Lower', 1, 777)""",
        )
        saveProfile(db, profile, year)
        val kcal = db.query("SELECT kcal FROM sessions ORDER BY id") { it.intOrNull("kcal") }
        assertEquals(listOf(estimateKcal(STRENGTH_MET, 60, profile, year), null, 777), kcal)
    }

    @Test
    fun `fetchActivities returns the catalogue ordered by id`() {
        assertEquals(
            listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha")),
            fetchActivities(TestDb.fixture()),
        )
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SettingsDaoTest'`
Expected: compile errors `Unresolved reference 'getSetting'`, `'ProfileKeys'`, `'Activity'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/data/Rows.kt`:

```kotlin
package com.workoutwarden.data

/** Partial-update field, mirroring the RN patches' undefined-vs-null: [Unset] leaves
 * the column alone, [Set] writes the value (null = NULL). */
sealed interface Opt<out T> {
    data object Unset : Opt<Nothing>

    data class Set<T>(val value: T) : Opt<T>
}

data class Plan(val id: Long, val slug: String, val name: String, val description: String?)

data class PlanDay(
    val id: Long,
    val planId: Long,
    val sessionTemplateId: Long,
    val dayIndex: Int,
    val weekdayLabel: String?,
    val sessionTemplateName: String,
)

data class SetLog(
    val id: Long,
    val sessionExerciseId: Long,
    val setIndex: Int,
    val weight: Double?,
    val reps: Int?,
    val seconds: Int?,
)

data class ExerciseInstance(
    val id: Long,
    val sessionId: Long,
    val exerciseId: Long,
    val exerciseSlug: String,
    val exerciseName: String,
    val exerciseDescription: String?,
    val video: String?,
    val orderIndex: Int,
    val circuitIndex: Int?,
    val circuitRounds: Int?,
    val prescribedReps: Int?,
    val prescribedSeconds: Int?,
    val prescribedSets: Int,
    val perSide: Boolean,
    val asMaximum: Boolean,
    val hint: String?,
    val finished: Boolean,
    val sets: List<SetLog>,
)

data class Session(
    val id: Long,
    val weekId: Long,
    val dayIndex: Int,
    val weekdayLabel: String?,
    val sessionName: String,
    val trainedAt: String?,
    val finished: Boolean,
    val notes: String?,
    val kcal: Int?,
    val exercises: List<ExerciseInstance>,
)

data class Week(
    val id: Long,
    val planId: Long,
    val planName: String,
    val createdAt: String,
    val finished: Boolean,
    val sessions: List<Session>,
)

data class Activity(val id: Long, val slug: String, val name: String)

data class ActivitySession(
    val id: Long,
    val activityId: Long,
    val activitySlug: String,
    val activityName: String,
    /** Local YYYY-MM-DD — never parse it through a UTC timestamp. */
    val performedAt: String,
    val durationMinutes: Int?,
    val distanceKm: Double?,
    val spot: String?,
    val note: String?,
    /** 1..5, UI-enforced. */
    val rating: Int?,
    /** Snapshot computed at save time; null = unknown, never 0. */
    val kcal: Int?,
    val createdAt: String,
)

data class ActivitySessionDraft(
    val activityId: Long,
    val performedAt: String,
    val durationMinutes: Int?,
    val spot: String?,
    val note: String?,
    val rating: Int? = null,
    val distanceKm: Double? = null,
)

data class ActivitySessionPatch(
    val activityId: Opt<Long> = Opt.Unset,
    val performedAt: Opt<String> = Opt.Unset,
    val durationMinutes: Opt<Int?> = Opt.Unset,
    val distanceKm: Opt<Double?> = Opt.Unset,
    val spot: Opt<String?> = Opt.Unset,
    val note: Opt<String?> = Opt.Unset,
    val rating: Opt<Int?> = Opt.Unset,
)

data class SetPatch(
    val weight: Opt<Double?> = Opt.Unset,
    val reps: Opt<Int?> = Opt.Unset,
    val seconds: Opt<Int?> = Opt.Unset,
)

data class WeekRecap(
    val planName: String,
    /** 1-based ordinal of the week within its plan (ordered by id). */
    val weekNumber: Int,
    val sessionsDone: Int,
    val sessionsTotal: Int,
    /** Activities logged in the ISO week the caller passes (week rows are not calendar-anchored). */
    val activityCount: Int,
    /** Known kcal; null when every snapshot is NULL — NULL means unknown, never 0. */
    val kcal: Int?,
)

data class HomeSummary(val activePlan: Plan, val currentWeek: Week?, val nextSession: Session?)

data class StatsPoint(val date: String, val maxWeight: Double?, val maxReps: Int?)

data class HeatmapDatum(val count: Int, val planId: Long)

data class ActivityDayEntry(val activityId: Long, val count: Int)

data class KcalTotals(val training: Int, val activities: Int, val total: Int)

data class PrevSetValue(val reps: Int?, val weight: Double?)

data class ExerciseHistory(val prevSetsByIndex: Map<Int, PrevSetValue>, val maxWeight: Double?)

data class ExerciseRef(val slug: String, val name: String)

/** [weekFinished] is true only when this call moved the week to finished. */
data class FinishResult(val weekFinished: Boolean)
```

`kotlin/app/src/main/java/com/workoutwarden/data/SettingsDao.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityMet
import com.workoutwarden.domain.bmrKcalPerDay
import com.workoutwarden.domain.estimateKcal
import java.time.Year

object ProfileKeys {
    const val WEIGHT_KG = "profile_weight_kg"
    const val HEIGHT_CM = "profile_height_cm"
    const val BIRTH_YEAR = "profile_birth_year"
    const val SEX = "profile_sex"
    const val SESSION_MINUTES = "profile_session_minutes"
}

fun getSetting(db: SQLiteDatabase, key: String): String? =
    db.query("SELECT value FROM settings WHERE key = ?", key) { it.strOrNull("value") }.firstOrNull()

fun setSetting(db: SQLiteDatabase, key: String, value: String) {
    db.exec(
        """INSERT INTO settings (key, value) VALUES (?, ?)
           ON CONFLICT(key) DO UPDATE SET value = excluded.value""",
        key,
        value,
    )
}

fun fetchActivePlanId(db: SQLiteDatabase): Long? = getSetting(db, "active_plan_id")?.toLongOrNull()

fun setActivePlanId(db: SQLiteDatabase, planId: Long) = setSetting(db, "active_plan_id", planId.toString())

/** Null until all four BMR fields are set and plausible. */
fun fetchProfile(db: SQLiteDatabase): UserProfile? {
    val keys = arrayOf(ProfileKeys.WEIGHT_KG, ProfileKeys.HEIGHT_CM, ProfileKeys.BIRTH_YEAR, ProfileKeys.SEX, ProfileKeys.SESSION_MINUTES)
    val map = db.query("SELECT key, value FROM settings WHERE key IN (?, ?, ?, ?, ?)", *keys) {
        it.str("key") to it.strOrNull("value")
    }.toMap()
    fun positive(key: String): Double? = map[key]?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val weightKg = positive(ProfileKeys.WEIGHT_KG) ?: return null
    val heightCm = positive(ProfileKeys.HEIGHT_CM) ?: return null
    val birthYear = positive(ProfileKeys.BIRTH_YEAR)?.toInt() ?: return null
    val sex = Sex.fromKey(map[ProfileKeys.SEX]) ?: return null
    val sessionMinutes = positive(ProfileKeys.SESSION_MINUTES)?.toInt() ?: 60
    return UserProfile(weightKg, heightCm, birthYear, sex, sessionMinutes)
}

/** Persists the profile, then backfills kcal snapshots for rows that never had one
 * (kcal IS NULL). Existing snapshots are deliberately untouched — per-entry kcal is
 * frozen at write time; profile edits only fill gaps. */
fun saveProfile(db: SQLiteDatabase, profile: UserProfile, currentYear: Int = Year.now().value) {
    db.inTransaction {
        setSetting(db, ProfileKeys.WEIGHT_KG, profile.weightKg.plain())
        setSetting(db, ProfileKeys.HEIGHT_CM, profile.heightCm.plain())
        setSetting(db, ProfileKeys.BIRTH_YEAR, profile.birthYear.toString())
        setSetting(db, ProfileKeys.SEX, profile.sex.key)
        setSetting(db, ProfileKeys.SESSION_MINUTES, profile.sessionMinutes.toString())

        val bmr = bmrKcalPerDay(profile, currentYear)
        for (a in fetchActivities(db)) {
            val perMinute = activityMet(a.slug) * bmr / 24 / 60
            // A nonsense profile (BMR ≤ 0) must not write 0/negative kcal over NULLs.
            if (!(perMinute > 0)) continue
            db.exec(
                """UPDATE activity_sessions
                   SET kcal = CAST(ROUND(duration_minutes * ?) AS INTEGER)
                   WHERE kcal IS NULL AND duration_minutes IS NOT NULL AND duration_minutes > 0 AND activity_id = ?""",
                perMinute,
                a.id,
            )
        }
        estimateKcal(STRENGTH_MET, profile.sessionMinutes, profile, currentYear)?.let { sessionKcal ->
            db.exec("UPDATE sessions SET kcal = ? WHERE kcal IS NULL AND finished = 1", sessionKcal)
        }
    }
}

/** "80" instead of "80.0" — the format RN wrote (String(80)) and reads back. */
private fun Double.plain(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()
```

`kotlin/app/src/main/java/com/workoutwarden/data/ActivitiesDao.kt` (catalogue only; Task 8 adds the sessions):

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

fun fetchActivities(db: SQLiteDatabase): List<Activity> =
    db.query("SELECT id, slug, name FROM activities ORDER BY id ASC") {
        Activity(it.long("id"), it.str("slug"), it.str("name"))
    }
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SettingsDaoTest'`
Expected: `BUILD SUCCESSFUL`, 11 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data kotlin/app/src/test/java/com/workoutwarden/data
git commit -m "feat(kotlin): row types, settings, profile with kcal backfill, activity catalogue

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: initDB / seedDB

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/data/Seeding.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/SeedingTest.kt`

**Interfaces:**
- Consumes: `applySchema`, SQL helpers (Task 1); `normalizeLegacyNote` (Task 2); `SeedBundle`, `validateSeed`, `SEED_REVISION`, seed types (Task 3); `getSetting`, `setSetting` (Task 4).
- Produces: `fun initDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION)` (schema + seed in **one transaction**); `fun seedDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION)`.

- [ ] **Step 1: Write the failing test** (all cases of `__tests__/seedMigration.test.ts` + distance_km + run/climb + atomicity)

`kotlin/app/src/test/java/com/workoutwarden/data/SeedingTest.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.seeds.PLANS
import com.workoutwarden.seeds.SEED_REVISION
import com.workoutwarden.seeds.SeedBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeedingTest {
    private fun fresh(): SQLiteDatabase = SQLiteDatabase.create(null).also { it.setForeignKeyConstraintsEnabled(true) }

    /** Prescription rows stored for a template slug, in order. */
    private fun storedRows(db: SQLiteDatabase, templateSlug: String): List<List<Any?>> =
        db.query(
            """SELECT e.slug AS exercise_slug, ste.order_index, ste.prescribed_sets, ste.prescribed_reps,
                      ste.prescribed_seconds, ste.per_side, ste.as_maximum, ste.circuit_index, ste.circuit_rounds, ste.hint
                 FROM session_template_exercises ste
                 JOIN session_templates st ON st.id = ste.session_template_id
                 JOIN exercises e          ON e.id = ste.exercise_id
                WHERE st.slug = ?
                ORDER BY ste.order_index""",
            templateSlug,
        ) { c ->
            listOf(
                c.str("exercise_slug"), c.int("order_index"), c.int("prescribed_sets"), c.intOrNull("prescribed_reps"),
                c.intOrNull("prescribed_seconds"), c.int("per_side"), c.int("as_maximum"), c.intOrNull("circuit_index"),
                c.intOrNull("circuit_rounds"), c.strOrNull("hint"),
            )
        }

    private fun weekdayLabels(db: SQLiteDatabase, planSlug: String): List<Pair<Int, String?>> =
        db.query(
            "SELECT pd.day_index, pd.weekday_label FROM plan_days pd JOIN plans p ON p.id = pd.plan_id WHERE p.slug = ? ORDER BY pd.day_index",
            planSlug,
        ) { it.int("day_index") to it.strOrNull("weekday_label") }

    private fun revision(db: SQLiteDatabase) = getSetting(db, "seed_revision")?.toInt() ?: 0

    @Test
    fun `seeds a fresh install and records the revision`() {
        val db = fresh()
        initDB(db)
        assertEquals(SEED_REVISION, revision(db))
        val surf2 = PLANS.single { it.slug == "surf-2" }
        assertEquals(surf2.sessionTemplates.single { it.slug == "surf2-power-mon" }.exercises.size, storedRows(db, "surf2-power-mon").size)
        assertEquals("1", getSetting(db, "active_plan_id")) // first seeded plan = surf
    }

    @Test
    fun `is idempotent`() {
        val db = fresh()
        initDB(db)
        val before = storedRows(db, "surf2-power-mon")
        initDB(db)
        assertEquals(before, storedRows(db, "surf2-power-mon"))
    }

    @Test
    fun `rewrites stale prescriptions when the stored revision is behind`() {
        val db = fresh()
        initDB(db)
        val expected = storedRows(db, "surf2-strength-thu")
        db.execSQL(
            """UPDATE session_template_exercises SET prescribed_sets = 99, hint = NULL
               WHERE session_template_id = (SELECT id FROM session_templates WHERE slug = 'surf2-strength-thu')""",
        )
        db.execSQL(
            """DELETE FROM session_template_exercises
               WHERE session_template_id = (SELECT id FROM session_templates WHERE slug = 'surf2-strength-thu') AND order_index = 3""",
        )
        db.execSQL("UPDATE settings SET value = '1' WHERE key = 'seed_revision'")
        initDB(db)
        assertEquals(expected, storedRows(db, "surf2-strength-thu"))
        assertEquals(SEED_REVISION, revision(db))
    }

    @Test
    fun `restores stale plan_days weekday labels when the revision is behind`() {
        val db = fresh()
        initDB(db)
        val expected = weekdayLabels(db, "strength")
        assertTrue(expected.isNotEmpty() && expected.all { it.second != null }) // guard against a vacuous pass
        db.execSQL("UPDATE plan_days SET weekday_label = NULL WHERE plan_id = (SELECT id FROM plans WHERE slug = 'strength')")
        db.execSQL("UPDATE settings SET value = '1' WHERE key = 'seed_revision'")
        initDB(db)
        assertEquals(expected, weekdayLabels(db, "strength"))
    }

    @Test
    fun `does not rewrite templates when the revision is current`() {
        val db = fresh()
        initDB(db)
        db.execSQL("UPDATE session_template_exercises SET hint = 'device edit' WHERE order_index = 1")
        initDB(db)
        assertEquals("device edit", db.scalarString("SELECT hint FROM session_template_exercises WHERE order_index = 1 LIMIT 1"))
    }

    @Test
    fun `leaves recorded training data untouched during a refresh`() {
        val db = fresh()
        initDB(db)
        val planId = db.scalarLong("SELECT id FROM plans WHERE slug = 'surf-2'")!!
        val exId = db.scalarLong("SELECT id FROM exercises LIMIT 1")!!
        db.exec("INSERT INTO weeks (id, plan_id) VALUES (1, ?)", planId)
        db.execSQL("INSERT INTO sessions (id, week_id, day_index, session_name, finished) VALUES (1, 1, 1, 'Power + Posterior', 1)")
        db.exec("INSERT INTO session_exercises (id, session_id, exercise_id, order_index, prescribed_sets, prescribed_reps) VALUES (1, 1, ?, 1, 3, 8)", exId)
        db.execSQL("INSERT INTO sets (session_exercise_id, set_index, weight, reps) VALUES (1, 1, 42.5, 8)")
        db.execSQL("UPDATE settings SET value = '1' WHERE key = 'seed_revision'")
        initDB(db)
        assertEquals(1L, db.scalarLong("SELECT COUNT(*) FROM weeks"))
        assertEquals(1L, db.scalarLong("SELECT COUNT(*) FROM sessions"))
        assertEquals(listOf(3, 8), db.query("SELECT prescribed_sets, prescribed_reps FROM session_exercises WHERE id = 1") { listOf(it.int("prescribed_sets"), it.int("prescribed_reps")) }.single())
        assertEquals(42.5 to 8, db.query("SELECT weight, reps FROM sets WHERE set_index = 1") { it.doubleOrNull("weight") to it.intOrNull("reps") }.single())
    }

    @Test
    fun `adds rating, kcal and distance_km columns to pre-existing tables`() {
        // A device whose tables pre-date these columns: CREATE TABLE IF NOT EXISTS keeps
        // the old shape, only the ALTERs help.
        val db = fresh()
        db.execSQL(
            """CREATE TABLE activity_sessions (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 activity_id INTEGER NOT NULL REFERENCES activities(id),
                 performed_at TEXT NOT NULL,
                 duration_minutes INTEGER,
                 spot TEXT,
                 note TEXT,
                 created_at DATETIME DEFAULT (datetime('now'))
               )""",
        )
        db.execSQL(
            """CREATE TABLE sessions (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 week_id INTEGER NOT NULL REFERENCES weeks(id) ON DELETE CASCADE,
                 day_index INTEGER NOT NULL,
                 weekday_label TEXT,
                 session_name TEXT NOT NULL,
                 trained_at DATETIME,
                 finished BOOLEAN NOT NULL DEFAULT 0,
                 notes TEXT
               )""",
        )
        db.execSQL("CREATE TABLE exercises (id INTEGER PRIMARY KEY AUTOINCREMENT, slug TEXT NOT NULL UNIQUE, name TEXT NOT NULL, video TEXT)")
        initDB(db)
        assertTrue(db.columns("activity_sessions").containsAll(listOf("rating", "kcal", "distance_km")))
        assertTrue(db.columns("sessions").contains("kcal"))
        assertTrue(db.columns("exercises").contains("description"))
    }

    @Test
    fun `seeds the activity catalogue incl run and climb, idempotently`() {
        val db = fresh()
        val expected = listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha"), Activity(3, "run", "Running"), Activity(4, "climb", "Climbing"))
        initDB(db)
        assertEquals(expected, fetchActivities(db))
        initDB(db)
        assertEquals(expected, fetchActivities(db))
    }

    @Test
    fun `an upgraded device keeps its activity ids and appends run and climb`() {
        val db = fresh()
        applySchema(db)
        // RN device: altinha was logged first, so it got id 1.
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (1, 'altinha', 'Altinha'), (2, 'surf', 'Surfing')")
        initDB(db)
        assertEquals(
            listOf(Activity(1, "altinha", "Altinha"), Activity(2, "surf", "Surfing"), Activity(3, "run", "Running"), Activity(4, "climb", "Climbing")),
            fetchActivities(db),
        )
    }

    @Test
    fun `strips legacy dash bullets once and leaves plain and null notes intact`() {
        val db = fresh()
        initDB(db)
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, note) VALUES (1, 1, '2026-08-06', '- Tons of people\n- longboard\n- maybe 4 waves surfed')")
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, note) VALUES (2, 1, '2026-08-06', 'With indo boys and one tourist before. Easy')")
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, note) VALUES (3, 1, '2026-08-06', NULL)")
        db.execSQL("DELETE FROM settings WHERE key = 'note_list_migrated'")
        initDB(db)
        val notes = db.query("SELECT note FROM activity_sessions ORDER BY id") { it.strOrNull("note") }
        assertEquals(listOf("Tons of people\nlongboard\nmaybe 4 waves surfed", "With indo boys and one tourist before. Easy", null), notes)
    }

    @Test
    fun `the note migration runs exactly once`() {
        val db = fresh()
        initDB(db)
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, note) VALUES (1, 1, '2026-08-06', '- 4 foot swell predicted')")
        initDB(db)
        assertEquals("- 4 foot swell predicted", db.scalarString("SELECT note FROM activity_sessions WHERE id = 1"))
    }

    @Test
    fun `an invalid seed bundle fails before anything is written`() {
        val db = fresh()
        val broken = SeedBundle.DEFAULT.copy(exercises = SeedBundle.DEFAULT.exercises + SeedBundle.DEFAULT.exercises.first())
        assertThrows(IllegalStateException::class.java) { initDB(db, broken) }
        assertTrue(db.query("SELECT name FROM sqlite_master WHERE name = 'plans'") { it.str("name") }.isEmpty())
    }

    @Test
    fun `a failure mid-seed rolls back everything`() {
        // prescribedSets = 0 passes the validator but violates CHECK(prescribed_sets >= 1)
        // on insert — after exercises and the first plans were already written.
        val db = fresh()
        val last = SeedBundle.DEFAULT.plans.last()
        val badTemplate = last.sessionTemplates.first().let { t ->
            t.copy(exercises = t.exercises.mapIndexed { i, e -> if (i == 0) e.copy(prescribedSets = 0) else e })
        }
        val broken = SeedBundle.DEFAULT.copy(plans = SeedBundle.DEFAULT.plans.dropLast(1) + last.copy(sessionTemplates = listOf(badTemplate) + last.sessionTemplates.drop(1)))
        assertThrows(SQLiteException::class.java) { initDB(db, broken) }
        assertNull(db.query("SELECT name FROM sqlite_master WHERE name = 'exercises'") { it.str("name") }.firstOrNull())
    }

}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SeedingTest'`
Expected: compile error `Unresolved reference 'initDB'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/data/Seeding.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.workoutwarden.domain.normalizeLegacyNote
import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.SEED_REVISION
import com.workoutwarden.seeds.SeedBundle
import com.workoutwarden.seeds.validateSeed

/**
 * The startup gate's work: schema + seeds, on every start. One transaction — a
 * failure anywhere (validator, constraint, crash) leaves the DB exactly as it was,
 * never half-seeded. (The RN app ran the same statements without a transaction.)
 */
fun initDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION) {
    validateSeed(bundle) // fail fast, before the transaction even starts
    db.inTransaction {
        applySchema(db)
        seedDB(db, bundle, seedRevision)
    }
}

// Lightweight in-place migrations for installs whose tables pre-date a column.
// SQLite throws "duplicate column" when it already exists — the success path on
// fresh installs (CREATE TABLE already has it), so the exception is swallowed.
private val COLUMN_MIGRATIONS = listOf(
    "ALTER TABLE exercises ADD COLUMN description TEXT",
    "ALTER TABLE activity_sessions ADD COLUMN rating INTEGER",
    "ALTER TABLE activity_sessions ADD COLUMN kcal INTEGER",
    "ALTER TABLE sessions ADD COLUMN kcal INTEGER",
    "ALTER TABLE activity_sessions ADD COLUMN distance_km REAL",
)

/** Ported from databaseService.ts:seedDB. Call through [initDB] (transaction + schema). */
fun seedDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION) {
    validateSeed(bundle)
    for (sql in COLUMN_MIGRATIONS) {
        try {
            db.execSQL(sql)
        } catch (_: SQLiteException) {
            // column already exists
        }
    }
    migrateLegacyNotes(db)

    // session_templates are write-once: when the seed revision moves ahead of the
    // stored one, refresh template content in place. Safe for user data — weeks,
    // sessions and sets hang off session_exercises, a copy taken at week creation.
    val storedRevision = getSetting(db, "seed_revision")?.toIntOrNull() ?: 0
    val isFreshInstall = db.query("SELECT COUNT(*) AS n FROM plans") { it.long("n") }.single() == 0L
    val refreshTemplates = !isFreshInstall && storedRevision < seedRevision

    // 1. Exercise catalogue: grows, never shrinks.
    for (ex in bundle.exercises) {
        db.exec(
            """INSERT INTO exercises (slug, name, video, description) VALUES (?, ?, ?, ?)
               ON CONFLICT(slug) DO UPDATE SET name = excluded.name, video = excluded.video, description = excluded.description""",
            ex.slug, ex.name, ex.video, ex.description,
        )
    }
    // 1b. Activity catalogue: grows, never shrinks, revision-independent.
    for (act in bundle.activities) {
        db.exec(
            "INSERT INTO activities (slug, name) VALUES (?, ?) ON CONFLICT(slug) DO UPDATE SET name = excluded.name",
            act.slug, act.name,
        )
    }

    for (plan in bundle.plans) {
        // 2. Plan: insert if missing; refresh name/description on a revision bump.
        val existingPlanId = db.query("SELECT id FROM plans WHERE slug = ?", plan.slug) { it.long("id") }.firstOrNull()
        val planId = if (existingPlanId == null) {
            db.insert("INSERT INTO plans (slug, name, description) VALUES (?, ?, ?)", plan.slug, plan.name, plan.description)
        } else {
            if (refreshTemplates) {
                db.exec("UPDATE plans SET name = ?, description = ? WHERE id = ?", plan.name, plan.description, existingPlanId)
            }
            existingPlanId
        }

        // 3. Templates: insert missing slugs; on a bump rewrite existing prescriptions.
        val templateIdBySlug = HashMap<String, Long>()
        for (tpl in plan.sessionTemplates) {
            val existingTplId = db.query("SELECT id FROM session_templates WHERE slug = ?", tpl.slug) { it.long("id") }.firstOrNull()
            val tplId = if (existingTplId == null) {
                db.insert("INSERT INTO session_templates (slug, name) VALUES (?, ?)", tpl.slug, tpl.name)
                    .also { insertTemplateExercises(db, it, tpl.exercises) }
            } else {
                if (refreshTemplates) {
                    db.exec("UPDATE session_templates SET name = ? WHERE id = ?", tpl.name, existingTplId)
                    db.exec("DELETE FROM session_template_exercises WHERE session_template_id = ?", existingTplId)
                    insertTemplateExercises(db, existingTplId, tpl.exercises)
                }
                existingTplId
            }
            templateIdBySlug[tpl.slug] = tplId
        }

        // 4. plan_days: insert missing (plan_id, day_index); on a bump re-point existing days.
        for (day in plan.days) {
            val tplId = templateIdBySlug.getValue(day.sessionTemplateSlug)
            val dayId = db.query("SELECT id FROM plan_days WHERE plan_id = ? AND day_index = ?", planId, day.dayIndex) { it.long("id") }.firstOrNull()
            if (dayId == null) {
                db.exec(
                    "INSERT INTO plan_days (plan_id, session_template_id, day_index, weekday_label) VALUES (?, ?, ?, ?)",
                    planId, tplId, day.dayIndex, day.weekdayLabel,
                )
            } else if (refreshTemplates) {
                db.exec("UPDATE plan_days SET session_template_id = ?, weekday_label = ? WHERE id = ?", tplId, day.weekdayLabel, dayId)
            }
        }
    }

    // 5. Record the revision we just seeded/refreshed to.
    setSetting(db, "seed_revision", seedRevision.toString())

    // 6. Default active_plan_id to the first seeded plan if not set yet.
    if (getSetting(db, "active_plan_id") == null && bundle.plans.isNotEmpty()) {
        db.query("SELECT id FROM plans WHERE slug = ? LIMIT 1", bundle.plans.first().slug) { it.long("id") }
            .firstOrNull()
            ?.let { setSetting(db, "active_plan_id", it.toString()) }
    }
}

/** Writes a template's prescription rows. Callers must have cleared existing rows —
 * session_template_exercises has no natural key to upsert on. */
private fun insertTemplateExercises(db: SQLiteDatabase, templateId: Long, exercises: List<ExercisePrescription>) {
    for (ex in exercises) {
        val exId = db.query("SELECT id FROM exercises WHERE slug = ?", ex.exerciseSlug) { it.long("id") }.single()
        db.exec(
            """INSERT INTO session_template_exercises
                 (session_template_id, exercise_id, order_index, circuit_index, circuit_rounds,
                  prescribed_reps, prescribed_seconds, prescribed_sets, per_side, as_maximum, hint)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            templateId, exId, ex.orderIndex, ex.circuitIndex, ex.circuitRounds,
            ex.prescribedReps, ex.prescribedSeconds, ex.prescribedSets, ex.perSide, ex.asMaximum, ex.hint,
        )
    }
}

/** One-shot: notes hand-written as "- item" lines lose their bullets (the list UI
 * renders its own). Guarded by a settings key — running twice would strip a later
 * note that deliberately starts with "- ". */
private fun migrateLegacyNotes(db: SQLiteDatabase) {
    if (getSetting(db, "note_list_migrated") != null) return
    val rows = db.query("SELECT id, note FROM activity_sessions WHERE note IS NOT NULL") { it.long("id") to it.str("note") }
    for ((id, note) in rows) {
        val normalized = normalizeLegacyNote(note)
        if (normalized != note) db.exec("UPDATE activity_sessions SET note = ? WHERE id = ?", normalized.ifEmpty { null }, id)
    }
    setSetting(db, "note_list_migrated", "1")
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.SeedingTest'`
Expected: `BUILD SUCCESSFUL`, 13 tests, 0 failures. If `a failure mid-seed rolls back everything` fails because `exercises` exists: the transaction is not wrapping `applySchema` + `seedDB` — fix `initDB`, not the test.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data/Seeding.kt kotlin/app/src/test/java/com/workoutwarden/data/SeedingTest.kt
git commit -m "feat(kotlin): initDB/seedDB ported from RN, atomic, with distance_km migration

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Plans, weeks, sessions, sets

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/data/PlansDao.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/PlansDaoTest.kt`

**Interfaces:**
- Consumes: SQL helpers, `TestDb` (Task 1); `estimateKcal`, `STRENGTH_MET` (Task 2); row types, `fetchProfile`, `saveProfile` (Task 4); `initDB` (Task 5, for seeded fixtures).
- Produces: `fetchPlans(db): List<Plan>`, `internal fun Cursor.toPlan(): Plan`, `fetchPlanDays(db, planId: Long): List<PlanDay>`, `createWeek(db, planId: Long): Long`, `deleteWeek(db, weekId: Long)`, `fetchAllWeeks(db): List<Week>`, `fetchWeeksByPlan(db, planId: Long): List<Week>`, `fetchWeekById(db, weekId: Long): Week?`, `fetchExerciseHistory(db, exerciseIds: List<Long>, excludeSessionId: Long): Map<Long, ExerciseHistory>`, `updateSet(db, setId: Long, patch: SetPatch)`, `setSessionExerciseFinished(db, sessionExerciseId: Long, finished: Boolean)`, `finishSession(db, sessionId: Long, currentYear: Int = Year.now().value): FinishResult`, `fetchWeekRecap(db, weekId: Long, isoWeekStart: String, isoWeekEnd: String): WeekRecap` (throws `NoSuchElementException("Week $weekId not found")`).

- [ ] **Step 1: Write the failing test** (finishSession/recap ported from `__tests__/celebrationDb.test.ts` and `profileService.test.ts`; createWeek/hydrate/history/updateSet are new — RN had no tests for them)

`kotlin/app/src/test/java/com/workoutwarden/data/PlansDaoTest.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import com.workoutwarden.seeds.PLANS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class PlansDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    private fun seeded(): SQLiteDatabase = SQLiteDatabase.create(null).also {
        it.setForeignKeyConstraintsEnabled(true)
        initDB(it)
    }

    /** celebrationDb.test.ts fixture: plan 1 'Surf 2.0' with weeks 1+2; week 2 has open sessions 10–12. */
    private fun recapDb(): SQLiteDatabase = TestDb.empty().also { db ->
        db.execSQL("INSERT INTO plans (id, slug, name) VALUES (1, 'surf-2', 'Surf 2.0')")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished) VALUES
                 (10, 2, 1, 'Foundation A', 0), (11, 2, 2, 'Foundation B', 0), (12, 2, 3, 'Foundation C', 0)""",
        )
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (1, 'surf', 'Surfing'), (2, 'altinha', 'Altinha')")
    }

    private fun weekFinished(db: SQLiteDatabase, weekId: Long) = db.scalarLong("SELECT finished FROM weeks WHERE id = $weekId")

    @Test
    fun `fetchPlans lists the seeded plans by id`() =
        assertEquals(listOf("surf", "surf-2", "strength"), fetchPlans(seeded()).map { it.slug })

    @Test
    fun `fetchPlanDays returns the days with template names in day order`() {
        val db = seeded()
        val surf2 = PLANS.single { it.slug == "surf-2" }
        val days = fetchPlanDays(db, fetchPlans(db).single { it.slug == "surf-2" }.id)
        assertEquals(surf2.days.map { it.dayIndex }, days.map { it.dayIndex })
        assertEquals(surf2.days.map { it.weekdayLabel }, days.map { it.weekdayLabel })
        val names = surf2.sessionTemplates.associate { it.slug to it.name }
        assertEquals(surf2.days.map { names.getValue(it.sessionTemplateSlug) }, days.map { it.sessionTemplateName })
    }

    @Test
    fun `createWeek copies the template prescriptions and pre-creates empty sets`() {
        val db = seeded()
        val planId = fetchPlans(db).single { it.slug == "surf-2" }.id
        val weekId = createWeek(db, planId)
        val week = fetchWeekById(db, weekId)!!
        val surf2 = PLANS.single { it.slug == "surf-2" }
        assertEquals(surf2.days.size, week.sessions.size)
        assertFalse(week.finished)
        val mon = week.sessions.first()
        val tpl = surf2.sessionTemplates.single { it.slug == surf2.days.first().sessionTemplateSlug }
        assertEquals(tpl.exercises.map { it.exerciseSlug }, mon.exercises.map { it.exerciseSlug })
        assertEquals(tpl.exercises.map { it.prescribedSets }, mon.exercises.map { it.sets.size })
        assertEquals(tpl.exercises.map { it.hint }, mon.exercises.map { it.hint })
        assertTrue(mon.exercises.flatMap { it.sets }.all { it.weight == null && it.reps == null && it.seconds == null })
        assertEquals(mon.exercises.first().sets.map { it.setIndex }, (1..tpl.exercises.first().prescribedSets).toList())
    }

    @Test
    fun `fetchWeeksByPlan lists newest first, deleteWeek cascades`() {
        val db = seeded()
        val planId = fetchPlans(db).first().id
        val older = createWeek(db, planId)
        val newer = createWeek(db, planId) // same created_at second — id breaks the tie
        assertEquals(listOf(newer, older), fetchWeeksByPlan(db, planId).map { it.id })
        assertEquals(listOf(newer, older), fetchAllWeeks(db).map { it.id })
        deleteWeek(db, newer)
        assertEquals(listOf(older), fetchWeeksByPlan(db, planId).map { it.id })
        assertEquals(0L, db.scalarLong("SELECT COUNT(*) FROM sessions WHERE week_id = $newer"))
        assertNull(fetchWeekById(db, newer))
    }

    @Test
    fun `updateSet changes only the given fields, null clears`() {
        val db = seeded()
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).first().id))!!
        val set = week.sessions.first().exercises.first().sets.first()
        updateSet(db, set.id, SetPatch(weight = Opt.Set(42.5), reps = Opt.Set(8)))
        updateSet(db, set.id, SetPatch(seconds = Opt.Set(30)))
        updateSet(db, set.id, SetPatch(reps = Opt.Set(null)))
        updateSet(db, set.id, SetPatch())
        val after = fetchWeekById(db, week.id)!!.sessions.first().exercises.first().sets.first()
        assertEquals(SetLog(set.id, set.sessionExerciseId, set.setIndex, 42.5, null, 30), after)
    }

    @Test
    fun `setSessionExerciseFinished toggles the flag`() {
        val db = seeded()
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).first().id))!!
        val se = week.sessions.first().exercises.first()
        setSessionExerciseFinished(db, se.id, true)
        assertTrue(fetchWeekById(db, week.id)!!.sessions.first().exercises.first().finished)
        setSessionExerciseFinished(db, se.id, false)
        assertFalse(fetchWeekById(db, week.id)!!.sessions.first().exercises.first().finished)
    }

    @Test
    fun `fetchExerciseHistory returns the latest values per set index and the max weight, excluding a session`() {
        val db = seeded()
        val planId = fetchPlans(db).first().id
        val w1 = fetchWeekById(db, createWeek(db, planId))!!
        val w2 = fetchWeekById(db, createWeek(db, planId))!!
        val w3 = fetchWeekById(db, createWeek(db, planId))!!
        val ex1 = w1.sessions.first().exercises.first()
        val ex2 = w2.sessions.first().exercises.first()
        val ex3 = w3.sessions.first().exercises.first()
        updateSet(db, ex1.sets[0].id, SetPatch(weight = Opt.Set(50.0), reps = Opt.Set(5)))
        updateSet(db, ex2.sets[0].id, SetPatch(weight = Opt.Set(45.0), reps = Opt.Set(6)))
        updateSet(db, ex3.sets[0].id, SetPatch(weight = Opt.Set(99.0), reps = Opt.Set(1))) // current session: excluded
        val history = fetchExerciseHistory(db, listOf(ex1.exerciseId, 999L), excludeSessionId = ex3.sessionId)
        val h = history.getValue(ex1.exerciseId)
        assertEquals(PrevSetValue(reps = 6, weight = 45.0), h.prevSetsByIndex[1]) // newest other session wins
        assertEquals(50.0, h.maxWeight!!, 0.0)
        assertEquals(ExerciseHistory(emptyMap(), null), history.getValue(999L))
        assertEquals(emptyMap<Long, ExerciseHistory>(), fetchExerciseHistory(db, emptyList(), 1L))
    }

    @Test
    fun `finishSession reports weekFinished only when this call finished the week`() {
        val db = recapDb()
        assertEquals(FinishResult(false), finishSession(db, 10, year))
        assertEquals(0L, weekFinished(db, 2))
        assertEquals(FinishResult(false), finishSession(db, 11, year))
        assertEquals(FinishResult(true), finishSession(db, 12, year))
        assertEquals(1L, weekFinished(db, 2))
        assertEquals(FinishResult(false), finishSession(db, 11, year)) // "Update Day" never re-fires
        assertTrue(db.scalarString("SELECT trained_at FROM sessions WHERE id = 10") != null)
    }

    @Test
    fun `finishSession on an unknown session reports false`() {
        // RN returned weekFinished=true here (0 total == 0 done) and would fire the finale.
        val db = recapDb()
        assertEquals(FinishResult(false), finishSession(db, 999, year))
    }

    @Test
    fun `finishSession writes the flat kcal estimate when a profile exists`() {
        val db = recapDb()
        saveProfile(db, profile.copy(sessionMinutes = 75), year)
        finishSession(db, 10, year)
        assertEquals(
            estimateKcal(STRENGTH_MET, 75, profile.copy(sessionMinutes = 75), year)?.toLong(),
            db.scalarLong("SELECT kcal FROM sessions WHERE id = 10"),
        )
    }

    @Test
    fun `finishSession writes null kcal without a profile and still cascades`() {
        val db = recapDb()
        db.execSQL("DELETE FROM sessions WHERE id IN (11, 12)")
        assertEquals(FinishResult(true), finishSession(db, 10, year))
        assertNull(db.scalarLong("SELECT kcal FROM sessions WHERE id = 10"))
    }

    @Test
    fun `fetchWeekRecap counts, numbers the week and sums known kcal`() {
        val db = recapDb()
        db.execSQL("UPDATE sessions SET finished = 1, kcal = 300 WHERE id = 10")
        db.execSQL("UPDATE sessions SET finished = 1, kcal = NULL WHERE id = 11")
        db.execSQL("UPDATE sessions SET kcal = 777 WHERE id = 12")
        db.execSQL(
            """INSERT INTO activity_sessions (activity_id, performed_at, kcal) VALUES
                 (1, '2026-09-21', 200), (2, '2026-09-27', NULL), (1, '2026-09-20', 999), (1, '2026-09-28', 999)""",
        )
        assertEquals(
            WeekRecap(planName = "Surf 2.0", weekNumber = 2, sessionsDone = 2, sessionsTotal = 3, activityCount = 2, kcal = 500),
            fetchWeekRecap(db, 2, "2026-09-21", "2026-09-27"),
        )
    }

    @Test
    fun `fetchWeekRecap kcal is null when every snapshot is unknown`() {
        val db = recapDb()
        db.execSQL("UPDATE sessions SET finished = 1 WHERE id = 10")
        val recap = fetchWeekRecap(db, 2, "2026-09-21", "2026-09-27")
        assertNull(recap.kcal)
        assertEquals(0, recap.activityCount)
        assertEquals(1, recap.sessionsDone)
    }

    @Test
    fun `fetchWeekRecap throws for an unknown week`() {
        val e = assertThrows(NoSuchElementException::class.java) { fetchWeekRecap(recapDb(), 99, "2026-09-21", "2026-09-27") }
        assertEquals("Week 99 not found", e.message)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.PlansDaoTest'`
Expected: compile errors `Unresolved reference 'fetchPlans'`, `'createWeek'`, `'finishSession'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/data/PlansDao.kt`:

```kotlin
package com.workoutwarden.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.estimateKcal
import java.time.Year

// ---------- Plans ----------

fun fetchPlans(db: SQLiteDatabase): List<Plan> =
    db.query("SELECT id, slug, name, description FROM plans ORDER BY id ASC") { it.toPlan() }

internal fun Cursor.toPlan(): Plan = Plan(long("id"), str("slug"), str("name"), strOrNull("description"))

fun fetchPlanDays(db: SQLiteDatabase, planId: Long): List<PlanDay> =
    db.query(
        """SELECT pd.id, pd.plan_id, pd.session_template_id, pd.day_index, pd.weekday_label,
                  st.name AS session_template_name
             FROM plan_days pd
             JOIN session_templates st ON st.id = pd.session_template_id
            WHERE pd.plan_id = ?
            ORDER BY pd.day_index ASC""",
        planId,
    ) {
        PlanDay(it.long("id"), it.long("plan_id"), it.long("session_template_id"), it.int("day_index"), it.strOrNull("weekday_label"), it.str("session_template_name"))
    }

// ---------- Week creation ----------

/** Inserts a week, then copies every plan day's template prescription into
 * session_exercises and pre-creates empty sets rows (one per prescribed set).
 * The copy decouples user history from later seed edits. One transaction. */
fun createWeek(db: SQLiteDatabase, planId: Long): Long = db.inTransaction {
    val weekId = db.insert("INSERT INTO weeks (plan_id) VALUES (?)", planId)
    for (day in fetchPlanDays(db, planId)) {
        val sessionId = db.insert(
            "INSERT INTO sessions (week_id, day_index, weekday_label, session_name) VALUES (?, ?, ?, ?)",
            weekId, day.dayIndex, day.weekdayLabel, day.sessionTemplateName,
        )
        val rows = db.query(
            """SELECT exercise_id, order_index, circuit_index, circuit_rounds, prescribed_reps,
                      prescribed_seconds, prescribed_sets, per_side, as_maximum, hint
                 FROM session_template_exercises
                WHERE session_template_id = ?
                ORDER BY order_index ASC""",
            day.sessionTemplateId,
        ) { c ->
            arrayOf<Any?>(
                c.long("exercise_id"), c.int("order_index"), c.intOrNull("circuit_index"), c.intOrNull("circuit_rounds"),
                c.intOrNull("prescribed_reps"), c.intOrNull("prescribed_seconds"), c.int("prescribed_sets"),
                c.int("per_side"), c.int("as_maximum"), c.strOrNull("hint"),
            )
        }
        for (row in rows) {
            val seId = db.insert(
                """INSERT INTO session_exercises
                     (session_id, exercise_id, order_index, circuit_index, circuit_rounds,
                      prescribed_reps, prescribed_seconds, prescribed_sets, per_side, as_maximum, hint)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                sessionId, *row,
            )
            val prescribedSets = row[6] as Int
            for (i in 1..prescribedSets) {
                db.insert("INSERT INTO sets (session_exercise_id, set_index) VALUES (?, ?)", seId, i)
            }
        }
    }
    weekId
}

/** Cascades to sessions → session_exercises → sets. */
fun deleteWeek(db: SQLiteDatabase, weekId: Long) {
    db.exec("DELETE FROM weeks WHERE id = ?", weekId)
}

// ---------- Week / session reads (2 queries, no N+1) ----------

private const val WEEK_ROWS = """SELECT w.id AS week_id, w.plan_id, p.name AS plan_name,
       w.created_at, w.finished AS week_finished,
       s.id AS session_id, s.day_index, s.weekday_label, s.session_name,
       s.trained_at, s.finished AS session_finished, s.notes, s.kcal AS session_kcal
  FROM weeks w
  JOIN plans p ON p.id = w.plan_id
  LEFT JOIN sessions s ON s.week_id = w.id"""

// Deviation from RN: fetchWeeksByPlan also breaks created_at ties by id (RN only did
// so in fetchAllWeeks) — two weeks created in the same second keep a stable order.
fun fetchAllWeeks(db: SQLiteDatabase): List<Week> =
    hydrateWeeks(db, "$WEEK_ROWS ORDER BY w.created_at DESC, w.id DESC, s.day_index ASC")

fun fetchWeeksByPlan(db: SQLiteDatabase, planId: Long): List<Week> =
    hydrateWeeks(db, "$WEEK_ROWS WHERE w.plan_id = ? ORDER BY w.created_at DESC, w.id DESC, s.day_index ASC", planId)

fun fetchWeekById(db: SQLiteDatabase, weekId: Long): Week? {
    val planId = db.query("SELECT plan_id FROM weeks WHERE id = ?", weekId) { it.long("plan_id") }.firstOrNull() ?: return null
    return fetchWeeksByPlan(db, planId).firstOrNull { it.id == weekId }
}

private fun hydrateWeeks(db: SQLiteDatabase, sql: String, vararg args: Any): List<Week> {
    val weeks = LinkedHashMap<Long, Week>()
    val sessionsByWeek = LinkedHashMap<Long, MutableList<Session>>()
    db.forEachRow(sql, *args) { c ->
        val weekId = c.long("week_id")
        weeks.getOrPut(weekId) {
            Week(weekId, c.long("plan_id"), c.str("plan_name"), c.str("created_at"), c.bool("week_finished"), emptyList())
        }
        val sessions = sessionsByWeek.getOrPut(weekId) { mutableListOf() }
        c.longOrNull("session_id")?.let { sessionId ->
            sessions += Session(
                id = sessionId,
                weekId = weekId,
                dayIndex = c.int("day_index"),
                weekdayLabel = c.strOrNull("weekday_label"),
                sessionName = c.str("session_name"),
                trainedAt = c.strOrNull("trained_at"),
                finished = c.bool("session_finished"),
                notes = c.strOrNull("notes"),
                kcal = c.intOrNull("session_kcal"),
                exercises = emptyList(),
            )
        }
    }

    val sessionIds = sessionsByWeek.values.flatten().map { it.id }
    val exercisesBySession = HashMap<Long, MutableList<ExerciseInstance>>()
    if (sessionIds.isNotEmpty()) {
        val exercises = LinkedHashMap<Long, ExerciseInstance>()
        val setsByExercise = HashMap<Long, MutableList<SetLog>>()
        val placeholders = sessionIds.joinToString(",") { "?" }
        db.forEachRow(
            """SELECT se.id AS se_id, se.session_id, se.exercise_id, se.order_index,
                      se.circuit_index, se.circuit_rounds, se.prescribed_reps, se.prescribed_seconds,
                      se.prescribed_sets, se.per_side, se.as_maximum, se.hint, se.finished AS se_finished,
                      e.slug AS exercise_slug, e.name AS exercise_name, e.video, e.description AS exercise_description,
                      st.id AS set_id, st.set_index, st.weight, st.reps, st.seconds
                 FROM session_exercises se
                 JOIN exercises e ON e.id = se.exercise_id
                 LEFT JOIN sets st ON st.session_exercise_id = se.id
                WHERE se.session_id IN ($placeholders)
                ORDER BY se.session_id, se.order_index, st.set_index""",
            *sessionIds.toTypedArray(),
        ) { c ->
            val seId = c.long("se_id")
            if (seId !in exercises) {
                exercises[seId] = ExerciseInstance(
                    id = seId,
                    sessionId = c.long("session_id"),
                    exerciseId = c.long("exercise_id"),
                    exerciseSlug = c.str("exercise_slug"),
                    exerciseName = c.str("exercise_name"),
                    exerciseDescription = c.strOrNull("exercise_description"),
                    video = c.strOrNull("video"),
                    orderIndex = c.int("order_index"),
                    circuitIndex = c.intOrNull("circuit_index"),
                    circuitRounds = c.intOrNull("circuit_rounds"),
                    prescribedReps = c.intOrNull("prescribed_reps"),
                    prescribedSeconds = c.intOrNull("prescribed_seconds"),
                    prescribedSets = c.int("prescribed_sets"),
                    perSide = c.bool("per_side"),
                    asMaximum = c.bool("as_maximum"),
                    hint = c.strOrNull("hint"),
                    finished = c.bool("se_finished"),
                    sets = emptyList(),
                )
            }
            c.longOrNull("set_id")?.let { setId ->
                setsByExercise.getOrPut(seId) { mutableListOf() } +=
                    SetLog(setId, seId, c.int("set_index"), c.doubleOrNull("weight"), c.intOrNull("reps"), c.intOrNull("seconds"))
            }
        }
        for (se in exercises.values) {
            exercisesBySession.getOrPut(se.sessionId) { mutableListOf() } += se.copy(sets = setsByExercise[se.id].orEmpty())
        }
    }

    return weeks.values.map { w ->
        w.copy(sessions = sessionsByWeek[w.id].orEmpty().map { s -> s.copy(exercises = exercisesBySession[s.id].orEmpty()) })
    }
}

/** Per-exercise history for the Session UI (placeholders + PR badge): per set index
 * the values of the newest other session, plus the max weight ever logged. */
fun fetchExerciseHistory(db: SQLiteDatabase, exerciseIds: List<Long>, excludeSessionId: Long): Map<Long, ExerciseHistory> {
    if (exerciseIds.isEmpty()) return emptyMap()
    val prev = exerciseIds.associateWith { LinkedHashMap<Int, PrevSetValue>() }
    val maxWeight = HashMap<Long, Double>()
    val placeholders = exerciseIds.joinToString(",") { "?" }
    db.forEachRow(
        """SELECT se.exercise_id, st.set_index, st.reps, st.weight
             FROM session_exercises se
             JOIN sets st ON st.session_exercise_id = se.id
            WHERE se.exercise_id IN ($placeholders)
              AND se.session_id != ?
              AND (st.reps IS NOT NULL OR st.weight IS NOT NULL)
            ORDER BY se.exercise_id, st.set_index, se.session_id DESC""",
        *exerciseIds.toTypedArray(), excludeSessionId,
    ) { c ->
        val exId = c.long("exercise_id")
        val bySet = prev[exId] ?: return@forEachRow
        val setIndex = c.int("set_index")
        val weight = c.doubleOrNull("weight")
        if (setIndex !in bySet) bySet[setIndex] = PrevSetValue(c.intOrNull("reps"), weight)
        if (weight != null && (maxWeight[exId] == null || weight > maxWeight.getValue(exId))) maxWeight[exId] = weight
    }
    return exerciseIds.associateWith { ExerciseHistory(prev.getValue(it), maxWeight[it]) }
}

// ---------- Mutations ----------

fun updateSet(db: SQLiteDatabase, setId: Long, patch: SetPatch) {
    val fields = mutableListOf<String>()
    val params = mutableListOf<Any?>()
    (patch.weight as? Opt.Set<*>)?.let { fields += "weight = ?"; params += it.value }
    (patch.reps as? Opt.Set<*>)?.let { fields += "reps = ?"; params += it.value }
    (patch.seconds as? Opt.Set<*>)?.let { fields += "seconds = ?"; params += it.value }
    if (fields.isEmpty()) return
    db.exec("UPDATE sets SET ${fields.joinToString(", ")} WHERE id = ?", *(params + setId).toTypedArray())
}

fun setSessionExerciseFinished(db: SQLiteDatabase, sessionExerciseId: Long, finished: Boolean) {
    db.exec("UPDATE session_exercises SET finished = ? WHERE id = ?", finished, sessionExerciseId)
}

/** Marks a session finished (trained_at = now UTC, flat kcal snapshot) and cascades
 * the week. [FinishResult.weekFinished] is true only when *this* call moved the week
 * from unfinished to finished — "Update Day" never reports it again, so the week
 * finale fires exactly once. */
fun finishSession(db: SQLiteDatabase, sessionId: Long, currentYear: Int = Year.now().value): FinishResult = db.inTransaction {
    val profile = fetchProfile(db)
    val kcal = estimateKcal(STRENGTH_MET, profile?.sessionMinutes, profile, currentYear)
    db.exec("UPDATE sessions SET finished = 1, trained_at = datetime('now'), kcal = ? WHERE id = ?", kcal, sessionId)
    val (total, done, weekAlreadyFinished) = db.query(
        """SELECT
             (SELECT COUNT(*) FROM sessions WHERE week_id = (SELECT week_id FROM sessions WHERE id = ?)) AS total,
             (SELECT COUNT(*) FROM sessions WHERE week_id = (SELECT week_id FROM sessions WHERE id = ?) AND finished = 1) AS done,
             (SELECT finished FROM weeks WHERE id = (SELECT week_id FROM sessions WHERE id = ?)) AS week_finished""",
        sessionId, sessionId, sessionId,
    ) { Triple(it.long("total"), it.long("done"), it.intOrNull("week_finished") == 1) }.single()
    // total == 0: unknown/deleted session — RN reported true here and fired the finale.
    if (total == 0L || total != done || weekAlreadyFinished) return@inTransaction FinishResult(weekFinished = false)
    db.exec("UPDATE weeks SET finished = 1 WHERE id = (SELECT week_id FROM sessions WHERE id = ?)", sessionId)
    FinishResult(weekFinished = true)
}

fun fetchWeekRecap(db: SQLiteDatabase, weekId: Long, isoWeekStart: String, isoWeekEnd: String): WeekRecap =
    db.query(
        """SELECT
             p.name AS plan_name,
             (SELECT COUNT(*) FROM weeks w2 WHERE w2.plan_id = w.plan_id AND w2.id <= w.id) AS week_number,
             (SELECT COUNT(*) FROM sessions s WHERE s.week_id = w.id AND s.finished = 1) AS sessions_done,
             (SELECT COUNT(*) FROM sessions s WHERE s.week_id = w.id) AS sessions_total,
             (SELECT COUNT(*) FROM activity_sessions a WHERE a.performed_at BETWEEN ? AND ?) AS activity_count,
             (SELECT SUM(s.kcal) FROM sessions s WHERE s.week_id = w.id AND s.finished = 1) AS session_kcal,
             (SELECT SUM(a.kcal) FROM activity_sessions a WHERE a.performed_at BETWEEN ? AND ?) AS activity_kcal
           FROM weeks w JOIN plans p ON p.id = w.plan_id
          WHERE w.id = ?""",
        isoWeekStart, isoWeekEnd, isoWeekStart, isoWeekEnd, weekId,
    ) { c ->
        val sessionKcal = c.intOrNull("session_kcal")
        val activityKcal = c.intOrNull("activity_kcal")
        WeekRecap(
            planName = c.str("plan_name"),
            weekNumber = c.int("week_number"),
            sessionsDone = c.int("sessions_done"),
            sessionsTotal = c.int("sessions_total"),
            activityCount = c.int("activity_count"),
            kcal = if (sessionKcal == null && activityKcal == null) null else (sessionKcal ?: 0) + (activityKcal ?: 0),
        )
    }.firstOrNull() ?: throw NoSuchElementException("Week $weekId not found")
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.PlansDaoTest'`
Expected: `BUILD SUCCESSFUL`, 15 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data/PlansDao.kt kotlin/app/src/test/java/com/workoutwarden/data/PlansDaoTest.kt
git commit -m "feat(kotlin): plans, weeks, sessions, sets ported (createWeek/finishSession in transactions)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Statistics, heatmap, kcal aggregates, home summary

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/data/StatsDao.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/StatsDaoTest.kt`

**Interfaces:**
- Consumes: SQL helpers, `TestDb` (Task 1); row types, `fetchActivePlanId` (Task 4); `Cursor.toPlan()` (Task 6).
- Produces: `fetchExerciseStats(db, exerciseSlug: String): List<StatsPoint>`, `fetchHeatmapData(db, fromLocalDate: String): Map<String, HeatmapDatum>` (insertion order = date ascending), `fetchAllExerciseSlugs(db): List<ExerciseRef>`, `fetchTodayKcal(db, todayIsoDate: String): Int`, `fetchKcalTotals(db): KcalTotals`, `fetchHomeSummary(db): HomeSummary?`.

- [ ] **Step 1: Write the failing test** (ported from `__tests__/fetchHeatmapData.test.ts`, `fetchHomeSummary.test.ts`, kcal aggregates + kcal columns from `profileService.test.ts`; exercise stats new)

`kotlin/app/src/test/java/com/workoutwarden/data/StatsDaoTest.kt`:

```kotlin
package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class StatsDaoTest {
    // ----- fetchHeatmapData -----

    @Test
    fun `heatmap is empty when nothing is trained`() = assertEquals(emptyMap<String, HeatmapDatum>(), fetchHeatmapData(TestDb.fixture(), "2026-01-01"))

    @Test
    fun `heatmap sums sessions of one plan on one day`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL("INSERT INTO sessions (id, week_id, day_index, session_name, trained_at) VALUES (10, 1, 1, 'A', '2026-07-20 12:00:00'), (11, 1, 2, 'B', '2026-07-20 12:00:00')")
        assertEquals(listOf(HeatmapDatum(count = 2, planId = 1)), fetchHeatmapData(db, "2026-01-01").values.toList())
    }

    @Test
    fun `heatmap picks the plan with the most sessions as dominant`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO plans (id, slug, name) VALUES (2, 'strength', 'Strength')")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 2)")
        db.execSQL(
            "INSERT INTO sessions (id, week_id, day_index, session_name, trained_at) VALUES (10, 2, 1, 'S', '2026-07-20 12:00:00'), (11, 1, 1, 'A', '2026-07-20 12:00:00'), (12, 1, 2, 'B', '2026-07-20 12:00:00')",
        )
        assertEquals(listOf(HeatmapDatum(count = 3, planId = 1)), fetchHeatmapData(db, "2026-01-01").values.toList())
    }

    @Test
    fun `heatmap breaks a tie toward the lowest plan id`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO plans (id, slug, name) VALUES (2, 'strength', 'Strength')")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 2)")
        db.execSQL("INSERT INTO sessions (id, week_id, day_index, session_name, trained_at) VALUES (10, 2, 1, 'S', '2026-07-20 12:00:00'), (11, 1, 1, 'A', '2026-07-20 12:00:00')")
        assertEquals(listOf(HeatmapDatum(count = 2, planId = 1)), fetchHeatmapData(db, "2026-01-01").values.toList())
    }

    @Test
    fun `heatmap excludes days before fromLocalDate and orders dates ascending`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            "INSERT INTO sessions (id, week_id, day_index, session_name, trained_at) VALUES (10, 1, 1, 'A', '2026-01-15 12:00:00'), (11, 1, 2, 'B', '2026-07-20 12:00:00'), (12, 1, 3, 'C', '2026-06-02 12:00:00')",
        )
        val map = fetchHeatmapData(db, "2026-06-01")
        assertEquals(listOf("2026-06-02", "2026-07-20"), map.keys.toList())
        assertEquals(HeatmapDatum(1, 1), map["2026-07-20"])
    }

    // ----- fetchHomeSummary -----

    @Test
    fun `home summary is null without an active plan`() {
        val db = TestDb.fixture()
        db.execSQL("DELETE FROM settings WHERE key = 'active_plan_id'")
        assertNull(fetchHomeSummary(db))
    }

    @Test
    fun `home summary has the plan and no week when none exist`() {
        val summary = fetchHomeSummary(TestDb.fixture())!!
        assertEquals("surf", summary.activePlan.slug)
        assertNull(summary.currentWeek)
        assertNull(summary.nextSession)
    }

    @Test
    fun `home summary returns the newest week and its first unfinished session`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, weekday_label, session_name, finished) VALUES
                 (10, 2, 1, 'Mon', 'Lower', 1), (11, 2, 2, 'Tue', 'Upper', 0), (12, 2, 3, 'Wed', 'Lower', 0), (13, 1, 1, 'Mon', 'Lower', 1)""",
        )
        val summary = fetchHomeSummary(db)!!
        assertEquals(2L, summary.currentWeek!!.id)
        assertEquals(3, summary.currentWeek!!.sessions.size)
        assertEquals(11L, summary.nextSession!!.id)
        assertEquals(2, summary.nextSession!!.dayIndex)
    }

    @Test
    fun `home summary has no next session when the week is finished`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id, finished) VALUES (1, 1, 1)")
        db.execSQL("INSERT INTO sessions (id, week_id, day_index, weekday_label, session_name, finished) VALUES (10, 1, 1, 'Mon', 'Lower', 1), (11, 1, 2, 'Tue', 'Upper', 1)")
        val summary = fetchHomeSummary(db)!!
        assertEquals(true, summary.currentWeek!!.finished)
        assertNull(summary.nextSession)
    }

    @Test
    fun `home summary picks the lowest open day index and exposes session kcal`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            "INSERT INTO sessions (id, week_id, day_index, weekday_label, session_name, finished, kcal) VALUES (10, 1, 3, 'Wed', 'Lower', 0, NULL), (11, 1, 1, 'Mon', 'Lower', 0, NULL), (12, 1, 2, 'Tue', 'Upper', 1, 303)",
        )
        val summary = fetchHomeSummary(db)!!
        assertEquals(1, summary.nextSession!!.dayIndex)
        assertEquals(303, summary.currentWeek!!.sessions.single { it.id == 12L }.kcal)
    }

    // ----- kcal aggregates -----

    @Test
    fun `fetchTodayKcal sums both sources for the given local day`() {
        val db = TestDb.fixture()
        val today = LocalDate.now().toString()
        db.execSQL("INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, kcal) VALUES (1, '$today', 90, 400), (1, '$today', 30, 100), (1, '2020-01-01', 60, 999)")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished, trained_at, kcal) VALUES
                 (10, 1, 1, 'Lower', 1, datetime('now'), 300), (11, 1, 2, 'Upper', 1, '2020-01-01 10:00:00', 999), (12, 1, 3, 'Push', 0, NULL, NULL)""",
        )
        assertEquals(800, fetchTodayKcal(db, today))
    }

    @Test
    fun `fetchTodayKcal is 0 when nothing is logged`() = assertEquals(0, fetchTodayKcal(TestDb.fixture(), LocalDate.now().toString()))

    @Test
    fun `fetchKcalTotals sums each source over all time`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, kcal) VALUES (1, '2026-08-01', 90, 400), (2, '2026-08-02', NULL, NULL)")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL("INSERT INTO sessions (id, week_id, day_index, session_name, finished, kcal) VALUES (10, 1, 1, 'Lower', 1, 300), (11, 1, 2, 'Upper', 0, NULL)")
        assertEquals(KcalTotals(training = 300, activities = 400, total = 700), fetchKcalTotals(db))
    }

    // ----- exercise stats -----

    @Test
    fun `exercise stats group per day, double per-side reps, keep null weight`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO exercises (id, slug, name) VALUES (1, 'lunge', 'Lunge'), (2, 'squat', 'Squat')")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            "INSERT INTO sessions (id, week_id, day_index, session_name, trained_at) VALUES (10, 1, 1, 'A', '2026-07-20 10:00:00'), (11, 1, 2, 'B', '2026-07-22 10:00:00'), (12, 1, 3, 'C', NULL)",
        )
        db.execSQL(
            """INSERT INTO session_exercises (id, session_id, exercise_id, order_index, prescribed_sets, per_side) VALUES
                 (100, 10, 1, 1, 2, 1), (101, 11, 1, 1, 1, 1), (102, 12, 1, 1, 1, 1), (103, 10, 2, 2, 1, 0)""",
        )
        db.execSQL(
            """INSERT INTO sets (session_exercise_id, set_index, weight, reps) VALUES
                 (100, 1, NULL, 8), (100, 2, NULL, 10), (101, 1, 12.5, 6), (102, 1, 99, 99), (103, 1, 60, 5)""",
        )
        assertEquals(
            listOf(StatsPoint("2026-07-20", null, 20), StatsPoint("2026-07-22", 12.5, 12)),
            fetchExerciseStats(db, "lunge"),
        )
        assertEquals(listOf(ExerciseRef("lunge", "Lunge"), ExerciseRef("squat", "Squat")), fetchAllExerciseSlugs(db))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.StatsDaoTest'`
Expected: compile errors `Unresolved reference 'fetchHeatmapData'`, `'fetchHomeSummary'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/data/StatsDao.kt`:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

fun fetchExerciseStats(db: SQLiteDatabase, exerciseSlug: String): List<StatsPoint> =
    db.query(
        """SELECT
             DATE(s_day.trained_at) AS date,
             MAX(s.weight) AS max_weight,
             MAX(CASE WHEN s_ex.per_side = 1 THEN s.reps * 2 ELSE s.reps END) AS max_reps
           FROM sets s
           JOIN session_exercises s_ex ON s.session_exercise_id = s_ex.id
           JOIN sessions s_day         ON s_ex.session_id = s_day.id
           JOIN exercises e            ON s_ex.exercise_id = e.id
          WHERE e.slug = ?
            AND s_day.trained_at IS NOT NULL
            AND (s.weight IS NOT NULL OR s.reps IS NOT NULL)
          GROUP BY DATE(s_day.trained_at)
          ORDER BY date ASC""",
        exerciseSlug,
    ) { StatsPoint(it.str("date"), it.doubleOrNull("max_weight"), it.intOrNull("max_reps")) }

/** Per LOCAL day: total trained-session count and the dominant plan (most sessions
 * that day; tie → lowest plan_id). SQLite's 'localtime' puts the bucket boundary on
 * the device's midnight, not UTC's. Result iterates in ascending date order. */
fun fetchHeatmapData(db: SQLiteDatabase, fromLocalDate: String): Map<String, HeatmapDatum> {
    data class Acc(var count: Int, var planId: Long, var best: Int)
    val acc = LinkedHashMap<String, Acc>()
    db.forEachRow(
        """SELECT DATE(s.trained_at, 'localtime') AS date, w.plan_id AS plan_id, COUNT(*) AS sessions
             FROM sessions s
             JOIN weeks w ON s.week_id = w.id
            WHERE s.trained_at IS NOT NULL
              AND DATE(s.trained_at, 'localtime') >= ?
            GROUP BY DATE(s.trained_at, 'localtime'), w.plan_id
            ORDER BY date ASC""",
        fromLocalDate,
    ) { c ->
        val date = c.str("date")
        val planId = c.long("plan_id")
        val sessions = c.int("sessions")
        val cur = acc[date]
        if (cur == null) {
            acc[date] = Acc(sessions, planId, sessions)
        } else {
            cur.count += sessions
            if (sessions > cur.best || (sessions == cur.best && planId < cur.planId)) {
                cur.planId = planId
                cur.best = sessions
            }
        }
    }
    return acc.mapValuesTo(LinkedHashMap()) { (_, v) -> HeatmapDatum(v.count, v.planId) }
}

fun fetchAllExerciseSlugs(db: SQLiteDatabase): List<ExerciseRef> =
    db.query("SELECT slug, name FROM exercises ORDER BY name ASC") { ExerciseRef(it.str("slug"), it.str("name")) }

/** Today's approximate burn: activity snapshots (performed_at is already a local
 * date) + finished plan sessions (trained_at is UTC → 'localtime'). */
fun fetchTodayKcal(db: SQLiteDatabase, todayIsoDate: String): Int =
    db.query(
        """SELECT
             (SELECT COALESCE(SUM(kcal), 0) FROM activity_sessions WHERE performed_at = ?)
             +
             (SELECT COALESCE(SUM(kcal), 0) FROM sessions WHERE finished = 1 AND DATE(trained_at, 'localtime') = ?)
             AS total""",
        todayIsoDate, todayIsoDate,
    ) { it.int("total") }.single()

fun fetchKcalTotals(db: SQLiteDatabase): KcalTotals =
    db.query(
        """SELECT
             (SELECT COALESCE(SUM(kcal), 0) FROM sessions WHERE finished = 1) AS training,
             (SELECT COALESCE(SUM(kcal), 0) FROM activity_sessions) AS activities""",
    ) {
        val training = it.int("training")
        val activities = it.int("activities")
        KcalTotals(training, activities, training + activities)
    }.single()

fun fetchHomeSummary(db: SQLiteDatabase): HomeSummary? {
    val activePlanId = fetchActivePlanId(db) ?: return null
    val activePlan = db.query("SELECT id, slug, name, description FROM plans WHERE id = ?", activePlanId) { it.toPlan() }
        .firstOrNull() ?: return null

    var weekId: Long? = null
    var createdAt = ""
    var weekFinished = false
    val sessions = mutableListOf<Session>()
    db.forEachRow(
        """SELECT w.id AS week_id, w.created_at, w.finished AS week_finished,
                  s.id AS session_id, s.day_index, s.weekday_label, s.session_name,
                  s.trained_at, s.finished AS session_finished, s.notes, s.kcal
             FROM weeks w
             LEFT JOIN sessions s ON s.week_id = w.id
            WHERE w.plan_id = ?
              AND w.id = (SELECT MAX(id) FROM weeks WHERE plan_id = ?)
            ORDER BY s.day_index ASC""",
        activePlanId, activePlanId,
    ) { c ->
        if (weekId == null) {
            weekId = c.long("week_id")
            createdAt = c.str("created_at")
            weekFinished = c.bool("week_finished")
        }
        c.longOrNull("session_id")?.let { sid ->
            sessions += Session(
                id = sid,
                weekId = c.long("week_id"),
                dayIndex = c.int("day_index"),
                weekdayLabel = c.strOrNull("weekday_label"),
                sessionName = c.str("session_name"),
                trainedAt = c.strOrNull("trained_at"),
                finished = c.bool("session_finished"),
                notes = c.strOrNull("notes"),
                kcal = c.intOrNull("kcal"),
                exercises = emptyList(),
            )
        }
    }
    val id = weekId ?: return HomeSummary(activePlan, currentWeek = null, nextSession = null)
    val currentWeek = Week(id, activePlanId, activePlan.name, createdAt, weekFinished, sessions)
    return HomeSummary(activePlan, currentWeek, sessions.firstOrNull { !it.finished })
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.StatsDaoTest'`
Expected: `BUILD SUCCESSFUL`, 14 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data/StatsDao.kt kotlin/app/src/test/java/com/workoutwarden/data/StatsDaoTest.kt
git commit -m "feat(kotlin): heatmap, exercise stats, kcal aggregates, home summary

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Activity sessions (incl. distance)

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/data/ActivitiesDao.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/ActivitiesDaoTest.kt`

**Interfaces:**
- Consumes: SQL helpers, `TestDb` (Task 1); `activityMet`, `estimateKcal` (Task 2); row types, `fetchProfile`, `saveProfile`, `fetchActivities` (Task 4).
- Produces: `fetchActivitySessions(db, fromDate: String? = null): List<ActivitySession>`, `createActivitySession(db, draft: ActivitySessionDraft, currentYear: Int = Year.now().value): Long`, `updateActivitySession(db, id: Long, patch: ActivitySessionPatch, currentYear: Int = Year.now().value)`, `deleteActivitySession(db, id: Long)`, `fetchActivityHeatmapData(db, fromLocalDate: String): Map<String, List<ActivityDayEntry>>`, `fetchRecentSpots(db): Map<Long, List<String>>`, `const val RECENT_SPOTS_LIMIT = 8`.

- [ ] **Step 1: Write the failing test** (ported from `__tests__/activityService.test.ts` + distance + run/climb kcal)

`kotlin/app/src/test/java/com/workoutwarden/data/ActivitiesDaoTest.kt`:

```kotlin
package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.ACTIVITY_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class ActivitiesDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    private fun draft(
        activityId: Long = 1,
        performedAt: String = "2026-08-05",
        durationMinutes: Int? = null,
        spot: String? = null,
        note: String? = null,
        rating: Int? = null,
        distanceKm: Double? = null,
    ) = ActivitySessionDraft(activityId, performedAt, durationMinutes, spot, note, rating, distanceKm)

    @Test
    fun `creates a session and reads it back joined with the activity`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 90, spot = "Uluwatu", note = "offshore, hip high"), year)
        assertTrue(id > 0)
        val s = fetchActivitySessions(db).single()
        assertEquals(
            listOf(id, 1L, "surf", "Surfing", "2026-08-05", 90, "Uluwatu", "offshore, hip high"),
            listOf(s.id, s.activityId, s.activitySlug, s.activityName, s.performedAt, s.durationMinutes, s.spot, s.note),
        )
    }

    @Test
    fun `lists newest first and respects fromDate`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(performedAt = "2026-08-01"), year)
        createActivitySession(db, draft(activityId = 2, performedAt = "2026-08-05", durationMinutes = 60), year)
        assertEquals(listOf("2026-08-05", "2026-08-01"), fetchActivitySessions(db).map { it.performedAt })
        assertEquals(listOf("altinha"), fetchActivitySessions(db, fromDate = "2026-08-03").map { it.activitySlug })
    }

    @Test
    fun `allows two sessions on the same day`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 60), year)
        createActivitySession(db, draft(durationMinutes = 45), year)
        assertEquals(2, fetchActivitySessions(db).size)
    }

    @Test
    fun `round-trips a rating through create, fetch and update`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 120, spot = "Batukaras", rating = 4), year)
        assertEquals(4, fetchActivitySessions(db).single().rating)
        updateActivitySession(db, id, ActivitySessionPatch(rating = Opt.Set(2)), year)
        assertEquals(2, fetchActivitySessions(db).single().rating)
        updateActivitySession(db, id, ActivitySessionPatch(rating = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().rating)
    }

    @Test
    fun `stores no rating and no distance when the draft omits them`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(), year)
        val s = fetchActivitySessions(db).single()
        assertNull(s.rating)
        assertNull(s.distanceKm)
    }

    @Test
    fun `round-trips a running distance`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (3, 'run', 'Running')")
        val id = createActivitySession(db, draft(activityId = 3, durationMinutes = 50, distanceKm = 10.5), year)
        assertEquals(10.5, fetchActivitySessions(db).single().distanceKm!!, 0.0)
        updateActivitySession(db, id, ActivitySessionPatch(distanceKm = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().distanceKm)
    }

    @Test
    fun `partially updates only the given fields`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 90, spot = "Uluwatu"), year)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(120), note = Opt.Set("long one")), year)
        val s = fetchActivitySessions(db).single()
        assertEquals(listOf(120, "long one", "Uluwatu", "2026-08-05"), listOf(s.durationMinutes, s.note, s.spot, s.performedAt))
    }

    @Test
    fun `deletes a session`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(), year)
        deleteActivitySession(db, id)
        assertEquals(0, fetchActivitySessions(db).size)
    }

    @Test
    fun `activity heatmap groups per day and activity, honoring fromDate`() {
        val db = TestDb.fixture()
        for ((act, day) in listOf(1L to "2026-08-05", 1L to "2026-08-05", 2L to "2026-08-05", 1L to "2026-08-01", 1L to "2026-06-01")) {
            createActivitySession(db, draft(activityId = act, performedAt = day), year)
        }
        val map = fetchActivityHeatmapData(db, "2026-07-01")
        assertEquals(listOf("2026-08-01", "2026-08-05"), map.keys.toList())
        assertEquals(listOf(ActivityDayEntry(1, 2), ActivityDayEntry(2, 1)), map["2026-08-05"])
        assertEquals(listOf(ActivityDayEntry(1, 1)), map["2026-08-01"])
    }

    @Test
    fun `recent spots group per activity, most recent first, without nulls`() {
        val db = TestDb.fixture()
        for ((act, day, spot) in listOf(
            Triple(1L, "2026-08-01", "Uluwatu"),
            Triple(1L, "2026-08-03", "Padang Padang"),
            Triple(1L, "2026-08-05", "Uluwatu"),
            Triple(2L, "2026-08-04", "Praia do Forte"),
            Triple(1L, "2026-08-02", null),
        )) {
            createActivitySession(db, draft(activityId = act, performedAt = day, spot = spot), year)
        }
        val map = fetchRecentSpots(db)
        assertEquals(listOf("Uluwatu", "Padang Padang"), map[1L])
        assertEquals(listOf("Praia do Forte"), map[2L])
    }

    @Test
    fun `recent spots cap at 8 per activity`() {
        val db = TestDb.fixture()
        for (i in 1..10) createActivitySession(db, draft(performedAt = "2026-07-%02d".format(i), spot = "Spot $i"), year)
        val spots = fetchRecentSpots(db).getValue(1L)
        assertEquals(RECENT_SPOTS_LIMIT, spots.size)
        assertEquals("Spot 10", spots.first())
        assertTrue("Spot 1" !in spots)
    }

    @Test
    fun `recent spots are empty when nothing has a spot`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 60), year)
        assertEquals(emptyMap<Long, List<String>>(), fetchRecentSpots(db))
    }

    @Test
    fun `recent spots break a same-day tie toward the newer row and stay per activity`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(spot = "Older Spot"), year)
        createActivitySession(db, draft(spot = "Newer Spot"), year)
        createActivitySession(db, draft(activityId = 2, spot = "Older Spot"), year)
        val map = fetchRecentSpots(db)
        assertEquals(listOf("Newer Spot", "Older Spot"), map[1L])
        assertEquals(listOf("Older Spot"), map[2L])
    }

    @Test
    fun `kcal is null without a profile`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 90), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is computed at create time from duration, profile and activity MET`() {
        val db = TestDb.fixture()
        saveProfile(db, profile, year)
        createActivitySession(db, draft(durationMinutes = 90), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 90, profile, year), fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is null for untimed entries even with a profile`() {
        val db = TestDb.fixture()
        saveProfile(db, profile, year)
        createActivitySession(db, draft(), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is recomputed on every update`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (4, 'climb', 'Climbing')")
        saveProfile(db, profile, year)
        val id = createActivitySession(db, draft(durationMinutes = 60), year)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(120)), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 120, profile, year), fetchActivitySessions(db).single().kcal)
        updateActivitySession(db, id, ActivitySessionPatch(activityId = Opt.Set(4L)), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("climb"), 120, profile, year), fetchActivitySessions(db).single().kcal)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.ActivitiesDaoTest'`
Expected: compile errors `Unresolved reference 'createActivitySession'`, `'RECENT_SPOTS_LIMIT'`.

- [ ] **Step 3: Implement** — replace `kotlin/app/src/main/java/com/workoutwarden/data/ActivitiesDao.kt` with:

```kotlin
package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.domain.activityMet
import com.workoutwarden.domain.estimateKcal
import java.time.Year

fun fetchActivities(db: SQLiteDatabase): List<Activity> =
    db.query("SELECT id, slug, name FROM activities ORDER BY id ASC") {
        Activity(it.long("id"), it.str("slug"), it.str("name"))
    }

fun fetchActivitySessions(db: SQLiteDatabase, fromDate: String? = null): List<ActivitySession> {
    val where = if (fromDate != null) "WHERE s.performed_at >= ?" else ""
    val args: Array<Any> = if (fromDate != null) arrayOf<Any>(fromDate) else emptyArray()
    return db.query(
        """SELECT s.id, s.activity_id, a.slug AS activity_slug, a.name AS activity_name,
                  s.performed_at, s.duration_minutes, s.distance_km, s.spot, s.note, s.rating, s.kcal, s.created_at
             FROM activity_sessions s
             JOIN activities a ON a.id = s.activity_id
             $where
            ORDER BY s.performed_at DESC, s.id DESC""",
        *args,
    ) { c ->
        ActivitySession(
            id = c.long("id"),
            activityId = c.long("activity_id"),
            activitySlug = c.str("activity_slug"),
            activityName = c.str("activity_name"),
            performedAt = c.str("performed_at"),
            durationMinutes = c.intOrNull("duration_minutes"),
            distanceKm = c.doubleOrNull("distance_km"),
            spot = c.strOrNull("spot"),
            note = c.strOrNull("note"),
            rating = c.intOrNull("rating"),
            kcal = c.intOrNull("kcal"),
            createdAt = c.str("created_at"),
        )
    }
}

/** Snapshot input: the row's activity MET × its duration × current profile.
 * Null when the profile or duration is missing — never 0. Distance does not count. */
private fun computeActivityKcal(db: SQLiteDatabase, activityId: Long, durationMinutes: Int?, currentYear: Int): Int? {
    if (durationMinutes == null) return null
    val profile = fetchProfile(db) ?: return null
    val slug = db.query("SELECT slug FROM activities WHERE id = ?", activityId) { it.str("slug") }.firstOrNull() ?: return null
    return estimateKcal(activityMet(slug), durationMinutes, profile, currentYear)
}

fun createActivitySession(db: SQLiteDatabase, draft: ActivitySessionDraft, currentYear: Int = Year.now().value): Long {
    val kcal = computeActivityKcal(db, draft.activityId, draft.durationMinutes, currentYear)
    return db.insert(
        """INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, distance_km, spot, note, rating, kcal)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
        draft.activityId, draft.performedAt, draft.durationMinutes, draft.distanceKm, draft.spot, draft.note, draft.rating, kcal,
    )
}

/** Partial update; afterwards the kcal snapshot is recomputed from the row's
 * now-current activity/duration and the current profile (every save refreshes it). */
fun updateActivitySession(db: SQLiteDatabase, id: Long, patch: ActivitySessionPatch, currentYear: Int = Year.now().value) {
    val fields = mutableListOf<String>()
    val params = mutableListOf<Any?>()
    fun <T> add(column: String, opt: Opt<T>) {
        if (opt is Opt.Set) {
            fields += "$column = ?"
            params += opt.value
        }
    }
    add("activity_id", patch.activityId)
    add("performed_at", patch.performedAt)
    add("duration_minutes", patch.durationMinutes)
    add("distance_km", patch.distanceKm)
    add("spot", patch.spot)
    add("note", patch.note)
    add("rating", patch.rating)
    if (fields.isEmpty()) return
    db.inTransaction {
        db.exec("UPDATE activity_sessions SET ${fields.joinToString(", ")} WHERE id = ?", *(params + id).toTypedArray())
        db.query("SELECT activity_id, duration_minutes FROM activity_sessions WHERE id = ?", id) {
            it.long("activity_id") to it.intOrNull("duration_minutes")
        }.firstOrNull()?.let { (activityId, duration) ->
            db.exec("UPDATE activity_sessions SET kcal = ? WHERE id = ?", computeActivityKcal(db, activityId, duration, currentYear), id)
        }
    }
}

fun deleteActivitySession(db: SQLiteDatabase, id: Long) {
    db.exec("DELETE FROM activity_sessions WHERE id = ?", id)
}

/** Per local day the sessions grouped by activity. performed_at is already a local
 * YYYY-MM-DD — no 'localtime' conversion, unlike sessions.trained_at. */
fun fetchActivityHeatmapData(db: SQLiteDatabase, fromLocalDate: String): Map<String, List<ActivityDayEntry>> {
    val map = LinkedHashMap<String, MutableList<ActivityDayEntry>>()
    db.forEachRow(
        """SELECT performed_at AS date, activity_id, COUNT(*) AS sessions
             FROM activity_sessions
            WHERE performed_at >= ?
            GROUP BY performed_at, activity_id
            ORDER BY date ASC, activity_id ASC""",
        fromLocalDate,
    ) { c ->
        map.getOrPut(c.str("date")) { mutableListOf() } += ActivityDayEntry(c.long("activity_id"), c.int("sessions"))
    }
    return map
}

const val RECENT_SPOTS_LIMIT = 8

/** Recently used spots per activity, most recent first, capped at RECENT_SPOTS_LIMIT.
 * Derived from history — there is no spots table; the modal offers them as chips. */
fun fetchRecentSpots(db: SQLiteDatabase): Map<Long, List<String>> {
    val map = LinkedHashMap<Long, MutableList<String>>()
    db.forEachRow(
        """SELECT activity_id, spot, MAX(performed_at) AS last_day, MAX(id) AS last_id
             FROM activity_sessions
            WHERE spot IS NOT NULL
            GROUP BY activity_id, spot
            ORDER BY last_day DESC, last_id DESC""",
    ) { c ->
        val list = map.getOrPut(c.long("activity_id")) { mutableListOf() }
        if (list.size < RECENT_SPOTS_LIMIT) list += c.str("spot")
    }
    return map
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.ActivitiesDaoTest'`
Expected: `BUILD SUCCESSFUL`, 17 tests, 0 failures. Also re-run `--tests 'com.workoutwarden.data.SettingsDaoTest'` (the file it depends on was replaced) → 11/11.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/data/ActivitiesDao.kt kotlin/app/src/test/java/com/workoutwarden/data/ActivitiesDaoTest.kt
git commit -m "feat(kotlin): activity sessions with distance, kcal snapshots, heatmap, recent spots

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Startup wiring — single-flight init on IO, Throwable, scrollable error

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`, `kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`, `kotlin/app/src/main/java/com/workoutwarden/startup/StartupViewModel.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/startup/StartupErrorScreen.kt`, `kotlin/app/src/test/java/com/workoutwarden/startup/StartupViewModelTest.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/AppContainerTest.kt`

**Interfaces:**
- Consumes: `WardenDb` (Task 1), `initDB` (Task 5).
- Produces: `class AppContainer(dbProvider: () -> SQLiteDatabase, runInit: (SQLiteDatabase) -> Unit = { initDB(it) }, io: CoroutineDispatcher = Dispatchers.IO) { val db: SQLiteDatabase; suspend fun initialize() }` — `initialize()` is single-flight (concurrent callers share one run), a no-op after success, and runs again after a failure.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/AppContainerTest.kt`:

```kotlin
package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    private fun memoryDb(): SQLiteDatabase = SQLiteDatabase.create(null).also { it.setForeignKeyConstraintsEnabled(true) }

    @Test
    fun `initialize seeds the database with the real initDB`() = runBlocking {
        val container = AppContainer(dbProvider = ::memoryDb)
        container.initialize()
        assertEquals(listOf("surf", "surf-2", "strength"), fetchPlans(container.db).map { it.slug })
    }

    @Test
    fun `concurrent callers share one init run`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = {
            runs.incrementAndGet()
            Thread.sleep(150) // long enough that the second caller arrives mid-run
        })
        (1..2).map { async(Dispatchers.Default) { container.initialize() } }.awaitAll()
        assertEquals(1, runs.get())
    }

    @Test
    fun `initialize is a no-op after success`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = { runs.incrementAndGet() })
        container.initialize()
        container.initialize()
        assertEquals(1, runs.get())
    }

    @Test
    fun `a failed init runs again on retry`() {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = {
            if (runs.incrementAndGet() == 1) error("disk full")
        })
        assertThrows(IllegalStateException::class.java) { runBlocking { container.initialize() } }
        runBlocking { container.initialize() }
        assertEquals(2, runs.get())
    }

    @Test
    fun `init runs off the calling thread`() = runBlocking {
        val caller = Thread.currentThread()
        var initThread: Thread? = null
        val container = AppContainer(dbProvider = ::memoryDb, runInit = { initThread = Thread.currentThread() })
        container.initialize()
        assertNotEquals(caller, initThread)
    }
}
```

Append to `kotlin/app/src/test/java/com/workoutwarden/startup/StartupViewModelTest.kt` (inside the class, before the final `}`):

```kotlin
    @Test
    fun `an Error during init shows the error screen instead of crashing`() = runTest(dispatcher) {
        // e.g. ExceptionInInitializerError from a seed object's static initializer
        val vm = StartupViewModel { throw ExceptionInInitializerError("seed init") }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("seed init"), vm.state.value)
    }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.AppContainerTest' --tests 'com.workoutwarden.startup.*'`
Expected: compile error `Cannot find a parameter with this name: dbProvider` (AppContainer still has no constructor parameters); after that compiles, the Error test fails with the `ExceptionInInitializerError` escaping (`catch (e: Exception)`).

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.data.initDB
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed to
 * hold the splash screen — never add network calls, the app must start offline.
 */
class AppContainer(
    dbProvider: () -> SQLiteDatabase,
    private val runInit: (SQLiteDatabase) -> Unit = { initDB(it) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    val db: SQLiteDatabase by lazy(dbProvider)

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
}
```

`kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.app.Application
import com.workoutwarden.data.WardenDb

class WardenApplication : Application() {
    val container: AppContainer by lazy {
        AppContainer(dbProvider = { WardenDb(this).writableDatabase })
    }
}
```

In `kotlin/app/src/main/java/com/workoutwarden/startup/StartupViewModel.kt` replace

```kotlin
            } catch (e: Exception) {
                StartupState.Failed(e.message ?: e.javaClass.simpleName)
            }
```

with

```kotlin
            } catch (e: Throwable) {
                // Throwable, not Exception: an ExceptionInInitializerError from a seed
                // object must show the retryable error screen, not crash every launch.
                StartupState.Failed(e.message ?: e.javaClass.simpleName)
            }
```

(The `catch (e: CancellationException) { throw e }` branch directly above stays first.)

`kotlin/app/src/main/java/com/workoutwarden/ui/startup/StartupErrorScreen.kt` — make the error screen scroll (a long SQLite message must not push Retry off-screen) while still centring short content. Replace the `StartupErrorScreen` function with:

```kotlin
/** Shown instead of a splash that never goes away when the startup gate fails. */
@Composable
fun StartupErrorScreen(message: String, onRetry: () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(WardenColors.ink)
            .safeDrawingPadding(),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, alignment = Alignment.CenterVertically),
        ) {
            Text(
                text = "STARTUP FAILED",
                color = WardenColors.primary,
                fontSize = 13.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(text = message, color = Color.White, fontSize = 15.sp)
            TacticalButton(
                title = "Retry",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
```

and add the imports `androidx.compose.foundation.layout.BoxWithConstraints`, `androidx.compose.foundation.layout.heightIn`, `androidx.compose.foundation.rememberScrollState`, `androidx.compose.foundation.verticalScroll` (keep the existing ones; `StartupLoadingScreen` is unchanged).

- [ ] **Step 4: Run all tests + build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`; AppContainerTest 5/5, StartupViewModelTest 7/7; no `w:` compiler warnings for the touched files.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden
git commit -m "feat(kotlin): initDB behind a single-flight startup gate on IO; Throwable-safe, scrollable error

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Compatibility with the real device DB

**Files:**
- Modify: `.gitignore` (root)
- Test: `kotlin/app/src/test/java/com/workoutwarden/data/DeviceCompatTest.kt`
- Local only (never committed): `kotlin/app/src/test/resources/compat/warden-device.db`

**Interfaces:**
- Consumes: everything above (`WardenDb`, `initDB`, `fetchPlans`, `fetchWeeksByPlan`, `fetchActivitySessions`, `fetchActivities`, `fetchProfile`, `fetchHomeSummary`).

- [ ] **Step 1: Keep device data out of git**

Append to the root `.gitignore`:

```
# Real device DB export for the Kotlin compatibility test — personal data, never commit
kotlin/app/src/test/resources/compat/
```

Check: `git check-ignore -q kotlin/app/src/test/resources/compat/warden-device.db && echo ignored` → `ignored`.

- [ ] **Step 2: Write the test** (skips when the fixture is missing, e.g. on a fresh clone)

`kotlin/app/src/test/java/com/workoutwarden/data/DeviceCompatTest.kt`:

```kotlin
package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Opens a copy of the real RN device DB exactly the way the app will after the
 * cutover (WardenDb on databases/warden.db) and runs initDB on it. The fixture is a
 * fresh in-app export (git-ignored). Everything the user recorded must survive
 * byte-for-byte; only additive changes are allowed.
 */
@RunWith(AndroidJUnit4::class)
class DeviceCompatTest {
    private val fixture = javaClass.getResource("/compat/warden-device.db")
    private lateinit var before: SQLiteDatabase
    private lateinit var after: SQLiteDatabase

    @Before
    fun setUp() {
        assumeTrue("no device export at src/test/resources/compat/warden-device.db", fixture != null)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bytes = fixture!!.readBytes()
        val snapshot = File(ctx.cacheDir, "before.db").apply { writeBytes(bytes) }
        before = SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READONLY)
        ctx.getDatabasePath(WardenDb.DB_NAME).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        after = WardenDb(ctx).writableDatabase
        initDB(after)
    }

    private fun dump(db: SQLiteDatabase, table: String, columns: List<String>): List<List<String?>> =
        db.rawQuery("SELECT ${columns.joinToString(", ")} FROM $table ORDER BY ${if ("id" in columns) "id" else columns.first()}", null).use { c ->
            buildList {
                while (c.moveToNext()) add(columns.indices.map { if (c.isNull(it)) null else c.getString(it) })
            }
        }

    @Test
    fun `user tables survive unchanged`() {
        for (table in listOf("weeks", "sessions", "session_exercises", "sets", "activity_sessions")) {
            val cols = before.columns(table) // the RN shape; Kotlin may only add columns
            assertTrue("$table lost columns", after.columns(table).containsAll(cols))
            assertEquals("$table rows", dump(before, table, cols), dump(after, table, cols))
        }
    }

    @Test
    fun `settings survive, except the revision which can only move up`() {
        val beforeSettings = dump(before, "settings", listOf("key", "value")).associate { it[0] to it[1] }
        val afterSettings = dump(after, "settings", listOf("key", "value")).associate { it[0] to it[1] }
        for ((key, value) in beforeSettings) {
            if (key == "seed_revision") {
                assertTrue((afterSettings[key]!!.toInt()) >= value!!.toInt())
            } else {
                assertEquals("setting $key", value, afterSettings[key])
            }
        }
    }

    @Test
    fun `templates are not rewritten when the device revision is current`() {
        val revision = before.scalarString("SELECT value FROM settings WHERE key = 'seed_revision'")?.toInt() ?: 0
        assumeTrue("device revision $revision is behind — a refresh is expected", revision >= 3)
        val cols = before.columns("session_template_exercises")
        assertEquals(dump(before, "session_template_exercises", cols), dump(after, "session_template_exercises", cols))
    }

    @Test
    fun `activities keep their ids and gain run and climb`() {
        val beforeActs = dump(before, "activities", listOf("id", "slug", "name"))
        val afterActs = dump(after, "activities", listOf("id", "slug", "name"))
        assertEquals(beforeActs, afterActs.take(beforeActs.size))
        assertTrue(afterActs.map { it[1] }.containsAll(listOf("surf", "altinha", "run", "climb")))
        assertTrue(after.columns("activity_sessions").contains("distance_km"))
    }

    @Test
    fun `the ported reads work on real data`() {
        val sessionsTotal = after.scalarLong("SELECT COUNT(*) FROM sessions")!!
        val viaWeeks = fetchPlans(after).sumOf { p -> fetchWeeksByPlan(after, p.id).sumOf { it.sessions.size } }
        assertEquals(sessionsTotal.toInt(), viaWeeks)
        assertEquals(after.scalarLong("SELECT COUNT(*) FROM activity_sessions")!!.toInt(), fetchActivitySessions(after).size)
        assertNotNull(fetchHomeSummary(after))
        val profileKeys = before.scalarLong("SELECT COUNT(*) FROM settings WHERE key LIKE 'profile_%'")!!
        if (profileKeys >= 4) assertNotNull(fetchProfile(after))
    }
}
```

- [ ] **Step 3: Run without the fixture (skip path)**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.DeviceCompatTest'`
Expected: `BUILD SUCCESSFUL`, 5 tests **skipped** (`skipped="5"` in `TEST-com.workoutwarden.data.DeviceCompatTest.xml`).

- [ ] **Step 4: Fresh export from the phone**

The RN release app is not debuggable, so the export goes through its own UI (memory `device-db-inspection`). Ask the user to do it (or drive it with adb taps from a screenshot):

1. Phone unlocked, USB connected: `~/Android/Sdk/platform-tools/adb devices </dev/null` lists `34061FDH2005AW`.
2. User opens **Workout Warden** (the RN app) → Home → **DATA MANAGEMENT → EXPORT** → OK.
3. Pull and check that it is fresh (not a months-old file):

```bash
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell stat -c '%y %s' /sdcard/Download/warden-exported.db </dev/null
mkdir -p kotlin/app/src/test/resources/compat
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW pull /sdcard/Download/warden-exported.db kotlin/app/src/test/resources/compat/warden-device.db </dev/null
```

Expected: the `stat` timestamp is from today; `git status --short` shows nothing under `kotlin/app/src/test/resources/compat/`.

- [ ] **Step 5: Run against the real data**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.data.DeviceCompatTest'`
Expected: 5 tests, 0 failures, 0 skipped (`templates are not rewritten…` may be skipped only if the device revision is < 3 — say so in the report). Any failure here is a data-loss bug: stop and fix the port, never the test.

- [ ] **Step 6: On the device — the `.kt` app on a copy of the real data**

The debug app is debuggable (`run-as` works). Bump the version first so the install is verifiable: in `kotlin/app/build.gradle.kts` set `versionName = "3.0.0-dev.2"` (versionCode stays 41).

```bash
kotlin/gradlew -p kotlin :app:assembleDebug
ADB=~/Android/Sdk/platform-tools/adb
$ADB -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/debug/app-debug.apk </dev/null
$ADB -s 34061FDH2005AW shell dumpsys package com.workoutwarden.kt </dev/null | grep versionName
$ADB -s 34061FDH2005AW shell am force-stop com.workoutwarden.kt </dev/null
$ADB -s 34061FDH2005AW push kotlin/app/src/test/resources/compat/warden-device.db /data/local/tmp/warden-device.db </dev/null
$ADB -s 34061FDH2005AW shell run-as com.workoutwarden.kt mkdir -p databases </dev/null
$ADB -s 34061FDH2005AW shell run-as com.workoutwarden.kt cp /data/local/tmp/warden-device.db databases/warden.db </dev/null
$ADB -s 34061FDH2005AW shell run-as com.workoutwarden.kt rm -f databases/warden.db-journal databases/warden.db-wal databases/warden.db-shm </dev/null
$ADB -s 34061FDH2005AW shell rm /data/local/tmp/warden-device.db </dev/null
$ADB -s 34061FDH2005AW shell am start -W -n com.workoutwarden.kt/com.workoutwarden.MainActivity </dev/null
```

Expected: `versionName=3.0.0-dev.2`; the app reaches the placeholder screen (no "STARTUP FAILED"). Then pull the migrated DB back and check it:

```bash
$ADB -s 34061FDH2005AW exec-out run-as com.workoutwarden.kt cat databases/warden.db </dev/null > /tmp/claude-1000/kt-migrated.db
python3 - <<'EOF'
import sqlite3
a = sqlite3.connect('kotlin/app/src/test/resources/compat/warden-device.db')
b = sqlite3.connect('/tmp/claude-1000/kt-migrated.db')
for t in ['weeks', 'sessions', 'session_exercises', 'sets', 'activity_sessions']:
    print(t, a.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0], b.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0])
print('activities', b.execute('SELECT id, slug FROM activities ORDER BY id').fetchall())
print('distance_km', any(r[1] == 'distance_km' for r in b.execute('PRAGMA table_info(activity_sessions)')))
print('user_version', b.execute('PRAGMA user_version').fetchone()[0])
EOF
rm /tmp/claude-1000/kt-migrated.db
```

Expected: identical counts per table, activities end with `run`/`climb`, `distance_km True`, `user_version 1`. The RN app (`com.workoutwarden`) is untouched (`dumpsys package com.workoutwarden | grep versionName` → still 2.2.19).

- [ ] **Step 7: Commit**

```bash
git add .gitignore kotlin/app/src/test/java/com/workoutwarden/data/DeviceCompatTest.kt kotlin/app/build.gradle.kts
git status --short | grep compat ; git commit -m "test(kotlin): compatibility test against a real device export (git-ignored fixture)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

(The `grep compat` must print nothing — the fixture is ignored.)

---

### Task 11: Docs — spec carry-overs, CLAUDE.md

**Files:**
- Modify: `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md`, `CLAUDE.md`

- [ ] **Step 1: Spec**

In section "Carry-overs from the Phase 0 review", replace the **Phase 1** bullet with:

```markdown
- **Phase 1:** done (2026-10-03) — `initDB` on `Dispatchers.IO`, single-flight `AppContainer.initialize()`, `catch (Throwable)`, scrollable error screen. No content providers exist yet; any future authority must use `${applicationId}`.
- **Phase 6:** delete `kotlin/scripts/gen-seeds.ts`, `SeedParityTest` and `src/test/resources/seeds/rn-seeds.json` together with `src/` — from then on the Kotlin seed files are the source of truth.
```

In section "Phases", row **1 Data layer**, replace `` `calories`, `slugify` `` with `` `calories` (`slugify` dropped: only the unported v1 importer used it) ``.

- [ ] **Step 2: CLAUDE.md**

Append these bullets to the section "Kotlin rewrite (in progress)":

```markdown
- Data layer: `kotlin/app/src/main/java/com/workoutwarden/data/` — SQL ported verbatim from `databaseService.ts`, top-level functions taking `db` first; `initDB` = schema + seeds in **one transaction**, run single-flight on IO by `AppContainer.initialize()`. Reads bind args as text (SQLite affinity handles INTEGER columns); writes use typed binding (`exec`/`insert`).
- DB tests are Robolectric (native SQLite) with `sdk=35` in `src/test/resources/robolectric.properties` — SDK 36 needs Java 21, this machine has 17.
- **Seeds until the cutover:** the RN seeds in `src/seeds/` are still production data. Change them there, then regenerate the Kotlin copies: `node_modules/.bin/tsx kotlin/scripts/gen-seeds.ts` (never edit `seeds/Exercises.kt` / `seeds/plans/*.kt` by hand before Phase 6). `SeedParityTest` fails when they diverge. `Activities.kt` is hand-written (Kotlin-only `run`/`climb`).
- `DeviceCompatTest` runs against a fresh in-app export at `kotlin/app/src/test/resources/compat/warden-device.db` (git-ignored, personal data); without it the test skips.
```

- [ ] **Step 3: Full suite + commit**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest` and `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'`
Expected: both green.

```bash
git add docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md CLAUDE.md
git commit -m "docs: Phase 1 data layer notes (seed regeneration, Robolectric sdk 35, compat fixture)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
