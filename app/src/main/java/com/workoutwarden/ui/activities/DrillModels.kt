package com.workoutwarden.ui.activities

import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.Drill
import com.workoutwarden.data.DrillSide
import com.workoutwarden.data.DrillUnit
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.parseWholeNumber
import java.util.Locale

// The practice log inside an altinha entry: what was drilled, on which side, for how long.

const val ALTINHA_SLUG = "altinha"

/** One editable row; [amount] is the typed text. */
data class DrillForm(
    val name: String = "",
    val side: DrillSide = DrillSide.BOTH,
    val unit: DrillUnit = DrillUnit.REPS,
    val amount: String = "",
) {
    private val parsed: Parsed<Int> get() = parseWholeNumber(amount)

    /** Garbage or 0 as the amount, or an amount without a name. An untouched row is fine. */
    val invalid: Boolean
        get() = when (val p = parsed) {
            is Parsed.Valid -> p.value == 0 || (p.value != null && name.isBlank())
            Parsed.Invalid -> true
        }

    /** Null for a row without a name: it is dropped on save. */
    fun toDrill(): Drill? = if (name.isBlank()) null else Drill(name.trim(), side, unit, (parsed as? Parsed.Valid)?.value)
}

fun Drill.toForm() = DrillForm(name, side, unit, amount?.toString().orEmpty())

data class Routine(val label: String, val drills: List<DrillForm>)

private fun songs(name: String, side: DrillSide, n: Int = 1) = DrillForm(name, side, DrillUnit.SONGS, n.toString())

/** Amount left open: 10 tries, the clean ones get typed in. */
private fun tries(name: String, side: DrillSide = DrillSide.BOTH) = DrillForm(name, side, DrillUnit.REPS)

/** Built on the 2026-12 video review (59 filmed tries of lift - set - hop the world): the
 * lift works, the ball is lost because the right foot sets it too low or too far out. So the
 * set gets its own drill before the combo, weak foot and single tricks come while legs and
 * head are fresh, free rounds last. Indoors everything stays low: no ball over the head. */
val ALTINHA_ROUTINES = listOf(
    Routine(
        "OUTDOOR",
        listOf(
            songs("Warm-up", DrillSide.BOTH),
            songs("Juggling & technique", DrillSide.RIGHT),
            tries("Set to hip height, catch", DrillSide.RIGHT),
            tries("Hop the world", DrillSide.LEFT),
            tries("Hop the world + 3 touches", DrillSide.LEFT),
            tries("Over the head"),
            songs("All tricks", DrillSide.LEFT),
            songs("All tricks", DrillSide.RIGHT),
        ),
    ),
    Routine(
        "INDOOR SOFTBALL",
        listOf(
            songs("Warm-up", DrillSide.BOTH),
            songs("Juggling & technique", DrillSide.RIGHT),
            songs("Alternating feet", DrillSide.BOTH),
            tries("Set to hip height, catch", DrillSide.RIGHT),
            tries("Hop the world", DrillSide.LEFT),
            tries("Foot stall", DrillSide.RIGHT),
            tries("Thigh stall"),
            tries("Chest stall"),
        ),
    ),
)

/** The practice log of the newest entry that has one. [sessions] come newest first. */
fun lastDrills(sessions: List<ActivitySession>, editingId: Long?): List<DrillForm> =
    sessions.firstOrNull { it.id != editingId && it.drills.isNotEmpty() }?.drills?.map(Drill::toForm).orEmpty()

/** Names to tap: own ones by recency, then the routines'. */
fun drillSuggestions(sessions: List<ActivitySession>): List<String> =
    (sessions.flatMap { s -> s.drills.map { it.name } } + ALTINHA_ROUTINES.flatMap { r -> r.drills.map { it.name } })
        .distinctBy { it.lowercase(Locale.ROOT) }

fun sideLabel(side: DrillSide): String = when (side) {
    DrillSide.BOTH -> "L+R"
    DrillSide.LEFT -> "L"
    DrillSide.RIGHT -> "R"
}

fun unitLabel(unit: DrillUnit): String = when (unit) {
    DrillUnit.SONGS -> "SONGS"
    DrillUnit.MINUTES -> "MIN"
    DrillUnit.REPS -> "REPS"
}

/** "All tricks L 1 song · Chest stall 10 reps" — both sides is the unmarked case. */
fun drillSummary(drills: List<Drill>): String = drills.joinToString(" · ") { d ->
    listOfNotNull(
        d.name,
        sideLabel(d.side).takeIf { d.side != DrillSide.BOTH },
        d.amount?.let { n ->
            when (d.unit) {
                DrillUnit.SONGS -> if (n == 1) "1 song" else "$n songs"
                DrillUnit.MINUTES -> "$n min"
                DrillUnit.REPS -> if (n == 1) "1 rep" else "$n reps"
            }
        },
    ).joinToString(" ")
}
