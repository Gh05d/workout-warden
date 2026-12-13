package com.workoutwarden.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

class PaletteTest {
    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

    @Test
    fun `activity identities match the spec, keyed by slug`() {
        val expected = mapOf(
            "surf" to ("#B3E5FC" to "#0277BD"),
            "altinha" to ("#FFF59D" to "#F9A825"),
            "run" to ("#DCEDC8" to "#689F38"),
            "climb" to ("#B2DFDB" to "#00897B"),
            "snowboard" to ("#C5CAE9" to "#303F9F"),
        )
        for ((slug, pair) in expected) {
            val p = activityColor(slug)
            assertEquals(slug, pair, hex(p.bg) to hex(p.fg))
        }
    }

    @Test
    fun `unknown slugs get a stable fallback, never another activity's identity`() {
        val a = activityColor("kitesurf")
        assertEquals(a, activityColor("kitesurf"))
        assertTrue(a in ACTIVITY_FALLBACK)
        assertTrue(activityColor(null) in ACTIVITY_FALLBACK)
        assertTrue(ACTIVITY_FALLBACK.none { it in ACTIVITY_PALETTE.values })
    }

    @Test
    fun `plan palette is unchanged and wraps stably`() {
        assertEquals("#FFE0B2" to "#EF6C00", planColor(1).let { hex(it.bg) to hex(it.fg) })
        assertEquals(planColor(1), planColor(7))
        assertNotEquals(planColor(1), planColor(2))
    }

    @Test
    fun `activity colours are disjoint from the plan palette`() {
        val planColours = PLAN_PALETTE.flatMap { listOf(it.bg, it.fg) }.toSet()
        for (p in ACTIVITY_PALETTE.values + ACTIVITY_FALLBACK) {
            assertTrue(p.bg !in planColours && p.fg !in planColours)
        }
    }

    @Test
    fun `activity colours are perceptually distinct from each other and from plans`() {
        // CIE76 ΔE in Lab. Values at writing: fg ≥ 29.8, bg ≥ 13.1 (climb vs slate) —
        // the thresholds pin "hue-distant" so a palette edit can't drift two identities together.
        val acts = ACTIVITY_PALETTE.entries.toList()
        for (i in acts.indices) {
            for (j in i + 1 until acts.size) {
                assertTrue("${acts[i].key}/${acts[j].key} fg", deltaE(acts[i].value.fg, acts[j].value.fg) >= 25.0)
                assertTrue("${acts[i].key}/${acts[j].key} bg", deltaE(acts[i].value.bg, acts[j].value.bg) >= 12.0)
            }
            for (plan in PLAN_PALETTE) {
                assertTrue("${acts[i].key} fg vs plan", deltaE(acts[i].value.fg, plan.fg) >= 25.0)
                assertTrue("${acts[i].key} bg vs plan", deltaE(acts[i].value.bg, plan.bg) >= 12.0)
            }
        }
    }

    @Test
    fun `band stops are null below two colours`() {
        assertNull(diagonalBandStops(emptyList()))
        assertNull(diagonalBandStops(listOf(Color.Red)))
    }

    @Test
    fun `two colours split in half with a hard edge`() {
        val a = Color(0xFFEF6C00)
        val b = Color(0xFF0277BD)
        assertEquals(listOf(0f to a, 0.5f to a, 0.5f to b, 1f to b), diagonalBandStops(listOf(a, b)))
    }

    @Test
    fun `three colours split into equal thirds, each colour exactly twice`() {
        val cs = listOf(Color(0xFFAAAAAA), Color(0xFFBBBBBB), Color(0xFFCCCCCC))
        val stops = diagonalBandStops(cs)!!
        assertEquals(listOf(0f, 1f / 3, 1f / 3, 2f / 3, 2f / 3, 1f), stops.map { it.first })
        for (c in cs) assertEquals(2, stops.count { it.second == c })
    }

    private fun deltaE(a: Color, b: Color): Double {
        val (l1, a1, b1) = lab(a)
        val (l2, a2, b2) = lab(b)
        return sqrt((l1 - l2).pow(2) + (a1 - a2).pow(2) + (b1 - b2).pow(2))
    }

    private fun lab(c: Color): Triple<Double, Double, Double> {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        val r = lin(c.red)
        val g = lin(c.green)
        val bl = lin(c.blue)
        val x = (r * 0.4124 + g * 0.3576 + bl * 0.1805) / 0.95047
        val y = r * 0.2126 + g * 0.7152 + bl * 0.0722
        val z = (r * 0.0193 + g * 0.1192 + bl * 0.9505) / 1.08883
        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116
        return Triple(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
}
