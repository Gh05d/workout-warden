package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapesTest {
    @Test
    fun `builds an ellipse from two half arcs`() =
        assertEquals("M15 20 A5 3 0 1 0 5 20 A5 3 0 1 0 15 20 Z", ellipse(10, 20, 5, 3))

    @Test
    fun `rotates the ellipse start point with the arc rotation`() =
        assertEquals("M0 10 A10 5 90 1 0 0 -10 A10 5 90 1 0 0 10 Z", ellipse(0, 0, 10, 5, 90))

    @Test
    fun `builds a circle as a round ellipse`() = assertEquals(ellipse(1, 2, 3, 3), circle(1, 2, 3))

    @Test
    fun `builds sharp and rounded rects`() {
        assertEquals("M0 0H10V5H0Z", rect(0, 0, 10, 5))
        assertEquals("M2 0H8A2 2 0 0 1 10 2V8A2 2 0 0 1 8 10H2A2 2 0 0 1 0 8V2A2 2 0 0 1 2 0Z", rect(0, 0, 10, 10, 2))
    }

    @Test
    fun `clamps the corner radius to half the short side`() = assertEquals(rect(0, 0, 10, 4, 2), rect(0, 0, 10, 4, 9))

    @Test
    fun `builds polygons`() = assertEquals("M0 0L1 0L1 1Z", polygon(0 to 0, 1 to 0, 1 to 1))

    @Test
    fun `lays halftone dots on a grid offset by half a step`() {
        val d = dots(0, 0, 20, 20, 10, 2)
        assertEquals(4, d.count { it == 'M' })
        assertTrue(d.startsWith(circle(5, 5, 2)))
    }

    @Test
    fun `scales stars around their centre`() {
        assertTrue(star4(0, 0, 1).startsWith("M0 -10L"))
        assertTrue(star4(10, 10, 2).startsWith("M10 -10L"))
        assertEquals(9, star5(0, 0, 1).count { it == 'L' })
    }

    @Test
    fun `never emits NaN`() = assertFalse(ellipse(1.0 / 3, 2.0 / 3, 1, 1, 33).contains("NaN"))

    @Test
    fun `numbers print like JS String(Math round(x times 100) div 100)`() {
        assertEquals("1.5", n(1.5))
        assertEquals("120", n(120.0))
        assertEquals("0", n(-0.001))
        assertEquals("-3.25", n(-3.249))
        assertEquals("0.33", n(1.0 / 3))
    }

    @Test
    fun `ink = filled shape with a 4px ink outline`() =
        assertEquals(Shape("M0 0Z", fill = Color(0xFFFF0000), stroke = INK, sw = 4.0, join = Join.ROUND), ink("M0 0Z", Color(0xFFFF0000)))

    @Test
    fun `fill = fill only`() =
        assertEquals(Shape("M0 0Z", fill = Color(0xFF00FF00), opacity = 0.5), fill("M0 0Z", Color(0xFF00FF00), 0.5))

    @Test
    fun `line = round-capped stroke`() =
        assertEquals(Shape("M0 0L1 1", stroke = INK, sw = 3.0, cap = Cap.ROUND, join = Join.ROUND), line("M0 0L1 1", INK, 3))

    @Test
    fun `sfxCenter keeps a word that fits where it was placed`() = assertEquals(120.0, sfxCenter(120.0, 100.0), 0.0)

    @Test
    fun `sfxCenter pushes a long word left of centre back inside the canvas`() =
        // サイコー!! is ~166 units wide at size 36; Nami places SFX at x=66.
        assertEquals(12.0 + 83, sfxCenter(66.0, 166.0), 0.0)

    @Test
    fun `sfxCenter pushes a word off the right edge back inside`() = assertEquals(240.0 - 12 - 50, sfxCenter(230.0, 100.0), 0.0)

    @Test
    fun `sfxCenter centres a word wider than the usable span`() = assertEquals(120.0, sfxCenter(66.0, 230.0), 0.0)
}
