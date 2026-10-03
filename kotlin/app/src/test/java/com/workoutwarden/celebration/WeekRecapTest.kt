package com.workoutwarden.celebration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class WeekRecapTest {
    @Test
    fun `the activity count covers the ISO week (Monday to Sunday) of today`() {
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 10, 3))) // Saturday
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 9, 28))) // Monday itself
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 10, 4))) // Sunday
    }

    @Test
    fun `a recap that can't be read is null — the finale plays without its stats`() {
        // Review focus 5.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getDatabasePath("recap.db").delete()
        val c = AppContainer(WardenDb(ctx, "recap.db"), io = Dispatchers.Unconfined).also { runBlocking { it.initialize() } }
        assertNull(runBlocking { loadWeekRecap(c, 999, LocalDate.of(2026, 10, 3)) })
    }
}
