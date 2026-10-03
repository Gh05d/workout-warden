package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.characters.HAYATE
import com.workoutwarden.celebration.characters.YAMA
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Crew 2 through the real renderer: phase-1 details, and the phase-2 big effect present at
 * DayShow.HOLD — the pose reduced motion shows and the show lingers on. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrewTwoRenderTest {
    private fun render(def: CharacterDef, t: Double): PixelMap {
        val bmp = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(240f, 240f)) {
            drawRect(def.bg.color)
            drawCharacter(def, t, t)
        }
        return bmp.toPixelMap()
    }

    @Test
    fun `Hayate waits in phase 1 with a yellow beak, the dust cloud only comes with phase 2`() {
        val calm = render(HAYATE, 1000.0) // pop done, before P2
        assertEquals(Color(0xFFFFC107), calm[210, 94]) // inside the shut beak
        assertEquals(Color(0xFFAED581), calm[40, 206]) // the hills behind the road
        val dash = render(HAYATE, DayShow.HOLD)
        assertEquals(Color(0xFFEFEBE9), dash[40, 206]) // the dust cloud burst over that spot
    }

    @Test
    fun `Yama dips into the red chalk bag in phase 1, the chalk cloud covers the summit at HOLD`() {
        val focus = render(YAMA, 1000.0)
        assertEquals(Color(0xFFEF5350), focus[120, 196]) // the chalk bag
        assertEquals(Color(0xFF9FD3CC), focus[30, 226]) // the mountain range beside the summit rock
        val summit = render(YAMA, DayShow.HOLD)
        assertEquals(Color(0xFFFFFFFF), summit[30, 226]) // the chalk cloud burst over that spot
    }
}
