package com.workoutwarden.ui.weeks

import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class WeeksModelsTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok")

    private fun s(id: Long, finished: Boolean, trainedAt: String?) = Session(id, 1, id.toInt(), null, "S", trainedAt, finished, null, null, emptyList())

    private fun w(id: Long, createdAt: String?, finished: Boolean = false, vararg sessions: Session) = Week(id, 1, "Surf", createdAt, finished, sessions.toList())

    @Test
    fun `weeks group by the month of their first training, else creation, newest first kept`() {
        val weeks = listOf(
            w(3, "2026-08-01 10:00:00", false, s(1, true, "2026-08-02 12:00:00")),
            w(2, "2026-07-20 10:00:00", true, s(2, true, "2026-07-31 18:30:00")), // Bangkok: Aug 1st
            w(1, "2026-07-01 10:00:00"),
        )
        assertEquals(listOf("AUGUST 2026" to listOf(3L, 2L), "JULY 2026" to listOf(1L)), groupWeeksByMonth(weeks, bangkok).map { it.title to it.weeks.map { w -> w.id } })
        assertEquals(listOf("AUGUST 2026" to listOf(3L), "JULY 2026" to listOf(2L, 1L)), groupWeeksByMonth(weeks, utc).map { it.title to it.weeks.map { w -> w.id } })
    }

    @Test
    fun `legacy weeks without any date land in an undated section instead of crashing`() {
        assertEquals(listOf("UNDATED"), groupWeeksByMonth(listOf(w(1, null), w(2, "garbage")), utc).map { it.title })
    }

    @Test
    fun `card shows trained range or creation date and progress`() {
        val wk = w(5, "2026-07-20 01:00:00", false, s(1, true, "2026-07-21 12:00:00"), s(2, true, "2026-07-22 18:30:00"), s(3, false, null))
        assertEquals(WeekCardModel("21.07 – 23.07", 2, 3, 2 / 3f), weekCardModel(wk, bangkok))
        assertEquals("created 20.07", weekCardModel(w(6, "2026-07-20 01:00:00"), utc).dateRange)
        assertEquals("", weekCardModel(w(7, null), utc).dateRange)
    }

    @Test
    fun `the current week is the newest unfinished one`() {
        assertEquals(2L, currentWeekId(listOf(w(3, "x", true), w(2, "x"), w(1, "x"))))
        assertNull(currentWeekId(listOf(w(1, "x", true))))
    }
}
