import {SQLiteDatabase, openDatabase} from 'react-native-sqlite-storage';
import * as RNFS from '@dr.pogodin/react-native-fs';
import {Alert} from 'react-native';
import {ACTIVITIES, EXERCISES, PLANS, SEED_REVISION} from '../seeds';
import {validateSeed} from './seedValidator';
import {normalizeLegacyNote} from './activityLog';
import {
  activityMet,
  bmrKcalPerDay,
  estimateKcal,
  STRENGTH_MET,
} from './calories';
import type {
  ExercisePrescription,
  Plan,
  PlanDay,
  Session,
  ExerciseInstance,
  Week,
  Activity,
  ActivitySession,
  ActivitySessionDraft,
  UserProfile,
} from './types';
import type {ActivityDayEntry} from '../components/heatmapMath';

const DB_NAME = 'warden.db';
const DB_PATH_ANDROID = '/data/data/com.workoutwarden/databases/warden.db';

export async function getDBConnection(): Promise<SQLiteDatabase> {
  const db = await openDatabase({name: DB_NAME, location: 'default'});
  await db.executeSql('PRAGMA foreign_keys = ON;');
  return db;
}

const SCHEMA: string[] = [
  `CREATE TABLE IF NOT EXISTS plans (
     id          INTEGER PRIMARY KEY AUTOINCREMENT,
     slug        TEXT NOT NULL UNIQUE,
     name        TEXT NOT NULL,
     description TEXT,
     created_at  DATETIME DEFAULT (datetime('now'))
   )`,
  `CREATE TABLE IF NOT EXISTS session_templates (
     id   INTEGER PRIMARY KEY AUTOINCREMENT,
     slug TEXT NOT NULL UNIQUE,
     name TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS plan_days (
     id                  INTEGER PRIMARY KEY AUTOINCREMENT,
     plan_id             INTEGER NOT NULL REFERENCES plans(id) ON DELETE CASCADE,
     session_template_id INTEGER NOT NULL REFERENCES session_templates(id),
     day_index           INTEGER NOT NULL,
     weekday_label       TEXT,
     UNIQUE(plan_id, day_index)
   )`,
  `CREATE TABLE IF NOT EXISTS exercises (
     id          INTEGER PRIMARY KEY AUTOINCREMENT,
     slug        TEXT NOT NULL UNIQUE,
     name        TEXT NOT NULL,
     video       TEXT,
     description TEXT
   )`,
  `CREATE TABLE IF NOT EXISTS session_template_exercises (
     id                  INTEGER PRIMARY KEY AUTOINCREMENT,
     session_template_id INTEGER NOT NULL REFERENCES session_templates(id) ON DELETE CASCADE,
     exercise_id         INTEGER NOT NULL REFERENCES exercises(id),
     order_index         INTEGER NOT NULL,
     circuit_index       INTEGER,
     circuit_rounds      INTEGER,
     prescribed_reps     INTEGER,
     prescribed_seconds  INTEGER,
     prescribed_sets     INTEGER NOT NULL DEFAULT 1 CHECK(prescribed_sets >= 1),
     per_side            BOOLEAN NOT NULL DEFAULT 0,
     as_maximum          BOOLEAN NOT NULL DEFAULT 0,
     hint                TEXT,
     UNIQUE(session_template_id, order_index)
   )`,
  `CREATE TABLE IF NOT EXISTS weeks (
     id         INTEGER PRIMARY KEY AUTOINCREMENT,
     plan_id    INTEGER NOT NULL REFERENCES plans(id),
     created_at DATETIME DEFAULT (datetime('now')),
     finished   BOOLEAN NOT NULL DEFAULT 0
   )`,
  `CREATE TABLE IF NOT EXISTS sessions (
     id            INTEGER PRIMARY KEY AUTOINCREMENT,
     week_id       INTEGER NOT NULL REFERENCES weeks(id) ON DELETE CASCADE,
     day_index     INTEGER NOT NULL,
     weekday_label TEXT,
     session_name  TEXT NOT NULL,
     trained_at    DATETIME,
     finished      BOOLEAN NOT NULL DEFAULT 0,
     notes         TEXT,
     kcal          INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS session_exercises (
     id                 INTEGER PRIMARY KEY AUTOINCREMENT,
     session_id         INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
     exercise_id        INTEGER NOT NULL REFERENCES exercises(id),
     order_index        INTEGER NOT NULL,
     circuit_index      INTEGER,
     circuit_rounds     INTEGER,
     prescribed_reps    INTEGER,
     prescribed_seconds INTEGER,
     prescribed_sets    INTEGER NOT NULL DEFAULT 1 CHECK(prescribed_sets >= 1),
     per_side           BOOLEAN NOT NULL DEFAULT 0,
     as_maximum         BOOLEAN NOT NULL DEFAULT 0,
     hint               TEXT,
     finished           BOOLEAN NOT NULL DEFAULT 0
   )`,
  `CREATE TABLE IF NOT EXISTS sets (
     id                  INTEGER PRIMARY KEY AUTOINCREMENT,
     session_exercise_id INTEGER NOT NULL REFERENCES session_exercises(id) ON DELETE CASCADE,
     set_index           INTEGER NOT NULL,
     weight              REAL,
     reps                INTEGER,
     seconds             INTEGER,
     UNIQUE(session_exercise_id, set_index)
   )`,
  `CREATE TABLE IF NOT EXISTS settings (
     key   TEXT PRIMARY KEY,
     value TEXT
   )`,
  `CREATE TABLE IF NOT EXISTS activities (
     id   INTEGER PRIMARY KEY AUTOINCREMENT,
     slug TEXT NOT NULL UNIQUE,
     name TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS activity_sessions (
     id               INTEGER PRIMARY KEY AUTOINCREMENT,
     activity_id      INTEGER NOT NULL REFERENCES activities(id),
     performed_at     TEXT NOT NULL,
     duration_minutes INTEGER,
     spot             TEXT,
     note             TEXT,
     rating           INTEGER,
     kcal             INTEGER,
     created_at       DATETIME DEFAULT (datetime('now'))
   )`,
  `CREATE INDEX IF NOT EXISTS idx_plan_days_plan      ON plan_days(plan_id, day_index)`,
  `CREATE INDEX IF NOT EXISTS idx_ste_template        ON session_template_exercises(session_template_id, order_index)`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_week       ON sessions(week_id, day_index)`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_trained    ON sessions(trained_at)`,
  `CREATE INDEX IF NOT EXISTS idx_se_session          ON session_exercises(session_id, order_index)`,
  `CREATE INDEX IF NOT EXISTS idx_se_exercise         ON session_exercises(exercise_id)`,
  `CREATE INDEX IF NOT EXISTS idx_sets_se             ON sets(session_exercise_id, set_index)`,
  `CREATE INDEX IF NOT EXISTS idx_actsess_date     ON activity_sessions(performed_at)`,
  `CREATE INDEX IF NOT EXISTS idx_actsess_activity ON activity_sessions(activity_id, performed_at)`,
];

// Writes a template's prescription rows. Callers must have cleared any existing
// rows for this template first — session_template_exercises has no natural key
// to upsert on.
async function insertTemplateExercises(
  db: SQLiteDatabase,
  templateId: number,
  exercises: ExercisePrescription[],
): Promise<void> {
  for (const ex of exercises) {
    const [exRow] = await db.executeSql(
      `SELECT id FROM exercises WHERE slug = ?`,
      [ex.exercise_slug],
    );
    const exId = exRow.rows.item(0).id as number;
    await db.executeSql(
      `INSERT INTO session_template_exercises
         (session_template_id, exercise_id, order_index, circuit_index, circuit_rounds,
          prescribed_reps, prescribed_seconds, prescribed_sets, per_side, as_maximum, hint)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        templateId,
        exId,
        ex.order_index,
        ex.circuit_index ?? null,
        ex.circuit_rounds ?? null,
        ex.prescribed_reps ?? null,
        ex.prescribed_seconds ?? null,
        ex.prescribed_sets,
        ex.per_side ? 1 : 0,
        ex.as_maximum ? 1 : 0,
        ex.hint ?? null,
      ],
    );
  }
}

export async function seedDB(db: SQLiteDatabase): Promise<void> {
  validateSeed({
    exercises: [...EXERCISES],
    plans: [...PLANS],
    activities: [...ACTIVITIES],
  });

  // 0. Lightweight in-place migration: add the description column for installs
  // that pre-date its introduction. SQLite throws "duplicate column" if it
  // already exists — that's the success path on fresh installs, so swallow it.
  try {
    await db.executeSql(`ALTER TABLE exercises ADD COLUMN description TEXT`);
  } catch {
    /* column already exists */
  }
  try {
    await db.executeSql(
      `ALTER TABLE activity_sessions ADD COLUMN rating INTEGER`,
    );
  } catch {
    /* column already exists */
  }
  try {
    await db.executeSql(
      `ALTER TABLE activity_sessions ADD COLUMN kcal INTEGER`,
    );
  } catch {
    /* column already exists */
  }
  try {
    await db.executeSql(`ALTER TABLE sessions ADD COLUMN kcal INTEGER`);
  } catch {
    /* column already exists */
  }

  // 0c. One-shot note-list migration: notes hand-written as "- item" lines in
  // the old multiline field lose their bullets (the list UI renders its own).
  // Guarded by a settings key — it must never run twice, or a later note
  // deliberately starting with "- " would get stripped as well.
  const [noteMig] = await db.executeSql(
    `SELECT value FROM settings WHERE key = 'note_list_migrated'`,
  );
  if (noteMig.rows.length === 0) {
    const [legacy] = await db.executeSql(
      `SELECT id, note FROM activity_sessions WHERE note IS NOT NULL`,
    );
    for (let i = 0; i < legacy.rows.length; i++) {
      const row = legacy.rows.item(i);
      const normalized = normalizeLegacyNote(row.note);
      if (normalized !== row.note) {
        await db.executeSql(
          `UPDATE activity_sessions SET note = ? WHERE id = ?`,
          [normalized.length > 0 ? normalized : null, row.id],
        );
      }
    }
    await db.executeSql(
      `INSERT INTO settings (key, value) VALUES ('note_list_migrated', '1')
       ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
    );
  }

  // 0b. Seed revision: session_templates are write-once, so a device that already
  // seeded a plan would keep its old prescriptions forever. When the seed revision
  // moves ahead of the stored one, refresh template content in place. Safe for user
  // data — weeks/sessions/sets hang off session_exercises, a copy taken at week
  // creation, and are never read back from the template.
  const [revRow] = await db.executeSql(
    `SELECT value FROM settings WHERE key = 'seed_revision'`,
  );
  const storedRevision =
    revRow.rows.length > 0 ? Number(revRow.rows.item(0).value) : 0;
  // A fresh install has no plans yet — nothing to refresh, just record the revision.
  const [planCount] = await db.executeSql(`SELECT COUNT(*) AS n FROM plans`);
  const isFreshInstall = planCount.rows.item(0).n === 0;
  const refreshTemplates = !isFreshInstall && storedRevision < SEED_REVISION;

  // 1. Upsert exercises (catalogue grows, never shrinks)
  for (const ex of EXERCISES) {
    await db.executeSql(
      `INSERT INTO exercises (slug, name, video, description) VALUES (?, ?, ?, ?)
       ON CONFLICT(slug) DO UPDATE SET
         name = excluded.name,
         video = excluded.video,
         description = excluded.description`,
      [ex.slug, ex.name, ex.video ?? null, ex.description ?? null],
    );
  }

  // 1b. Upsert activities (catalogue grows, never shrinks; revision-independent)
  for (const act of ACTIVITIES) {
    await db.executeSql(
      `INSERT INTO activities (slug, name) VALUES (?, ?)
       ON CONFLICT(slug) DO UPDATE SET name = excluded.name`,
      [act.slug, act.name],
    );
  }

  // 2. Per plan: insert if missing; refresh name/description on a revision bump
  for (const plan of PLANS) {
    const [planRes] = await db.executeSql(
      `SELECT id FROM plans WHERE slug = ?`,
      [plan.slug],
    );
    let planId: number;
    if (planRes.rows.length === 0) {
      const [ins] = await db.executeSql(
        `INSERT INTO plans (slug, name, description) VALUES (?, ?, ?)`,
        [plan.slug, plan.name, plan.description ?? null],
      );
      planId = ins.insertId;
    } else {
      planId = planRes.rows.item(0).id;
      if (refreshTemplates) {
        await db.executeSql(
          `UPDATE plans SET name = ?, description = ? WHERE id = ?`,
          [plan.name, plan.description ?? null, planId],
        );
      }
    }

    // 3. session_templates: insert missing slugs; on a revision bump, rewrite the
    // prescriptions of the ones that already exist (write-once otherwise)
    const templateIdBySlug = new Map<string, number>();
    for (const tpl of plan.session_templates) {
      const [tplRes] = await db.executeSql(
        `SELECT id FROM session_templates WHERE slug = ?`,
        [tpl.slug],
      );
      let tplId: number;
      if (tplRes.rows.length === 0) {
        const [ins] = await db.executeSql(
          `INSERT INTO session_templates (slug, name) VALUES (?, ?)`,
          [tpl.slug, tpl.name],
        );
        tplId = ins.insertId;
        await insertTemplateExercises(db, tplId, tpl.exercises);
      } else {
        tplId = tplRes.rows.item(0).id;
        if (refreshTemplates) {
          await db.executeSql(
            `UPDATE session_templates SET name = ? WHERE id = ?`,
            [tpl.name, tplId],
          );
          await db.executeSql(
            `DELETE FROM session_template_exercises WHERE session_template_id = ?`,
            [tplId],
          );
          await insertTemplateExercises(db, tplId, tpl.exercises);
        }
      }
      templateIdBySlug.set(tpl.slug, tplId);
    }

    // 4. plan_days: insert missing (plan_id, day_index); on a revision bump also
    // re-point existing days, in case a day now maps to a different template
    for (const day of plan.days) {
      const [dayRes] = await db.executeSql(
        `SELECT id FROM plan_days WHERE plan_id = ? AND day_index = ?`,
        [planId, day.day_index],
      );
      const tplId = templateIdBySlug.get(day.session_template_slug)!;
      if (dayRes.rows.length === 0) {
        await db.executeSql(
          `INSERT INTO plan_days (plan_id, session_template_id, day_index, weekday_label) VALUES (?, ?, ?, ?)`,
          [planId, tplId, day.day_index, day.weekday_label ?? null],
        );
      } else if (refreshTemplates) {
        await db.executeSql(
          `UPDATE plan_days SET session_template_id = ?, weekday_label = ? WHERE id = ?`,
          [tplId, day.weekday_label ?? null, dayRes.rows.item(0).id],
        );
      }
    }
  }

  // 5. Record the revision we just seeded/refreshed to
  await db.executeSql(
    `INSERT INTO settings (key, value) VALUES ('seed_revision', ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
    [String(SEED_REVISION)],
  );

  // 6. Default active_plan_id to the first seeded plan if not already set
  const [active] = await db.executeSql(
    `SELECT value FROM settings WHERE key = 'active_plan_id'`,
  );
  if (active.rows.length === 0 && PLANS.length > 0) {
    const [first] = await db.executeSql(
      `SELECT id FROM plans WHERE slug = ? LIMIT 1`,
      [PLANS[0].slug],
    );
    if (first.rows.length > 0) {
      await db.executeSql(
        `INSERT INTO settings (key, value) VALUES ('active_plan_id', ?)`,
        [String(first.rows.item(0).id)],
      );
    }
  }
}

export async function initDB(): Promise<void> {
  const db = await getDBConnection();
  for (const stmt of SCHEMA) {
    await db.executeSql(stmt);
  }
  await seedDB(db);
}

// Stub exports kept temporarily so consuming files keep type-checking.
// Each is replaced by a real implementation in tasks 12-15.
export async function exportDatabase(): Promise<void> {
  const exportPath = `${RNFS.DownloadDirectoryPath}/warden-exported.db`;
  try {
    await RNFS.copyFile(DB_PATH_ANDROID, exportPath);
    Alert.alert('Success', `Database exported to ${exportPath}`);
  } catch (error) {
    Alert.alert('Export failed', (error as Error)?.message);
  }
}

export async function importDatabase(importPath: string): Promise<void> {
  const tempPath = `${DB_PATH_ANDROID}.import-tmp`;
  try {
    // Copy to a tmp location first, then sanity-check the schema before
    // clobbering the live DB. Prevents v1-format exports from corrupting
    // the app's internal state.
    await RNFS.copyFile(importPath, tempPath);
    const tmp = await openDatabase({
      name: 'warden.db.import-tmp',
      location: 'default',
    });
    const [check] = await tmp.executeSql(
      `SELECT name FROM sqlite_master WHERE type='table' AND name IN ('session_exercises','plans','session_templates')`,
    );
    await tmp.close();
    if (check.rows.length < 3) {
      throw new Error(
        'This file is from an older app version (v1). Use the CLI legacy importer first (`npm run import:legacy <source.db> <target.db>`) to convert it to the v2 schema, then import the resulting file.',
      );
    }

    // Schema looks OK — replace the live DB
    const db = await getDBConnection();
    await db.close();
    await RNFS.copyFile(tempPath, DB_PATH_ANDROID);

    // Re-run initDB so the v2 schema (CREATE TABLE IF NOT EXISTS) covers
    // any tables the imported file is missing, seedDB fills in Surf/
    // Strength if absent, and active_plan_id gets defaulted.
    await initDB();
    Alert.alert('Success', 'Database imported successfully');
  } catch (error) {
    Alert.alert('Import failed', (error as Error)?.message);
  } finally {
    // Best-effort cleanup of the tmp copy
    try {
      await RNFS.unlink(tempPath);
    } catch {
      /* tmp may not exist, ignore */
    }
  }
}

// ---------- Plan reads ----------

export async function fetchPlans(db: SQLiteDatabase): Promise<Plan[]> {
  const [res] = await db.executeSql(
    `SELECT id, slug, name, description FROM plans ORDER BY id ASC`,
  );
  return res.rows.raw();
}

export async function getSetting(
  db: SQLiteDatabase,
  key: string,
): Promise<string | null> {
  const [res] = await db.executeSql(
    `SELECT value FROM settings WHERE key = ?`,
    [key],
  );
  if (res.rows.length === 0) return null;
  return res.rows.item(0).value as string;
}

export async function setSetting(
  db: SQLiteDatabase,
  key: string,
  value: string,
): Promise<void> {
  await db.executeSql(
    `INSERT INTO settings (key, value) VALUES (?, ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
    [key, value],
  );
}

export async function fetchActivePlanId(
  db: SQLiteDatabase,
): Promise<number | null> {
  const value = await getSetting(db, 'active_plan_id');
  return value == null ? null : Number(value);
}

export async function setActivePlanId(
  db: SQLiteDatabase,
  planId: number,
): Promise<void> {
  await setSetting(db, 'active_plan_id', String(planId));
}

// ---------- User profile ----------

const PROFILE_KEYS = {
  weightKg: 'profile_weight_kg',
  heightCm: 'profile_height_cm',
  birthYear: 'profile_birth_year',
  sex: 'profile_sex',
  sessionMinutes: 'profile_session_minutes',
} as const;

export async function fetchProfile(
  db: SQLiteDatabase,
): Promise<UserProfile | null> {
  const [res] = await db.executeSql(
    `SELECT key, value FROM settings WHERE key IN (?, ?, ?, ?, ?)`,
    [
      PROFILE_KEYS.weightKg,
      PROFILE_KEYS.heightCm,
      PROFILE_KEYS.birthYear,
      PROFILE_KEYS.sex,
      PROFILE_KEYS.sessionMinutes,
    ],
  );
  const map = new Map<string, string>();
  for (const row of res.rows.raw()) map.set(row.key, row.value);
  const weightKg = Number(map.get(PROFILE_KEYS.weightKg));
  const heightCm = Number(map.get(PROFILE_KEYS.heightCm));
  const birthYear = Number(map.get(PROFILE_KEYS.birthYear));
  const sex = map.get(PROFILE_KEYS.sex);
  if (
    !Number.isFinite(weightKg) ||
    weightKg <= 0 ||
    !Number.isFinite(heightCm) ||
    heightCm <= 0 ||
    !Number.isFinite(birthYear) ||
    birthYear <= 0 ||
    (sex !== 'male' && sex !== 'female')
  ) {
    return null;
  }
  const sessionMinutes = Number(map.get(PROFILE_KEYS.sessionMinutes));
  return {
    weightKg,
    heightCm,
    birthYear,
    sex,
    sessionMinutes:
      Number.isFinite(sessionMinutes) && sessionMinutes > 0
        ? sessionMinutes
        : 60,
  };
}

/** Persists the profile, then backfills kcal snapshots for rows that never
 * had one (kcal IS NULL). Existing snapshots are deliberately untouched —
 * per-entry kcal is frozen at write time; profile edits only fill gaps. */
export async function saveProfile(
  db: SQLiteDatabase,
  profile: UserProfile,
): Promise<void> {
  await setSetting(db, PROFILE_KEYS.weightKg, String(profile.weightKg));
  await setSetting(db, PROFILE_KEYS.heightCm, String(profile.heightCm));
  await setSetting(db, PROFILE_KEYS.birthYear, String(profile.birthYear));
  await setSetting(db, PROFILE_KEYS.sex, profile.sex);
  await setSetting(
    db,
    PROFILE_KEYS.sessionMinutes,
    String(profile.sessionMinutes),
  );

  const year = new Date().getFullYear();
  const bmr = bmrKcalPerDay(profile, year);
  const activities = await fetchActivities(db);
  for (const a of activities) {
    const perMinute = (activityMet(a.slug) * bmr) / 24 / 60;
    // A nonsense profile (e.g. drives BMR negative) must not write 0/negative
    // kcal over existing NULLs — skip the backfill for this activity entirely.
    if (!(perMinute > 0)) continue;
    await db.executeSql(
      `UPDATE activity_sessions
       SET kcal = CAST(ROUND(duration_minutes * ?) AS INTEGER)
       WHERE kcal IS NULL AND duration_minutes IS NOT NULL AND duration_minutes > 0 AND activity_id = ?`,
      [perMinute, a.id],
    );
  }
  const sessionKcal = estimateKcal(
    STRENGTH_MET,
    profile.sessionMinutes,
    profile,
    year,
  );
  // estimateKcal returns null for the same nonsense-profile case — writing
  // NULL over NULL is harmless, but skip the UPDATE outright for clarity.
  if (sessionKcal != null) {
    await db.executeSql(
      `UPDATE sessions SET kcal = ? WHERE kcal IS NULL AND finished = 1`,
      [sessionKcal],
    );
  }
}

export async function fetchPlanDays(
  db: SQLiteDatabase,
  planId: number,
): Promise<PlanDay[]> {
  const [res] = await db.executeSql(
    `SELECT pd.id, pd.plan_id, pd.session_template_id, pd.day_index, pd.weekday_label,
            st.name AS session_template_name
     FROM plan_days pd
     JOIN session_templates st ON st.id = pd.session_template_id
     WHERE pd.plan_id = ?
     ORDER BY pd.day_index ASC`,
    [planId],
  );
  return res.rows.raw();
}

// ---------- Week / Session creation ----------

export async function createWeek(
  db: SQLiteDatabase,
  planId: number,
): Promise<number> {
  const [weekIns] = await db.executeSql(
    `INSERT INTO weeks (plan_id) VALUES (?)`,
    [planId],
  );
  const weekId = weekIns.insertId;

  const planDays = await fetchPlanDays(db, planId);
  for (const day of planDays) {
    const [sessIns] = await db.executeSql(
      `INSERT INTO sessions (week_id, day_index, weekday_label, session_name)
       VALUES (?, ?, ?, ?)`,
      [weekId, day.day_index, day.weekday_label, day.session_template_name],
    );
    const sessionId = sessIns.insertId;

    // Copy template exercises into session_exercises
    const [tplExRes] = await db.executeSql(
      `SELECT ste.exercise_id, ste.order_index, ste.circuit_index, ste.circuit_rounds,
              ste.prescribed_reps, ste.prescribed_seconds, ste.prescribed_sets,
              ste.per_side, ste.as_maximum, ste.hint
       FROM session_template_exercises ste
       WHERE ste.session_template_id = ?
       ORDER BY ste.order_index ASC`,
      [day.session_template_id],
    );
    const tplExercises = tplExRes.rows.raw();

    for (const tEx of tplExercises) {
      const [seIns] = await db.executeSql(
        `INSERT INTO session_exercises
           (session_id, exercise_id, order_index, circuit_index, circuit_rounds,
            prescribed_reps, prescribed_seconds, prescribed_sets, per_side, as_maximum, hint)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        [
          sessionId,
          tEx.exercise_id,
          tEx.order_index,
          tEx.circuit_index,
          tEx.circuit_rounds,
          tEx.prescribed_reps,
          tEx.prescribed_seconds,
          tEx.prescribed_sets,
          tEx.per_side,
          tEx.as_maximum,
          tEx.hint,
        ],
      );
      const seId = seIns.insertId;

      // Pre-insert empty set rows up to prescribed_sets count
      for (let i = 1; i <= tEx.prescribed_sets; i++) {
        await db.executeSql(
          `INSERT INTO sets (session_exercise_id, set_index) VALUES (?, ?)`,
          [seId, i],
        );
      }
    }
  }

  return weekId;
}

export async function deleteWeek(
  db: SQLiteDatabase,
  weekId: number,
): Promise<void> {
  await db.executeSql(`DELETE FROM weeks WHERE id = ?`, [weekId]);
  // cascades to sessions → session_exercises → sets
}

// ---------- Week / Session reads (2 queries, no N+1) ----------

async function hydrateWeeks(
  db: SQLiteDatabase,
  weekRows: any[],
): Promise<Week[]> {
  const weekMap = new Map<number, Week>();
  const sessionIds: number[] = [];
  for (const row of weekRows) {
    let week = weekMap.get(row.week_id);
    if (!week) {
      week = {
        id: row.week_id,
        plan_id: row.plan_id,
        plan_name: row.plan_name,
        created_at: row.created_at,
        finished: row.week_finished,
        sessions: [],
      };
      weekMap.set(row.week_id, week);
    }
    if (row.session_id != null) {
      week.sessions.push({
        id: row.session_id,
        week_id: row.week_id,
        day_index: row.day_index,
        weekday_label: row.weekday_label,
        session_name: row.session_name,
        trained_at: row.trained_at,
        finished: row.session_finished,
        notes: row.notes,
        kcal: row.session_kcal,
        exercises: [],
      });
      sessionIds.push(row.session_id);
    }
  }

  if (sessionIds.length === 0) return Array.from(weekMap.values());

  const placeholders = sessionIds.map(() => '?').join(',');
  const [seRes] = await db.executeSql(
    `SELECT se.id AS se_id, se.session_id, se.exercise_id, se.order_index,
            se.circuit_index, se.circuit_rounds, se.prescribed_reps, se.prescribed_seconds,
            se.prescribed_sets, se.per_side, se.as_maximum, se.hint, se.finished AS se_finished,
            e.slug AS exercise_slug, e.name AS exercise_name, e.video, e.description AS exercise_description,
            st.id AS set_id, st.set_index, st.weight, st.reps, st.seconds
     FROM session_exercises se
     JOIN exercises e ON e.id = se.exercise_id
     LEFT JOIN sets st ON st.session_exercise_id = se.id
     WHERE se.session_id IN (${placeholders})
     ORDER BY se.session_id, se.order_index, st.set_index`,
    sessionIds,
  );

  const seMap = new Map<number, ExerciseInstance>();
  for (const row of seRes.rows.raw()) {
    let se = seMap.get(row.se_id);
    if (!se) {
      se = {
        id: row.se_id,
        session_id: row.session_id,
        exercise_id: row.exercise_id,
        exercise_slug: row.exercise_slug,
        exercise_name: row.exercise_name,
        exercise_description: row.exercise_description,
        video: row.video,
        order_index: row.order_index,
        circuit_index: row.circuit_index,
        circuit_rounds: row.circuit_rounds,
        prescribed_reps: row.prescribed_reps,
        prescribed_seconds: row.prescribed_seconds,
        prescribed_sets: row.prescribed_sets,
        per_side: row.per_side,
        as_maximum: row.as_maximum,
        hint: row.hint,
        finished: row.se_finished,
        sets: [],
      };
      seMap.set(row.se_id, se);
      for (const w of weekMap.values()) {
        const sess = w.sessions.find(x => x.id === row.session_id);
        if (sess) {
          sess.exercises.push(se);
          break;
        }
      }
    }
    if (row.set_id != null) {
      se.sets.push({
        id: row.set_id,
        session_exercise_id: row.se_id,
        set_index: row.set_index,
        weight: row.weight,
        reps: row.reps,
        seconds: row.seconds,
      });
    }
  }

  return Array.from(weekMap.values());
}

export async function fetchAllWeeks(db: SQLiteDatabase): Promise<Week[]> {
  const [weekRes] = await db.executeSql(
    `SELECT w.id AS week_id, w.plan_id, p.name AS plan_name,
            w.created_at, w.finished AS week_finished,
            s.id AS session_id, s.day_index, s.weekday_label, s.session_name,
            s.trained_at, s.finished AS session_finished, s.notes, s.kcal AS session_kcal
     FROM weeks w
     JOIN plans p ON p.id = w.plan_id
     LEFT JOIN sessions s ON s.week_id = w.id
     ORDER BY w.created_at DESC, w.id DESC, s.day_index ASC`,
  );
  return hydrateWeeks(db, weekRes.rows.raw());
}

export async function fetchWeeksByPlan(
  db: SQLiteDatabase,
  planId: number,
): Promise<Week[]> {
  const [weekRes] = await db.executeSql(
    `SELECT w.id AS week_id, w.plan_id, p.name AS plan_name,
            w.created_at, w.finished AS week_finished,
            s.id AS session_id, s.day_index, s.weekday_label, s.session_name,
            s.trained_at, s.finished AS session_finished, s.notes, s.kcal AS session_kcal
     FROM weeks w
     JOIN plans p ON p.id = w.plan_id
     LEFT JOIN sessions s ON s.week_id = w.id
     WHERE w.plan_id = ?
     ORDER BY w.created_at DESC, s.day_index ASC`,
    [planId],
  );
  return hydrateWeeks(db, weekRes.rows.raw());
}

/** Per-exercise history used by Session UI for placeholders + PR badge. */
export interface PrevSetValue {
  reps: number | null;
  weight: number | null;
}
export interface ExerciseHistory {
  prevSetsByIndex: Map<number, PrevSetValue>;
  maxWeight: number | null;
}

export async function fetchExerciseHistory(
  db: SQLiteDatabase,
  exerciseIds: number[],
  excludeSessionId: number,
): Promise<Map<number, ExerciseHistory>> {
  const result = new Map<number, ExerciseHistory>();
  for (const id of exerciseIds) {
    result.set(id, {prevSetsByIndex: new Map(), maxWeight: null});
  }
  if (exerciseIds.length === 0) return result;

  const placeholders = exerciseIds.map(() => '?').join(',');
  const [res] = await db.executeSql(
    `SELECT se.exercise_id, st.set_index, st.reps, st.weight
     FROM session_exercises se
     JOIN sets st ON st.session_exercise_id = se.id
     WHERE se.exercise_id IN (${placeholders})
       AND se.session_id != ?
       AND (st.reps IS NOT NULL OR st.weight IS NOT NULL)
     ORDER BY se.exercise_id, st.set_index, se.session_id DESC`,
    [...exerciseIds, excludeSessionId],
  );
  for (const row of res.rows.raw()) {
    const entry = result.get(row.exercise_id);
    if (!entry) continue;
    if (!entry.prevSetsByIndex.has(row.set_index)) {
      entry.prevSetsByIndex.set(row.set_index, {
        reps: row.reps,
        weight: row.weight,
      });
    }
    if (
      row.weight != null &&
      (entry.maxWeight == null || row.weight > entry.maxWeight)
    ) {
      entry.maxWeight = row.weight;
    }
  }
  return result;
}

export async function fetchWeekById(
  db: SQLiteDatabase,
  weekId: number,
): Promise<Week | null> {
  const [w] = await db.executeSql(`SELECT plan_id FROM weeks WHERE id = ?`, [
    weekId,
  ]);
  if (w.rows.length === 0) return null;
  const planId = w.rows.item(0).plan_id;
  const all = await fetchWeeksByPlan(db, planId);
  return all.find(x => x.id === weekId) ?? null;
}

// ---------- Mutations on sets / session.finished ----------

export async function updateSet(
  db: SQLiteDatabase,
  setId: number,
  patch: {
    weight?: number | null;
    reps?: number | null;
    seconds?: number | null;
  },
): Promise<void> {
  const fields: string[] = [];
  const params: (number | null)[] = [];
  if (patch.weight !== undefined) {
    fields.push('weight = ?');
    params.push(patch.weight);
  }
  if (patch.reps !== undefined) {
    fields.push('reps = ?');
    params.push(patch.reps);
  }
  if (patch.seconds !== undefined) {
    fields.push('seconds = ?');
    params.push(patch.seconds);
  }
  if (fields.length === 0) return;
  params.push(setId);
  await db.executeSql(
    `UPDATE sets SET ${fields.join(', ')} WHERE id = ?`,
    params,
  );
}

export async function setSessionExerciseFinished(
  db: SQLiteDatabase,
  sessionExerciseId: number,
  finished: boolean,
): Promise<void> {
  await db.executeSql(
    `UPDATE session_exercises SET finished = ? WHERE id = ?`,
    [finished ? 1 : 0, sessionExerciseId],
  );
}

/** Marks a session finished and cascades the week. `weekFinished` is true only
 * when *this* call moved the week from unfinished to finished — re-finishing
 * a session ("Update Day") never reports it again, so the week finale fires
 * exactly once. */
export async function finishSession(
  db: SQLiteDatabase,
  sessionId: number,
): Promise<{weekFinished: boolean}> {
  const profile = await fetchProfile(db);
  const kcal = estimateKcal(
    STRENGTH_MET,
    profile?.sessionMinutes ?? null,
    profile,
    new Date().getFullYear(),
  );
  await db.executeSql(
    `UPDATE sessions SET finished = 1, trained_at = datetime('now'), kcal = ? WHERE id = ?`,
    [kcal, sessionId],
  );

  // Cascade: if all sessions in week are finished, mark week finished
  const [counts] = await db.executeSql(
    `SELECT
       (SELECT COUNT(*) FROM sessions WHERE week_id = (SELECT week_id FROM sessions WHERE id = ?)) AS total,
       (SELECT COUNT(*) FROM sessions WHERE week_id = (SELECT week_id FROM sessions WHERE id = ?) AND finished = 1) AS done,
       (SELECT finished FROM weeks WHERE id = (SELECT week_id FROM sessions WHERE id = ?)) AS week_finished`,
    [sessionId, sessionId, sessionId],
  );
  const {total, done, week_finished} = counts.rows.item(0);
  if (total !== done || week_finished == 1) return {weekFinished: false};
  await db.executeSql(
    `UPDATE weeks SET finished = 1 WHERE id = (SELECT week_id FROM sessions WHERE id = ?)`,
    [sessionId],
  );
  return {weekFinished: true};
}

export interface WeekRecap {
  planName: string;
  /** 1-based ordinal of the week within its plan (ordered by id). */
  weekNumber: number;
  sessionsDone: number;
  sessionsTotal: number;
  /** Activities logged in [isoWeekStart, isoWeekEnd] — week rows are not
   * calendar-anchored, so the caller passes the ISO week the finale fires in. */
  activityCount: number;
  /** Known kcal (finished sessions + in-range activities); null when every
   * snapshot is NULL — NULL means unknown, never 0. */
  kcal: number | null;
}

export async function fetchWeekRecap(
  db: SQLiteDatabase,
  weekId: number,
  isoWeekStart: string,
  isoWeekEnd: string,
): Promise<WeekRecap> {
  const [res] = await db.executeSql(
    `SELECT
       p.name AS plan_name,
       (SELECT COUNT(*) FROM weeks w2 WHERE w2.plan_id = w.plan_id AND w2.id <= w.id) AS week_number,
       (SELECT COUNT(*) FROM sessions s WHERE s.week_id = w.id AND s.finished = 1) AS sessions_done,
       (SELECT COUNT(*) FROM sessions s WHERE s.week_id = w.id) AS sessions_total,
       (SELECT COUNT(*) FROM activity_sessions a WHERE a.performed_at BETWEEN ? AND ?) AS activity_count,
       (SELECT SUM(s.kcal) FROM sessions s WHERE s.week_id = w.id AND s.finished = 1) AS session_kcal,
       (SELECT SUM(a.kcal) FROM activity_sessions a WHERE a.performed_at BETWEEN ? AND ?) AS activity_kcal
     FROM weeks w JOIN plans p ON p.id = w.plan_id
     WHERE w.id = ?`,
    [isoWeekStart, isoWeekEnd, isoWeekStart, isoWeekEnd, weekId],
  );
  if (res.rows.length === 0) throw new Error(`Week ${weekId} not found`);
  const r = res.rows.item(0);
  const sessionKcal = r.session_kcal as number | null;
  const activityKcal = r.activity_kcal as number | null;
  return {
    planName: r.plan_name as string,
    weekNumber: r.week_number as number,
    sessionsDone: r.sessions_done as number,
    sessionsTotal: r.sessions_total as number,
    activityCount: r.activity_count as number,
    kcal:
      sessionKcal == null && activityKcal == null
        ? null
        : (sessionKcal ?? 0) + (activityKcal ?? 0),
  };
}

// ---------- Statistics ----------

export interface HomeSummary {
  activePlan: Plan;
  currentWeek: Week | null;
  nextSession: Session | null;
}

export interface StatsPoint {
  date: string;
  max_weight: number | null;
  max_reps: number | null;
}

export async function fetchExerciseStats(
  db: SQLiteDatabase,
  exerciseSlug: string,
): Promise<StatsPoint[]> {
  const [res] = await db.executeSql(
    `SELECT
       DATE(s_day.trained_at) AS date,
       MAX(s.weight) AS max_weight,
       MAX(CASE WHEN s_ex.per_side = 1 THEN s.reps * 2 ELSE s.reps END) AS max_reps
     FROM sets s
     JOIN session_exercises s_ex ON s.session_exercise_id = s_ex.id
     JOIN sessions s_day         ON s_ex.session_id = s_day.id
     JOIN exercises e            ON s_ex.exercise_id = e.id
     WHERE e.slug = ?
       AND s_day.trained_at IS NOT NULL
       AND (s.weight IS NOT NULL OR s.reps IS NOT NULL)
     GROUP BY DATE(s_day.trained_at)
     ORDER BY date ASC`,
    [exerciseSlug],
  );
  return res.rows.raw();
}

export interface HeatmapDatum {
  count: number;
  planId: number;
}

/** Heatmap source: per LOCAL day, the total trained-session count and the
 * dominant plan (the plan with the most sessions that day; ties broken by the
 * lowest plan_id). Rows are grouped by (date, plan_id) in SQL, then folded in
 * JS so each day resolves to one {count, planId}. Uses SQLite's `'localtime'`
 * modifier so the bucket boundary matches the device, not UTC; `today` would
 * otherwise drift by ±1 day for users near midnight. */
export async function fetchHeatmapData(
  db: SQLiteDatabase,
  fromLocalDate: string,
): Promise<Map<string, HeatmapDatum>> {
  const [res] = await db.executeSql(
    `SELECT DATE(s.trained_at, 'localtime') AS date,
            w.plan_id AS plan_id,
            COUNT(*) AS sessions
     FROM sessions s
     JOIN weeks w ON s.week_id = w.id
     WHERE s.trained_at IS NOT NULL
       AND DATE(s.trained_at, 'localtime') >= ?
     GROUP BY DATE(s.trained_at, 'localtime'), w.plan_id
     ORDER BY date ASC`,
    [fromLocalDate],
  );
  // Fold (date, plan_id, sessions) rows into one datum per date: total count
  // across plans, plus the dominant plan (max sessions; tie → lowest plan_id).
  const acc = new Map<
    string,
    {count: number; planId: number; bestSessions: number}
  >();
  for (const row of res.rows.raw()) {
    const date = row.date as string;
    const planId = row.plan_id as number;
    const sessions = row.sessions as number;
    const cur = acc.get(date);
    if (!cur) {
      acc.set(date, {count: sessions, planId, bestSessions: sessions});
    } else {
      cur.count += sessions;
      if (
        sessions > cur.bestSessions ||
        (sessions === cur.bestSessions && planId < cur.planId)
      ) {
        cur.planId = planId;
        cur.bestSessions = sessions;
      }
    }
  }
  const map = new Map<string, HeatmapDatum>();
  for (const [date, v] of acc)
    map.set(date, {count: v.count, planId: v.planId});
  return map;
}

export async function fetchAllExerciseSlugs(
  db: SQLiteDatabase,
): Promise<{slug: string; name: string}[]> {
  const [res] = await db.executeSql(
    `SELECT slug, name FROM exercises ORDER BY name ASC`,
  );
  return res.rows.raw();
}

/** Today's approximate burn: activity snapshots (performed_at is already a
 * local date) + finished plan sessions (trained_at is UTC → 'localtime'). */
export async function fetchTodayKcal(
  db: SQLiteDatabase,
  todayIsoDate: string,
): Promise<number> {
  const [res] = await db.executeSql(
    `SELECT
       (SELECT COALESCE(SUM(kcal), 0) FROM activity_sessions WHERE performed_at = ?)
       +
       (SELECT COALESCE(SUM(kcal), 0) FROM sessions WHERE finished = 1 AND DATE(trained_at, 'localtime') = ?)
       AS total`,
    [todayIsoDate, todayIsoDate],
  );
  return res.rows.item(0).total as number;
}

export interface KcalTotals {
  training: number;
  activities: number;
  total: number;
}

export async function fetchKcalTotals(db: SQLiteDatabase): Promise<KcalTotals> {
  const [res] = await db.executeSql(
    `SELECT
       (SELECT COALESCE(SUM(kcal), 0) FROM sessions WHERE finished = 1) AS training,
       (SELECT COALESCE(SUM(kcal), 0) FROM activity_sessions) AS activities`,
  );
  const r = res.rows.item(0);
  return {
    training: r.training as number,
    activities: r.activities as number,
    total: (r.training as number) + (r.activities as number),
  };
}

// ---------- Activities ----------

export async function fetchActivities(db: SQLiteDatabase): Promise<Activity[]> {
  const [res] = await db.executeSql(
    `SELECT id, slug, name FROM activities ORDER BY id ASC`,
  );
  return res.rows.raw();
}

export async function fetchActivitySessions(
  db: SQLiteDatabase,
  opts: {fromDate?: string} = {},
): Promise<ActivitySession[]> {
  const where = opts.fromDate ? `WHERE s.performed_at >= ?` : '';
  const params = opts.fromDate ? [opts.fromDate] : [];
  const [res] = await db.executeSql(
    `SELECT s.id, s.activity_id, a.slug AS activity_slug, a.name AS activity_name,
            s.performed_at, s.duration_minutes, s.spot, s.note, s.rating, s.kcal, s.created_at
     FROM activity_sessions s
     JOIN activities a ON a.id = s.activity_id
     ${where}
     ORDER BY s.performed_at DESC, s.id DESC`,
    params,
  );
  return res.rows.raw();
}

/** Snapshot input: the row's activity MET × its duration × current profile.
 * Null when the profile or duration is missing — never 0. */
async function computeActivityKcal(
  db: SQLiteDatabase,
  activityId: number,
  durationMinutes: number | null,
): Promise<number | null> {
  if (durationMinutes == null) return null;
  const profile = await fetchProfile(db);
  if (profile == null) return null;
  const [res] = await db.executeSql(
    `SELECT slug FROM activities WHERE id = ?`,
    [activityId],
  );
  if (res.rows.length === 0) return null;
  return estimateKcal(
    activityMet(res.rows.item(0).slug),
    durationMinutes,
    profile,
    new Date().getFullYear(),
  );
}

export async function createActivitySession(
  db: SQLiteDatabase,
  draft: ActivitySessionDraft,
): Promise<number> {
  const kcal = await computeActivityKcal(
    db,
    draft.activityId,
    draft.durationMinutes,
  );
  const [ins] = await db.executeSql(
    `INSERT INTO activity_sessions (activity_id, performed_at, duration_minutes, spot, note, rating, kcal)
     VALUES (?, ?, ?, ?, ?, ?, ?)`,
    [
      draft.activityId,
      draft.performedAt,
      draft.durationMinutes,
      draft.spot,
      draft.note,
      draft.rating ?? null,
      kcal,
    ],
  );
  return ins.insertId;
}

export async function updateActivitySession(
  db: SQLiteDatabase,
  id: number,
  patch: Partial<ActivitySessionDraft>,
): Promise<void> {
  const fields: string[] = [];
  const params: (number | string | null)[] = [];
  if (patch.activityId !== undefined) {
    fields.push('activity_id = ?');
    params.push(patch.activityId);
  }
  if (patch.performedAt !== undefined) {
    fields.push('performed_at = ?');
    params.push(patch.performedAt);
  }
  if (patch.durationMinutes !== undefined) {
    fields.push('duration_minutes = ?');
    params.push(patch.durationMinutes);
  }
  if (patch.spot !== undefined) {
    fields.push('spot = ?');
    params.push(patch.spot);
  }
  if (patch.note !== undefined) {
    fields.push('note = ?');
    params.push(patch.note);
  }
  if (patch.rating !== undefined) {
    fields.push('rating = ?');
    params.push(patch.rating);
  }
  if (fields.length === 0) return;
  params.push(id);
  await db.executeSql(
    `UPDATE activity_sessions SET ${fields.join(', ')} WHERE id = ?`,
    params,
  );
  // Snapshot refresh: every save recomputes kcal from the row's now-current
  // duration/activity and the current profile.
  const [row] = await db.executeSql(
    `SELECT activity_id, duration_minutes FROM activity_sessions WHERE id = ?`,
    [id],
  );
  if (row.rows.length > 0) {
    const r = row.rows.item(0);
    const kcal = await computeActivityKcal(
      db,
      r.activity_id,
      r.duration_minutes,
    );
    await db.executeSql(`UPDATE activity_sessions SET kcal = ? WHERE id = ?`, [
      kcal,
      id,
    ]);
  }
}

export async function deleteActivitySession(
  db: SQLiteDatabase,
  id: number,
): Promise<void> {
  await db.executeSql(`DELETE FROM activity_sessions WHERE id = ?`, [id]);
}

/** Per local day, the activity sessions grouped by activity. `performed_at`
 * is already a local YYYY-MM-DD string — unlike sessions.trained_at there is
 * no timestamp and therefore no 'localtime' conversion. */
export async function fetchActivityHeatmapData(
  db: SQLiteDatabase,
  fromLocalDate: string,
): Promise<Map<string, ActivityDayEntry[]>> {
  const [res] = await db.executeSql(
    `SELECT performed_at AS date, activity_id, COUNT(*) AS sessions
     FROM activity_sessions
     WHERE performed_at >= ?
     GROUP BY performed_at, activity_id
     ORDER BY date ASC, activity_id ASC`,
    [fromLocalDate],
  );
  const map = new Map<string, ActivityDayEntry[]>();
  for (const row of res.rows.raw()) {
    const list = map.get(row.date) ?? [];
    list.push({activityId: row.activity_id, count: row.sessions});
    map.set(row.date, list);
  }
  return map;
}

const RECENT_SPOTS_LIMIT = 8;

/** Recently used spots per activity, most recent first, capped at
 * RECENT_SPOTS_LIMIT per activity. Derived from history — there is no spots
 * table; the modal offers these as one-tap chips. */
export async function fetchRecentSpots(
  db: SQLiteDatabase,
): Promise<Map<number, string[]>> {
  const [res] = await db.executeSql(
    `SELECT activity_id, spot, MAX(performed_at) AS last_day, MAX(id) AS last_id
     FROM activity_sessions
     WHERE spot IS NOT NULL
     GROUP BY activity_id, spot
     ORDER BY last_day DESC, last_id DESC`,
  );
  const map = new Map<number, string[]>();
  for (const row of res.rows.raw()) {
    const list = map.get(row.activity_id) ?? [];
    if (list.length < RECENT_SPOTS_LIMIT) list.push(row.spot);
    map.set(row.activity_id, list);
  }
  return map;
}

export async function fetchHomeSummary(
  db: SQLiteDatabase,
): Promise<HomeSummary | null> {
  const activePlanId = await fetchActivePlanId(db);
  if (activePlanId == null) return null;

  const [planRes] = await db.executeSql(
    `SELECT id, slug, name, description FROM plans WHERE id = ?`,
    [activePlanId],
  );
  if (planRes.rows.length === 0) return null;
  const activePlan = planRes.rows.item(0) as Plan;

  const [weekRes] = await db.executeSql(
    `SELECT w.id AS week_id, w.created_at, w.finished AS week_finished,
            s.id AS session_id, s.day_index, s.weekday_label, s.session_name,
            s.trained_at, s.finished AS session_finished, s.notes, s.kcal
     FROM weeks w
     LEFT JOIN sessions s ON s.week_id = w.id
     WHERE w.plan_id = ?
       AND w.id = (SELECT MAX(id) FROM weeks WHERE plan_id = ?)
     ORDER BY s.day_index ASC`,
    [activePlanId, activePlanId],
  );

  const rows = weekRes.rows.raw();
  if (rows.length === 0) {
    return {activePlan, currentWeek: null, nextSession: null};
  }

  const first = rows[0];
  const sessions: Session[] = rows
    .filter(r => r.session_id != null)
    .map(r => ({
      id: r.session_id,
      week_id: r.week_id,
      day_index: r.day_index,
      weekday_label: r.weekday_label,
      session_name: r.session_name,
      trained_at: r.trained_at,
      finished: r.session_finished,
      notes: r.notes,
      kcal: r.kcal,
      exercises: [],
    }));

  const currentWeek: Week = {
    id: first.week_id,
    plan_id: activePlanId,
    plan_name: activePlan.name,
    created_at: first.created_at,
    finished: first.week_finished,
    sessions,
  };

  const nextSession = sessions.find(s => !s.finished) ?? null;

  return {activePlan, currentWeek, nextSession};
}
