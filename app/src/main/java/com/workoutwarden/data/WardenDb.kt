package com.workoutwarden.data

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Opens warden.db in the standard databases/ dir — the same file the RN app
 * wrote (/data/data/com.workoutwarden/databases/warden.db). Schema and seeds are
 * applied by [initDB] on every start, exactly like the RN app did; the RN file
 * has user_version 0, so onCreate also runs once on it and must stay a no-op.
 */
class WardenDb(context: Context, name: String? = DB_NAME) :
    SQLiteOpenHelper(context, name, null, VERSION, KeepCorruptFile) {
    init {
        // The RN plugin used a rollback journal; Android 9+ would otherwise switch the same
        // file to "compatibility WAL", and a raw-file backup could then miss writes still
        // sitting in warden.db-wal. Without WAL Android uses its default rollback-journal
        // mode (TRUNCATE in AOSP), which keeps the main file complete after every commit.
        setWriteAheadLoggingEnabled(false)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) = Unit

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object {
        const val DB_NAME = "warden.db"
        private const val VERSION = 1
    }
}

/** Android's DefaultDatabaseErrorHandler deletes a corrupt database and opens an empty
 * one — initDB would then seed a "fresh install" over the user's entire history. Doing
 * nothing instead makes the open fail: the startup error screen shows it and the file
 * stays on disk for recovery (e.g. via an export of the RN app's last backup). */
private object KeepCorruptFile : DatabaseErrorHandler {
    override fun onCorruption(dbObj: SQLiteDatabase) = Unit
}
