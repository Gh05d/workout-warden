package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TimelineTest {
    @Test
    fun `cubicBezier pins endpoints, is identity for linear, symmetric for ease-in-out`() {
        assertEquals(0.0, cubicBezier(OVERSHOOT, 0.0), 0.0)
        assertEquals(1.0, cubicBezier(OVERSHOOT, 1.0), 0.0)
        assertEquals(0.3, cubicBezier(LINEAR, 0.3), 1e-4)
        assertEquals(0.5, cubicBezier(Ease(0.42, 0.0, 0.58, 1.0), 0.5), 1e-3)
    }

    @Test
    fun `the overshoot curve rises above 1`() {
        assertTrue((1..99).maxOf { cubicBezier(OVERSHOOT, it / 100.0) } > 1.05)
    }

    private val segs = listOf(Seg(100.0, 200.0, 0.0, 10.0), Seg(300.0, 400.0, 10.0, 20.0))

    @Test
    fun `track holds, interpolates, holds in gaps and after the end`() {
        assertEquals(0.0, track(segs, 0.0), 0.0)
        assertEquals(5.0, track(segs, 150.0), 1e-6)
        assertEquals(10.0, track(segs, 250.0), 0.0)
        assertEquals(20.0, track(segs, 999.0), 0.0)
        assertEquals(10.0, track(segs, 199.999), 1e-2)
    }

    @Test
    fun `track treats t1 at or before t0 as a step and is 0 when empty`() {
        val step = listOf(Seg(50.0, 50.0, 0.0, 1.0))
        assertEquals(0.0, track(step, 49.0), 0.0)
        assertEquals(1.0, track(step, 50.0), 0.0)
        assertEquals(0.0, track(emptyList(), 10.0), 0.0)
    }

    @Test
    fun `day phases switch exactly at P2 and HOLD sits in phase 2 before the fade`() {
        assertEquals(1.0 to 0.0, ph1(DayShow.P2 - 1) to ph2(DayShow.P2 - 1))
        assertEquals(0.0 to 1.0, ph1(DayShow.P2) to ph2(DayShow.P2))
        assertTrue(DayShow.HOLD > DayShow.P2 + 400)
        assertTrue(DayShow.HOLD < DayShow.FADE_START)
    }

    @Test
    fun `pop scale and fade`() {
        assertEquals(0.0, popScale(0.0), 0.0)
        assertEquals(1.0, popScale(450.0), 0.0)
        assertEquals(1.0, popScale(5000.0), 0.0)
        assertEquals(1.0, dayFade(DayShow.FADE_START), 0.0)
        assertEquals(0.0, dayFade(DayShow.DURATION), 0.0)
        assertEquals(0.0, popSquash(0.0), 1e-12)
        assertEquals(0.0, popSquash(450.0), 1e-12)
    }

    @Test
    fun `slams hide before start and settle exactly`() {
        assertEquals(SlamState(0.0, 2.8), slam(0.0, 100.0, 200.0, 2.8))
        assertEquals(SlamState(1.0, 1.0), slam(400.0, 100.0, 200.0, 2.8))
        assertEquals(PanelSlam(0.0, 1.7, -6.0), slamPanel(0.0, 350.0, -6.0))
        val settled = slamPanel(350 + WeekShow.PANEL_MS, 350.0, -6.0)
        assertEquals(1.0, settled.opacity, 0.0)
        assertEquals(1.0, settled.scale, 1e-6)
        assertEquals(0.0, settled.rot, 1e-6)
    }

    @Test
    fun `loops`() {
        assertEquals(0.0, pingPong(0.0, 1000.0), 1e-9)
        assertEquals(1.0, pingPong(500.0, 1000.0), 1e-9)
        assertEquals(0.0, pingPong(1000.0, 1000.0), 1e-9)
        assertEquals(0.25, saw(250.0, 1000.0), 1e-9)
        assertEquals(0.75, saw(-250.0, 1000.0), 1e-9)
    }

    @Test
    fun `shake is zero outside its window and bounded inside`() {
        assertEquals(Vec2(0.0, 0.0), shake(0.0, 123.0, 100.0, 200.0, 4.0))
        var c = 0.0
        while (c < 2000) {
            val o = shake(150.0, c, 100.0, 200.0, 4.0)
            assertTrue(abs(o.x) <= 4.0 && abs(o.y) <= 3.0)
            c += 37
        }
    }

    @Test
    fun `thud is zero outside its window and starts from rest`() {
        assertEquals(Vec2(0.0, 0.0), thud(0.0))
        assertEquals(Vec2(0.0, 0.0), thud(WeekShow.THUD_T0))
        assertEquals(Vec2(0.0, 0.0), thud(WeekShow.THUD_T0 + WeekShow.THUD_MS))
    }

    @Test
    fun `effectiveT passes through and pins the pose with reduced motion`() {
        assertEquals(42.0, effectiveT(ShowKind.DAY, false, 42.0), 0.0)
        assertEquals(DayShow.HOLD, effectiveT(ShowKind.DAY, true, 0.0), 0.0)
        assertEquals(WeekShow.END, effectiveT(ShowKind.WEEK, true, 0.0), 0.0)
    }
}
