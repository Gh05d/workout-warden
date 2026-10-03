package com.workoutwarden.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement

/** Typed binding: Long/Int/Boolean → INTEGER, Double → REAL, String → TEXT, null → NULL. */
internal fun SQLiteStatement.bindAll(args: Array<out Any?>) {
    args.forEachIndexed { i, a ->
        val idx = i + 1
        when (a) {
            null -> bindNull(idx)
            is Long -> bindLong(idx, a)
            is Int -> bindLong(idx, a.toLong())
            is Boolean -> bindLong(idx, if (a) 1L else 0L)
            is Double -> bindDouble(idx, a)
            is String -> bindString(idx, a)
            else -> throw IllegalArgumentException("unsupported bind type ${a.javaClass.simpleName}")
        }
    }
}

/** INSERT; returns the new rowid. */
internal fun SQLiteDatabase.insert(sql: String, vararg args: Any?): Long =
    compileStatement(sql).use { st ->
        st.bindAll(args)
        st.executeInsert()
    }

/** UPDATE/DELETE/upsert; returns the number of affected rows. DDL goes through execSQL. */
internal fun SQLiteDatabase.exec(sql: String, vararg args: Any?): Int =
    compileStatement(sql).use { st ->
        st.bindAll(args)
        st.executeUpdateDelete()
    }

/** SELECT. Android binds query args as TEXT; SQLite applies the column's INTEGER
 * affinity before comparing, so `id = ?` with "3" matches 3 (also inside IN (…)).
 * Reads never bind NULL or REAL — writes do, and those go through [exec]/[insert]. */
internal inline fun <T> SQLiteDatabase.query(sql: String, vararg args: Any, mapRow: (Cursor) -> T): List<T> =
    rawQuery(sql, Array(args.size) { args[it].toString() }).use { c ->
        val out = ArrayList<T>(c.count)
        while (c.moveToNext()) out += mapRow(c)
        out
    }

internal inline fun SQLiteDatabase.forEachRow(sql: String, vararg args: Any, block: (Cursor) -> Unit) {
    rawQuery(sql, Array(args.size) { args[it].toString() }).use { c ->
        while (c.moveToNext()) block(c)
    }
}

/** Nests: Android turns an inner begin/end into part of the outer transaction. */
internal inline fun <T> SQLiteDatabase.inTransaction(block: () -> T): T {
    beginTransaction()
    try {
        val result = block()
        setTransactionSuccessful()
        return result
    } finally {
        endTransaction()
    }
}

internal fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))

internal fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))

internal fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col))

internal fun Cursor.bool(col: String): Boolean = getInt(getColumnIndexOrThrow(col)) != 0

internal fun Cursor.strOrNull(col: String): String? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getString(it) }

internal fun Cursor.intOrNull(col: String): Int? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getInt(it) }

internal fun Cursor.longOrNull(col: String): Long? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }

internal fun Cursor.doubleOrNull(col: String): Double? =
    getColumnIndexOrThrow(col).let { if (isNull(it)) null else getDouble(it) }
