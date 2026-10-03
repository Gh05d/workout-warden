package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Size
import android.content.Context
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.BANNER_SUB
import com.workoutwarden.celebration.BANNER_WORD
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.PANELS
import com.workoutwarden.celebration.WeekShow
import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    private fun outside(px: androidx.compose.ui.graphics.PixelMap, x0: Int, y0: Int, w: Int, h: Int): List<Pair<Int, Int>> =
        (0 until px.width).flatMap { x -> (0 until px.height).map { y -> x to y } }
            .filter { (x, y) -> x < x0 || x >= x0 + w || y < y0 || y >= y0 + h }
            .filter { (x, y) -> px[x, y] != Color.Red }

    @Test
    fun `the day panel keeps Capi's sunburst and the SFX inside its square`() {
        // Review: Compose's Canvas doesn't clip like RN's Skia canvas — Capi's rays (radius 260)
        // painted over the whole screen.
        val bmp = ImageBitmap(480, 480)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(480f, 480f)) {
            drawRect(Color.Red)
            translate(120f, 120f) { drawDayPanel(CAPI, CAPI.bg, DayShow.P2 + 300, null, 240f) }
        }
        val px = bmp.toPixelMap()
        assertEquals(emptyList<Pair<Int, Int>>(), outside(px, 120, 120, 240, 240).take(3))
        assertNotEquals(Color.Red, px[240, 240])
    }

    @Test
    fun `the finale page keeps banner and confetti on the page`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val measurer = TextMeasurer(createFontFamilyResolver(ctx), Density(1f), LayoutDirection.Ltr)
        val words = PANELS.map { measureSfx(measurer, it.spec.word, 36f) }
        val bmp = ImageBitmap(500, 840)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(500f, 840f)) {
            drawRect(Color.Red)
            translate(100f, 100f) {
                drawFinalePage(WeekShow.END, words, measureSfx(measurer, BANNER_WORD, BANNER_SIZE), measureSfx(measurer, BANNER_SUB, BANNER_SUB_SIZE))
            }
        }
        // The banner bar is rect(-60, 262, 420, 104): it would reach 60 units past both page edges.
        assertEquals(emptyList<Pair<Int, Int>>(), outside(bmp.toPixelMap(), 100, 100, 300, 640).take(3))
    }

    @Test
    fun `the SFX word is an ink outline under a coloured fill`() {
        // Device check: the fill pass inherited the stroke pass's drawStyle (drawText with
        // drawStyle = null keeps the previous one), so it drew a 6px orange outline right over
        // the ink one — no black edge, hollow letters.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val measurer = TextMeasurer(createFontFamilyResolver(ctx), Density(1f), LayoutDirection.Ltr)
        val spec = CAPI.sfx
        val word = measureSfx(measurer, "ヤバイ!!", spec.size.toFloat())
        val bmp = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(240f, 240f)) {
            drawRect(WHITE)
            drawSfx(word, spec, spec.t0 + 1000)
        }
        val px = bmp.toPixelMap()
        val all = (0 until 240).flatMap { x -> (0 until 240).map { y -> px[x, y] } }
        assertTrue("ink outline", all.count { it == INK } > 150)
        assertTrue("coloured fill", all.count { it == spec.fill } > 150)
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
