package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerRendererTest {
    @Test
    fun `Taro in phase 1 draws background, ink nose and the white sticker border`() {
        val bmp = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(240f, 240f)) {
            drawRect(TARO.bg.color)
            // t = 1000: pop finished, before phase 2's shake.
            drawCharacter(TARO, 1000.0, 1000.0)
        }
        val px = bmp.toPixelMap()
        assertEquals(TARO.bg.color, px[2, 2]) // background corner
        assertEquals(INK, px[120, 128]) // nose: fill(ellipse(120, 128, 7, 5), INK)
        assertEquals(WHITE, px[37, 112]) // sticker border left of the head (ellipse rx 78 at x=42)
    }

    @Test
    fun `dashes march with the clock`() {
        val d = Dash(10.0, 14.0, 48.0 / 350)
        assertEquals(24.0, dashPhase(d, 0.0), 1e-9)
        assertEquals(24.0 - 48.0 / 350 * 100, dashPhase(d, 100.0), 1e-9)
        assertEquals(24.0, dashPhase(d, 175.0), 1e-9) // one full period travelled
        assertEquals(0.0, dashPhase(Dash(0.0, 0.0, 1.0), 50.0), 0.0)
    }
}
