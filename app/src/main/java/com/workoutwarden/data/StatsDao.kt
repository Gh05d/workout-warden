package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.domain.DEFAULT_SESSION_MINUTES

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
            AND DATE(s_day.trained_at) IS NOT NULL  -- also drops unparseable legacy values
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
    var createdAt: String? = null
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
            createdAt = c.strOrNull("created_at")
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

/** Raw rows for the Statistics tab: finished sessions with a trained_at, the logged sets
 * of exactly those sessions, every activity session, the plans and the session length
 * the kcal estimate uses. Day bucketing happens in Kotlin (local days), not here. */
fun fetchStatsSnapshot(db: SQLiteDatabase): StatsSnapshot {
    val sessions = db.query(
        """SELECT s.id, w.plan_id, s.trained_at, s.kcal
             FROM sessions s
             JOIN weeks w ON w.id = s.week_id
            WHERE s.finished = 1 AND s.trained_at IS NOT NULL
            ORDER BY s.id ASC""",
    ) { StatsSessionRow(it.long("id"), it.long("plan_id"), it.str("trained_at"), it.intOrNull("kcal")) }
    val sets = db.query(
        """SELECT se.session_id, e.slug, e.name, se.per_side, st.weight, st.reps
             FROM sets st
             JOIN session_exercises se ON se.id = st.session_exercise_id
             JOIN sessions s           ON s.id = se.session_id
             JOIN exercises e          ON e.id = se.exercise_id
            WHERE s.finished = 1 AND s.trained_at IS NOT NULL
              AND (st.weight IS NOT NULL OR st.reps IS NOT NULL)
            ORDER BY s.id ASC, se.order_index ASC, st.set_index ASC""",
    ) {
        StatsSetRow(it.long("session_id"), it.str("slug"), it.str("name"), it.bool("per_side"), it.doubleOrNull("weight"), it.intOrNull("reps"))
    }
    return StatsSnapshot(
        sessions = sessions,
        sets = sets,
        activitySessions = fetchActivitySessions(db),
        plans = fetchPlans(db),
        sessionMinutes = fetchProfile(db)?.sessionMinutes ?: DEFAULT_SESSION_MINUTES,
    )
}
