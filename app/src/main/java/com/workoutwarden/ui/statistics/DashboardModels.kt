package com.workoutwarden.ui.statistics

import com.workoutwarden.domain.formatPace
import com.workoutwarden.domain.plainNumber
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------- Formatting ----------

/** 18400 → "18 400" (the logbook look; no locale-dependent separators). */
fun groupedInt(n: Int): String = abs(n).toString().reversed().chunked(3).joinToString(" ").reversed().let { if (n < 0) "−$it" else it }

/** Minutes as hours with one decimal: 1890 → "31.5". */
fun hoursText(minutes: Int): String = String.format(Locale.ROOT, "%.1f", minutes / 60.0)

// ---------- Totals and tiles ----------

data class Totals(val days: Int, val minutes: Int, val kcal: Int, val movedKg: Double)

/** Strength sessions store no duration: each counts with the profile's session length,
 * the same value their kcal estimate was made from. Untimed activities add no time. */
fun totals(data: StatsData, period: Period): Totals {
    val sessions = data.sessions.filter { it.day in period }
    val activities = data.activities.filter { it.day in period }
    return Totals(
        days = (sessions.map { it.day } + activities.map { it.day }).toSet().size,
        minutes = sessions.size * data.sessionMinutes + activities.sumOf { it.minutes ?: 0 },
        kcal = sessions.sumOf { it.kcal } + activities.sumOf { it.kcal },
        movedKg = data.sets.filter { it.day in period }.sumOf { movedKg(it) },
    )
}

private fun movedKg(set: LoggedSet): Double {
    val w = set.weight ?: return 0.0
    val r = set.reps ?: return 0.0
    return if (w > 0 && r > 0) w * r else 0.0
}

/** [delta] is null when there is nothing to compare with; [up] then stays true. */
data class Tile(val label: String, val value: String, val delta: String?, val up: Boolean)

private fun deltaText(amount: Int, suffix: String): String? = when {
    amount > 0 -> "▲ +$amount$suffix"
    amount < 0 -> "▼ −${-amount}$suffix"
    else -> null
}

private fun percentDelta(current: Double, previous: Double?): Int? =
    if (previous == null || previous <= 0.0) null else ((current - previous) / previous * 100).roundToInt()

private fun movedText(kg: Double): String =
    if (kg >= 1000) String.format(Locale.ROOT, "%.1f T", kg / 1000) else "${kg.roundToInt()} KG"

/** TRAINING DAYS (absolute change), HOURS, KCAL, MOVED (percent change) — in this order.
 * A period without any training shows plain zeros: four "▼ −100 %" after a break say
 * nothing the zeros don't. */
fun tiles(current: Totals, previousPeriod: Totals?): List<Tile> {
    val previous = previousPeriod.takeIf { current.days > 0 }
    fun tile(label: String, value: String, delta: String?, amount: Int?) = Tile(label, value, delta, up = (amount ?: 0) >= 0)
    fun percentTile(label: String, value: String, cur: Double, prev: Double?): Tile {
        val p = percentDelta(cur, prev)
        return tile(label, value, p?.let { deltaText(it, " %") }, p)
    }
    val dayDelta = previous?.takeIf { it.days > 0 }?.let { current.days - it.days }
    return listOf(
        tile("TRAINING DAYS", current.days.toString(), dayDelta?.let { deltaText(it, "") }, dayDelta),
        percentTile("HOURS", "~${hoursText(current.minutes)}", current.minutes.toDouble(), previous?.minutes?.toDouble()),
        percentTile("KCAL", "~${groupedInt(current.kcal)}", current.kcal.toDouble(), previous?.kcal?.toDouble()),
        percentTile("MOVED", movedText(current.movedKg), current.movedKg, previous?.movedKg),
    )
}

// ---------- Stacked chart ----------

enum class ChartUnit(val label: String) { HOURS("HRS"), KCAL("KCAL") }

/** What a bar segment stands for; the composable maps it to planColor / activityColor. */
sealed interface Source {
    data class PlanSource(val planId: Long) : Source

    data class ActivitySource(val activityId: Long, val slug: String) : Source
}

/** [value] in minutes (HOURS) or kcal (KCAL). */
data class StackSegment(val source: Source, val value: Double)

data class StackBar(val label: String, val segments: List<StackSegment>, val total: Double, val summary: String)

data class LegendEntry(val source: Source, val label: String)

data class StackChart(val bars: List<StackBar>, val legend: List<LegendEntry>, val max: Double)

/** One bar per bucket, empty ones included. Segments: plans by id, then activities by
 * id; a source without a value in the unit (untimed activity in HOURS) has no segment
 * but still appears in the bar's summary, which counts sessions whatever the unit. */
fun stackChart(data: StatsData, buckets: List<Bucket>, unit: ChartUnit): StackChart {
    val upper = Locale.ROOT
    fun planLabel(id: Long) = data.planNames[id]?.uppercase(upper) ?: "PLAN $id"
    val seen = LinkedHashMap<Source, String>()
    val bars = buckets.map { b ->
        val span = Period(b.start, b.end)
        val sessions = data.sessions.filter { it.day in span }.groupBy { it.planId }.toSortedMap()
        val activities = data.activities.filter { it.day in span }.groupBy { it.activityId }.toSortedMap()
        val segments = mutableListOf<StackSegment>()
        val parts = mutableListOf(b.label)
        var kcal = 0
        for ((planId, list) in sessions) {
            val source = Source.PlanSource(planId)
            val value = if (unit == ChartUnit.HOURS) list.size * data.sessionMinutes.toDouble() else list.sumOf { it.kcal }.toDouble()
            if (value > 0) {
                segments += StackSegment(source, value)
                seen.getOrPut(source) { planLabel(planId) }
            }
            parts += "${planLabel(planId)} ${list.size}×"
            kcal += list.sumOf { it.kcal }
        }
        for ((activityId, list) in activities) {
            val source = Source.ActivitySource(activityId, list.first().slug)
            val name = list.first().name.uppercase(upper)
            val minutes = list.sumOf { it.minutes ?: 0 }
            val value = if (unit == ChartUnit.HOURS) minutes.toDouble() else list.sumOf { it.kcal }.toDouble()
            if (value > 0) {
                segments += StackSegment(source, value)
                seen.getOrPut(source) { name }
            }
            parts += "$name ${list.size}×" + if (minutes > 0) " / ${hoursText(minutes)}H" else ""
            kcal += list.sumOf { it.kcal }
        }
        if (parts.size == 1) parts += "NOTHING LOGGED"
        if (kcal > 0) parts += "~${groupedInt(kcal)} KCAL"
        StackBar(b.label, segments, segments.sumOf { it.value }, parts.joinToString(" · "))
    }
    val legend = seen.entries
        .sortedWith(compareBy({ it.key is Source.ActivitySource }, { (it.key as? Source.PlanSource)?.planId ?: (it.key as Source.ActivitySource).activityId }))
        .map { LegendEntry(it.key, it.value) }
    return StackChart(bars, legend, bars.maxOfOrNull { it.total } ?: 0.0)
}

/** Every [barLabelStep]-th bar gets a label, counted from the newest bar. */
fun barLabelStep(count: Int, maxLabels: Int = 12): Int = ((count + maxLabels - 1) / maxLabels).coerceAtLeast(1)

// ---------- Rows ----------

data class ActivityRow(val slug: String, val name: String, val detail: String)

/** Activities with an entry in the period, by activity id. With any distance the row
 * reads "6× · 31 KM · Ø 5:02 /KM", otherwise "14× · 22.0 H · ★ 4.1"; parts without
 * data are left out. */
fun activityRows(data: StatsData, period: Period): List<ActivityRow> =
    data.activities.filter { it.day in period }.groupBy { it.activityId }.toSortedMap().values.map { list ->
        val parts = mutableListOf("${list.size}×")
        val km = list.sumOf { it.km ?: 0.0 }
        if (km > 0) {
            parts += "${kmText(km)} KM"
            val paced = list.filter { it.minutes != null && it.km != null }
            formatPace(paced.sumOf { it.minutes!! }, paced.sumOf { it.km!! })?.let { parts += "Ø ${it.uppercase(Locale.ROOT)}" }
        } else {
            val minutes = list.sumOf { it.minutes ?: 0 }
            if (minutes > 0) parts += "${hoursText(minutes)} H"
            val ratings = list.mapNotNull { it.rating }
            if (ratings.isNotEmpty()) parts += "★ ${String.format(Locale.ROOT, "%.1f", ratings.average())}"
        }
        ActivityRow(list.first().slug, list.last().name.uppercase(Locale.ROOT), parts.joinToString(" · "))
    }

data class ExerciseRow(val slug: String, val name: String, val value: String, val delta: String?, val up: Boolean)

/** Exercises with a counted set in the period, most recently trained first. Weight when
 * any was logged in the period, else reps; the delta is last training day minus first. */
fun exerciseRows(data: StatsData, period: Period): List<ExerciseRow> {
    class Entry(val lastDay: LocalDate, val row: ExerciseRow)
    return data.sets.filter { it.day in period }.groupBy { it.exerciseSlug }.mapNotNull { (slug, sets) ->
        val weights = sets.mapNotNull { s -> s.weight?.takeIf { it > 0 }?.let { s.day to it } }
        val points = weights.ifEmpty { sets.mapNotNull { s -> s.reps?.takeIf { it > 0 }?.let { s.day to it.toDouble() } } }
        if (points.isEmpty()) return@mapNotNull null
        val unit = if (weights.isNotEmpty()) "KG" else "REPS"
        val perDay = points.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }.toSortedMap()
        val change = perDay.values.last() - perDay.values.first()
        val delta = when {
            change > 0 -> "▲ +${plainNumber(change)}"
            change < 0 -> "▼ −${plainNumber(-change)}"
            else -> null
        }
        Entry(perDay.lastKey(), ExerciseRow(slug, sets.last().exerciseName.uppercase(Locale.ROOT), "${plainNumber(perDay.values.max())} $unit", delta, change >= 0))
    }.sortedWith(compareByDescending<Entry> { it.lastDay }.thenBy { it.row.name }).map { it.row }
}

// ---------- The dashboard ----------

data class Dashboard(
    val tiles: List<Tile>,
    val chartTitle: String,
    val chart: StackChart,
    val activities: List<ActivityRow>,
    val exercises: List<ExerciseRow>,
)

fun dashboard(data: StatsData, range: StatsRange, unit: ChartUnit, today: LocalDate): Dashboard {
    val period = currentPeriod(range, today, data.earliest)
    return Dashboard(
        tiles = tiles(totals(data, period), previousPeriod(range, today)?.let { totals(data, it) }),
        chartTitle = if (range == StatsRange.W4 || range == StatsRange.W12) "PER WEEK" else "PER MONTH",
        chart = stackChart(data, buckets(range, period), unit),
        activities = activityRows(data, period),
        exercises = exerciseRows(data, period),
    )
}
