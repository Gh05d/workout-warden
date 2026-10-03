package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase

fun fetchActivities(db: SQLiteDatabase): List<Activity> =
    db.query("SELECT id, slug, name FROM activities ORDER BY id ASC") {
        Activity(it.long("id"), it.str("slug"), it.str("name"))
    }
