package com.workoutwarden.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagonalBandsTest {
    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 1e-3f)
        assertEquals(expected.y, actual.y, 1e-3f)
    }

    @Test
    fun `135 degrees on a square runs corner to corner, top-left first`() {
        val (from, to) = cssGradientLine(135f, Size(15f, 15f))
        assertOffset(Offset(0f, 0f), from)
        assertOffset(Offset(15f, 15f), to)
    }

    @Test
    fun `135 degrees on a wide box follows CSS gradient-line length`() {
        // CSS: the line passes the centre at 135°, long enough that 0 %/100 % touch the corners.
        val (from, to) = cssGradientLine(135f, Size(20f, 10f))
        assertOffset(Offset(2.5f, -2.5f), from)
        assertOffset(Offset(17.5f, 12.5f), to)
    }

    @Test
    fun `90 degrees runs left to right through the middle`() {
        val (from, to) = cssGradientLine(90f, Size(20f, 10f))
        assertOffset(Offset(0f, 5f), from)
        assertOffset(Offset(20f, 5f), to)
    }

    @Test
    fun `brush is null below two colours and value-equal otherwise`() {
        assertNull(diagonalBandsBrush(listOf(Color.Red)))
        val a = diagonalBandsBrush(listOf(Color.Red, Color.Blue))
        assertTrue(a is DiagonalBandsBrush)
        assertEquals(a, diagonalBandsBrush(listOf(Color.Red, Color.Blue)))
    }
}
