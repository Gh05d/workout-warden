package com.workoutwarden.domain

import com.workoutwarden.data.ActivitySession
import java.time.LocalDate
import java.time.temporal.IsoFields
import java.util.Locale
import java.util.SortedMap
import kotlin.math.roundToLong

// ISO-week grouping/aggregation for the Activities tab, ported from activityStats.ts.
// performed_at is a local YYYY-MM-DD: LocalDate.parse, never via a UTC timestamp.

/** ISO-8601 week number (the week containing the year's first Thursday). */
fun isoWeekNumber(d: LocalDate): Int = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

data class ActivityTotals(
    val activityId: Long,
    val activityName: String,
    val count: Int,
    val minutes: Int,
    val kcal: Int,
)

data class WeekGroup(
    val key: String,
    val label: String,
    val sessions: List<ActivitySession>,
    val totals: List<ActivityTotals>,
)

/** Fold newest-first sessions into ISO-week groups (newest week first — input order
 * is preserved; fetchActivitySessions already sorts DESC). Totals sorted by id. */
fun groupByIsoWeek(sessions: List<ActivitySession>): List<WeekGroup> {
    class Acc(val label: String) {
        val sessions = mutableListOf<ActivitySession>()
        val totals: SortedMap<Long, ActivityTotals> = sortedMapOf()
    }
    val groups = LinkedHashMap<String, Acc>()
    for (s in sessions) {
        val monday = startOfWeek(LocalDate.parse(s.performedAt))
        // The ISO week-numbering year can differ from the Monday's calendar year
        // around New Year: anchor the label's year on the week's Thursday.
        val acc = groups.getOrPut(monday.toString()) { Acc("W${isoWeekNumber(monday)} ${monday.plusDays(3).year}") }
        acc.sessions += s
        val t = acc.totals[s.activityId] ?: ActivityTotals(s.activityId, s.activityName, 0, 0, 0)
        acc.totals[s.activityId] = t.copy(
            count = t.count + 1,
            minutes = t.minutes + (s.durationMinutes ?: 0),
            kcal = t.kcal + (s.kcal ?: 0),
        )
    }
    return groups.map { (key, acc) -> WeekGroup(key, acc.label, acc.sessions.toList(), acc.totals.values.toList()) }
}

/** 'SURF 3× / 5.0H · ALTINHA 1× · ~1240 KCAL' — hours omitted when nothing was
 * timed, kcal omitted when no snapshot is known. */
fun formatTotals(totals: List<ActivityTotals>): String {
    val parts = totals.map { t ->
        val hours = if (t.minutes > 0) " / ${String.format(Locale.ROOT, "%.1f", t.minutes / 60.0)}H" else ""
        "${t.activityName.uppercase(Locale.ROOT)} ${t.count}×$hours"
    }.toMutableList()
    val kcal = totals.sumOf { it.kcal }
    if (kcal > 0) parts += "~$kcal KCAL"
    return parts.joinToString(" · ")
}

const val UNTIMED_PLINTH_MINUTES = 15

data class BarSegment(val activityId: Long, val minutes: Int)

data class WeekBar(
    val key: String,
    val label: String,
    val segments: List<BarSegment>,
    val totalMinutes: Int,
    val timedMinutes: Int,
)

/** The last [weeksBack] ISO weeks (ending with today's) as stacked-bar data, oldest
 * first; empty weeks present so the x-axis has no gaps. Untimed sessions add a fixed
 * plinth so they stay visible — gauge only; the list totals stay honest. */
fun weeklyBarData(sessions: List<ActivitySession>, today: LocalDate, weeksBack: Int = 8): List<WeekBar> {
    class Acc(val monday: LocalDate) {
        val segments: SortedMap<Long, Int> = sortedMapOf()
        var total = 0
        var timed = 0
    }
    val current = startOfWeek(today)
    val bars = (weeksBack - 1 downTo 0).map { Acc(current.minusWeeks(it.toLong())) }
    val byKey = bars.associateBy { it.monday.toString() }
    for (s in sessions) {
        val acc = byKey[startOfWeek(LocalDate.parse(s.performedAt)).toString()] ?: continue
        val minutes = s.durationMinutes ?: UNTIMED_PLINTH_MINUTES
        acc.segments[s.activityId] = (acc.segments[s.activityId] ?: 0) + minutes
        acc.total += minutes
        if (s.durationMinutes != null) acc.timed += s.durationMinutes
    }
    return bars.map { acc ->
        WeekBar(
            key = acc.monday.toString(),
            label = "W${isoWeekNumber(acc.monday)}",
            segments = acc.segments.map { (id, m) -> BarSegment(id, m) },
            totalMinutes = acc.total,
            timedMinutes = acc.timed,
        )
    }
}

/** "4:46 /km" for running, or null unless duration and distance are both positive.
 * Rounds the total seconds first, so a near-whole minute never reads "4:60". */
fun formatPace(durationMinutes: Int?, distanceKm: Double?): String? {
    if (durationMinutes == null || durationMinutes <= 0 || distanceKm == null || !(distanceKm > 0)) return null
    val secondsPerKm = (durationMinutes * 60 / distanceKm).roundToLong()
    return "%d:%02d /km".format(Locale.ROOT, secondsPerKm / 60, secondsPerKm % 60)
}
