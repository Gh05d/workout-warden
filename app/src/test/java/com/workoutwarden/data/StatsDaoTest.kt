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
        val week = summary.currentWeek!!
        val next = summary.nextSession!!
        assertEquals(2L, week.id)
        assertEquals(3, week.sessions.size)
        assertEquals(11L, next.id)
        assertEquals(2, next.dayIndex)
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

    // ----- fetchStatsSnapshot -----

    @Test
    fun `snapshot holds finished sessions, their logged sets, activities, plans and the session minutes`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished, trained_at, kcal) VALUES
                 (10, 1, 1, 'A', 1, '2026-07-20 10:00:00', 300), (11, 1, 2, 'B', 0, NULL, NULL)""",
        )
        db.execSQL("INSERT INTO exercises (id, slug, name) VALUES (1, 'squat', 'Squat')")
        db.execSQL("INSERT INTO session_exercises (id, session_id, exercise_id, order_index, prescribed_sets, per_side) VALUES (100, 10, 1, 1, 2, 1), (101, 11, 1, 1, 1, 0)")
        db.execSQL("INSERT INTO sets (session_exercise_id, set_index, weight, reps) VALUES (100, 1, 80, 5), (100, 2, NULL, NULL), (101, 1, NULL, 9)")
        db.execSQL("INSERT INTO activity_sessions (id, activity_id, performed_at, duration_minutes) VALUES (1, 1, '2026-07-21', 90)")
        val snap = fetchStatsSnapshot(db)
        assertEquals(listOf(StatsSessionRow(10, 1, "2026-07-20 10:00:00", 300)), snap.sessions)
        assertEquals(listOf(StatsSetRow(10, "squat", "Squat", perSide = true, weight = 80.0, reps = 5)), snap.sets)
        assertEquals(listOf(1L), snap.activitySessions.map { it.id })
        assertEquals(fetchPlans(db), snap.plans)
        assertEquals(60, snap.sessionMinutes)
    }
}
