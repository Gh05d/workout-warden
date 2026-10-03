package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.EASE_OUT
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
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
import com.workoutwarden.celebration.saw
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Capi the capybara (activity: altinha), ported 1:1 from characters/capi.ts.
// Phase 1: zen on the beach, humming (drawn eighth notes — the SFX font subset has no ♪),
// ball bouncing on his knee. Phase 2 big effect: rotating gold sunburst + sand burst; yuzu
// and ball fly off.

private val FUR = Color(0xFFA1734B)
private val SNOUT = Color(0xFFB88A5F)
private val DARK = Color(0xFF6D4C41)
private val NOSE = Color(0xFF3E2723)
private val SAND = Color(0xFFFFE082)
private val GOLD = Color(0xFFFFCA28)
private val LEAF = Color(0xFF66BB6A)

private fun rays(): List<Shape> {
    fun p(a: Double) = (120 + cos(a) * 260) to (120 + sin(a) * 260)
    return List(16) { i ->
        val a0 = i / 16.0 * PI * 2
        fill(polygon(listOf(120.0 to 120.0, p(a0), p(a0 + PI / 16))), GOLD)
    }
}

private fun sandPoints(): List<Pair<Double, Double>> = List(18) { i ->
    val a = PI + i / 17.0 * PI
    val r = if (i % 2 == 1) 50.0 else 84.0
    (120 + cos(a) * r * 1.5) to (236 + sin(a) * r)
}

private fun ball(x: Double, y: Double): List<Shape> = listOf(
    ink(circle(x, y, 17), WHITE, 3.5),
    fill("M$x ${y - 6}L${x + 6} ${y - 2}L${x + 3.6} ${y + 5.4}L${x - 3.6} ${y + 5.4}L${x - 6} ${y - 2}Z", INK),
    line(
        "M$x ${y - 6}L$x ${y - 16}M${x + 6} ${y - 2}L${x + 15} ${y - 6}M${x + 3.6} ${y + 5.4}L${x + 9} ${y + 13}" +
            "M${x - 3.6} ${y + 5.4}L${x - 9} ${y + 13}M${x - 6} ${y - 2}L${x - 15} ${y - 6}",
        INK,
        2.2,
        Cap.BUTT,
    ),
)

/** Eighth note that floats up and down (the prototype's ♪). */
private fun note(x: Double, y: Double, s: Double, offset: Double): Layer = Layer(
    anim = { _, c -> LayerState(ty = -10 * pingPong(c + offset, 4000.0)) },
    shapes = listOf(
        fill(ellipse(x, y, 5 * s, 3.6 * s, -20), INK),
        line("M${x + 4.5 * s} ${y}L${x + 4.5 * s} ${y - 16 * s}", INK, 2.2 * s, Cap.BUTT),
        line("M${x + 4.5 * s} ${y - 16 * s}q${6 * s} ${3 * s} ${5 * s} ${9 * s}", INK, 2.2 * s),
    ),
)

private const val FLIGHT_MS = 880.0

/** Yuzu / ball flight off-screen from P2. Must be over before DayShow.HOLD — the week
 * finale renders Capi frozen at HOLD (CharacterInvariantsTest). */
fun flyOff(ox: Double, oy: Double): LayerAnim = { t, _ ->
    if (t < DayShow.P2) {
        LayerState()
    } else {
        val p = min(1.0, (t - DayShow.P2) / FLIGHT_MS)
        LayerState(tx = 120 * p, ty = -170 * cubicBezier(EASE_OUT, p), rot = 520 * p, ox = ox, oy = oy, opacity = if (p >= 1) 0.0 else 1.0)
    }
}

val CAPI = CharacterDef(
    bg = SceneBg(Color(0xFFFFF59D), Color(0xFFF9A825)),
    back = listOf(
        phase2(listOf(Layer(anim = { _, c -> LayerState(rot = 360 * saw(c, 6000.0), ox = 120.0, oy = 120.0) }, shapes = rays()))),
        phase1(
            listOf(
                Layer(
                    shapes = listOf(
                        ink(circle(200, 40, 24), Color(0xFFFFB300)),
                        ink("M0 150 H240 V178 H0 Z", Color(0xFF4FC3F7)),
                        line("M150 160 q8 -5 16 0 M190 166 q8 -5 16 0 M16 162 q8 -5 16 0", WHITE, 3),
                        ink("M0 176 Q120 164 240 176 V240 H0 Z", SAND),
                        line("M-4 150 C 6 110 10 70 22 40", DARK, 10),
                        ink(
                            "M22 40 C 40 22 64 26 74 40 C 56 34 40 36 22 40 Z M22 40 C 30 18 18 4 0 2 C 12 14 16 26 22 40 Z " +
                                "M22 40 C 50 44 60 62 58 78 C 48 62 36 50 22 40 Z",
                            LEAF,
                            3,
                        ),
                    ),
                ),
                note(150.0, 34.0, 1.0, 0.0),
                note(170.0, 22.0, 0.8, 1600.0),
                Layer(
                    anim = { _, c ->
                        val p = pingPong(c, 1000.0)
                        LayerState(ty = 70 * p * p)
                    },
                    shapes = ball(216.0, 118.0),
                ),
            ),
        ),
    ),
    body = listOf(
        popAndShake(
            listOf(
                phase2(listOf(flick(listOf(ink(polygon(sandPoints()), SAND)), 120, 236))),
                Layer(shapes = listOf(ink(rect(64, 170, 112, 80, 34), FUR))),
                phase1(listOf(Layer(shapes = listOf(ink(ellipse(60, 204, 11, 20, 20), FUR), ink(ellipse(184, 214, 20, 11, -20), FUR))))),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(ellipse(42, 150, 10, 26, -35), FUR),
                                ink(ellipse(198, 150, 10, 26, 35), FUR),
                                ink(circle(30, 130, 11), SNOUT),
                                ink(circle(210, 130, 11), SNOUT),
                            ),
                        ),
                    ),
                ),
                Layer(
                    shapes = listOf(
                        ink(circle(64, 70, 13), FUR),
                        fill(circle(64, 70, 6), DARK),
                        ink(circle(176, 70, 13), FUR),
                        fill(circle(176, 70, 6), DARK),
                        ink(rect(46, 64, 148, 112, 52), FUR),
                        ink(ellipse(120, 150, 50, 26), SNOUT),
                        fill(ellipse(106, 142, 5, 3.5), NOSE),
                        fill(ellipse(134, 142, 5, 3.5), NOSE),
                        hatch(52, 166, 136),
                    ),
                ),
                Layer(
                    anim = flyOff(120.0, 52.0),
                    shapes = listOf(ink(circle(120, 52, 18), Color(0xFFFFA726)), ink("M120 35 q9 -11 18 -4 q-9 7 -18 4 Z", LEAF, 2)),
                ),
                phase1(
                    listOf(
                        Layer(
                            shapes = listOf(
                                line("M76 110 Q90 122 104 110", INK, 5),
                                line("M136 110 Q150 122 164 110", INK, 5),
                                line("M110 160 Q120 167 130 160", INK, 3.5),
                            ),
                        ),
                    ),
                ),
                phase2(
                    sparkleEyes(listOf(90, 150), 106, 21, 25) +
                        Layer(
                            shapes = listOf(
                                ink("M100 158 Q120 152 140 158 Q144 206 120 210 Q96 206 100 158 Z", MOUTH, 3.5),
                                fill("M106 192 Q120 180 134 192 Q130 207 120 207 Q110 207 106 192 Z", TONGUE),
                            ),
                        ),
                ),
            ),
        ),
    ),
    front = listOf(phase2(listOf(Layer(anim = flyOff(186.0, 150.0), shapes = ball(186.0, 150.0))))),
    sfx = SfxSpec(120.0, 40.0, Color(0xFFFF9800), DayShow.P2, 36.0),
)
