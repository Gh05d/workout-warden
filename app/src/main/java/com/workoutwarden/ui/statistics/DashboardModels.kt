package com.workoutwarden.ui.statistics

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

/** TRAINING DAYS (absolute change), HOURS, KCAL, MOVED (percent change) — in this order. */
fun tiles(current: Totals, previous: Totals?): List<Tile> {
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
