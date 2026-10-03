package com.workoutwarden.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Opens warden.db in the standard databases/ dir — the same file the RN app
 * wrote (/data/data/com.workoutwarden/databases/warden.db). Schema and seeds are
 * applied by [initDB] on every start, exactly like the RN app did; the RN file
 * has user_version 0, so onCreate also runs once on it and must stay a no-op.
 */
class WardenDb(context: Context, name: String? = DB_NAME) : SQLiteOpenHelper(context, name, null, VERSION) {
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
