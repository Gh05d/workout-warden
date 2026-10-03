package com.workoutwarden.celebration

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Timing for the celebrations (docs/superpowers/specs/2026-09-25-celebrations-design.md),
// ported 1:1 from timeline.ts. Times in ms (Double, like the frame clock).
// Motion rule from the design review: one easing curve per motion axis, never a stop
// at an intermediate keyframe — per-segment easing made the first prototype choppy.

/** CSS cubic-bezier(x1, y1, x2, y2). */
data class Ease(val x1: Double, val y1: Double, val x2: Double, val y2: Double)

val LINEAR = Ease(0.0, 0.0, 1.0, 1.0)
val EASE_OUT = Ease(0.2, 0.8, 0.4, 1.0)

/** The CSS keyword `ease-out` — not [EASE_OUT], which is the RN crew's own, steeper curve. */
val CSS_EASE_OUT = Ease(0.0, 0.0, 0.58, 1.0)
val EASE_IN_OUT = Ease(0.4, 0.0, 0.45, 1.0)

/** Ballistic rise: decelerates upwards. */
val RISE = Ease(0.25, 0.6, 0.45, 1.0)

/** Ballistic fall: accelerates downwards. */
val FALL = Ease(0.55, 0.0, 0.75, 0.4)
val OVERSHOOT = Ease(0.34, 1.5, 0.64, 1.0)
val OVERSHOOT_SOFT = Ease(0.34, 1.4, 0.64, 1.0)
val OVERSHOOT_PANEL = Ease(0.34, 1.45, 0.64, 1.0)

/** One eased segment of a keyframe track. */
data class Seg(val t0: Double, val t1: Double, val from: Double, val to: Double, val ease: Ease = LINEAR)

/** Day / activity celebration timings (fractions of the approved 3.2 s prototype). */
object DayShow {
    const val DURATION = 3200.0

    /** Switch to phase 2 (38 %). */
    const val P2 = 1216.0
    const val SHAKE_END = 2752.0
    const val FADE_START = 2950.0

    /** The pose that stands for the whole celebration: phase 2, every slam settled,
     * every one-shot flight finished. Reduced motion shows it; the week finale
     * freezes its panels on it. */
    const val HOLD = 2200.0
}

object WeekShow {
    const val PANEL_T0 = 350.0
    const val PANEL_STEP = 350.0
    const val PANEL_MS = 420.0
    const val DIM_T0 = 2150.0
    const val BANNER_T0 = 2200.0
    const val BANNER_MS = 500.0
    const val THUD_T0 = 2300.0
    const val THUD_MS = 350.0
    const val CONFETTI_T0 = 2250.0
    const val STATS_T0 = 3000.0

    /** Show over: everything settled, stats visible, a tap closes. */
    const val END = 3500.0

    /** Length of the week clock run — loops (tears, confetti) keep going after END. */
    const val RUN = 600000.0
}

private fun bez(a: Double, b: Double, s: Double): Double {
    val u = 1 - s
    return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s
}

private fun bezSlope(a: Double, b: Double, s: Double): Double {
    val u = 1 - s
    return 3 * u * u * a + 6 * u * s * (b - a) + 3 * s * s * (1 - b)
}

/** CSS cubic-bezier evaluated at progress p ∈ [0, 1] (Newton, bisection fallback). */
fun cubicBezier(e: Ease, p: Double): Double {
    if (p <= 0) return 0.0
    if (p >= 1) return 1.0
    var s = p
    for (i in 0 until 8) {
        val dx = bez(e.x1, e.x2, s) - p
        if (abs(dx) < 1e-6) break
        val slope = bezSlope(e.x1, e.x2, s)
        if (abs(slope) < 1e-6) break
        s -= dx / slope
    }
    if (s < 0 || s > 1 || abs(bez(e.x1, e.x2, s) - p) > 1e-4) {
        var lo = 0.0
        var hi = 1.0
        repeat(40) {
            s = (lo + hi) / 2
            if (bez(e.x1, e.x2, s) < p) lo = s else hi = s
        }
    }
    return bez(e.y1, e.y2, s)
}

/** Value of a piecewise track at t. Before the first segment → its `from`; in gaps
 * and after the end → the previous segment's `to`. t1 <= t0 is a step. */
fun track(segs: List<Seg>, t: Double): Double {
    if (segs.isEmpty()) return 0.0
    if (t < segs[0].t0) return segs[0].from
    var v = segs[0].from
    for (s in segs) {
        if (t < s.t0) return v
        if (t >= s.t1) {
            v = s.to
            continue
        }
        val p = (t - s.t0) / (s.t1 - s.t0)
        return s.from + (s.to - s.from) * cubicBezier(s.ease, p)
    }
    return v
}

fun ph1(t: Double): Double = if (t < DayShow.P2) 1.0 else 0.0

fun ph2(t: Double): Double = if (t < DayShow.P2) 0.0 else 1.0

private const val POP_MS = 450.0

/** Character pop-in: 0 → 1 on one overshoot curve. */
fun popScale(t: Double): Double = cubicBezier(OVERSHOOT, min(1.0, max(0.0, t / POP_MS)))

/** Squash & stretch riding on the pop (0 at both ends). */
fun popSquash(t: Double): Double = 0.12 * sin(PI * min(1.0, max(0.0, t / POP_MS)))

fun dayFade(t: Double): Double =
    if (t < DayShow.FADE_START) 1.0 else max(0.0, 1 - (t - DayShow.FADE_START) / (DayShow.DURATION - DayShow.FADE_START))

data class SlamState(val opacity: Double, val scale: Double)

/** Text / banner slam: from [fromScale] down to 1 on one overshoot curve. */
fun slam(t: Double, t0: Double, ms: Double, fromScale: Double): SlamState {
    if (t < t0) return SlamState(0.0, fromScale)
    val p = min(1.0, (t - t0) / ms)
    // Exact settled value: 2.8 + (1 - 2.8) is 1.0000000000000002 in floats.
    if (p >= 1) return SlamState(1.0, 1.0)
    return SlamState(min(1.0, p / 0.4), fromScale + (1 - fromScale) * cubicBezier(OVERSHOOT, p))
}

data class PanelSlam(val opacity: Double, val scale: Double, val rot: Double)

/** Week-finale panel slam: from 1.7× and tilted [rotDeg] to 1× and straight. */
fun slamPanel(t: Double, t0: Double, rotDeg: Double): PanelSlam {
    if (t < t0) return PanelSlam(0.0, 1.7, rotDeg)
    val p = min(1.0, (t - t0) / WeekShow.PANEL_MS)
    val e = cubicBezier(OVERSHOOT_PANEL, p)
    return PanelSlam(min(1.0, p / 0.4), 1.7 - 0.7 * e, rotDeg * (1 - e))
}

data class Vec2(val x: Double, val y: Double)

private val ZERO = Vec2(0.0, 0.0)

/** Manga shake (px): deterministic pseudo-noise, zero outside [t0, t1). */
fun shake(t: Double, clock: Double, t0: Double, t1: Double, amp: Double): Vec2 {
    if (t < t0 || t >= t1) return ZERO
    return Vec2(amp * sin(clock * 0.19) * cos(clock * 0.071), amp * 0.75 * sin(clock * 0.23 + 1.3))
}

/** Decaying page shake when the week banner lands. */
fun thud(t: Double): Vec2 {
    if (t <= WeekShow.THUD_T0 || t >= WeekShow.THUD_T0 + WeekShow.THUD_MS) return ZERO
    val p = (t - WeekShow.THUD_T0) / WeekShow.THUD_MS
    val d = 1 - p
    return Vec2(6 * d * sin(p * PI * 5), 4 * d * sin(p * PI * 7))
}

/** 0 → 1 → 0 over [period] ms, smooth (CSS `alternate` look). */
fun pingPong(clock: Double, period: Double): Double = 0.5 - 0.5 * cos(2 * PI * clock / period)

/** 0 → 1 sawtooth over [period] ms; negative clocks wrap correctly. */
fun saw(clock: Double, period: Double): Double = ((clock % period) + period) % period / period

enum class ShowKind { DAY, WEEK }

/** Reduced motion pins the pose that stands for the whole celebration. */
fun effectiveT(kind: ShowKind, reduced: Boolean, t: Double): Double =
    if (!reduced) t else if (kind == ShowKind.DAY) DayShow.HOLD else WeekShow.END
