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
    // No-op with a rollback journal; keeps a WAL-mode file complete just in case.
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
    File(db.path).inputStream().use { it.copyTo(out) }
}

private fun sidecars(f: File) = listOf("-wal", "-shm", "-journal").map { File(f.path + it) }

/** Copies [input] next to the live DB, validates it (structure + `quick_check`) and runs
 * [runInit] — schema/seed repair — on that copy. Only a copy that survived all of this
 * is swapped in (rename, with the old file kept as `.import-bak` until the new one is in
 * place). A rejected file, a failing repair or a failing swap never changes the live DB. */
internal fun importDb(helper: SQLiteOpenHelper, input: InputStream, runInit: (SQLiteDatabase) -> Unit) {
    val live = File(helper.writableDatabase.path)
    val tmp = File(live.parentFile, "${live.name}.import-tmp")
    val bak = File(live.parentFile, "${live.name}.import-bak")
    try {
        input.use { src ->
            val header = checkHeader(src)
            tmp.outputStream().use { out ->
                out.write(header)
                src.copyTo(out)
            }
        }
        validateImport(tmp)
        SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READWRITE, KeepFile).use { db ->
            db.setForeignKeyConstraintsEnabled(true)
            runInit(db)
        }
        sidecars(tmp).forEach(File::delete)
        helper.close()
        sidecars(live).forEach(File::delete)
        check(live.renameTo(bak)) { "Could not move the current database aside" }
        if (!tmp.renameTo(live)) {
            bak.renameTo(live)
            error("Could not replace the database file")
        }
        bak.delete()
    } finally {
        tmp.delete()
        sidecars(tmp).forEach(File::delete)
    }
    helper.writableDatabase
}

private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

/** Reads the 16-byte SQLite header off [src] and rejects anything else right there — a
 * mis-picked video is never copied into internal storage. Returns the bytes read. */
private fun checkHeader(src: InputStream): ByteArray {
    val header = ByteArray(SQLITE_MAGIC.size)
    var n = 0
    while (n < header.size) {
        val r = src.read(header, n, header.size - n)
        if (r < 0) break
        n += r
    }
    if (n == 0) throw ImportRejected("The picked file is empty.")
    if (n < header.size || !header.contentEquals(SQLITE_MAGIC)) {
        throw ImportRejected("This file is not a Workout Warden database.")
    }
    return header
}

private object KeepFile : DatabaseErrorHandler {
    override fun onCorruption(dbObj: SQLiteDatabase) = Unit
}

internal fun validateImport(file: File) {
    val (tables, check) = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, KeepFile).use { db ->
            val names = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet<String> { while (c.moveToNext()) add(c.getString(0)) }
            }
            // A damaged page in a file of the right length still lists its tables fine.
            val qc = db.rawQuery("PRAGMA quick_check", null).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            names to qc
        }
    } catch (_: SQLiteException) {
        // SQLite's own text ("code 26 SQLITE_NOTADB … while compiling …") means nothing to the user.
        throw ImportRejected("This file is not a readable Workout Warden database.")
    }
    if (check != "ok") throw ImportRejected("This Workout Warden backup is damaged and can't be imported.")
    if (!tables.containsAll(REQUIRED_TABLES)) {
        throw ImportRejected(
            "This file is not a Workout Warden database from this app version " +
                "(v1 exports need the CLI legacy importer first).",
        )
    }
}
