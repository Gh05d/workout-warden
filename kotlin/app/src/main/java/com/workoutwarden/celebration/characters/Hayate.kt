package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.saw
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.track

// Hayate the roadrunner (activity: run), ported 1:1 from hayate() in
// docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html (approved v2, the
// cartoon classic). Phase 1: crouched at the start, back foot scuffing, determined look.
// Phase 2 big effect: shoots off — dust cloud bursts behind, speed lines, wheel legs, plume
// blown flat back, beak wide open.

private val BODY = Color(0xFF5E6AD2)
private val DARK = Color(0xFF3F4BB0)
private val PALE = Color(0xFFD9DBF7)
private val LEG = Color(0xFFFF8F00)
private val BEAK = Color(0xFFFFC107)
private val DUST = Color(0xFFEFEBE9)
private val PEACH = Color(0xFFFFE0B2)
private val SKY = Color(0xFF5EC8FF)
private val GOLD = Color(0xFFFFD54F)
private val YELLOW = Color(0xFFFFEB3B)

/** CSS `.zip` (.3 s linear): a speed line slides 50 px left, fading in over the first 30 %. */
private fun zip(offset: Double): LayerAnim = { _, c ->
    val p = saw(c + offset, 300.0)
    LayerState(tx = 20 - 50 * p, opacity = if (p < 0.3) p / 0.3 else (1 - p) / 0.7)
}

/** CSS `.gust` (.5 s linear): a sweat drop blown back, fading. */
private fun gust(offset: Double): LayerAnim = { _, c ->
    val p = saw(c + offset, 500.0)
    LayerState(tx = -34 * p, ty = 8 * p, opacity = 1 - p)
}

private val LEAN_X = listOf(seg(DayShow.P2, 1600, 0, 6, OVERSHOOT))
private val LEAN_Y = listOf(seg(DayShow.P2, 1600, 0, 4, OVERSHOOT))

/** CSS `.lean`: the whole bird lurches forward at P2 on one overshoot curve. */
private val lean: LayerAnim = { t, _ -> LayerState(tx = track(LEAN_X, t), ty = track(LEAN_Y, t)) }

/** CSS `.paw` (.45 s alternate): the back foot scuffing. */
private val paw: LayerAnim = { _, c -> LayerState(rot = 14 * pingPong(c, 900.0), ox = 104.0, oy = 182.0) }

/** CSS `.wheel` (.22 s linear, rotate −360°): the legs as a spinning wheel. */
private val wheel: LayerAnim = { _, c -> LayerState(rot = -360 * saw(c, 220.0), ox = 116.0, oy = 204.0) }

/** Static road marking (dash speed 0) and the streaming one: CSS `.road`, dash offset +28 per
 * 250 ms — the marking runs backwards (left), the negative speed of dashPhase. */
private val ROAD_STILL = Dash(16.0, 12.0, 0.0)
private val ROAD_STREAM = Dash(16.0, 12.0, -28.0 / 250)

private fun feather(cx: Number, cy: Number, rx: Number, ry: Number, rot: Number, color: Color): Shape =
    ink(ellipse(cx, cy, rx, ry, rot), color, 3)

private val DUST_PUFFS = listOf(Triple(66, 196, 28), Triple(36, 186, 20), Triple(98, 206, 20), Triple(42, 206, 22), Triple(14, 196, 16), Triple(72, 170, 16))
private val SPEED_LINES = listOf(Triple(52, 6, 64), Triple(78, 2, 50), Triple(104, 12, 60), Triple(130, 0, 44), Triple(156, 8, 56))

private fun bird(): List<Layer> = listOf(
    Layer(shapes = listOf(feather(48, 124, 36, 9, 32, DARK), feather(46, 136, 38, 9, 22, BODY), feather(52, 148, 34, 9, 12, DARK))),
    phase1(
        listOf(
            Layer(shapes = limb("M124 182 L132 202 L150 206", LEG)),
            Layer(anim = paw, shapes = limb("M104 182 L94 202 L76 204", LEG)),
            flick(listOf(ink(circle(74, 210, 6), DUST, 3), ink(circle(62, 205, 4.5), DUST, 3)), 69, 216),
        ),
    ),
    phase2(
        listOf(
            Layer(
                anim = wheel,
                shapes = listOf(
                    fill(circle(116, 204, 22), PEACH),
                    Shape(circle(116, 204, 22), stroke = INK, sw = 3.0, dash = Dash(6.0, 8.0, 0.0)),
                ) + limb("M98 198 Q116 178 134 198", LEG) + limb("M98 210 Q116 230 134 210", LEG),
            ),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(ellipse(110, 158, 42, 27, -18), BODY),
            fill(ellipse(124, 168, 24, 13, -18), PALE),
            ink("M86 150 Q108 132 136 146 Q118 166 92 164 Z", DARK, 3),
            ink("M126 150 Q146 134 154 112 L178 116 Q172 142 146 162 Z", BODY),
            fill("M142 152 Q158 136 163 118 L171 120 Q166 140 150 156 Z", PALE),
        ),
    ),
    phase1(listOf(Layer(shapes = listOf(feather(152, 72, 20, 7, 45, DARK), feather(160, 66, 22, 7, 62, BODY), feather(170, 68, 20, 7, 82, DARK))))),
    phase2(listOf(Layer(shapes = listOf(feather(146, 80, 22, 7, 15, DARK), feather(148, 72, 24, 7, 25, BODY), feather(154, 66, 22, 7, 38, DARK))))),
    Layer(shapes = listOf(ink(ellipse(172, 96, 25, 21), BODY), line("M162 108 l5 -7 M169 108 l5 -7", Color(0xFFE5533D), 2.5))),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    ink("M192 90 Q214 89 228 95 Q235 99 229 103 Q214 106 192 102 Z", BEAK, 3),
                    line("M196 97 Q212 98 226 100", INK, 2.5),
                    ink(ellipse(178, 90, 10, 11), WHITE, 3),
                    fill(circle(181, 91, 5.5), INK),
                    fill(circle(183.5, 88, 2), WHITE),
                    line("M164 76 L190 83", INK, 4.5),
                ),
            ),
        ),
    ),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    fill("M192 96 L214 100 L194 104 Z", MOUTH),
                    ink("M192 88 Q210 84 224 89 Q231 93 225 97 Q210 97 194 96 Z", BEAK, 3),
                    ink("M194 101 Q208 104 218 110 Q223 115 216 116 Q206 113 192 105 Z", BEAK, 3),
                    line("M198 102 L208 105", TONGUE, 3),
                ),
            ),
        ) + sparkleEyes(listOf(179), 90, 10, 12) +
            Layer(shapes = listOf(line("M164 74 L192 78", INK, 4.5))) +
            listOf(150 to 84, 144 to 98).mapIndexed { i, (x, y) ->
                Layer(anim = gust(i * 250.0), shapes = listOf(Shape(circle(x, y, 4), fill = SKY, stroke = INK, sw = 2.0)))
            },
    ),
)

val HAYATE = CharacterDef(
    bg = SceneBg(Color(0xFFDCEDC8), Color(0xFFC5E1A5)),
    back = listOf(
        Layer(
            shapes = listOf(
                ink("M0 214 L0 186 Q34 160 70 184 Q118 150 166 182 Q204 160 240 180 L240 214 Z", Color(0xFFAED581)),
                ink("M0 214 H240 V240 H0 Z", Color(0xFF78909C)),
            ),
        ),
        phase1(
            listOf(
                Layer(shapes = listOf(Shape("M0 228 H240", stroke = WHITE, sw = 4.0, dash = ROAD_STILL))),
                sparkle(40, 52, 1.2, GOLD),
                sparkle(212, 148, 1, WHITE),
            ),
        ),
        phase2(
            listOf(Layer(shapes = listOf(Shape("M0 228 H240", stroke = WHITE, sw = 4.0, dash = ROAD_STREAM)))) +
                SPEED_LINES.mapIndexed { i, (y, x, len) -> Layer(anim = zip(i * 70.0), shapes = listOf(line("M$x $y h$len", INK, 4))) } +
                burst(
                    listOf(flick(cloud(DUST_PUFFS, DUST) + line("M42 192 q8 -6 16 0 M70 206 q8 -6 16 0 M60 168 q6 -5 12 0", Color(0xFFBCAAA4), 3), 58, 228)),
                    58.0,
                    228.0,
                ),
        ),
    ),
    body = listOf(popAndShake(listOf(Layer(anim = lean, children = bird())))),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, YELLOW, DayShow.P2, 36.0),
)
