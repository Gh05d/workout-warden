package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.EASE_IN_OUT
import com.workoutwarden.celebration.EASE_OUT
import com.workoutwarden.celebration.FALL
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.OVERSHOOT_SOFT
import com.workoutwarden.celebration.RISE
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.cubicBezier
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.polygon
import com.workoutwarden.celebration.rect
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.shake
import com.workoutwarden.celebration.track
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Nami the otter (activity: surf), ported 1:1 from characters/nami.ts.
// NAMI: small rider on a Hokusai wave → backflip with board off the lip → landing splash →
// close-up inset panel with star eyes (the phase-2 big effect). The flip follows the motion
// rule: X linear, Y rise/fall, one continuous rotation curve.
// NAMI_CLOSE: close-up with splash crown, used only by the week finale and only rendered at
// DayShow.HOLD — phase-2 pose only.
// NAMI_SNOW: the same show recoloured for snowboarding (white slope, beanie) — see NamiLook.

private val FUR = Color(0xFF8D5B3E)
private val LIGHT = Color(0xFFE8CBA0)
private val SEA = Color(0xFF0277BD)
private val SEA_LIGHT = Color(0xFF4FC3F7)
private val BOARD = Color(0xFFFFEB3B)
private val STRIPE = Color(0xFFE53935)
private val NOSE = Color(0xFF3E2723)
private val EAR_INNER = Color(0xFFC48B6A)
private val BG = SceneBg(Color(0xFFB3E5FC), Color(0xFF81D4FA))

/** What tells the surf and the snow Nami apart: colours and the beanie. Shapes and
 * timings are shared, so the snow variant inherits the motion rules unchanged. */
private class NamiLook(
    val bg: SceneBg,
    val slope: Color,
    val accent: Color,
    val groundLine: Color,
    val board: Color,
    val stripe: Color,
    val beanie: Color?,
)

private val SURF_LOOK = NamiLook(BG, SEA, SEA_LIGHT, WHITE, BOARD, STRIPE, beanie = null)

/** Snowboard: white slope on the activity's indigo, icy accents, red beanie. */
private val SNOW_LOOK = NamiLook(
    bg = SceneBg(Color(0xFFC5CAE9), Color(0xFF9FA8DA)),
    slope = Color(0xFFF5F7FF),
    accent = Color(0xFF9FA8DA),
    groundLine = Color(0xFF9FA8DA),
    board = Color(0xFF303F9F),
    stripe = Color(0xFFFFEB3B),
    beanie = Color(0xFFE53935),
)

private const val WAVE =
    "M0 240 L0 70 C 20 30, 80 20, 115 50 C 118 54, 116 60, 110 60 C 92 56, 76 66, 78 86 C 80 104, 98 110, 108 104 " +
        "C 96 140, 96 180, 120 214 L240 214 L240 240 Z"
private const val TRAIL = "M128 150 C 110 40, 210 30, 196 196"

// Timings = prototype percentages of 3.2 s.
private val FX = listOf(seg(1216, 2016, 0, 66))
private val FY = listOf(seg(1216, 1600, 0, -90, RISE), seg(1600, 2016, -90, 30, FALL))
private val FR = listOf(seg(1216, 1984, 0, -360, EASE_IN_OUT))
private val SQX = listOf(seg(1984, 2080, 1, 1.18, EASE_OUT), seg(2080, 2304, 1.18, 1, OVERSHOOT))
private val SQY = listOf(seg(1984, 2080, 1, 0.8, EASE_OUT), seg(2080, 2304, 0.8, 1, OVERSHOOT))
private val TRAIL_END = listOf(seg(1248, 1920, 0, 1))
private val TRAIL_OPACITY = listOf(seg(1216, 1248, 0, 1), seg(1920, 2400, 1, 0))
private val LAUNCH_OPACITY = listOf(seg(1216, 1248, 0, 1), seg(1760, 1920, 1, 0))
private val LAND_SCALE = listOf(seg(1984, 2304, 0, 1, OVERSHOOT))
private const val INSET_T0 = 2048.0
private const val INSET_MS = 288.0

private fun foam(x: Number, y: Number, r: Number) = Shape(circle(x, y, r), fill = WHITE, stroke = INK, sw = 2.5)

private val fx: LayerAnim = { t, _ -> LayerState(tx = track(FX, t)) }
private val fy: LayerAnim = { t, _ -> LayerState(ty = track(FY, t)) }
private val fr: LayerAnim = { t, _ -> LayerState(rot = track(FR, t), ox = 128.0, oy = 146.0) }
private val squash: LayerAnim = { t, _ -> LayerState(sx = track(SQX, t), sy = track(SQY, t), ox = 128.0, oy = 182.0) }
private val carve: LayerAnim = { _, c ->
    val p = pingPong(c, 2200.0)
    LayerState(ty = -4 * p, rot = -3 + 7 * p, ox = 128.0, oy = 180.0)
}

/** Full-body rider in its own 240² space (board centre ≈ 146,204). */
private fun rider(look: NamiLook): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(ellipse(146, 204, 74, 12, -10), look.board),
            line("M86 212 L206 191", look.stripe, 4, Cap.BUTT),
            ink("M126 186 Q100 194 90 206 Q112 206 132 196 Z", FUR),
            ink(ellipse(138, 200, 10, 6), FUR),
            ink(ellipse(164, 196, 10, 6), FUR),
            ink(ellipse(150, 168, 30, 32), FUR),
            fill(ellipse(150, 174, 18, 21), LIGHT),
        ),
    ),
    phase1(listOf(Layer(shapes = listOf(ink(ellipse(112, 160, 18, 8, -20), FUR), ink(ellipse(188, 158, 18, 8, 20), FUR))))),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(114, 136, 8, 20, -35), FUR),
                    ink(ellipse(186, 136, 8, 20, 35), FUR),
                    ink(circle(104, 118, 8), LIGHT),
                    ink(circle(196, 118, 8), LIGHT),
                ),
            ),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(circle(116, 92, 10), FUR),
            ink(circle(184, 92, 10), FUR),
            ink(ellipse(150, 118, 42, 36), FUR),
            fill(ellipse(150, 130, 30, 21), LIGHT),
        ) + beanie(look, "M110 98 Q112 66 150 64 Q188 66 190 98 Z", circle(150, 62, 8)) + listOf(
            fill(rect(126, 90, 20, 9, 3), INK),
            fill(rect(154, 90, 20, 9, 3), INK),
            line("M146 94 L154 94", INK, 3, Cap.BUTT),
            fill(ellipse(150, 126, 7, 5), NOSE),
        ),
    ),
    phase1(sparkleEyes(listOf(136, 164), 114, 8, 10) + Layer(shapes = listOf(line("M142 134 Q146 139 150 134 Q154 139 158 134", INK, 3)))),
    phase2(
        listOf(
            starEye(136, 116, 1.2),
            starEye(164, 116, 1.2),
            Layer(shapes = listOf(ink("M138 134 Q150 130 162 134 Q160 154 150 154 Q140 154 138 134 Z", MOUTH, 3))),
        ),
    ),
)

/** Star-eyed close-up face (240² space) — inset panel and NAMI_CLOSE. */
private fun faceStar(look: NamiLook = SURF_LOOK): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(circle(58, 70, 16), FUR),
            fill(circle(58, 70, 7), EAR_INNER),
            ink(circle(182, 70, 16), FUR),
            fill(circle(182, 70, 7), EAR_INNER),
            ink(ellipse(120, 112, 74, 60), FUR),
            fill(ellipse(120, 134, 54, 34), LIGHT),
        ) + beanie(look, "M50 72 Q54 26 120 22 Q186 26 190 72 Z", circle(120, 18, 12)) + listOf(
            fill(rect(76, 62, 36, 15, 6), INK),
            fill(rect(128, 62, 36, 15, 6), INK),
            line("M112 68 L128 68", INK, 4, Cap.BUTT),
            line("M82 66 l8 0", look.accent, 3),
            line("M134 66 l8 0", look.accent, 3),
            hatch(58, 160, 148),
            fill(ellipse(120, 130, 11, 7.5), NOSE),
            fill(ellipse(116, 127, 3.5, 2), WHITE, 0.8),
            line("M74 140 L46 134 M74 146 L46 150 M166 140 L194 134 M166 146 L194 150", INK, 2.5),
        ),
    ),
    starEye(90, 112, 2.1),
    starEye(150, 112, 2.1),
    Layer(
        shapes = listOf(
            ink("M98 142 Q120 136 142 142 Q138 174 120 174 Q102 174 98 142 Z", MOUTH, 3.5),
            fill("M108 164 Q120 155 132 164 Q128 172 120 172 Q112 172 108 164 Z", TONGUE),
        ),
    ),
)

/** Beanie dome + pompom, drawn over the ears and under the goggles; nothing for surf. */
private fun beanie(look: NamiLook, dome: String, pompom: String): List<Shape> {
    val c = look.beanie ?: return emptyList()
    return listOf(ink(dome, c), ink(pompom, WHITE))
}

private fun panelFocusLines(): List<Shape> = List(36) { i ->
    val a = i / 36.0 * PI * 2
    val w = 0.03
    fun p(ang: Double, r: Double) = (50 + cos(ang) * r) to (46 + sin(ang) * r)
    fill(polygon(listOf(p(a - w, 90.0), p(a + w, 90.0), p(a, 30.0 + (i % 3) * 6))), INK)
}

/** Inset panel: 100×92, `translate(132 10) rotate(5 50 46)`, slams in after landing. */
private fun inset(look: NamiLook) = Layer(
    anim = { t, _ ->
        if (t < INSET_T0) {
            LayerState(opacity = 0.0)
        } else {
            val p = min(1.0, (t - INSET_T0) / INSET_MS)
            val e = cubicBezier(OVERSHOOT_SOFT, p)
            val s = 2.4 - 1.4 * e
            LayerState(opacity = min(1.0, p / 0.4), sx = s, sy = s, rot = -12 * (1 - e), ox = 182.0, oy = 56.0)
        }
    },
    children = listOf(
        Layer(
            anim = { _, _ -> LayerState(tx = 132.0, ty = 10.0, rot = 5.0, ox = 50.0, oy = 46.0) },
            children = listOf(
                Layer(
                    clip = rect(0, 0, 100, 92),
                    shapes = listOf(fill(rect(0, 0, 100, 92), WHITE)) + panelFocusLines(),
                    children = listOf(place(-3, -14, 0.44, faceStar(look))),
                ),
                Layer(shapes = listOf(Shape(rect(0, 0, 100, 92), stroke = INK, sw = 5.0, join = Join.MITER))),
            ),
        ),
    ),
)

private val BURST = listOf(Triple(-14, -10, 5), Triple(-4, -18, 6), Triple(8, -14, 4), Triple(14, -4, 5), Triple(-10, 4, 4))

private fun namiDef(look: NamiLook) = CharacterDef(
    bg = look.bg,
    back = listOf(
        Layer(
            shapes = listOf(
                ink(WAVE, look.slope),
                line("M14 80 C 30 50, 70 42, 100 54", look.accent, 5),
                line("M20 130 C 30 110, 50 104, 66 110", look.accent, 5),
                foam(112, 56, 6),
                foam(102, 46, 5),
                foam(90, 41, 4),
                line("M118 214 Q150 206 180 214 T240 212", look.groundLine, 5),
            ),
        ),
        Layer(
            anim = { t, _ -> LayerState(opacity = track(TRAIL_OPACITY, t)) },
            shapes = listOf(
                Shape(TRAIL, stroke = INK, sw = 12.0, cap = Cap.ROUND, trimEnd = TRAIL_END),
                Shape(TRAIL, stroke = WHITE, sw = 7.0, cap = Cap.ROUND, trimEnd = TRAIL_END),
            ),
        ),
        Layer(
            anim = { t, _ -> LayerState(opacity = track(LAUNCH_OPACITY, t)) },
            children = BURST.mapIndexed { i, (dx, dy, r) ->
                drip(Shape(circle(116 + dx, 104 + dy, r), fill = WHITE, stroke = INK, sw = 2.0), i * 70)
            },
        ),
        Layer(
            anim = { t, _ ->
                val s = track(LAND_SCALE, t)
                LayerState(opacity = if (t >= 1984) 1.0 else 0.0, sx = s, sy = s, ox = 192.0, oy = 214.0)
            },
            shapes = listOf(ink(polygon(170 to 214, 176 to 190, 184 to 206, 192 to 184, 200 to 206, 208 to 188, 214 to 214), WHITE, 3)),
        ),
    ),
    body = listOf(
        Layer(
            anim = fx,
            children = listOf(
                Layer(
                    anim = fy,
                    children = listOf(
                        Layer(
                            anim = fr,
                            children = listOf(
                                Layer(
                                    anim = squash,
                                    children = listOf(Layer(anim = carve, children = listOf(place(37.5, 49.5, 0.62, rider(look))))),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    ),
    front = listOf(inset(look)),
    sfx = SfxSpec(66.0, 40.0, WHITE, 1472.0, 36.0),
)

val NAMI = namiDef(SURF_LOOK)

/** Nami on snow (activity: snowboard): same ride, kicker instead of wave, beanie on. */
val NAMI_SNOW = namiDef(SNOW_LOOK)

private fun crownPoints(): List<Pair<Double, Double>> = List(30) { i ->
    val a = i / 30.0 * PI * 2
    val r = if (i % 2 == 1) 92.0 else 124.0 + (if (i % 4 == 0) 14 else 0)
    (120 + cos(a) * r) to (140 + sin(a) * r)
}

private val DROPS = listOf(Triple(30, 60, 7), Triple(206, 70, 6), Triple(22, 150, 5), Triple(218, 150, 7), Triple(60, 20, 5), Triple(184, 18, 5))

val NAMI_CLOSE = CharacterDef(
    bg = BG,
    back = listOf(
        flick(listOf(ink(polygon(crownPoints()), Color(0xFFE1F5FE))), 120, 260),
        Layer(shapes = listOf(fill(circle(120, 140, 84), SEA_LIGHT, 0.55))),
    ) +
        DROPS.mapIndexed { i, (x, y, r) -> drip(Shape(circle(x, y, r), fill = SEA_LIGHT, stroke = INK, sw = 2.5), i * 80) } +
        Layer(shapes = listOf(ink("M0 222 Q30 212 60 222 T120 222 T180 222 T240 222 V240 H0 Z", SEA))),
    body = listOf(
        Layer(
            anim = { t, c ->
                val o = shake(t, c, DayShow.P2, DayShow.SHAKE_END, 4.0)
                LayerState(tx = o.x, ty = -18 + o.y, rot = -5.0, ox = 120.0, oy = 230.0)
            },
            children = listOf(
                Layer(
                    shapes = listOf(
                        ink(ellipse(120, 230, 100, 13, -5), BOARD),
                        line("M26 236 L214 220", STRIPE, 4, Cap.BUTT),
                        ink(ellipse(120, 200, 42, 30), FUR),
                        fill(ellipse(120, 206, 24, 20), LIGHT),
                        ink(ellipse(60, 166, 9, 24, -40), FUR),
                        ink(ellipse(180, 166, 9, 24, 40), FUR),
                        ink(circle(44, 148, 11), LIGHT),
                        ink(circle(196, 148, 11), LIGHT),
                    ),
                ),
            ) + faceStar(),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
