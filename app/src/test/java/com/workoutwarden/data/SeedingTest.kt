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
        val expected = listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha"), Activity(3, "run", "Running"), Activity(4, "climb", "Climbing"), Activity(5, "snowboard", "Snowboarding"))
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
        val acts = fetchActivities(db)
        // Existing ids are untouched. New ones are appended, but not necessarily as 3/4:
        // with AUTOINCREMENT every ON CONFLICT upsert of an existing slug still burns a
        // sqlite_sequence value (the RN app did the same on every start) — ids have gaps.
        assertEquals(listOf(Activity(1, "altinha", "Altinha"), Activity(2, "surf", "Surfing")), acts.take(2))
        assertEquals(listOf("run" to "Running", "climb" to "Climbing", "snowboard" to "Snowboarding"), acts.drop(2).map { it.slug to it.name })
        assertTrue(acts[2].id > 2 && acts[3].id > acts[2].id)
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
