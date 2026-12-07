package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.workoutwarden.domain.normalizeLegacyNote
import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.SEED_REVISION
import com.workoutwarden.seeds.SeedBundle
import com.workoutwarden.seeds.validateSeed

/**
 * The startup gate's work: schema + seeds, on every start. One transaction — a
 * failure anywhere (validator, constraint, crash) leaves the DB exactly as it was,
 * never half-seeded. (The RN app ran the same statements without a transaction.)
 */
fun initDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION) {
    validateSeed(bundle) // fail fast, before the transaction even starts
    db.inTransaction {
        applySchema(db)
        seedDB(db, bundle, seedRevision)
    }
}

// Lightweight in-place migrations for installs whose tables pre-date a column.
// SQLite throws "duplicate column" when it already exists — the success path on
// fresh installs (CREATE TABLE already has it), so the exception is swallowed.
private val COLUMN_MIGRATIONS = listOf(
    "ALTER TABLE exercises ADD COLUMN description TEXT",
    "ALTER TABLE activity_sessions ADD COLUMN rating INTEGER",
    "ALTER TABLE activity_sessions ADD COLUMN kcal INTEGER",
    "ALTER TABLE sessions ADD COLUMN kcal INTEGER",
    "ALTER TABLE activity_sessions ADD COLUMN distance_km REAL",
    "ALTER TABLE session_templates ADD COLUMN equipment TEXT",
)

/** Ported from databaseService.ts:seedDB. Call through [initDB] (transaction + schema). */
fun seedDB(db: SQLiteDatabase, bundle: SeedBundle = SeedBundle.DEFAULT, seedRevision: Int = SEED_REVISION) {
    validateSeed(bundle)
    for (sql in COLUMN_MIGRATIONS) {
        try {
            db.execSQL(sql)
        } catch (_: SQLiteException) {
            // column already exists
        }
    }
    migrateLegacyNotes(db)

    // session_templates are write-once: when the seed revision moves ahead of the
    // stored one, refresh template content in place. Safe for user data — weeks,
    // sessions and sets hang off session_exercises, a copy taken at week creation.
    val storedRevision = getSetting(db, "seed_revision")?.toIntOrNull() ?: 0
    val isFreshInstall = db.query("SELECT COUNT(*) AS n FROM plans") { it.long("n") }.single() == 0L
    val refreshTemplates = !isFreshInstall && storedRevision < seedRevision

    // 1. Exercise catalogue: grows, never shrinks.
    for (ex in bundle.exercises) {
        db.exec(
            """INSERT INTO exercises (slug, name, video, description) VALUES (?, ?, ?, ?)
               ON CONFLICT(slug) DO UPDATE SET name = excluded.name, video = excluded.video, description = excluded.description""",
            ex.slug, ex.name, ex.video, ex.description,
        )
    }
    // 1b. Activity catalogue: grows, never shrinks, revision-independent.
    for (act in bundle.activities) {
        db.exec(
            "INSERT INTO activities (slug, name) VALUES (?, ?) ON CONFLICT(slug) DO UPDATE SET name = excluded.name",
            act.slug, act.name,
        )
    }

    for (plan in bundle.plans) {
        // 2. Plan: insert if missing; refresh name/description on a revision bump.
        val existingPlanId = db.query("SELECT id FROM plans WHERE slug = ?", plan.slug) { it.long("id") }.firstOrNull()
        val planId = if (existingPlanId == null) {
            db.insert("INSERT INTO plans (slug, name, description) VALUES (?, ?, ?)", plan.slug, plan.name, plan.description)
        } else {
            if (refreshTemplates) {
                db.exec("UPDATE plans SET name = ?, description = ? WHERE id = ?", plan.name, plan.description, existingPlanId)
            }
            existingPlanId
        }

        // 3. Templates: insert missing slugs; on a bump rewrite existing prescriptions.
        val templateIdBySlug = HashMap<String, Long>()
        for (tpl in plan.sessionTemplates) {
            val existingTplId = db.query("SELECT id FROM session_templates WHERE slug = ?", tpl.slug) { it.long("id") }.firstOrNull()
            val tplId = if (existingTplId == null) {
                db.insert("INSERT INTO session_templates (slug, name) VALUES (?, ?)", tpl.slug, tpl.name)
                    .also { insertTemplateExercises(db, it, tpl.exercises) }
            } else {
                if (refreshTemplates) {
                    db.exec("UPDATE session_templates SET name = ? WHERE id = ?", tpl.name, existingTplId)
                    db.exec("DELETE FROM session_template_exercises WHERE session_template_id = ?", existingTplId)
                    insertTemplateExercises(db, existingTplId, tpl.exercises)
                }
                existingTplId
            }
            // Equipment is display-only (read live by the day page, never copied into a
            // week), so like exercise names it follows the seed on every start.
            db.exec("UPDATE session_templates SET equipment = ? WHERE id = ?", tpl.equipment.joinToString("\n").ifEmpty { null }, tplId)
            templateIdBySlug[tpl.slug] = tplId
        }

        // 4. plan_days: insert missing (plan_id, day_index); on a bump re-point existing days.
        for (day in plan.days) {
            val tplId = templateIdBySlug.getValue(day.sessionTemplateSlug)
            val dayId = db.query("SELECT id FROM plan_days WHERE plan_id = ? AND day_index = ?", planId, day.dayIndex) { it.long("id") }.firstOrNull()
            if (dayId == null) {
                db.exec(
                    "INSERT INTO plan_days (plan_id, session_template_id, day_index, weekday_label) VALUES (?, ?, ?, ?)",
                    planId, tplId, day.dayIndex, day.weekdayLabel,
                )
            } else if (refreshTemplates) {
                db.exec("UPDATE plan_days SET session_template_id = ?, weekday_label = ? WHERE id = ?", tplId, day.weekdayLabel, dayId)
            }
        }
    }

    // 5. Record the revision we just seeded/refreshed to.
    setSetting(db, "seed_revision", seedRevision.toString())

    // 6. Default active_plan_id to the first seeded plan if not set yet.
    if (getSetting(db, "active_plan_id") == null && bundle.plans.isNotEmpty()) {
        db.query("SELECT id FROM plans WHERE slug = ? LIMIT 1", bundle.plans.first().slug) { it.long("id") }
            .firstOrNull()
            ?.let { setSetting(db, "active_plan_id", it.toString()) }
    }
}

/** Writes a template's prescription rows. Callers must have cleared existing rows —
 * session_template_exercises has no natural key to upsert on. */
private fun insertTemplateExercises(db: SQLiteDatabase, templateId: Long, exercises: List<ExercisePrescription>) {
    for (ex in exercises) {
        val exId = db.query("SELECT id FROM exercises WHERE slug = ?", ex.exerciseSlug) { it.long("id") }.single()
        db.exec(
            """INSERT INTO session_template_exercises
                 (session_template_id, exercise_id, order_index, circuit_index, circuit_rounds,
                  prescribed_reps, prescribed_seconds, prescribed_sets, per_side, as_maximum, hint)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            templateId, exId, ex.orderIndex, ex.circuitIndex, ex.circuitRounds,
            ex.prescribedReps, ex.prescribedSeconds, ex.prescribedSets, ex.perSide, ex.asMaximum, ex.hint,
        )
    }
}

/** One-shot: notes hand-written as "- item" lines lose their bullets (the list UI
 * renders its own). Guarded by a settings key — running twice would strip a later
 * note that deliberately starts with "- ". */
private fun migrateLegacyNotes(db: SQLiteDatabase) {
    if (getSetting(db, "note_list_migrated") != null) return
    val rows = db.query("SELECT id, note FROM activity_sessions WHERE note IS NOT NULL") { it.long("id") to it.str("note") }
    for ((id, note) in rows) {
        val normalized = normalizeLegacyNote(note)
        if (normalized != note) db.exec("UPDATE activity_sessions SET note = ? WHERE id = ?", normalized.ifEmpty { null }, id)
    }
    setSetting(db, "note_list_migrated", "1")
}
