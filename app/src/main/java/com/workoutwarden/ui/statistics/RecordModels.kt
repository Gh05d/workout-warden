package com.workoutwarden.ui.statistics

import com.workoutwarden.domain.formatPace
import com.workoutwarden.domain.plainNumber
import com.workoutwarden.domain.startOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToLong

enum class RecordTarget { EXERCISE, ACTIVITY, NONE }

/** An all-time best. [date] is the first day the value was reached; [slug] names the
 * exercise or activity the row opens ([target] NONE: nothing to open). */
data class Record(val title: String, val value: String, val date: LocalDate, val isNew: Boolean, val target: RecordTarget, val slug: String?)

const val NEW_RECORD_DAYS = 14L

/** 8.4 → "8.4", 31.0 → "31". */
fun kmText(km: Double): String = plainNumber((km * 10).roundToLong() / 10.0)

private class Best(val value: Double, val date: LocalDate, val beatEarlier: Boolean)

/** Best of day-sorted (day, value) pairs; null when empty. "Beat earlier" = the kind had
 * an entry on a day before the record day — a first-ever entry is a record, not news. */
private fun best(entries: List<Pair<LocalDate, Double>>, lowerIsBetter: Boolean = false): Best? {
    if (entries.isEmpty()) return null
    val top = if (lowerIsBetter) entries.minOf { it.second } else entries.maxOf { it.second }
    val date = entries.filter { it.second == top }.minOf { it.first }
    return Best(top, date, entries.any { it.first.isBefore(date) })
}

/** All-time records, NEW first, then newest first, then by title.
 * NEW = reached within the last [NEW_RECORD_DAYS] days and it beat an earlier value. */
fun records(data: StatsData, today: LocalDate): List<Record> {
    val upper = Locale.ROOT
    val out = mutableListOf<Record>()
    fun add(title: String, value: String, b: Best, target: RecordTarget, slug: String) {
        out += Record(title, value, b.date, b.beatEarlier && b.date.isAfter(today.minusDays(NEW_RECORD_DAYS)), target, slug)
    }
    for ((slug, sets) in data.sets.groupBy { it.exerciseSlug }) {
        val title = sets.last().exerciseName.uppercase(upper)
        val weights = sets.mapNotNull { s -> s.weight?.takeIf { it > 0 }?.let { s.day to it } }
        val reps = sets.mapNotNull { s -> s.reps?.takeIf { it > 0 }?.let { s.day to it.toDouble() } }
        val byWeight = best(weights)
        if (byWeight != null) {
            add(title, "${plainNumber(byWeight.value)} KG", byWeight, RecordTarget.EXERCISE, slug)
        } else {
            best(reps)?.let { add(title, "${it.value.toInt()} REPS", it, RecordTarget.EXERCISE, slug) }
        }
    }
    for ((slug, entries) in data.activities.groupBy { it.slug }) {
        val name = entries.last().name.uppercase(upper)
        best(entries.mapNotNull { e -> e.minutes?.let { e.day to it.toDouble() } })?.let {
            add("$name · LONGEST SESSION", "${hoursText(it.value.toInt())} H", it, RecordTarget.ACTIVITY, slug)
        }
        best(entries.mapNotNull { e -> e.km?.let { e.day to it } })?.let {
            add("$name · LONGEST DISTANCE", "${kmText(it.value)} KM", it, RecordTarget.ACTIVITY, slug)
        }
        // Pace per session; below one km a GPS-less estimate is noise, not a record.
        val paced = entries.filter { it.minutes != null && it.km != null && it.km >= 1.0 }
        best(paced.map { it.day to it.minutes!! * 60 / it.km!! }, lowerIsBetter = true)?.let { b ->
            val e = paced.first { it.day == b.date && it.minutes!! * 60 / it.km!! == b.value }
            formatPace(e.minutes, e.km)?.let { add("$name · FASTEST PACE", it.uppercase(upper), b, RecordTarget.ACTIVITY, slug) }
        }
    }
    longestWeekStreak(data.trainingDays)?.let { (weeks, last) ->
        out += Record("LONGEST WEEK STREAK", if (weeks == 1) "1 WEEK" else "$weeks WEEKS", last, isNew = false, target = RecordTarget.NONE, slug = null)
    }
    return out.sortedWith(compareByDescending<Record> { it.isNew }.thenByDescending { it.date }.thenBy { it.title })
}

/** Longest run of consecutive ISO weeks with a training day, and the last training day in
 * it; the most recent run on a tie. Same week rule as currentWeekStreak. */
fun longestWeekStreak(days: Set<LocalDate>): Pair<Int, LocalDate>? {
    if (days.isEmpty()) return null
    val lastDayOfWeek = days.groupBy(::startOfWeek).mapValues { it.value.max() }.toSortedMap()
    var bestLen = 0
    var bestLast = lastDayOfWeek.values.first()
    var len = 0
    var prev: LocalDate? = null
    for ((monday, last) in lastDayOfWeek) {
        len = if (prev != null && prev.plusWeeks(1) == monday) len + 1 else 1
        if (len >= bestLen) {
            bestLen = len
            bestLast = last
        }
        prev = monday
    }
    return bestLen to bestLast
}
