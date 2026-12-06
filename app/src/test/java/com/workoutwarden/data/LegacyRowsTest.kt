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
        // The statistics snapshot is raw: it still carries the row, statsData() drops it
        // when bucketing by local day (StatsDataTest).
        assertEquals(listOf("garbage", "2026-07-20 12:00:00"), fetchStatsSnapshot(db).sessions.map { it.trainedAt })
    }
}
