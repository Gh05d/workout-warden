package com.workoutwarden.ui.statistics

import java.time.LocalDate

fun day(s: String): LocalDate = LocalDate.parse(s)

fun sess(d: String, planId: Long = 1, kcal: Int = 150, id: Long = 0) = StrengthSession(id, planId, day(d), kcal)

fun set(d: String, weight: Double?, reps: Int?, slug: String = "bench", name: String = "Bench Press") =
    LoggedSet(day(d), slug, name, weight, reps)

private val ACT = mapOf(
    "surf" to (1L to "Surfing"),
    "altinha" to (2L to "Altinha"),
    "run" to (181L to "Running"),
    "climb" to (182L to "Climbing"),
)

fun act(d: String, slug: String = "surf", minutes: Int? = null, km: Double? = null, spot: String? = null, rating: Int? = null, kcal: Int = 0) =
    ActivityEntry(ACT.getValue(slug).first, slug, ACT.getValue(slug).second, day(d), minutes, km, spot, rating, kcal)

fun data(sessions: List<StrengthSession> = emptyList(), sets: List<LoggedSet> = emptyList(), activities: List<ActivityEntry> = emptyList()) =
    StatsData(sessions, sets, activities, mapOf(1L to "Surf Plan", 2L to "Gym"), sessionMinutes = 30)
