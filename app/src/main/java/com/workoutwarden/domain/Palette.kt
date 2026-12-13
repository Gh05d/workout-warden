package com.workoutwarden.domain

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/** One colour identity: light [bg] for fills, vivid [fg] (600–800 range) for rails,
 * bars and marks — Material-900 fgs read as near-black at small sizes. */
data class Palette(val bg: Color, val fg: Color)

private fun rgb(hex: Long) = Color(0xFF000000 or hex)

// Concept: warm tones for plans (gym — the app's orange accent family), cool
// water/nature tones for activities, so the two never look alike in the heatmap
// or the legends. Ported from planColor.ts.
val PLAN_PALETTE: List<Palette> = listOf(
    Palette(rgb(0xFFE0B2), rgb(0xEF6C00)), // orange — matches the app accent
    Palette(rgb(0xFFCDD2), rgb(0xD32F2F)), // red
    Palette(rgb(0xE1BEE7), rgb(0x8E24AA)), // violet
    Palette(rgb(0xF8BBD0), rgb(0xC2185B)), // magenta
    Palette(rgb(0xD7CCC8), rgb(0x6D4C41)), // bronze
    Palette(rgb(0xCFD8DC), rgb(0x546E7A)), // slate
)

fun planColor(planId: Long): Palette = PLAN_PALETTE[(abs(planId - 1) % PLAN_PALETTE.size).toInt()]

/** Activity identities, keyed by **slug** — never by id: ids have gaps on real
 * devices (every catalogue upsert burns an AUTOINCREMENT value; run/climb landed
 * on 181/182 on the Pixel). Surfing ocean blue and altinha all-yellow are user-
 * chosen identities; run/climb per the rewrite spec. PaletteTest pins the ΔE
 * distances between all of them and the plan palette. */
val ACTIVITY_PALETTE: Map<String, Palette> = linkedMapOf(
    "surf" to Palette(rgb(0xB3E5FC), rgb(0x0277BD)), // ocean blue
    "altinha" to Palette(rgb(0xFFF59D), rgb(0xF9A825)), // sun gold on yellow
    "run" to Palette(rgb(0xDCEDC8), rgb(0x689F38)), // light green
    "climb" to Palette(rgb(0xB2DFDB), rgb(0x00897B)), // teal
    "snowboard" to Palette(rgb(0xC5CAE9), rgb(0x303F9F)), // deep indigo
)

/** For a slug without an identity yet (a new activity before it gets one).
 * Stable per slug via String.hashCode (fixed by the JVM spec). */
val ACTIVITY_FALLBACK: List<Palette> = listOf(
    Palette(rgb(0xB2EBF2), rgb(0x0097A7)), // cyan
    Palette(rgb(0xC5CAE9), rgb(0x3949AB)), // indigo
)

fun activityColor(slug: String?): Palette =
    ACTIVITY_PALETTE[slug] ?: ACTIVITY_FALLBACK[Math.floorMod((slug ?: "").hashCode(), ACTIVITY_FALLBACK.size)]

/** Colour stops for equal-width, hard-edged bands: every colour twice, at the start
 * and the end of its slice — the repeated offset is what makes the edge hard
 * instead of a blur. Null below two colours: one source is a plain fill, cheaper
 * than a gradient.
 *
 * Bands replaced averaging in the RN app: warm plan + cool activity averaged to an
 * olive-brown belonging to neither — in any colour space, and a duration/kcal
 * weighting only moves the mud. Never reintroduce a blend. */
fun diagonalBandStops(colors: List<Color>): List<Pair<Float, Color>>? {
    if (colors.size < 2) return null
    val n = colors.size
    return colors.flatMapIndexed { i, c -> listOf(i.toFloat() / n to c, (i + 1).toFloat() / n to c) }
}
