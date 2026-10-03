package com.workoutwarden.domain

import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters

// Pure date / streak / colour helpers for the Home heatmap and week strip, ported
// from heatmapMath.ts. Days are LOCAL calendar days (LocalDate; toString() is the
// YYYY-MM-DD key the DB uses); the caller passes `today` from the device clock.

/** Monday on-or-before [d] — ISO weeks start on Monday. */
fun startOfWeek(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

private fun weekHasTraining(monday: LocalDate, trained: Set<String>): Boolean =
    (0L until 7L).any { monday.plusDays(it).toString() in trained }

/** Consecutive ISO weeks ending at the current week with at least one trained day.
 * An empty current week (Monday morning) starts the walk at the previous week, so a
 * long streak stays visible until the user's usual training day arrives. */
fun currentWeekStreak(trained: Set<String>, today: LocalDate): Int {
    var cursor = startOfWeek(today)
    if (!weekHasTraining(cursor, trained)) {
        cursor = cursor.minusWeeks(1)
        if (!weekHasTraining(cursor, trained)) return 0
    }
    var streak = 0
    while (weekHasTraining(cursor, trained)) {
        streak++
        cursor = cursor.minusWeeks(1)
    }
    return streak
}

/** Distinct days of the inclusive window (today − (n−1)) .. today present in [trained]. */
fun daysInLast(n: Int, trained: Set<String>, today: LocalDate): Int =
    (0L until n.toLong()).count { today.minusDays(it).toString() in trained }

/** Monday-first initials — index 0 aligns with startOfWeek and the heatmap rows. */
val WEEKDAY_LABELS: List<String> = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

// Two-letter prefixes are unique across English weekday names: 'Mon', 'Monday',
// 'MO' and 'monday' all resolve. Index 0 = Monday.
private val WEEKDAY_PREFIXES = listOf("mo", "tu", "we", "th", "fr", "sa", "su")

/** Monday-first index (0..6) of a weekday_label, or null when missing/unrecognised —
 * plans may omit labels entirely, so null is an expected result. */
fun weekdayIndexFromLabel(label: String?): Int? {
    if (label.isNullOrEmpty()) return null
    return WEEKDAY_PREFIXES.indexOf(label.trim().lowercase().take(2)).takeIf { it >= 0 }
}

/** The weekdays a plan schedules training on (empty = schedule unknown). */
fun weekdaySetFromLabels(labels: Iterable<String?>): Set<Int> = labels.mapNotNull(::weekdayIndexFromLabel).toSet()

private val ZONE_SUFFIX = Regex("(?:Z|[+-]\\d{2}:?\\d{2})$", RegexOption.IGNORE_CASE)
private val COMPACT_OFFSET = Regex("([+-]\\d{2})(\\d{2})$")

/** Local calendar day (YYYY-MM-DD) of a sessions.trained_at value in [zone], or null
 * when it doesn't parse. finishSession stamps trained_at with SQLite datetime('now')
 * — UTC without a zone marker — so a bare timestamp is read as UTC, matching the SQL
 * side's DATE(trained_at, 'localtime'). Zone-suffixed ISO strings keep their offset. */
fun trainedAtLocalDay(trainedAt: String, zone: ZoneId = ZoneId.systemDefault()): String? {
    var s = trainedAt.trim().replaceFirst(' ', 'T')
    if ('T' !in s) s += "T00:00:00"
    return try {
        val instant = if (ZONE_SUFFIX.containsMatchIn(s)) {
            val iso = s.replace(COMPACT_OFFSET, "$1:$2").let { if (it.endsWith("z")) it.dropLast(1) + "Z" else it }
            OffsetDateTime.parse(iso).toInstant()
        } else {
            LocalDateTime.parse(s).toInstant(ZoneOffset.UTC)
        }
        instant.atZone(zone).toLocalDate().toString()
    } catch (_: DateTimeParseException) {
        null
    }
}

/** Monday-first weekdays whose *scheduled* session is done: every finished session
 * trained within the ISO week containing [today] marks the weekday its plan schedules
 * it on (via day_index in [planDays]) — not the day it happened to be trained.
 * Tuesday's plan finished on Wednesday checks off Tuesday; Friday's plan pre-trained
 * on Thursday checks off Friday. The trained-this-week window matters because week
 * rows are not calendar-anchored. The session's own weekday_label copy is the
 * fallback when its day is gone from the plan. */
fun completedScheduledWeekdays(
    sessions: List<Session>,
    planDays: List<PlanDay>,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): Set<Int> {
    val from = startOfWeek(today).toString()
    val to = startOfWeek(today).plusDays(6).toString()
    val done = LinkedHashSet<Int>()
    for (s in sessions) {
        if (!s.finished) continue
        val day = s.trainedAt?.let { trainedAtLocalDay(it, zone) } ?: continue
        if (day < from || day > to) continue
        // A plan day with a NULL label yields no mark — only a *missing* plan day
        // falls back to the session's own label copy (heatmapMath.ts semantics).
        val planDay = planDays.firstOrNull { it.dayIndex == s.dayIndex }
        val label = if (planDay != null) planDay.weekdayLabel else s.weekdayLabel
        weekdayIndexFromLabel(label)?.let(done::add)
    }
    return done
}

data class WeekDayCell(
    val key: String,
    val label: String,
    val isToday: Boolean,
    val isFuture: Boolean,
    val trained: Boolean,
    /** Dominant plan trained that day, else null. */
    val planId: Long?,
    /** The active plan schedules training on this weekday. */
    val scheduled: Boolean,
)

/** The seven cells (Mon..Sun) of the ISO week containing [today]. An empty
 * [scheduledWeekdays] (plan without labels) reports every day unscheduled. */
fun currentWeekCells(
    data: Map<String, HeatmapDatum>,
    today: LocalDate,
    scheduledWeekdays: Set<Int> = emptySet(),
): List<WeekDayCell> {
    val monday = startOfWeek(today)
    return (0 until 7).map { i ->
        val d = monday.plusDays(i.toLong())
        val key = d.toString()
        val datum = data[key]
        WeekDayCell(
            key = key,
            label = WEEKDAY_LABELS[i],
            isToday = d == today,
            isFuture = d.isAfter(today),
            trained = datum != null,
            planId = datum?.planId,
            scheduled = i in scheduledWeekdays,
        )
    }
}

/** Everything painted on one calendar day: the plan side (already collapsed to the
 * dominant plan by fetchHeatmapData) plus one entry per distinct activity. */
data class DaySources(
    val plan: HeatmapDatum? = null,
    val activities: List<ActivityDayEntry> = emptyList(),
)

fun dayTotalCount(s: DaySources): Int = (s.plan?.count ?: 0) + s.activities.sumOf { it.count }

/** One palette pair per colour source, in a stable order: dominant plan first, then
 * activities by ascending id — sorted here, so the band order never depends on row
 * order. Colours come from the activity's **slug** ([slugOf]), never its id.
 * Never mixed: multi-source days are drawn as diagonal bands. Callers pick the
 * variant: the heatmap uses fg from dayTotalCount ≥ 2, the week strip bands bg for
 * the cell and fg for the rail, and takes bands[0].fg for border/label/mark. */
fun dayPaintBands(s: DaySources, slugOf: (Long) -> String?): List<Palette> = buildList {
    s.plan?.let { add(planColor(it.planId)) }
    s.activities.sortedBy { it.activityId }.forEach { add(activityColor(slugOf(it.activityId))) }
}
