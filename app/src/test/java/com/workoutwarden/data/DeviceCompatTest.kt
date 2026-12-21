package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.seeds.SEED_REVISION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Opens a copy of the real RN device DB exactly the way the app will after the
 * cutover (WardenDb on databases/warden.db) and runs initDB on it. The fixture is a
 * fresh in-app export (git-ignored). Everything the user recorded must survive
 * byte-for-byte; only additive changes are allowed.
 */
@RunWith(AndroidJUnit4::class)
class DeviceCompatTest {
    private val fixture = javaClass.getResource("/compat/warden-device.db")
    private lateinit var before: SQLiteDatabase
    private lateinit var after: SQLiteDatabase

    @Before
    fun setUp() {
        assumeTrue("no device export at src/test/resources/compat/warden-device.db", fixture != null)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bytes = fixture!!.readBytes()
        val snapshot = File(ctx.cacheDir, "before.db").apply { writeBytes(bytes) }
        before = SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READONLY)
        ctx.getDatabasePath(WardenDb.DB_NAME).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        after = WardenDb(ctx).writableDatabase
        initDB(after)
    }

    private fun dump(db: SQLiteDatabase, table: String, columns: List<String>): List<List<String?>> =
        db.rawQuery("SELECT ${columns.joinToString(", ")} FROM $table ORDER BY ${if ("id" in columns) "id" else columns.first()}", null).use { c ->
            buildList {
                while (c.moveToNext()) add(columns.indices.map { if (c.isNull(it)) null else c.getString(it) })
            }
        }

    @Test
    fun `user tables survive unchanged`() {
        for (table in listOf("weeks", "sessions", "session_exercises", "sets", "activity_sessions")) {
            val cols = before.columns(table) // the RN shape; Kotlin may only add columns
            assertTrue("$table lost columns", after.columns(table).containsAll(cols))
            assertEquals("$table rows", dump(before, table, cols), dump(after, table, cols))
        }
    }

    @Test
    fun `settings survive, except the revision which can only move up`() {
        val beforeSettings = dump(before, "settings", listOf("key", "value")).associate { it[0] to it[1] }
        val afterSettings = dump(after, "settings", listOf("key", "value")).associate { it[0] to it[1] }
        for ((key, value) in beforeSettings) {
            if (key == "seed_revision") {
                assertTrue((afterSettings[key]!!.toInt()) >= value!!.toInt())
            } else {
                assertEquals("setting $key", value, afterSettings[key])
            }
        }
    }

    @Test
    fun `templates are not rewritten when the device revision is current`() {
        val revision = before.scalarString("SELECT value FROM settings WHERE key = 'seed_revision'")?.toInt() ?: 0
        assumeTrue("device revision $revision is behind — a refresh is expected", revision >= SEED_REVISION)
        val cols = before.columns("session_template_exercises")
        // A plan the device has not seeded yet appends rows; the existing ones must not move.
        val beforeRows = dump(before, "session_template_exercises", cols)
        assertEquals(beforeRows, dump(after, "session_template_exercises", cols).take(beforeRows.size))
    }

    @Test
    fun `activities keep their ids and gain run and climb`() {
        val beforeActs = dump(before, "activities", listOf("id", "slug", "name"))
        val afterActs = dump(after, "activities", listOf("id", "slug", "name"))
        assertEquals(beforeActs, afterActs.take(beforeActs.size))
        assertTrue(afterActs.map { it[1] }.containsAll(listOf("surf", "altinha", "run", "climb")))
        assertTrue(after.columns("activity_sessions").contains("distance_km"))
    }

    @Test
    fun `the ported reads work on real data`() {
        val sessionsTotal = after.scalarLong("SELECT COUNT(*) FROM sessions")!!
        val viaWeeks = fetchPlans(after).sumOf { p -> fetchWeeksByPlan(after, p.id).sumOf { it.sessions.size } }
        assertEquals(sessionsTotal.toInt(), viaWeeks)
        assertEquals(after.scalarLong("SELECT COUNT(*) FROM activity_sessions")!!.toInt(), fetchActivitySessions(after).size)
        assertNotNull(fetchHomeSummary(after))
        val profileKeys = before.scalarLong("SELECT COUNT(*) FROM settings WHERE key LIKE 'profile_%'")!!
        if (profileKeys >= 4) assertNotNull(fetchProfile(after))
    }
}
