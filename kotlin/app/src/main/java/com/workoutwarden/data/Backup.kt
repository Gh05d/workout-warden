package com.workoutwarden.data

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** The picked file is not a v2 Workout Warden database. The live DB is untouched. */
class ImportRejected(message: String) : Exception(message)

private val REQUIRED_TABLES = setOf("session_exercises", "plans", "session_templates")

/** Backup = the raw SQLite file, exactly like the RN app's warden-exported.db. */
internal fun exportDb(helper: SQLiteOpenHelper, out: OutputStream) {
    val db = helper.writableDatabase
    // No-op in journal mode DELETE; keeps a WAL-mode file complete just in case.
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
    File(db.path).inputStream().use { it.copyTo(out) }
}

/** Copies [input] next to the live DB, validates it, then swaps it in atomically
 * (rename) and runs [runInit] — schema/seed repair for files missing pieces. A
 * rejected or failing import never touches the live file. */
internal fun importDb(helper: SQLiteOpenHelper, input: InputStream, runInit: (SQLiteDatabase) -> Unit) {
    val live = File(helper.writableDatabase.path)
    val tmp = File(live.parentFile, "${live.name}.import-tmp")
    try {
        input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
        validateImport(tmp)
        helper.close()
        for (suffix in listOf("-wal", "-shm", "-journal")) File(live.path + suffix).delete()
        check(tmp.renameTo(live)) { "Could not replace the database file" }
        runInit(helper.writableDatabase)
    } finally {
        tmp.delete()
    }
}

private object KeepFile : DatabaseErrorHandler {
    override fun onCorruption(dbObj: SQLiteDatabase) = Unit
}

internal fun validateImport(file: File) {
    val tables = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, KeepFile).use { db ->
            db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet<String> { while (c.moveToNext()) add(c.getString(0)) }
            }
        }
    } catch (e: SQLiteException) {
        throw ImportRejected("Not a Workout Warden database (${e.message}).")
    }
    if (!tables.containsAll(REQUIRED_TABLES)) {
        throw ImportRejected(
            "This file is not a Workout Warden database from this app version " +
                "(v1 exports need the CLI legacy importer first).",
        )
    }
}
