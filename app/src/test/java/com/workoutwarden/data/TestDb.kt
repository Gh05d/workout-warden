package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

/** In-memory databases for Robolectric tests (native SQLite). */
object TestDb {
    /** Real schema, foreign keys on, no seeds. */
    fun empty(): SQLiteDatabase =
        SQLiteDatabase.create(null).also { db ->
            db.setForeignKeyConstraintsEnabled(true)
            applySchema(db)
        }

    /** Mirrors the RN tests' makeDb(): plan 1 'surf', activities 1 surf / 2 altinha,
     * active_plan_id = 1. No seeds. */
    fun fixture(): SQLiteDatabase =
        empty().also { db ->
            db.execSQL("INSERT INTO plans (id, slug, name, description) VALUES (1, 'surf', 'Surf', '5-day plan')")
            db.execSQL("INSERT INTO activities (id, slug, name) VALUES (1, 'surf', 'Surfing'), (2, 'altinha', 'Altinha')")
            db.execSQL("INSERT INTO settings (key, value) VALUES ('active_plan_id', '1')")
        }
}

fun SQLiteDatabase.scalarLong(sql: String): Long? =
    rawQuery(sql, null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

fun SQLiteDatabase.scalarString(sql: String): String? =
    rawQuery(sql, null).use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }

fun SQLiteDatabase.columns(table: String): List<String> =
    rawQuery("PRAGMA table_info($table)", null).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
    }
