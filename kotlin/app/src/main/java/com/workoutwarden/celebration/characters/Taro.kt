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

// Taro the Shiba (training day), ported 1:1 from characters/taro.ts.
// Phase 2 big effect: twin tear fountains.

private val FUR = Color(0xFFF29A38)
private val CREAM = Color(0xFFFFF1DC)
private val EAR = Color(0xFFFFB4A2)
private val GOLD = Color(0xFFFFD54F)

val TARO = CharacterDef(
    bg = SceneBg(Color(0xFFFF9800), Color(0xFFE68A00)),
    back = listOf(
        phase1(listOf(sparkle(38, 60, 1.3, GOLD), sparkle(205, 110, 1, GOLD), sparkle(212, 40, 1.2, WHITE))),
    ),
    body = listOf(
        popAndShake(
            listOf(
                Layer(
                    shapes = listOf(
                        ink(circle(170, 200, 14), FUR),
                        fill(circle(170, 200, 6), CREAM),
                        ink(ellipse(120, 198, 44, 34), FUR),
                        fill(ellipse(120, 206, 24, 20), CREAM),
                    ),
                ),
                phase1(listOf(Layer(shapes = listOf(ink(ellipse(82, 200, 11, 9), CREAM), ink(ellipse(158, 200, 11, 9), CREAM))))),
                Layer(
                    shapes = listOf(
                        ink(polygon(60 to 88, 66 to 30, 104 to 62), FUR),
                        fill(polygon(68 to 74, 71 to 44, 92 to 62), EAR),
                        ink(polygon(180 to 88, 174 to 30, 136 to 62), FUR),
                        fill(polygon(172 to 74, 169 to 44, 148 to 62), EAR),
                        ink(ellipse(120, 112, 78, 62), FUR),
                        fill("M62 124 Q120 70 178 124 Q170 172 120 172 Q70 172 62 124 Z", CREAM),
                        fill(ellipse(94, 80, 7, 4.5), CREAM),
                        fill(ellipse(146, 80, 7, 4.5), CREAM),
                        hatch(60, 158, 146),
                        fill(ellipse(120, 128, 7, 5), INK),
                    ),
                ),
                phase1(
                    sparkleEyes(listOf(92, 148), 110, 17, 21) +
                        Layer(shapes = listOf(line("M106 137 Q113 146 120 137 Q127 146 134 137", INK, 3.5))),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                line("M78 100 L104 112 L78 124", INK, 6),
                                line("M162 100 L136 112 L162 124", INK, 6),
                                ink("M100 138 Q120 132 140 138 Q136 170 120 170 Q104 170 100 138 Z", MOUTH, 3.5),
                                fill("M108 162 Q120 153 132 162 Q126 169 120 169 Q114 169 108 162 Z", TONGUE),
                                ink(ellipse(62, 168, 11, 9), CREAM),
                                ink(ellipse(178, 168, 11, 9), CREAM),
                            ),
                        ),
                        tearFountains(listOf("M80 114 C 58 86, 28 98, 16 176", "M160 114 C 182 86, 212 98, 224 176")),
                        drip(fill(circle(16, 186, 5), TEAR_BLUE), 0),
                        drip(fill(circle(224, 186, 5), TEAR_BLUE), 250),
                    ),
                ),
            ),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
