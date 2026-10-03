package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import com.workoutwarden.celebration.BANNER_BAR
import com.workoutwarden.celebration.CONFETTI
import com.workoutwarden.celebration.DIM
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.FLASH
import com.workoutwarden.celebration.FLASH2
import com.workoutwarden.celebration.PAGE_BG
import com.workoutwarden.celebration.PAGE_H
import com.workoutwarden.celebration.PAGE_W
import com.workoutwarden.celebration.PANELS
import com.workoutwarden.celebration.Panel
import com.workoutwarden.celebration.WeekShow
import com.workoutwarden.celebration.slam
import com.workoutwarden.celebration.slamPanel
import com.workoutwarden.celebration.thud
import com.workoutwarden.ui.theme.WardenColors

/** The finale page in 300×640 page units: flash → four slanted panels slam in (each
 * character frozen at DayShow.HOLD, its loops on the week clock) → dim + 週クリア!! banner +
 * page thud + confetti. [words] = one measured SFX per panel. */
fun DrawScope.drawFinalePage(t: Double, words: List<TextLayoutResult>, banner: TextLayoutResult, sub: TextLayoutResult) {
    // RN's Skia canvas clipped to the page: the banner bar is wider than it, confetti falls past it.
    clipRect(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat()) { drawPage(t, words, banner, sub) }
}

private fun DrawScope.drawPage(t: Double, words: List<TextLayoutResult>, banner: TextLayoutResult, sub: TextLayoutResult) {
    val o = thud(t)
    withTransform({ translate(o.x.toFloat(), o.y.toFloat()) }) {
        drawLayer(PAGE_BG, t, t, DrawMode.NORMAL)
        PANELS.forEachIndexed { i, p -> drawPanel(p, i, t, words[i]) }
        drawLayer(DIM, t, t, DrawMode.NORMAL)
    }
    drawBanner(t, banner, sub)
    drawLayers(CONFETTI, t, t, DrawMode.NORMAL)
    drawLayer(FLASH, t, t, DrawMode.NORMAL)
    drawLayer(FLASH2, t, t, DrawMode.NORMAL)
}

private fun DrawScope.drawPanel(p: Panel, index: Int, t: Double, word: TextLayoutResult) {
    val s = slamPanel(t, WeekShow.PANEL_T0 + index * WeekShow.PANEL_STEP, p.spec.rot)
    if (s.opacity <= 0.0) return
    val cx = p.cx.toFloat()
    val cy = p.cy.toFloat()
    withTransform({
        translate(cx, cy)
        rotate(s.rot.toFloat(), Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        translate(-cx, -cy)
    }) {
        withAlpha(s.opacity) {
            val outline = PathCache.get(p.outline)
            clipPath(outline) {
                drawRect(p.spec.def.bg.color, Offset(p.x.toFloat(), p.y.toFloat()), Size(p.w.toFloat(), p.h.toFloat()))
                drawPath(PathCache.get(p.dotsPath), p.spec.def.bg.dot)
                withTransform({
                    translate(p.x0.toFloat(), p.y0.toFloat())
                    scale(p.sc.toFloat(), p.sc.toFloat(), Offset.Zero)
                }) {
                    drawCharacter(p.spec.def, DayShow.HOLD, t)
                    drawSfx(word, p.spec.def.sfx, DayShow.HOLD)
                }
            }
            drawPath(outline, WardenColors.cream, style = Stroke(4f, join = StrokeJoin.Miter))
        }
    }
}

private fun DrawScope.drawBanner(t: Double, word: TextLayoutResult, sub: TextLayoutResult) {
    val s = slam(t, WeekShow.BANNER_T0, WeekShow.BANNER_MS, 3.0)
    if (s.opacity <= 0.0) return
    withTransform({
        translate(150f, 314f)
        rotate(-12f, Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        translate(-150f, -314f)
    }) {
        withAlpha(s.opacity) {
            val bar = PathCache.get(BANNER_BAR)
            drawPath(bar, WardenColors.primary)
            drawPath(bar, WardenColors.ink, style = Stroke(6f))
            val topLeft = Offset(150f - word.size.width / 2f, 324f - word.firstBaseline)
            withTransform({
                translate(150f, 324f)
                transform(skewX(ITALIC_SKEW))
                translate(-150f, -324f)
            }) {
                drawText(word, WardenColors.ink, topLeft, drawStyle = Stroke(width = 7f, join = StrokeJoin.Round))
                drawText(word, WardenColors.cream, topLeft, drawStyle = Fill) // explicit: see drawSfx
            }
            drawText(sub, WardenColors.ink, Offset(150f - sub.size.width / 2f, 352f - sub.firstBaseline), drawStyle = Fill)
        }
    }
}
