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
    val drills = fetchDrills(db)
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
            createdAt = c.strOrNull("created_at"),
            drills = drills[c.long("id")].orEmpty(),
        )
    }
}

/** All practice logs by entry id, each in its order. */
private fun fetchDrills(db: SQLiteDatabase): Map<Long, List<Drill>> =
    db.query("SELECT activity_session_id, name, side, unit, amount FROM activity_session_drills ORDER BY activity_session_id, order_index") { c ->
        c.long("activity_session_id") to Drill(
            name = c.str("name"),
            side = DrillSide.entries.first { it.key == c.str("side") },
            unit = DrillUnit.entries.first { it.key == c.str("unit") },
            amount = c.intOrNull("amount"),
        )
    }.groupBy({ it.first }, { it.second })

private fun insertDrills(db: SQLiteDatabase, sessionId: Long, drills: List<Drill>) {
    drills.forEachIndexed { i, d ->
        db.exec(
            "INSERT INTO activity_session_drills (activity_session_id, order_index, name, side, unit, amount) VALUES (?, ?, ?, ?, ?, ?)",
            sessionId, i + 1, d.name, d.side.key, d.unit.key, d.amount,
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

fun createActivitySession(db: SQLiteDatabase, draft: ActivitySessionDraft, currentYear: Int = Year.now().value): Long = db.inTransaction {
    val kcal = computeActivityKcal(db, draft.activityId, draft.durationMinutes, currentYear)
    db.insert(
        """INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, distance_km, spot, note, rating, kcal)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
        draft.activityId, draft.performedAt, draft.durationMinutes, draft.distanceKm, draft.spot, draft.note, draft.rating, kcal,
    ).also { insertDrills(db, it, draft.drills) }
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
    if (fields.isEmpty() && patch.drills is Opt.Unset) return
    db.inTransaction {
        if (patch.drills is Opt.Set) {
            db.exec("DELETE FROM activity_session_drills WHERE activity_session_id = ?", id)
            insertDrills(db, id, patch.drills.value)
        }
        if (fields.isNotEmpty()) {
            db.exec("UPDATE activity_sessions SET ${fields.joinToString(", ")} WHERE id = ?", *(params + id).toTypedArray())
        }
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
