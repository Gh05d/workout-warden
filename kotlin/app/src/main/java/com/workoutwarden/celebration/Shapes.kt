package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Data model + SVG-path builders for the celebration art, ported 1:1 from shapes.ts.
// Characters are plain data (layers of shapes, characters/*.kt); render/LayerRenderer.kt
// draws them. Nothing here touches Android, so it all runs in plain JUnit. Builders take
// Number so the character ports read like their TS originals (ellipse(120, 198, 44, 34)).

val INK = Color(0xFF111111)
val WHITE = Color(0xFFFFFFFF)

enum class Cap { ROUND, BUTT, SQUARE }

enum class Join { ROUND, MITER, BEVEL }

/** Marching dashes along the stroke: [speed] px per ms of clock. */
data class Dash(val on: Double, val off: Double, val speed: Double)

data class Shape(
    /** SVG path data. */
    val d: String,
    val fill: Color? = null,
    val stroke: Color? = null,
    /** Stroke width. */
    val sw: Double? = null,
    val cap: Cap? = null,
    val join: Join? = null,
    val opacity: Double? = null,
    val dash: Dash? = null,
    /** Stroke drawn only up to track(trimEnd, t) ∈ [0, 1] of its length. */
    val trimEnd: List<Seg>? = null,
    /** Skipped by the white sticker-outline pass. */
    val noOutline: Boolean = false,
)

/** Rotate (degrees) and scale about (ox, oy), then translate by (tx, ty). Defaults = TS `{}`. */
data class LayerState(
    val opacity: Double = 1.0,
    val tx: Double = 0.0,
    val ty: Double = 0.0,
    val rot: Double = 0.0,
    val sx: Double = 1.0,
    val sy: Double = 1.0,
    val ox: Double = 0.0,
    val oy: Double = 0.0,
)

/** (t, clock) → state; captures only numbers and plain data. */
typealias LayerAnim = (t: Double, clock: Double) -> LayerState

data class Layer(
    val shapes: List<Shape> = emptyList(),
    val children: List<Layer> = emptyList(),
    val anim: LayerAnim? = null,
    /** SVG path in the layer's own coordinates. */
    val clip: String? = null,
)

/** Where and when the katakana SFX slams in (240×240 character space). */
data class SfxSpec(val x: Double, val y: Double, val fill: Color, val t0: Double, val size: Double)

/** A crew member: background scenery ([back]), the sticker-outlined character ([body]),
 * overlays ([front]) — all in 240×240 space. */
data class CharacterDef(val bg: SceneBg, val back: List<Layer>, val body: List<Layer>, val front: List<Layer>, val sfx: SfxSpec)

/** JS `String(Math.round(x * 100) / 100)`: two decimals, no trailing zeros, never "-0".
 * Math.round(Double) rounds half up exactly like JS Math.round. */
internal fun n(x: Double): String {
    val r = Math.round(x * 100) / 100.0
    return if (r == Math.rint(r)) r.toLong().toString() else r.toString()
}

fun seg(t0: Number, t1: Number, from: Number, to: Number, ease: Ease = LINEAR): Seg =
    Seg(t0.toDouble(), t1.toDouble(), from.toDouble(), to.toDouble(), ease)

fun ellipse(cx: Number, cy: Number, rx: Number, ry: Number, rot: Number = 0): String {
    val x = cx.toDouble()
    val y = cy.toDouble()
    val a = rot.toDouble() * PI / 180
    val dx = rx.toDouble() * cos(a)
    val dy = rx.toDouble() * sin(a)
    val arc = "A${n(rx.toDouble())} ${n(ry.toDouble())} ${n(rot.toDouble())} 1 0"
    val p0 = "${n(x + dx)} ${n(y + dy)}"
    val p1 = "${n(x - dx)} ${n(y - dy)}"
    return "M$p0 $arc $p1 $arc $p0 Z"
}

fun circle(cx: Number, cy: Number, r: Number): String = ellipse(cx, cy, r, r)

fun rect(x: Number, y: Number, w: Number, h: Number, r: Number = 0): String {
    val x0 = x.toDouble()
    val y0 = y.toDouble()
    val ww = w.toDouble()
    val hh = h.toDouble()
    if (r.toDouble() <= 0) return "M${n(x0)} ${n(y0)}H${n(x0 + ww)}V${n(y0 + hh)}H${n(x0)}Z"
    val k = min(r.toDouble(), min(ww / 2, hh / 2))
    val a = "A${n(k)} ${n(k)} 0 0 1"
    return "M${n(x0 + k)} ${n(y0)}H${n(x0 + ww - k)}$a ${n(x0 + ww)} ${n(y0 + k)}" +
        "V${n(y0 + hh - k)}$a ${n(x0 + ww - k)} ${n(y0 + hh)}" +
        "H${n(x0 + k)}$a ${n(x0)} ${n(y0 + hh - k)}" +
        "V${n(y0 + k)}$a ${n(x0 + k)} ${n(y0)}Z"
}

fun polygon(pts: List<Pair<Number, Number>>): String =
    "M" + pts.joinToString("L") { (x, y) -> "${n(x.toDouble())} ${n(y.toDouble())}" } + "Z"

fun polygon(vararg pts: Pair<Number, Number>): String = polygon(pts.toList())

/** Halftone dot grid as one path; dots sit at (x0 + step/2 + k·step, …). */
fun dots(x0: Number, y0: Number, w: Number, h: Number, step: Number, r: Number): String {
    val sb = StringBuilder()
    val st = step.toDouble()
    var y = y0.toDouble() + st / 2
    while (y < y0.toDouble() + h.toDouble()) {
        var x = x0.toDouble() + st / 2
        while (x < x0.toDouble() + w.toDouble()) {
            sb.append(circle(x, y, r))
            x += st
        }
        y += st
    }
    return sb.toString()
}

private val STAR4 = listOf(0.0 to -10.0, 2.5 to -2.5, 10.0 to 0.0, 2.5 to 2.5, 0.0 to 10.0, -2.5 to 2.5, -10.0 to 0.0, -2.5 to -2.5)
private val STAR5 = listOf(
    0.0 to -10.0, 3.0 to -3.0, 10.0 to -3.0, 4.5 to 2.0, 6.5 to 9.5,
    0.0 to 5.2, -6.5 to 9.5, -4.5 to 2.0, -10.0 to -3.0, -3.0 to -3.0,
)

private fun placed(pts: List<Pair<Double, Double>>, x: Number, y: Number, sc: Number): String =
    polygon(pts.map { (px, py) -> (x.toDouble() + px * sc.toDouble()) to (y.toDouble() + py * sc.toDouble()) })

/** 4-point sparkle centred on (x, y). */
fun star4(x: Number, y: Number, sc: Number): String = placed(STAR4, x, y, sc)

/** 5-point star (star eyes) centred on (x, y). */
fun star5(x: Number, y: Number, sc: Number): String = placed(STAR5, x, y, sc)

/** Filled shape with the 4px ink outline of the sticker style. */
fun ink(d: String, fill: Color, sw: Number = 4): Shape = Shape(d, fill = fill, stroke = INK, sw = sw.toDouble(), join = Join.ROUND)

fun fill(d: String, color: Color, opacity: Number? = null): Shape = Shape(d, fill = color, opacity = opacity?.toDouble())

fun line(d: String, color: Color, sw: Number, cap: Cap = Cap.ROUND): Shape =
    Shape(d, stroke = color, sw = sw.toDouble(), cap = cap, join = Join.ROUND)

/** Horizontal centre for an SFX word of [width], kept [margin] inside the 240-wide
 * character canvas — the margin absorbs the ink stroke, the −8° tilt and the italic skew.
 * Words wider than the usable span are simply centred (Nami's サイコー!! at x=66 clipped). */
fun sfxCenter(x: Double, width: Double, span: Double = 240.0, margin: Double = 12.0): Double {
    if (width > span - 2 * margin) return span / 2
    return min(span - margin - width / 2, max(margin + width / 2, x))
}
