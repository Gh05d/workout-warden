// Mock RN-only modules so importing databaseService doesn't blow up under Node/Jest.
jest.mock('react-native-sqlite-storage', () => ({
  openDatabase: jest.fn(),
  SQLiteDatabase: class {},
}));
jest.mock('@dr.pogodin/react-native-fs', () => ({
  DownloadDirectoryPath: '/tmp',
  copyFile: jest.fn(),
}));
jest.mock('react-native', () => ({Alert: {alert: jest.fn()}}));

import Database from 'better-sqlite3';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {
  fetchWeekRecap,
  finishSession,
} from '../src/common/databaseService';

const schemaSql = readFileSync(
  resolve(__dirname, '../scripts/schema-v2.sql'),
  'utf8',
)
  .split(/\n--[^\n]*/)
  .join('')
  .split(/;\s*\n/)
  .map(s => s.trim())
  .filter(s => s.length > 0);

// Plan 1 has two weeks; week 2 holds three open sessions (ids 10–12).
function makeDb() {
  const raw = new Database(':memory:');
  raw.pragma('foreign_keys = ON');
  for (const stmt of schemaSql) raw.exec(stmt);
  raw.exec(`
    INSERT INTO plans (id, slug, name) VALUES (1, 'surf-2', 'Surf 2.0');
    INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 1);
    INSERT INTO sessions (id, week_id, day_index, session_name, finished) VALUES
      (10, 2, 1, 'Foundation A', 0),
      (11, 2, 2, 'Foundation B', 0),
      (12, 2, 3, 'Foundation C', 0);
    INSERT INTO activities (id, slug, name) VALUES
      (1, 'surf', 'Surfing'),
      (2, 'altinha', 'Altinha');
  `);
  return {
    executeSql: async (sql: string, params: unknown[] = []) => {
      const trimmed = sql.trim();
      if (/^(SELECT|PRAGMA)/i.test(trimmed)) {
        const arr = raw.prepare(sql).all(...(params as never[])) as Record<
          string,
          unknown
        >[];
        return [
          {
            rows: {
              length: arr.length,
              item: (i: number) => arr[i],
              raw: () => arr,
            },
            insertId: 0,
          },
        ];
      }
      const info = raw.prepare(sql).run(...(params as never[]));
      return [
        {
          rows: {length: 0, item: () => null, raw: () => []},
          insertId: Number(info.lastInsertRowid),
        },
      ];
    },
    _raw: raw,
  } as never;
}

function rawOf(db: unknown): Database.Database {
  return (db as {_raw: Database.Database})._raw;
}

function weekFinishedFlag(db: unknown): number {
  const row = rawOf(db)
    .prepare('SELECT finished FROM weeks WHERE id = 2')
    .get() as {finished: number};
  return row.finished;
}

describe('finishSession', () => {
  it('reports weekFinished=false while other sessions are still open', async () => {
    const db = makeDb();
    await expect(finishSession(db, 10)).resolves.toEqual({weekFinished: false});
    expect(weekFinishedFlag(db)).toBe(0);
  });

  it('reports weekFinished=true when the last open session finishes', async () => {
    const db = makeDb();
    await finishSession(db, 10);
    await finishSession(db, 11);
    await expect(finishSession(db, 12)).resolves.toEqual({weekFinished: true});
    expect(weekFinishedFlag(db)).toBe(1);
  });

  it('reports weekFinished=false when re-finishing in an already finished week', async () => {
    const db = makeDb();
    await finishSession(db, 10);
    await finishSession(db, 11);
    await finishSession(db, 12);
    await expect(finishSession(db, 11)).resolves.toEqual({weekFinished: false});
    expect(weekFinishedFlag(db)).toBe(1);
  });
});

describe('fetchWeekRecap', () => {
  const MON = '2026-09-21';
  const SUN = '2026-09-27';

  it('counts sessions, numbers the week within its plan and sums known kcal', async () => {
    const db = makeDb();
    rawOf(db).exec(`
      UPDATE sessions SET finished = 1, kcal = 300 WHERE id = 10;
      UPDATE sessions SET finished = 1, kcal = NULL WHERE id = 11;
      UPDATE sessions SET kcal = 777 WHERE id = 12;
      INSERT INTO activity_sessions (activity_id, performed_at, kcal) VALUES
        (1, '2026-09-21', 200),
        (2, '2026-09-27', NULL),
        (1, '2026-09-20', 999),
        (1, '2026-09-28', 999);
    `);
    await expect(fetchWeekRecap(db, 2, MON, SUN)).resolves.toEqual({
      planName: 'Surf 2.0',
      weekNumber: 2,
      sessionsDone: 2,
      sessionsTotal: 3,
      activityCount: 2,
      kcal: 500,
    });
  });

  it('returns kcal null when every snapshot in range is unknown', async () => {
    const db = makeDb();
    rawOf(db).exec(`UPDATE sessions SET finished = 1 WHERE id = 10;`);
    const recap = await fetchWeekRecap(db, 2, MON, SUN);
    expect(recap.kcal).toBeNull();
    expect(recap.activityCount).toBe(0);
    expect(recap.sessionsDone).toBe(1);
  });

  it('throws for an unknown week', async () => {
    const db = makeDb();
    await expect(fetchWeekRecap(db, 99, MON, SUN)).rejects.toThrow(
      'Week 99 not found',
    );
  });
});
