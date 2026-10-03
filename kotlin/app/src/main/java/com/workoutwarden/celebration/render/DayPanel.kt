package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.dots

private val DOTS_240 = dots(0, 0, 240, 240, 10, 2.2)

/** The day show's square sticker panel in [side]² px: background, halftone dots, the
 * character and its SFX ([word] = null draws no text) — clipped to the square like RN's Skia
 * canvas: Capi's sunburst, Mochi's aura and the 2.8× SFX slam reach far outside it, and a
 * Compose Canvas doesn't clip by itself. */
fun DrawScope.drawDayPanel(def: CharacterDef, bg: SceneBg, t: Double, word: TextLayoutResult?, side: Float) {
    clipRect(0f, 0f, side, side) {
        drawRect(bg.color, size = Size(side, side))
        val k = side / 240f
        withTransform({ scale(k, k, Offset.Zero) }) {
            drawPath(PathCache.get(DOTS_240), bg.dot)
            drawCharacter(def, t, t)
            word?.let { drawSfx(it, def.sfx, t) }
        }
    }
}
