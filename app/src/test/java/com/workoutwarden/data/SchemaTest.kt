package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SchemaTest {
    @Test
    fun `creates all thirteen tables`() {
        val db = TestDb.empty()
        val tables = db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name") { it.str("name") }
        assertEquals(
            listOf(
                "activities", "activity_session_drills", "activity_sessions", "exercises", "plan_days", "plans", "session_exercises",
                "session_template_exercises", "session_templates", "sessions", "sets", "settings", "weeks",
            ),
            tables,
        )
    }

    @Test
    fun `activity_sessions has distance_km`() {
        assertTrue(TestDb.empty().columns("activity_sessions").contains("distance_km"))
    }

    @Test
    fun `applying the schema twice is a no-op`() {
        val db = TestDb.empty()
        applySchema(db)
        assertEquals(0L, db.scalarLong("SELECT COUNT(*) FROM plans"))
    }

    @Test(expected = SQLiteConstraintException::class)
    fun `foreign keys are enforced`() {
        TestDb.empty().exec("INSERT INTO sessions (week_id, day_index, session_name) VALUES (?, ?, ?)", 999L, 1, "Orphan")
    }

    @Test
    fun `typed binding round-trips null, double, boolean and text`() {
        val db = TestDb.fixture()
        val id = db.insert(
            "INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, distance_km, spot, note) VALUES (?, ?, ?, ?, ?, ?)",
            1L, "2026-10-03", null, 10.5, "Uluwatu", null,
        )
        val row = db.query("SELECT duration_minutes, distance_km, spot, note FROM activity_sessions WHERE id = ?", id) {
            listOf(it.intOrNull("duration_minutes"), it.doubleOrNull("distance_km"), it.strOrNull("spot"), it.strOrNull("note"))
        }.single()
        assertEquals(listOf(null, 10.5, "Uluwatu", null), row)
        db.exec("UPDATE weeks SET finished = ? WHERE plan_id = ?", true, 1L)
    }

    @Test
    fun `WardenDb opens an RN-created file in place with foreign keys on`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val file = ctx.getDatabasePath("rn-made.db").also { it.parentFile!!.mkdirs(); it.delete() }
        // What react-native-sqlite-storage leaves behind: user_version 0, our tables, user rows.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { rn ->
            rn.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT)")
            rn.execSQL("INSERT INTO settings (key, value) VALUES ('active_plan_id', '2')")
        }
        WardenDb(ctx, "rn-made.db").use { helper ->
            val db = helper.writableDatabase
            assertEquals("2", db.scalarString("SELECT value FROM settings WHERE key = 'active_plan_id'"))
            assertEquals(1L, db.scalarLong("PRAGMA foreign_keys"))
        }
    }

    @Test
    fun `a corrupt warden db is never deleted`() {
        // Android's DefaultDatabaseErrorHandler deletes a corrupt database file and opens
        // a fresh one — initDB would then seed an empty DB over the user's history.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val file = ctx.getDatabasePath("corrupt.db").also { it.parentFile!!.mkdirs() }
        val garbage = ByteArray(8192) { (it * 31 + 7).toByte() }
        file.writeBytes(garbage)
        try {
            WardenDb(ctx, "corrupt.db").use { it.writableDatabase }
        } catch (_: android.database.sqlite.SQLiteException) {
            // expected: the open fails and the startup error screen shows it
        }
        assertTrue("corrupt file was deleted", file.exists())
        assertTrue("corrupt file was replaced", file.readBytes().contentEquals(garbage))
    }
}
