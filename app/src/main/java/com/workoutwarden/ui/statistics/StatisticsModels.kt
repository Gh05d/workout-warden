package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsPoint
import com.workoutwarden.domain.formatClock
import com.workoutwarden.domain.plainNumber
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** What a chart's y axis shows. [wholeSteps]: the axis never steps below 1 (a tick
 * "0.25 reps" is nonsense). PACE values are seconds per km. */
enum class Metric(val suffix: String, val wholeSteps: Boolean) {
    WEIGHT("kg", false),
    REPS("reps", true),
    MINUTES("min", true),
    KM("km", false),
    PACE("/km", false),
    RATING("★", true),
}

data class ChartPoint(val date: LocalDate, val value: Double)

data class ChartSeries(val metric: Metric, val points: List<ChartPoint>)

/** Statistics.tsx: max weight per day when any exists, else max reps (bodyweight
 * exercises) — only non-null points, unparseable dates skipped. */
fun chartSeries(stats: List<StatsPoint>): ChartSeries {
    val weight = mutableListOf<ChartPoint>()
    val reps = mutableListOf<ChartPoint>()
    for (p in stats) {
        val date = try {
            LocalDate.parse(p.date)
        } catch (_: DateTimeParseException) {
            continue
        }
        p.maxWeight?.let { weight += ChartPoint(date, it) }
        p.maxReps?.let { reps += ChartPoint(date, it.toDouble()) }
    }
    return if (weight.isNotEmpty()) ChartSeries(Metric.WEIGHT, weight) else ChartSeries(Metric.REPS, reps)
}

/** 0 up to the first "nice" step multiple (1/2/2.5/5 × 10ⁿ) covering [max], ~4 steps. */
fun yTicks(max: Double, wholeSteps: Boolean = false): List<Double> {
    val top = if (max <= 0.0) 4.0 else max
    val raw = top / 4
    val magnitude = 10.0.pow(floor(log10(raw)))
    // Reps are whole: a step below 1 would label the axis "0.25 reps".
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }
        .firstOrNull { it >= raw - 1e-9 && (!wholeSteps || it >= 1.0) } ?: 1.0
    val count = ceil(top / step - 1e-9).toInt()
    return (0..count).map { it * step }
}

fun yLabel(value: Double, metric: Metric): String =
    if (metric == Metric.PACE) "${formatClock(value.roundToInt())} ${metric.suffix}" else "${plainNumber(value)} ${metric.suffix}"

/** Position on the time axis (points spaced by elapsed days, not by index). */
fun xFraction(date: LocalDate, first: LocalDate, last: LocalDate): Float {
    val span = ChronoUnit.DAYS.between(first, last)
    if (span <= 0) return 0.5f
    return ChronoUnit.DAYS.between(first, date).toFloat() / span
}

private const val LONG_SPAN_DAYS = 120L

/** "dd.MM" for short ranges, "MM/yy" beyond ~4 months (Statistics.tsx makeFormatXLabel). */
fun formatXLabel(date: LocalDate, first: LocalDate, last: LocalDate): String =
    if (ChronoUnit.DAYS.between(first, last) > LONG_SPAN_DAYS) {
        String.format(Locale.ROOT, "%02d/%02d", date.monthValue, date.year % 100)
    } else {
        String.format(Locale.ROOT, "%02d.%02d", date.dayOfMonth, date.monthValue)
    }

/** Up to [maxLabels] label dates, at least 1/maxLabels of the time axis apart (labels are
 * placed by time, so picking by index lets clustered sessions stack their labels); the
 * first and last day are always labelled. */
fun xLabelDates(points: List<ChartPoint>, maxLabels: Int = 4): List<LocalDate> {
    if (points.isEmpty()) return emptyList()
    val first = points.first().date
    val last = points.last().date
    val minGap = 1f / maxLabels
    val out = mutableListOf(first)
    var lastFraction = 0f
    for (p in points) {
        val f = xFraction(p.date, first, last)
        if (p.date != out.last() && f - lastFraction >= minGap) {
            out += p.date
            lastFraction = f
        }
    }
    if (out.last() != last) {
        if (out.size > 1 && 1f - lastFraction < minGap) out[out.lastIndex] = last else out += last
    }
    return out
}

/** Smallest distance between two training days as a share of the time axis (null below
 * two distinct days) — bars must be narrower than that or neighbours merge into a block. */
fun minGapFraction(points: List<ChartPoint>): Float? {
    val days = points.map { it.date }.distinct().sorted()
    if (days.size < 2) return null
    val span = ChronoUnit.DAYS.between(days.first(), days.last()).toFloat()
    return days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) / span }.min()
}
