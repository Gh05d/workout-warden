package com.workoutwarden.ui.weeks

import com.workoutwarden.data.Week
import com.workoutwarden.domain.trainedAtLocalDay
import com.workoutwarden.ui.home.shortLocalDate
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class MonthSection(val title: String, val weeks: List<Week>)

/** Weeks.tsx monthKey: the month of the first trained session (local day), else of the
 * row's creation; legacy rows without any parseable date go to "UNDATED" instead of
 * crashing. Input order (newest first) is kept inside and across sections. */
fun groupWeeksByMonth(weeks: List<Week>, zone: ZoneId): List<MonthSection> {
    val map = LinkedHashMap<String, MutableList<Week>>()
    for (w in weeks) {
        val firstTrained = w.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.minOrNull()
        val day = firstTrained ?: w.createdAt?.let { trainedAtLocalDay(it, zone) }
        val key = day?.let {
            val d = LocalDate.parse(it)
            "${d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).uppercase(Locale.ROOT)} ${d.year}"
        } ?: "UNDATED"
        map.getOrPut(key) { mutableListOf() } += w
    }
    return map.map { (title, list) -> MonthSection(title, list) }
}

data class WeekCardModel(val dateRange: String, val done: Int, val total: Int, val fraction: Float)

/** WeekStrip.tsx header: trained range, else "created dd.MM". */
fun weekCardModel(week: Week, zone: ZoneId): WeekCardModel {
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    val range = if (days.isNotEmpty()) {
        "${dm(days.first())} – ${dm(days.last())}"
    } else {
        shortLocalDate(week.createdAt, zone)?.let { "created $it" } ?: ""
    }
    val total = week.sessions.size
    val done = week.sessions.count { it.finished }
    return WeekCardModel(range, done, total, if (total == 0) 0f else done.toFloat() / total)
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

/** The youngest open week is the "current" anchor (weeks arrive newest first). */
fun currentWeekId(weeks: List<Week>): Long? = weeks.firstOrNull { !it.finished }?.id
