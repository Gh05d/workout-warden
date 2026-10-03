package com.workoutwarden.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    private fun container(name: String): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = Dispatchers.Unconfined).also { runBlocking { it.initialize() } }
    }

    private fun exportBytes(c: AppContainer): ByteArray =
        ByteArrayOutputStream().also { runBlocking { c.exportDatabase(it) } }.toByteArray()

    @Test
    fun `WardenDb runs without WAL, like the RN plugin`() {
        // Robolectric pins journal_mode to MEMORY, so the on-disk mode (DELETE) is checked
        // on the device (Task 10); here we pin that the helper never opts into WAL — the
        // flag Android 9+ would otherwise turn on (compatibility WAL) for this file.
        val c = container("journal.db")
        assertFalse(c.db.isWriteAheadLoggingEnabled)
        val mode = c.db.rawQuery("PRAGMA journal_mode", null).use { it.moveToFirst(); it.getString(0) }
        assertNotEquals("wal", mode.lowercase())
    }

    @Test
    fun `export then import carries the user's data across`() {
        val source = container("source.db")
        val planId = fetchActivePlanId(source.db)!!
        val weekId = createWeek(source.db, planId)
        val bytes = exportBytes(source)

        val target = container("target.db")
        assertEquals(0, fetchAllWeeks(target.db).size)
        runBlocking { target.importDatabase(ByteArrayInputStream(bytes)) }
        // The getter hands out the reopened connection — no stale/closed handle.
        assertEquals(listOf(weekId), fetchAllWeeks(target.db).map { it.id })
    }

    @Test
    fun `a garbage file is rejected and the live database stays untouched`() {
        val c = container("garbage.db")
        createWeek(c.db, fetchActivePlanId(c.db)!!)
        val e = assertThrows(ImportRejected::class.java) {
            runBlocking { c.importDatabase(ByteArrayInputStream(ByteArray(4096) { 0x42 })) }
        }
        assertTrue(e.message!!, e.message!!.contains("Workout Warden"))
        assertEquals(1, fetchAllWeeks(c.db).size)
        assertEquals(3, fetchPlans(c.db).size)
    }

    @Test
    fun `a v1 export (no plans or templates tables) is rejected`() {
        val v1 = ctx.getDatabasePath("v1.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(v1, null).use {
            it.execSQL("CREATE TABLE training_days (id INTEGER PRIMARY KEY, day TEXT)")
        }
        val c = container("live.db")
        assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(v1.inputStream()) } }
        assertEquals(3, fetchPlans(c.db).size)
    }

    @Test
    fun `an imported DB without seeds or active plan is repaired by initDB`() {
        val bare = ctx.getDatabasePath("bare.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(bare, null).use { applySchema(it) }
        val c = container("heal.db")
        runBlocking { c.importDatabase(bare.inputStream()) }
        assertEquals(3, fetchPlans(c.db).size)
        assertNotNull(fetchActivePlanId(c.db))
    }
}
