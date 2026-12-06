package com.workoutwarden.ui.statistics

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------- Exercise detail ----------

data class ExerciseDetail(val name: String, val record: String?, val series: ChartSeries)

private val RECORD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)

/** Whole history of one exercise per LOCAL day: the day's best weight when any weight
 * was ever logged, else the day's most reps. Null for an exercise without sets. */
fun exerciseDetail(data: StatsData, slug: String, today: LocalDate): ExerciseDetail? {
    val sets = data.sets.filter { it.exerciseSlug == slug }
    if (sets.isEmpty()) return null
    val weights = sets.mapNotNull { s -> s.weight?.takeIf { it > 0 }?.let { s.day to it } }
    val metric = if (weights.isNotEmpty()) Metric.WEIGHT else Metric.REPS
    val values = weights.ifEmpty { sets.mapNotNull { s -> s.reps?.takeIf { it > 0 }?.let { s.day to it.toDouble() } } }
    val points = values.groupBy({ it.first }, { it.second }).toSortedMap().map { (day, v) -> ChartPoint(day, v.max()) }
    val record = records(data, today).firstOrNull { it.target == RecordTarget.EXERCISE && it.slug == slug }
    return ExerciseDetail(
        name = sets.last().exerciseName.uppercase(Locale.ROOT),
        record = record?.let { "RECORD ${it.value} · ${it.date.format(RECORD_DATE)}" },
        series = ChartSeries(metric, points),
    )
}

// ---------- Activity detail ----------

enum class ActivityMetric(val label: String) { DURATION("DURATION"), DISTANCE("DISTANCE"), PACE("PACE"), RATING("RATING") }

data class SpotRow(val name: String, val count: Int, val rating: String?)

data class ActivityDetail(val name: String, val header: String, val metrics: List<ActivityMetric>, val spots: List<SpotRow>)

private const val MAX_SPOTS = 5

private fun stars(ratings: List<Int>): String? =
    if (ratings.isEmpty()) null else "★ ${String.format(Locale.ROOT, "%.1f", ratings.average())}"

/** All-time view of one activity; null when it was never logged. [metrics] lists only
 * what has data, so the screen never offers an empty chart. */
fun activityDetail(data: StatsData, slug: String): ActivityDetail? {
    val entries = data.activities.filter { it.slug == slug }
    if (entries.isEmpty()) return null
    val minutes = entries.sumOf { it.minutes ?: 0 }
    val kcal = entries.sumOf { it.kcal }
    val km = entries.sumOf { it.km ?: 0.0 }
    val header = buildList {
        add(if (entries.size == 1) "1 SESSION" else "${entries.size} SESSIONS")
        if (minutes > 0) add("${hoursText(minutes)} H")
        if (kcal > 0) add("~${groupedInt(kcal)} KCAL")
        if (km > 0) add("${kmText(km)} KM")
    }.joinToString(" · ")
    val metrics = buildList {
        if (minutes > 0) add(ActivityMetric.DURATION)
        if (km > 0) add(ActivityMetric.DISTANCE)
        if (entries.any { it.minutes != null && it.km != null }) add(ActivityMetric.PACE)
        if (entries.any { it.rating != null }) add(ActivityMetric.RATING)
    }
    // Spots are free text: "Beach Road" and "beach road " are one place. Entries are
    // day-sorted, so the last one of a group carries the most recent spelling.
    val spots = entries.filter { !it.spot.isNullOrBlank() }.groupBy { it.spot!!.trim().lowercase(Locale.ROOT) }.values
        .map { group -> SpotRow(group.last().spot!!.trim(), group.size, stars(group.mapNotNull { it.rating })) }
        .sortedWith(compareByDescending<SpotRow> { it.count }.thenBy { it.name })
        .take(MAX_SPOTS)
    return ActivityDetail(entries.last().name.uppercase(Locale.ROOT), header, metrics, spots)
}

/** One point per day; days without the value are skipped. Pace is the day's total time
 * over its total distance, in seconds per km. */
fun activitySeries(data: StatsData, slug: String, metric: ActivityMetric): ChartSeries {
    val byDay = data.activities.filter { it.slug == slug }.groupBy { it.day }.toSortedMap()
    fun series(m: Metric, value: (List<ActivityEntry>) -> Double?) =
        ChartSeries(m, byDay.mapNotNull { (day, list) -> value(list)?.let { ChartPoint(day, it) } })
    return when (metric) {
        ActivityMetric.DURATION -> series(Metric.MINUTES) { l -> l.sumOf { it.minutes ?: 0 }.takeIf { it > 0 }?.toDouble() }
        ActivityMetric.DISTANCE -> series(Metric.KM) { l -> l.sumOf { it.km ?: 0.0 }.takeIf { it > 0 } }
        ActivityMetric.PACE -> series(Metric.PACE) { l ->
            val paced = l.filter { it.minutes != null && it.km != null }
            if (paced.isEmpty()) null else paced.sumOf { it.minutes!! } * 60 / paced.sumOf { it.km!! }
        }
        ActivityMetric.RATING -> series(Metric.RATING) { l -> l.mapNotNull { it.rating }.takeIf { it.isNotEmpty() }?.average() }
    }
}
