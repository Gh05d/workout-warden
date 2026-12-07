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
       s.trained_at, s.finished AS session_finished, s.notes, s.kcal AS session_kcal,
       tpl.equipment AS session_equipment
  FROM weeks w
  JOIN plans p ON p.id = w.plan_id
  LEFT JOIN sessions s ON s.week_id = w.id
  LEFT JOIN plan_days pd ON pd.plan_id = w.plan_id AND pd.day_index = s.day_index
  LEFT JOIN session_templates tpl ON tpl.id = pd.session_template_id"""

// Deviation from RN: fetchWeeksByPlan also breaks created_at ties by id (RN only did
// so in fetchAllWeeks) — two weeks created in the same second keep a stable order.
fun fetchAllWeeks(db: SQLiteDatabase): List<Week> =
    hydrateWeeks(db, "$WEEK_ROWS ORDER BY w.created_at DESC, w.id DESC, s.day_index ASC")

/** The id fetchWeeksByPlan would list first — without hydrating every week's sets. */
fun fetchNewestWeekId(db: SQLiteDatabase, planId: Long): Long? =
    db.query("SELECT id FROM weeks WHERE plan_id = ? ORDER BY created_at DESC, id DESC LIMIT 1", planId) { it.long("id") }.firstOrNull()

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
            Week(weekId, c.long("plan_id"), c.str("plan_name"), c.strOrNull("created_at"), c.bool("week_finished"), emptyList())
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
                equipment = c.strOrNull("session_equipment")?.split('\n').orEmpty(),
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
