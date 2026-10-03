package com.workoutwarden.domain

import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HeatmapMathTest {
    private fun set(vararg d: String) = d.toSet()
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok") // UTC+7, no DST — where the user lives
    private val la: ZoneId = ZoneId.of("America/Los_Angeles")

    // ----- startOfWeek -----

    @Test
    fun `startOfWeek returns the Monday of any weekday`() {
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 18))) // Monday itself
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 20))) // Wednesday
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 24))) // Sunday rolls back
    }

    // ----- currentWeekStreak -----

    private val wednesday = LocalDate.of(2026, 5, 20)

    @Test
    fun `streak is 0 without training`() = assertEquals(0, currentWeekStreak(set(), wednesday))

    @Test
    fun `streak counts the current week`() = assertEquals(1, currentWeekStreak(set("2026-05-18"), wednesday))

    @Test
    fun `streak walks back across consecutive weeks`() =
        assertEquals(3, currentWeekStreak(set("2026-05-19", "2026-05-12", "2026-05-05"), wednesday))

    @Test
    fun `streak stops at the first gap`() = assertEquals(1, currentWeekStreak(set("2026-05-19", "2026-05-05"), wednesday))

    @Test
    fun `an empty current week does not reset an active streak`() =
        assertEquals(3, currentWeekStreak(set("2026-05-15", "2026-05-08", "2026-05-01"), LocalDate.of(2026, 5, 18)))

    @Test
    fun `streak is 0 when current and previous week are empty`() =
        assertEquals(0, currentWeekStreak(set("2026-04-30", "2026-04-23"), LocalDate.of(2026, 5, 18)))

    @Test
    fun `Sunday still belongs to its week`() = assertEquals(1, currentWeekStreak(set("2026-05-24"), wednesday))

    @Test
    fun `streak crosses a month boundary`() =
        assertEquals(4, currentWeekStreak(set("2026-04-27", "2026-05-04", "2026-05-11", "2026-05-18"), wednesday))

    // ----- daysInLast -----

    @Test
    fun `daysInLast counts only days inside the window`() {
        assertEquals(0, daysInLast(30, set(), wednesday))
        assertEquals(3, daysInLast(30, set("2026-05-20", "2026-04-21", "2026-04-20", "2026-05-01"), wednesday))
        assertEquals(1, daysInLast(30, set("2026-05-15"), wednesday))
        assertEquals(2, daysInLast(7, set("2026-05-14", "2026-05-13", "2026-05-20"), wednesday))
    }

    // ----- currentWeekCells -----

    private val julyWed = LocalDate.of(2026, 7, 22) // ISO week Mon 07-20 .. Sun 07-26

    @Test
    fun `seven cells labelled MO to SU, today and future marked`() {
        val cells = currentWeekCells(emptyMap(), julyWed)
        assertEquals(WEEKDAY_LABELS, cells.map { it.label })
        assertEquals(listOf(false, false, true, false, false, false, false), cells.map { it.isToday })
        assertEquals(listOf(false, false, false, true, true, true, true), cells.map { it.isFuture })
        assertEquals(List(7) { false }, cells.map { it.scheduled })
    }

    @Test
    fun `cells resolve trained days and their plan`() {
        val cells = currentWeekCells(mapOf("2026-07-20" to HeatmapDatum(count = 1, planId = 3)), julyWed)
        assertTrue(cells[0].trained)
        assertEquals(3L, cells[0].planId)
        assertEquals(false, cells[1].trained)
        assertNull(cells[1].planId)
    }

    @Test
    fun `cells flag scheduled weekdays, also when trained`() {
        val cells = currentWeekCells(mapOf("2026-07-20" to HeatmapDatum(1, 1)), julyWed, setOf(0, 1, 2, 3, 4))
        assertEquals(listOf(true, true, true, true, true, false, false), cells.map { it.scheduled })
        assertTrue(cells[0].trained && cells[0].scheduled)
        assertTrue(!cells[1].trained && cells[1].scheduled) // the "quiet dot" case
    }

    // ----- weekday labels -----

    @Test
    fun `weekday labels map to Monday-first indices`() {
        assertEquals((0..6).toList(), listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").map { weekdayIndexFromLabel(it) })
        assertEquals(0, weekdayIndexFromLabel("Monday"))
        assertEquals(6, weekdayIndexFromLabel("SUNDAY"))
        assertEquals(0, weekdayIndexFromLabel("mo"))
        assertEquals(3, weekdayIndexFromLabel("  thu  "))
        assertNull(weekdayIndexFromLabel(null))
        assertNull(weekdayIndexFromLabel(""))
        assertNull(weekdayIndexFromLabel("Day 1"))
    }

    @Test
    fun `weekdaySetFromLabels collects, drops and de-duplicates`() {
        assertEquals(setOf(0, 2, 4), weekdaySetFromLabels(listOf("Mon", "Wed", null, "garbage", "Fri")))
        assertEquals(emptySet<Int>(), weekdaySetFromLabels(listOf(null, null)))
        assertEquals(setOf(0), weekdaySetFromLabels(listOf("Mon", "Monday", "MO")))
    }

    // ----- trainedAtLocalDay -----

    @Test
    fun `bare SQLite datetimes are UTC, rendered in the device zone`() {
        assertEquals("2026-07-22", trainedAtLocalDay("2026-07-22 12:00:00", utc))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-22 18:30:00", bangkok)) // 01:30 next day at UTC+7
        assertEquals("2026-07-21", trainedAtLocalDay("2026-07-22 03:00:00", la))
    }

    @Test
    fun `zone-suffixed and minute-precision timestamps parse`() {
        assertEquals(trainedAtLocalDay("2026-07-22 21:59:00", bangkok), trainedAtLocalDay("2026-07-22T21:59:00Z", bangkok))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-23T01:00:00+07:00", bangkok))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-23T01:00:00+0700", bangkok))
        assertEquals("2026-01-05", trainedAtLocalDay("2026-01-05 12:00", utc))
    }

    @Test
    fun `unparseable timestamps are null`() = assertNull(trainedAtLocalDay("not a date", utc))

    // ----- completedScheduledWeekdays -----

    private val planDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri").mapIndexed { i, l -> planDay(i + 1, l) }

    private fun planDay(dayIndex: Int, label: String?) =
        PlanDay(id = dayIndex.toLong(), planId = 1, sessionTemplateId = 1, dayIndex = dayIndex, weekdayLabel = label, sessionTemplateName = "T")

    private fun session(dayIndex: Int, trainedAt: String?, finished: Boolean = true, label: String? = null) =
        Session(
            id = dayIndex.toLong(), weekId = 1, dayIndex = dayIndex, weekdayLabel = label, sessionName = "S",
            trainedAt = trainedAt, finished = finished, notes = null, kcal = null, exercises = emptyList(),
        )

    private fun at(day: String) = "$day 12:00:00"

    @Test
    fun `credits the scheduled weekday, not the day it was trained`() {
        assertEquals(setOf(1), completedScheduledWeekdays(listOf(session(2, at("2026-07-22"))), planDays, julyWed, utc))
        assertEquals(setOf(4), completedScheduledWeekdays(listOf(session(5, at("2026-07-22"))), planDays, julyWed, utc))
    }

    @Test
    fun `collects every finished session of the week`() {
        val s = listOf(session(1, at("2026-07-20")), session(2, at("2026-07-22")), session(5, at("2026-07-22")))
        assertEquals(setOf(0, 1, 4), completedScheduledWeekdays(s, planDays, julyWed, utc))
    }

    @Test
    fun `ignores unfinished, untrained and other-week sessions`() {
        val s = listOf(session(1, at("2026-07-20"), finished = false), session(2, null), session(3, at("2026-07-15")), session(4, at("2026-07-29")))
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(s, planDays, julyWed, utc))
    }

    @Test
    fun `falls back to the session's own label when the plan lost its day`() =
        assertEquals(setOf(5), completedScheduledWeekdays(listOf(session(9, at("2026-07-21"), label = "Sat")), planDays, julyWed, utc))

    @Test
    fun `drops sessions whose day has no weekday label`() =
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(listOf(session(1, at("2026-07-20"))), listOf(planDay(1, null)), julyWed, utc))

    @Test
    fun `at UTC+7 a Sunday-evening-UTC finish counts for the new local week`() {
        // Finished Mon 2026-07-27 01:00 in Bangkok = Sun 2026-07-26 18:00 UTC.
        val s = listOf(session(1, "2026-07-26 18:00:00"))
        val mondayLocal = LocalDate.of(2026, 7, 27)
        assertEquals(setOf(0), completedScheduledWeekdays(s, planDays, mondayLocal, bangkok))
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(s, planDays, mondayLocal, utc))
    }

    // ----- day sources / bands -----

    private val slugs = mapOf(1L to "surf", 2L to "altinha", 181L to "run", 182L to "climb")

    @Test
    fun `no bands for an empty day`() {
        assertEquals(emptyList<Palette>(), dayPaintBands(DaySources(), slugs::get))
    }

    @Test
    fun `plan-only and activity-only days get their own pair`() {
        assertEquals(listOf(planColor(1)), dayPaintBands(DaySources(plan = HeatmapDatum(1, 1)), slugs::get))
        assertEquals(listOf(activityColor("altinha")), dayPaintBands(DaySources(activities = listOf(ActivityDayEntry(2, 3))), slugs::get))
    }

    @Test
    fun `mixed day keeps every identity, plan first, activities by id`() {
        val s = DaySources(plan = HeatmapDatum(1, 1), activities = listOf(ActivityDayEntry(2, 1), ActivityDayEntry(1, 1)))
        assertEquals(listOf(planColor(1), activityColor("surf"), activityColor("altinha")), dayPaintBands(s, slugs::get))
    }

    @Test
    fun `gapped ids still get their slug identity`() {
        // run/climb are 181/182 on the device — an id-based palette would wrap them onto surf/altinha.
        val s = DaySources(activities = listOf(ActivityDayEntry(182, 1), ActivityDayEntry(181, 1)))
        assertEquals(listOf(activityColor("run"), activityColor("climb")), dayPaintBands(s, slugs::get))
    }

    @Test
    fun `bands never invent a colour outside the palettes`() {
        val known = (PLAN_PALETTE + ACTIVITY_PALETTE.values + ACTIVITY_FALLBACK).flatMap { listOf(it.bg, it.fg) }.toSet()
        val bands = dayPaintBands(DaySources(HeatmapDatum(1, 1), listOf(ActivityDayEntry(1, 1), ActivityDayEntry(99, 1))), slugs::get)
        assertEquals(3, bands.size)
        assertTrue(bands.all { it.bg in known && it.fg in known })
    }

    @Test
    fun `dayTotalCount sums plan and activities`() {
        assertEquals(0, dayTotalCount(DaySources()))
        assertEquals(6, dayTotalCount(DaySources(HeatmapDatum(count = 2, planId = 1), listOf(ActivityDayEntry(1, 1), ActivityDayEntry(2, 3)))))
    }
}
