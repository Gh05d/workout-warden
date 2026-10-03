package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.polygon
import com.workoutwarden.celebration.rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Mochi the hamster gym bro (training day), ported 1:1 from characters/mochi.ts.
// Phase 2 big effect: flame aura. Flexed arms are drawn after the belly so the body doesn't
// hide the biceps.

private val FUR = Color(0xFFE9A95B)
private val CREAM = Color(0xFFFFF6E8)
private val EAR = Color(0xFFFFB4A2)
private val RED = Color(0xFFE53935)
private val FLAME = Color(0xFFFF5722)
private val YELLOW = Color(0xFFFFEB3B)

private fun auraPoints(): List<Pair<Double, Double>> = List(26) { i ->
    val a = i / 26.0 * PI * 2 - PI / 2
    val up = max(0.0, -sin(a))
    val r = if (i % 2 == 1) 100.0 else 118 + up * 40
    (120 + cos(a) * r) to (150 + sin(a) * r * (if (i % 2 == 1) 1.0 else 1.05))
}

private const val FLAME_L =
    "M95 104 C 106 116 110 124 106 134 C 102 142 88 142 84 134 C 80 126 86 118 91 112 C 92 120 97 120 95 104 Z"
private const val FLAME_L_CORE =
    "M95 118 C 101 124 102 130 99 135 C 96 139 92 139 90 135 C 88 131 91 127 95 118 Z"
private const val FLAME_R =
    "M145 104 C 156 116 160 124 156 134 C 152 142 138 142 134 134 C 130 126 136 118 141 112 C 142 120 147 120 145 104 Z"
private const val FLAME_R_CORE =
    "M145 118 C 151 124 152 130 149 135 C 146 139 142 139 140 135 C 138 131 141 127 145 118 Z"

val MOCHI = CharacterDef(
    bg = SceneBg(Color(0xFFFF9800), Color(0xFFE68A00)),
    back = listOf(phase1(listOf(sparkle(30, 40, 1.2, Color(0xFFFFD54F)), sparkle(212, 176, 1, WHITE)))),
    body = listOf(
        popAndShake(
            listOf(
                phase2(listOf(flick(listOf(ink(polygon(auraPoints()), YELLOW)), 120, 250))),
                Layer(
                    shapes = listOf(
                        ink(circle(62, 76, 18), FUR),
                        fill(circle(62, 76, 9), EAR),
                        ink(circle(178, 76, 18), FUR),
                        fill(circle(178, 76, 9), EAR),
                        ink(ellipse(120, 142, 80, 78), FUR),
                        fill(ellipse(120, 168, 54, 50), CREAM),
                    ),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(ellipse(44, 150, 24, 17, -25), FUR),
                                ink(ellipse(30, 116, 12, 22, 10), FUR),
                                ink(circle(32, 92, 13), CREAM),
                                line("M40 144 q6 -8 14 -6", INK, 2.5),
                                ink(ellipse(196, 150, 24, 17, 25), FUR),
                                ink(ellipse(210, 116, 12, 22, -10), FUR),
                                ink(circle(208, 92, 13), CREAM),
                                line("M200 144 q-6 -8 -14 -6", INK, 2.5),
                            ),
                        ),
                    ),
                ),
                Layer(
                    shapes = listOf(
                        ink("M46 104 Q120 70 194 104 L192 120 Q120 88 48 120 Z", RED),
                        ink(polygon(190 to 108, 218 to 94, 212 to 116), RED, 3),
                        ink(polygon(190 to 114, 214 to 126, 200 to 134), RED, 3),
                        hatch(60, 158, 158),
                        ink(polygon(114 to 146, 126 to 146, 120 to 153), Color(0xFFFF8A9A), 2.5),
                    ),
                ),
                phase1(
                    sparkleEyes(listOf(95, 145), 132, 14, 17) +
                        Layer(
                            shapes = listOf(
                                line("M110 157 Q115 162 120 157 Q125 162 130 157", INK, 3),
                                ink(rect(114, 159, 6, 8), WHITE, 2),
                                ink(rect(120, 159, 6, 8), WHITE, 2),
                                ink(rect(72, 202, 96, 7), Color(0xFF555555), 2.5),
                                ink(rect(64, 190, 14, 30), Color(0xFF333333)),
                                ink(rect(162, 190, 14, 30), Color(0xFF333333)),
                                ink(ellipse(96, 205, 11, 9), CREAM),
                                ink(ellipse(144, 205, 11, 9), CREAM),
                            ),
                        ),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(FLAME_L, FLAME, 3),
                                fill(FLAME_L_CORE, YELLOW),
                                ink(FLAME_R, FLAME, 3),
                                fill(FLAME_R_CORE, YELLOW),
                                ink("M100 156 Q120 150 140 156 Q138 196 120 198 Q102 196 100 156 Z", MOUTH, 3.5),
                                ink(rect(113, 154, 7, 10), WHITE, 2),
                                ink(rect(120, 154, 7, 10), WHITE, 2),
                                line("M154 80 q6 6 0 12 M170 80 q-6 6 0 12 M156 78 q6 -6 12 0 M156 94 q6 6 12 0", RED, 3.5),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, YELLOW, DayShow.P2, 36.0),
)
