package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.OVERSHOOT_SOFT
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.ph1
import com.workoutwarden.celebration.ph2
import com.workoutwarden.celebration.popScale
import com.workoutwarden.celebration.popSquash
import com.workoutwarden.celebration.saw
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.shake
import com.workoutwarden.celebration.star4
import com.workoutwarden.celebration.star5
import com.workoutwarden.celebration.track

// Art helpers shared by the crew, ported 1:1 from characters/common.ts. Plain data; every
// anim captures only numbers.

val TEAR_BLUE = Color(0xFF5EC8FF)
val MOUTH = Color(0xFF6B1B1B)
val TONGUE = Color(0xFFFF7A7A)
val STAR_GOLD = Color(0xFFFFD54F)
private val TEAR_POOL = Color(0xFF7FD3FF)
private val STAR_YELLOW = Color(0xFFFFEB3B)
private val HATCH_RED = Color(0xFFE5533D)

fun phase1(children: List<Layer>): Layer = Layer(children = children, anim = { t, _ -> LayerState(opacity = ph1(t)) })

fun phase2(children: List<Layer>): Layer = Layer(children = children, anim = { t, _ -> LayerState(opacity = ph2(t)) })

/** Pop-in with squash & stretch around (ox, oy), then manga shake in phase 2. */
fun popAndShake(children: List<Layer>, ox: Double = 120.0, oy: Double = 230.0): Layer = Layer(
    anim = { t, _ ->
        val s = popScale(t)
        val q = popSquash(t)
        LayerState(sx = s * (1 + q), sy = s * (1 - q), ox = ox, oy = oy)
    },
    children = listOf(
        Layer(
            anim = { t, c ->
                val o = shake(t, c, DayShow.P2, DayShow.SHAKE_END, 4.0)
                LayerState(tx = o.x, ty = o.y)
            },
            children = children,
        ),
    ),
)

/** Static SVG `translate(tx ty) scale(s)`. */
fun place(tx: Number, ty: Number, s: Number, children: List<Layer>): Layer {
    val x = tx.toDouble()
    val y = ty.toDouble()
    val k = s.toDouble()
    return Layer(children = children, anim = { _, _ -> LayerState(tx = x, ty = y, sx = k, sy = k) })
}

/** Big glossy anime eyes with a tear pool and two highlights; they wobble. */
fun sparkleEyes(xs: List<Number>, y: Number, rx: Number, ry: Number): List<Layer> {
    val yy = y.toDouble()
    val rxx = rx.toDouble()
    val ryy = ry.toDouble()
    return xs.map { xn ->
        val cx = xn.toDouble()
        Layer(
            anim = { _, c ->
                val p = pingPong(c, 700.0)
                LayerState(sx = 1 + 0.06 * p, sy = 1 - 0.04 * p, ox = cx, oy = yy)
            },
            shapes = listOf(
                fill(ellipse(cx, yy, rxx, ryy), INK),
                fill(ellipse(cx, yy + ryy * 0.6, rxx * 0.7, ryy * 0.28), TEAR_POOL, 0.9),
                fill(circle(cx + rxx * 0.35, yy - ryy * 0.42, rxx * 0.38), WHITE),
                fill(circle(cx - rxx * 0.35, yy + ryy * 0.33, rxx * 0.18), WHITE),
            ),
        )
    }
}

private fun twinkle(x: Number, y: Number): LayerAnim {
    val ox = x.toDouble()
    val oy = y.toDouble()
    return { _, c ->
        val p = pingPong(c, 1400.0)
        val s = 0.4 + 0.7 * p
        LayerState(sx = s, sy = s, rot = 25 * p, ox = ox, oy = oy)
    }
}

/** 4-point sparkle that pulses and turns. */
fun sparkle(x: Number, y: Number, sc: Number, color: Color): Layer = Layer(
    anim = twinkle(x, y),
    shapes = listOf(Shape(star4(x, y, sc), fill = color, stroke = INK, sw = 2 * sc.toDouble(), join = Join.ROUND)),
)

/** Yellow 5-point star eye that pulses and turns. */
fun starEye(x: Number, y: Number, sc: Number): Layer = Layer(
    anim = twinkle(x, y),
    shapes = listOf(Shape(star5(x, y, sc), fill = STAR_YELLOW, stroke = INK, sw = 3.0, join = Join.ROUND)),
)

/** Manga blush: three diagonal strokes under each eye. */
fun hatch(lx: Number, rx: Number, y: Number): Shape {
    val l = lx.toDouble()
    val r = rx.toDouble()
    val yy = y.toDouble()
    return line(listOf(l, l + 8, l + 16, r, r + 8, r + 16).joinToString("") { "M$it ${yy}l6 -8" }, HATCH_RED, 2.5)
}

/** Falling droplet: drops 40px and fades over [period], offset by [delay]. */
fun drip(shape: Shape, delay: Number, period: Number = 500): Layer {
    val dl = delay.toDouble()
    val pe = period.toDouble()
    return Layer(
        shapes = listOf(shape),
        anim = { _, c ->
            val p = saw(c - dl, pe)
            LayerState(ty = 40 * p, opacity = 1 - p)
        },
    )
}

/** Flame / splash flicker anchored at (ox, oy). */
fun flick(shapes: List<Shape>, ox: Number, oy: Number): Layer {
    val x = ox.toDouble()
    val y = oy.toDouble()
    return Layer(
        shapes = shapes,
        anim = { _, c ->
            val p = pingPong(c, 280.0)
            LayerState(sx = 1 + 0.04 * p, sy = 1 + 0.09 * p, ox = x, oy = y)
        },
    )
}

/** Taro's tear fountains: ink rim, blue stream, marching white highlight. */
fun tearFountains(paths: List<String>): Layer = Layer(
    shapes = paths.flatMap { d ->
        listOf(
            line(d, INK, 19),
            line(d, TEAR_BLUE, 12),
            Shape(d, stroke = WHITE, sw = 4.0, cap = Cap.ROUND, dash = Dash(10.0, 14.0, 48.0 / 350), noOutline = true),
        )
    },
)

/** Overlapping puffs with one outer outline (crew 2's dust and chalk clouds): the ink circles
 * first, then the same circles filled on top hide the inner outlines. */
fun cloud(puffs: List<Triple<Number, Number, Number>>, color: Color): List<Shape> =
    puffs.map { (x, y, r) -> ink(circle(x, y, r), color) } +
        puffs.map { (x, y, r) -> fill(circle(x, y, r.toDouble() - 2), color) }

/** A leg as an ink rim under a coloured stroke (crew 2, like Taro's tear fountains). */
fun limb(d: String, color: Color): List<Shape> = listOf(line(d, INK, 11), line(d, color, 5))

private val BURST = listOf(seg(DayShow.P2, 1600, 0, 1, OVERSHOOT_SOFT))

/** Crew 2's phase-2 big effect: grows from nothing at P2 to full size on one soft overshoot
 * curve (opacity rides the same curve, clamped), anchored at (ox, oy) — the effect's bottom
 * centre (CSS `.burst`, transform-origin center bottom). */
fun burst(children: List<Layer>, ox: Number, oy: Number): Layer {
    val x = ox.toDouble()
    val y = oy.toDouble()
    return Layer(
        children = children,
        anim = { t, _ ->
            val s = track(BURST, t)
            LayerState(opacity = s.coerceIn(0.0, 1.0), sx = s, sy = s, ox = x, oy = y)
        },
    )
}
