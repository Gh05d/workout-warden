package com.workoutwarden.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import java.util.concurrent.CountDownLatch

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
        assertEquals(4, fetchPlans(c.db).size)
    }

    @Test
    fun `a v1 export (no plans or templates tables) is rejected`() {
        val v1 = ctx.getDatabasePath("v1.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(v1, null).use {
            it.execSQL("CREATE TABLE training_days (id INTEGER PRIMARY KEY, day TEXT)")
        }
        val c = container("live.db")
        assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(v1.inputStream()) } }
        assertEquals(4, fetchPlans(c.db).size)
    }

    @Test
    fun `an imported DB without seeds or active plan is repaired by initDB`() {
        val bare = ctx.getDatabasePath("bare.db").also { it.delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(bare, null).use { applySchema(it) }
        val c = container("heal.db")
        runBlocking { c.importDatabase(bare.inputStream()) }
        assertEquals(4, fetchPlans(c.db).size)
        assertNotNull(fetchActivePlanId(c.db))
    }

    /** One live week, so "untouched" is observable. */
    private fun liveWithOneWeek(name: String, runInit: ((android.database.sqlite.SQLiteDatabase) -> Unit)? = null): AppContainer {
        ctx.getDatabasePath(name).delete()
        val c = if (runInit == null) {
            AppContainer(WardenDb(ctx, name), io = Dispatchers.Unconfined)
        } else {
            AppContainer(WardenDb(ctx, name), runInit = runInit, io = Dispatchers.Unconfined)
        }
        runBlocking { c.initialize() }
        createWeek(c.db, fetchActivePlanId(c.db)!!)
        return c
    }

    private fun backupWithTwoWeeks(): ByteArray {
        val source = container("two-weeks.db")
        repeat(2) { createWeek(source.db, fetchActivePlanId(source.db)!!) }
        return exportBytes(source)
    }

    @Test
    fun `a backup with a corrupt page is rejected and the live database stays untouched`() {
        // One zeroed data page (the exercises table's root): the file keeps its length and
        // sqlite_master still reads fine — only reading that table hits the damage.
        val source = container("damaged.db")
        val root = source.db.rawQuery("SELECT rootpage FROM sqlite_master WHERE name = 'exercises'", null)
            .use { it.moveToFirst(); it.getInt(0) }
        val page = source.db.pageSize.toInt()
        val bytes = exportBytes(source)
        bytes.fill(0, (root - 1) * page, root * page)
        android.database.sqlite.SQLiteDatabase.openDatabase(
            java.io.File(ctx.cacheDir, "damaged-check.db").also { it.writeBytes(bytes) }.path, null,
            android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
        ).use { db -> db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { assertTrue(it.moveToFirst()) } }
        val c = liveWithOneWeek("corrupt-live.db")
        assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(ByteArrayInputStream(bytes)) } }
        assertEquals(1, fetchAllWeeks(c.db).size)
    }

    @Test
    fun `if repairing the imported file fails, the live database stays untouched`() {
        var failRepair = false
        val c = liveWithOneWeek("repair-live.db", runInit = { db -> if (failRepair) error("repair failed") else initDB(db) })
        failRepair = true
        val bytes = backupWithTwoWeeks()
        assertThrows(IllegalStateException::class.java) { runBlocking { c.importDatabase(ByteArrayInputStream(bytes)) } }
        assertEquals(1, fetchAllWeeks(c.db).size)
    }

    @Test
    fun `import waits for running database work instead of swapping the file under it`() = runBlocking {
        val bytes = backupWithTwoWeeks()
        val c = liveWithOneWeek("busy-live.db")
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val reader = async(Dispatchers.IO) {
            c.withDb { db ->
                inside.countDown()
                release.await()
                fetchAllWeeks(db).size
            }
        }
        inside.await()
        val import = async(Dispatchers.IO) { runCatching { c.importDatabase(ByteArrayInputStream(bytes)) } }
        delay(300)
        val swappedUnderReader = import.isCompleted
        release.countDown() // always, or a failing assert leaves the reader (and runBlocking) hanging
        val readerSaw = runCatching { reader.await() }
        assertFalse("import must not swap the file while a reader holds the database", swappedUnderReader)
        assertEquals(1, readerSaw.getOrThrow())
        import.await().getOrThrow()
        assertEquals(2, c.withDb { fetchAllWeeks(it).size })
    }

    @Test
    fun `an empty file is rejected with a message that says so`() {
        val c = liveWithOneWeek("empty-live.db")
        val e = assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(ByteArrayInputStream(ByteArray(0))) } }
        assertTrue(e.message!!, e.message!!.contains("empty"))
        assertEquals(1, fetchAllWeeks(c.db).size)
    }

    @Test
    fun `a non-SQLite file is rejected from its header, without copying the rest`() {
        // A mis-picked video: endless non-SQLite bytes. Reading past the header would throw.
        val video = object : java.io.InputStream() {
            var read = 0
            override fun read(): Int {
                if (++read > 64 * 1024) throw java.io.IOException("read past the header")
                return 0x42
            }
        }
        val c = liveWithOneWeek("video-live.db")
        assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(video) } }
        assertEquals(1, fetchAllWeeks(c.db).size)
    }

    @Test
    fun `rejection messages carry no raw SQLite error text`() {
        val bytes = backupWithTwoWeeks()
        // Valid header, garbage after it: SQLite itself has to refuse the file.
        bytes.fill(0x42, 100, bytes.size)
        val c = liveWithOneWeek("raw-live.db")
        val e = assertThrows(ImportRejected::class.java) { runBlocking { c.importDatabase(ByteArrayInputStream(bytes)) } }
        assertFalse(e.message!!, e.message!!.contains("SQLITE") || e.message!!.contains("code "))
    }
}
