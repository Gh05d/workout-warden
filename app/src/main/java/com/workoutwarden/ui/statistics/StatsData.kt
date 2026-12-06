package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsSnapshot
import com.workoutwarden.domain.trainedAtLocalDay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

// The Statistics tab's in-memory model: the raw snapshot bucketed by LOCAL day. Every
// tile, bar, record and row is a pure function of this (plus a range and today).

data class StrengthSession(val id: Long, val planId: Long, val day: LocalDate, val kcal: Int)

/** [reps] are effective reps: already doubled for per-side exercises. */
data class LoggedSet(val day: LocalDate, val exerciseSlug: String, val exerciseName: String, val weight: Double?, val reps: Int?)

data class ActivityEntry(
    val activityId: Long,
    val slug: String,
    val name: String,
    val day: LocalDate,
    val minutes: Int?,
    val km: Double?,
    val spot: String?,
    val rating: Int?,
    val kcal: Int,
)

data class StatsData(
    val sessions: List<StrengthSession>,
    val sets: List<LoggedSet>,
    val activities: List<ActivityEntry>,
    val planNames: Map<Long, String>,
    val sessionMinutes: Int,
) {
    val isEmpty: Boolean get() = sessions.isEmpty() && activities.isEmpty()

    /** Days with a finished session or an activity. */
    val trainingDays: Set<LocalDate> by lazy { sessions.mapTo(HashSet()) { it.day }.apply { activities.mapTo(this) { it.day } } }

    val earliest: LocalDate? get() = trainingDays.minOrNull()
}

private fun parseDay(s: String): LocalDate? = try {
    LocalDate.parse(s)
} catch (_: DateTimeParseException) {
    null
}

/** Sessions whose trained_at does not parse are dropped together with their sets (legacy
 * imports); a null kcal counts as 0; non-positive durations/distances mean "not given". */
fun statsData(snapshot: StatsSnapshot, zone: ZoneId): StatsData {
    val dayOf = HashMap<Long, LocalDate>()
    val sessions = snapshot.sessions.mapNotNull { row ->
        val day = trainedAtLocalDay(row.trainedAt, zone)?.let(::parseDay) ?: return@mapNotNull null
        dayOf[row.id] = day
        StrengthSession(row.id, row.planId, day, row.kcal ?: 0)
    }.sortedBy { it.day }
    val sets = snapshot.sets.mapNotNull { row ->
        val day = dayOf[row.sessionId] ?: return@mapNotNull null
        LoggedSet(day, row.exerciseSlug, row.exerciseName, row.weight, row.reps?.let { if (row.perSide) it * 2 else it })
    }.sortedBy { it.day }
    val activities = snapshot.activitySessions.mapNotNull { a ->
        val day = parseDay(a.performedAt) ?: return@mapNotNull null
        ActivityEntry(
            activityId = a.activityId,
            slug = a.activitySlug,
            name = a.activityName,
            day = day,
            minutes = a.durationMinutes?.takeIf { it > 0 },
            km = a.distanceKm?.takeIf { it > 0 },
            spot = a.spot,
            rating = a.rating,
            kcal = a.kcal ?: 0,
        )
    }.sortedBy { it.day }
    return StatsData(sessions, sets, activities, snapshot.plans.associate { it.id to it.name }, snapshot.sessionMinutes)
}
