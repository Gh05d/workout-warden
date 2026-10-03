package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.sfxCenter
import com.workoutwarden.celebration.slam

// Katakana SFX ("ヤッタ!!", render/SfxText.tsx): ink stroke under a coloured fill, −8° tilt,
// skewed for the italic look (Dela Gothic One has no italic), slams in from 2.8× at spec.t0.
// The font is the subset in res/font: scenes.SFX_GLYPHS + ASCII. Android falls back for a
// missing glyph (no tofu as with Skia), but a new word still needs its glyphs added to
// SFX_GLYPHS and the font re-subset so every word looks the same.

val SFX_FONT = FontFamily(Font(R.font.dela_gothic_one_celebration))
const val BANNER_SIZE = 52f
const val BANNER_SUB_SIZE = 15f
const val ITALIC_SKEW = -0.18f
private const val SLAM_MS = 256.0
private const val TILT = -8f

/** Text in art units: measured without density or font scale, so 36 = 36 units of the 240² canvas. */
private val ART_DENSITY = Density(1f, 1f)

fun measureSfx(measurer: TextMeasurer, text: String, size: Float): TextLayoutResult =
    measurer.measure(text, TextStyle(fontFamily = SFX_FONT, fontSize = size.sp), density = ART_DENSITY)

/** Skia skewX(k): x' = x + k·y. */
fun skewX(k: Float): Matrix = Matrix().apply { values[Matrix.SkewX] = k }

fun DrawScope.drawSfx(layout: TextLayoutResult, spec: SfxSpec, t: Double) {
    val s = slam(t, spec.t0, SLAM_MS, 2.8)
    if (s.opacity <= 0.0) return
    val width = layout.size.width.toDouble()
    // Long words would run off the canvas at the character's anchor.
    val x = sfxCenter(spec.x, width).toFloat()
    val cy = (spec.y - spec.size * 0.35).toFloat()
    val topLeft = Offset(x - width.toFloat() / 2, spec.y.toFloat() - layout.firstBaseline)
    withTransform({
        translate(x, cy)
        rotate(TILT, Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        transform(skewX(ITALIC_SKEW))
        translate(-x, -cy)
    }) {
        withAlpha(s.opacity) {
            drawText(layout, INK, topLeft, drawStyle = Stroke(width = 6f, join = StrokeJoin.Round))
            // Explicit Fill: drawText with drawStyle = null keeps the paragraph's previous
            // style, which would draw this pass as a second (coloured) outline.
            drawText(layout, spec.fill, topLeft, drawStyle = Fill)
        }
    }
}
