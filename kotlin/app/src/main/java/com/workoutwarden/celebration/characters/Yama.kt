package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.Ease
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
import com.workoutwarden.celebration.rect
import com.workoutwarden.celebration.saw

// Yama the mountain goat (activity: climb), ported 1:1 from yama() in
// docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html (approved: chibi head
// on broad shoulders, hinted muscles). Phase 1: on the summit rock, hooves dipped in the chalk
// bag, tongue out in focus. Phase 2 big effect: double-biceps flex — a chalk cloud bursts over
// the summit, chalk flies off the hooves.

private val FUR = Color(0xFFFAFAFA)
private val SHADE = Color(0xFFECEFF1)
private val HORN = Color(0xFFA1887F)
private val HOOF = Color(0xFF5D4037)
private val ROCK = Color(0xFF90A4AE)
private val BAG = Color(0xFFEF5350)
private val PINK = Color(0xFFF8BBD0)
private val BLUSH = Color(0xFFF48FB1)
private val GOLD = Color(0xFFFFD54F)

/** CSS `ease-out` — the chalk specks' timing. */
private val CSS_EASE_OUT = Ease(0.0, 0.0, 0.58, 1.0)

/** CSS `.float` (2 s alternate, ease-in-out): a cloud bobbing 8 px. */
private fun float(offset: Double): LayerAnim = { _, c -> LayerState(ty = -8 * pingPong(c + offset, 4000.0)) }

/** CSS `.chalkL`/`.chalkR` (.7 s ease-out): a chalk speck flying up and out, fading. */
private fun chalk(dx: Double, offset: Double): LayerAnim = { _, c ->
    val e = cubicBezier(CSS_EASE_OUT, saw(c + offset, 700.0))
    LayerState(tx = dx * e, ty = -34 * e, opacity = 1 - e)
}

private val CHALK_PUFFS = listOf(
    Triple(50, 204, 24), Triple(84, 214, 22), Triple(156, 214, 22), Triple(190, 204, 24), Triple(120, 222, 18),
    Triple(30, 218, 16), Triple(210, 220, 16), Triple(68, 186, 16), Triple(172, 186, 16),
)
private val SPECKS = listOf(
    Triple(40, 172, -26.0), Triple(74, 152, -26.0), Triple(104, 166, -26.0),
    Triple(136, 166, 26.0), Triple(166, 152, 26.0), Triple(200, 172, 26.0),
)

private fun goat(): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(rect(96, 194, 20, 18, 7), FUR),
            ink(rect(124, 194, 20, 18, 7), FUR),
            ink(rect(94, 206, 24, 9, 3), HOOF),
            ink(rect(122, 206, 24, 9, 3), HOOF),
            ink("M74 138 Q120 126 166 138 Q180 148 172 166 Q158 192 146 200 L94 200 Q82 192 68 166 Q60 148 74 138 Z", FUR),
            ink(circle(72, 148, 13), FUR),
            ink(circle(168, 148, 13), FUR),
            line("M88 152 Q102 164 118 156 M122 156 Q138 164 152 152 M120 146 L120 168", INK, 3.5),
            line("M108 178 q5 3 10 0 M122 178 q5 3 10 0 M108 188 q5 3 10 0 M122 188 q5 3 10 0", INK, 3),
        ),
    ),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(68, 172, 13, 22, 12), FUR),
                    ink(ellipse(172, 172, 13, 22, -12), FUR),
                    line("M61 166 q7 -5 14 0 M165 166 q7 -5 14 0", INK, 3),
                    ink(ellipse(88, 190, 9, 17, -60), FUR),
                    ink(ellipse(152, 190, 9, 17, 60), FUR),
                    ink(rect(106, 182, 28, 20, 7), BAG),
                    ink(ellipse(120, 183, 11, 4), WHITE, 2.5),
                    ink(circle(106, 186, 6), HOOF, 3),
                    ink(circle(134, 186, 6), HOOF, 3),
                ),
            ),
        ),
    ),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(48, 140, 22, 13, -10), FUR),
                    ink(ellipse(192, 140, 22, 13, 10), FUR),
                    ink(ellipse(32, 114, 10, 19, 8), FUR),
                    ink(ellipse(208, 114, 10, 19, -8), FUR),
                    ink(circle(46, 131, 11), FUR),
                    ink(circle(194, 131, 11), FUR),
                    line("M37 133 q9 -7 18 0 M185 133 q9 -7 18 0", INK, 3),
                    ink(circle(32, 92, 9), HOOF),
                    ink(circle(208, 92, 9), HOOF),
                ),
            ),
            flick(listOf(ink(circle(26, 79, 7), WHITE, 3), ink(circle(214, 79, 7), WHITE, 3)), 120, 86),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(ellipse(76, 90, 17, 8, -20), FUR),
            fill(ellipse(76, 90, 10, 4, -20), PINK),
            ink(ellipse(164, 90, 17, 8, 20), FUR),
            fill(ellipse(164, 90, 10, 4, 20), PINK),
            ink("M104 68 Q86 40 102 26 Q98 46 114 64 Z", HORN, 3),
            ink("M136 68 Q154 40 138 26 Q142 46 126 64 Z", HORN, 3),
            ink(ellipse(120, 96, 38, 33), FUR),
            fill(ellipse(92, 108, 7, 4), BLUSH, 0.85),
            fill(ellipse(148, 108, 7, 4), BLUSH, 0.85),
            ink("M110 126 Q120 150 130 126 Q120 133 110 126 Z", WHITE, 3),
            ink(ellipse(120, 114, 19, 13), SHADE, 3),
            fill(ellipse(120, 108, 6, 4), Color(0xFF8D6E63)),
        ),
    ),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    fill(ellipse(104, 90, 5.5, 7.5), INK),
                    fill(circle(106.5, 87, 2), WHITE),
                    fill(ellipse(136, 90, 5.5, 7.5), INK),
                    fill(circle(138.5, 87, 2), WHITE),
                    line("M92 77 L113 83 M148 77 L127 83", INK, 4),
                    line("M112 119 Q120 123 128 119", INK, 3),
                    ink("M125 120 q7 6 2 12 q-7 -2 -2 -12 Z", TONGUE, 2.5),
                ),
            ),
        ),
    ),
    phase2(
        sparkleEyes(listOf(104, 136), 90, 11, 13) +
            Layer(
                shapes = listOf(
                    ink("M110 116 Q120 112 130 116 Q128 134 120 134 Q112 134 110 116 Z", MOUTH, 3),
                    fill("M113 128 Q120 122 127 128 Q124 133 120 133 Q116 133 113 128 Z", TONGUE),
                ),
            ),
    ),
)

val YAMA = CharacterDef(
    bg = SceneBg(Color(0xFFB2DFDB), Color(0xFF80CBC4)),
    back = listOf(
        Layer(
            shapes = listOf(
                ink("M0 176 L36 128 L64 156 L104 96 L144 150 L184 112 L240 168 V240 H0 Z", Color(0xFF9FD3CC)),
                ink("M92 112 L104 96 L116 112 L109 108 L103 114 L97 108 Z", WHITE, 3),
                ink("M176 122 L184 112 L194 124 L188 120 L182 126 Z", WHITE, 3),
            ),
        ),
        Layer(anim = float(0.0), shapes = listOf(ink("M18 62 q0 -14 14 -14 q4 -10 16 -8 q12 -4 16 8 q12 0 12 14 Z", WHITE, 3))),
        Layer(anim = float(1000.0), shapes = listOf(ink("M168 46 q0 -11 11 -11 q4 -8 13 -6 q10 -3 13 6 q10 0 10 11 Z", WHITE, 3))),
        Layer(
            shapes = listOf(
                ink("M24 240 L58 200 L86 208 L120 188 L154 206 L182 198 L216 240 Z", ROCK),
                line("M80 220 L92 236 M150 218 L160 234 M112 210 L118 222", Color(0xFF607D8B), 4),
            ),
        ),
        phase1(listOf(sparkle(30, 104, 1.1, GOLD), sparkle(214, 92, 1, WHITE))),
        phase2(
            listOf(
                burst(
                    listOf(flick(cloud(CHALK_PUFFS, WHITE) + line("M44 200 q8 -6 16 0 M176 200 q8 -6 16 0 M110 218 q8 -6 16 0", Color(0xFFCFD8DC), 3), 120, 240)),
                    120.0,
                    240.0,
                ),
            ) + SPECKS.mapIndexed { i, (x, y, dx) ->
                Layer(anim = chalk(dx, i * 110.0), shapes = listOf(Shape(circle(x, y, 3.5), fill = WHITE, stroke = INK, sw = 2.0)))
            },
        ),
    ),
    body = listOf(popAndShake(goat())),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
