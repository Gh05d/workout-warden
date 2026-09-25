# Celebrations Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the single "Finish Day" toast with manga-style sticker celebrations: a crew of four chibi animals for finished days (Taro/Mochi), logged activities (Nami = surf, Capi = altinha), and a full-screen manga-page finale for finished weeks.

**Architecture:** Characters are plain TypeScript data (layers of SVG-path shapes + worklet animation functions), ported 1:1 from the approved browser prototypes. A small Skia renderer draws the layers; one Reanimated shared value `t` (show time) and one `clock` (loop time) drive every transform on the UI thread. A `CelebrationProvider` in `App.tsx` hosts a transparent RN `<Modal>` and exposes `useCelebrate()`; `Session.tsx` and `Activities.tsx` call it after a successful DB write.

**Tech Stack:** React Native 0.85, TypeScript, `@shopify/react-native-skia` 2.6.2, `react-native-reanimated` 4.3.1 (worklets), SQLite (`react-native-sqlite-storage`; tests via `better-sqlite3`), Jest.

**Spec:** `docs/superpowers/specs/2026-09-25-celebrations-design.md` — geometry reference: `docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html` and `week-finale-prototype.html` (open in a browser).

## Global Constraints

- No new npm dependencies. Skia 2.6.2 and Reanimated 4.3.1 are already installed. The only new asset is a subset of *Dela Gothic One* (SIL OFL) plus its license file.
- The app must work fully offline. Celebrations are never on the startup path and run only **after** the DB write succeeded; they never gate saving.
- Never use `yarn` (broken). Use `npm run <script>` or `node_modules/.bin/<tool>` (jest, eslint, tsc, tsx).
- Components use theme tokens (`colors.*` from `src/common/theme.ts`). Hex literals are allowed only in art-data files (`src/celebration/characters/*`, `src/celebration/finaleArt.ts`), like the palettes in `planColor.ts`.
- kcal: NULL = unknown, never 0; every rendered kcal value carries a `~` prefix.
- Prettier: `singleQuote`, `bracketSpacing: false`, `bracketSameLine: true`, `arrowParens: 'avoid'`, `trailingComma: 'all'`.
- Worklet rule: every function that runs on the UI thread starts with `'worklet'` and captures only numbers, strings, plain arrays/objects of those, or other worklets. **Never capture an object that contains non-worklet functions** (e.g. a whole `CharacterDef`); copy the primitives into locals first.
- Motion rule (spec decision 3): one easing curve per motion axis, never a stop at an intermediate keyframe. Pops and slams use a single overshoot curve.
- Design rule (spec decision 2): every phase 2 has one big effect element.
- `console.*` is stripped from release builds. Log with `console.log` for debug only.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. **"Update Day" on an already finished session** must show only the `DAY UPDATED` toast. It must never celebrate and never re-trigger the finale. Covered by the re-finish test in Task 1 and the `finishOutcome` test in Task 5.
2. **Editing an activity must never celebrate, and an unknown future activity slug must still celebrate** (fallback to Taro/Mochi on its activity colour). Covered by the fallback test in Task 5; the `created` flag in Task 12 is verified by review and device check.
3. **Katakana rendered as tofu boxes.** Skia `<Text>` has no font fallback. Covered by the glyph-coverage test in Task 5 and the cmap check in Task 6.
4. **Finale where every kcal snapshot is NULL** must not show `~0 KCAL`. Covered by the null test in Task 2 and the `recapColumns` test in Task 5.
5. **Finale panels freeze characters at `DAY.HOLD`**: a one-shot flight caught mid-air (Capi's yuzu) or a NaN transform would stay on screen for the whole finale. Covered by the character-data tests in Task 9.

---

## File Structure

```
src/celebration/
  timeline.ts               pure worklets: easing, tracks, phase constants (Task 3)
  shapes.ts                 pure: Shape/Layer model + SVG path builders (Task 4)
  scenes.ts                 pure: events, scene picker, captions, recap formatting, gate, glyph set (Task 5)
  fonts.ts                  font asset + sizes (Task 7)
  render/LayerView.tsx      Skia renderer for layers/shapes (Task 7)
  render/CharacterView.tsx  back → sticker outline → body → front (Task 7)
  render/SfxText.tsx        katakana SFX slam (Task 7)
  characters/types.ts       CharacterDef (Task 7)
  characters/common.ts      shared art helpers (Task 7)
  characters/taro.ts        (Task 8)
  characters/mochi.ts       (Task 8)
  characters/nami.ts        NAMI (ride + backflip) and NAMI_CLOSE (finale) (Task 9)
  characters/capi.ts        (Task 9)
  characters/index.ts       registry (Task 9)
  finaleArt.ts              week-finale static layers + confetti (Task 11)
  DayCelebration.tsx        day/activity overlay (Task 10)
  WeekFinale.tsx            manga page (Task 11)
  CelebrationProvider.tsx   context + Modal host (Task 12)
assets/fonts/DelaGothicOne-celebration.ttf, assets/fonts/OFL-DelaGothicOne.txt (Task 6)
src/common/databaseService.ts   finishSession return value, fetchWeekRecap (Tasks 1–2)
src/App.tsx, src/screens/Session.tsx, src/screens/Activities.tsx (Task 12)
__tests__/celebrationDb.test.ts, celebrationTimeline.test.ts, celebrationShapes.test.ts,
__tests__/celebrationScenes.test.ts, celebrationCharacters.test.ts
```

---

### Task 1: `finishSession` reports whether it finished the week

**Files:**
- Modify: `src/common/databaseService.ts:935-966` (`finishSession`)
- Test: `__tests__/celebrationDb.test.ts` (new)

**Interfaces:**
- Produces: `finishSession(db: SQLiteDatabase, sessionId: number): Promise<{weekFinished: boolean}>`. `weekFinished` is true only when this call moved the week from unfinished to finished.

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationDb.test.ts`:

```ts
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
import {finishSession} from '../src/common/databaseService';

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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationDb.test.ts`
Expected: FAIL, because `finishSession` resolves to `undefined`, not `{weekFinished: …}`.

- [ ] **Step 3: Implement**

In `src/common/databaseService.ts`, replace the whole `finishSession` function with:

```ts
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `node_modules/.bin/jest __tests__/celebrationDb.test.ts`
Expected: PASS (3 tests).

- [ ] **Step 5: Commit**

```bash
git add src/common/databaseService.ts __tests__/celebrationDb.test.ts
git commit -m "feat(db): finishSession reports whether it finished the week

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: `fetchWeekRecap`

**Files:**
- Modify: `src/common/databaseService.ts` (add after `finishSession`)
- Test: `__tests__/celebrationDb.test.ts` (append)

**Interfaces:**
- Produces:
  ```ts
  export interface WeekRecap {
    planName: string;
    weekNumber: number;      // 1-based ordinal of the week within its plan (by id)
    sessionsDone: number;
    sessionsTotal: number;
    activityCount: number;   // activity_sessions with performed_at in [isoWeekStart, isoWeekEnd]
    kcal: number | null;     // finished-session kcal + in-range activity kcal; null if all NULL
  }
  export async function fetchWeekRecap(db: SQLiteDatabase, weekId: number, isoWeekStart: string, isoWeekEnd: string): Promise<WeekRecap>
  ```
  Dates are `YYYY-MM-DD`, both inclusive. Throws `Error('Week <id> not found')` for an unknown week.

- [ ] **Step 1: Write the failing test**

Append to `__tests__/celebrationDb.test.ts` (and add `fetchWeekRecap` to the import from `../src/common/databaseService`):

```ts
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationDb.test.ts -t fetchWeekRecap`
Expected: FAIL: `fetchWeekRecap is not a function`.

- [ ] **Step 3: Implement**

Add to `src/common/databaseService.ts` directly after `finishSession`:

```ts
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `node_modules/.bin/jest __tests__/celebrationDb.test.ts`
Expected: PASS (6 tests).

- [ ] **Step 5: Commit**

```bash
git add src/common/databaseService.ts __tests__/celebrationDb.test.ts
git commit -m "feat(db): fetchWeekRecap for the week finale stats

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: `timeline.ts`: easing, tracks, phases (worklets)

**Files:**
- Create: `src/celebration/timeline.ts`
- Test: `__tests__/celebrationTimeline.test.ts`

**Interfaces:**
- Produces (all functions are worklets):
  - `type Ease = readonly [number, number, number, number]`; constants `LINEAR, EASE_OUT, EASE_IN_OUT, RISE, FALL, OVERSHOOT, OVERSHOOT_SOFT, OVERSHOOT_PANEL`
  - `interface Seg {t0: number; t1: number; from: number; to: number; ease?: Ease}`
  - `cubicBezier(e: Ease, p: number): number`, `track(segs: readonly Seg[], t: number): number`
  - `DAY = {DURATION: 3200, P2: 1216, SHAKE_END: 2752, FADE_START: 2950, HOLD: 2200}`
  - `WEEK = {PANEL_T0: 350, PANEL_STEP: 350, PANEL_MS: 420, DIM_T0: 2150, BANNER_T0: 2200, BANNER_MS: 500, THUD_T0: 2300, THUD_MS: 350, CONFETTI_T0: 2250, STATS_T0: 3000, END: 3500, RUN: 600000}`
  - `ph1(t)`, `ph2(t)`, `popScale(t)`, `popSquash(t)`, `dayFade(t)` → number
  - `slam(t, t0, ms, fromScale) → {opacity, scale}`, `slamPanel(t, t0, rotDeg) → {opacity, scale, rot}`
  - `shake(t, clock, t0, t1, amp) → {x, y}`, `thud(t) → {x, y}`
  - `pingPong(clock, period)`, `saw(clock, period)` → number in [0, 1]
  - `effectiveT(kind: 'day' | 'week', reduced: boolean, t: number): number`

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationTimeline.test.ts`:

```ts
import {
  DAY,
  LINEAR,
  OVERSHOOT,
  WEEK,
  cubicBezier,
  dayFade,
  effectiveT,
  ph1,
  ph2,
  pingPong,
  popScale,
  saw,
  shake,
  slam,
  slamPanel,
  thud,
  track,
} from '../src/celebration/timeline';

describe('cubicBezier', () => {
  it('pins the endpoints', () => {
    expect(cubicBezier(OVERSHOOT, 0)).toBe(0);
    expect(cubicBezier(OVERSHOOT, 1)).toBe(1);
  });
  it('is the identity for linear', () => {
    expect(cubicBezier(LINEAR, 0.3)).toBeCloseTo(0.3, 4);
  });
  it('is symmetric for CSS ease-in-out', () => {
    expect(cubicBezier([0.42, 0, 0.58, 1], 0.5)).toBeCloseTo(0.5, 3);
  });
  it('overshoots above 1 for the overshoot curve', () => {
    const samples = Array.from({length: 99}, (_, i) =>
      cubicBezier(OVERSHOOT, (i + 1) / 100),
    );
    expect(Math.max(...samples)).toBeGreaterThan(1.05);
  });
});

describe('track', () => {
  const segs = [
    {t0: 100, t1: 200, from: 0, to: 10},
    {t0: 300, t1: 400, from: 10, to: 20},
  ];
  it('holds the first value before the first segment', () => {
    expect(track(segs, 0)).toBe(0);
  });
  it('interpolates inside a segment', () => {
    expect(track(segs, 150)).toBeCloseTo(5);
  });
  it('holds the previous value in gaps', () => {
    expect(track(segs, 250)).toBe(10);
  });
  it('holds the last value after the end', () => {
    expect(track(segs, 999)).toBe(20);
  });
  it('is continuous at segment ends', () => {
    expect(track(segs, 199.999)).toBeCloseTo(10, 2);
  });
  it('treats t1 <= t0 as a step', () => {
    const step = [{t0: 50, t1: 50, from: 0, to: 1}];
    expect(track(step, 49)).toBe(0);
    expect(track(step, 50)).toBe(1);
  });
  it('returns 0 for an empty track', () => {
    expect(track([], 10)).toBe(0);
  });
});

describe('day phases', () => {
  it('switches from phase 1 to phase 2 exactly at P2', () => {
    expect([ph1(DAY.P2 - 1), ph2(DAY.P2 - 1)]).toEqual([1, 0]);
    expect([ph1(DAY.P2), ph2(DAY.P2)]).toEqual([0, 1]);
  });
  it('places HOLD inside phase 2, after the slams settle, before the fade', () => {
    expect(DAY.HOLD).toBeGreaterThan(DAY.P2 + 400);
    expect(DAY.HOLD).toBeLessThan(DAY.FADE_START);
  });
  it('pops in from nothing to full size', () => {
    expect(popScale(0)).toBe(0);
    expect(popScale(450)).toBe(1);
    expect(popScale(5000)).toBe(1);
  });
  it('fades out only at the end', () => {
    expect(dayFade(DAY.FADE_START)).toBe(1);
    expect(dayFade(DAY.DURATION)).toBe(0);
  });
});

describe('slams', () => {
  it('hides a slam before its start and settles it after', () => {
    expect(slam(0, 100, 200, 2.8)).toEqual({opacity: 0, scale: 2.8});
    expect(slam(400, 100, 200, 2.8)).toEqual({opacity: 1, scale: 1});
  });
  it('rotates a panel in from its tilt and settles straight', () => {
    expect(slamPanel(0, 350, -6)).toEqual({opacity: 0, scale: 1.7, rot: -6});
    const settled = slamPanel(350 + WEEK.PANEL_MS, 350, -6);
    expect(settled.opacity).toBe(1);
    expect(settled.scale).toBeCloseTo(1);
    expect(settled.rot).toBeCloseTo(0);
  });
});

describe('loops and shakes', () => {
  it('pingPong goes 0 → 1 → 0 over one period', () => {
    expect(pingPong(0, 1000)).toBeCloseTo(0);
    expect(pingPong(500, 1000)).toBeCloseTo(1);
    expect(pingPong(1000, 1000)).toBeCloseTo(0);
  });
  it('saw wraps into [0, 1) even for negative clocks', () => {
    expect(saw(250, 1000)).toBeCloseTo(0.25);
    expect(saw(-250, 1000)).toBeCloseTo(0.75);
  });
  it('shake is zero outside its window and bounded inside', () => {
    expect(shake(0, 123, 100, 200, 4)).toEqual({x: 0, y: 0});
    for (let c = 0; c < 2000; c += 37) {
      const o = shake(150, c, 100, 200, 4);
      expect(Math.abs(o.x)).toBeLessThanOrEqual(4);
      expect(Math.abs(o.y)).toBeLessThanOrEqual(3);
    }
  });
  it('thud is zero outside its window and starts from rest', () => {
    expect(thud(0)).toEqual({x: 0, y: 0});
    expect(thud(WEEK.THUD_T0)).toEqual({x: 0, y: 0});
    expect(thud(WEEK.THUD_T0 + WEEK.THUD_MS)).toEqual({x: 0, y: 0});
  });
});

describe('effectiveT', () => {
  it('passes show time through without reduced motion', () => {
    expect(effectiveT('day', false, 42)).toBe(42);
  });
  it('pins the representative pose with reduced motion', () => {
    expect(effectiveT('day', true, 0)).toBe(DAY.HOLD);
    expect(effectiveT('week', true, 0)).toBe(WEEK.END);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationTimeline.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/timeline'`.

- [ ] **Step 3: Implement**

Create `src/celebration/timeline.ts`:

```ts
// src/celebration/timeline.ts
//
// Timing for the celebrations (docs/superpowers/specs/2026-09-25-celebrations-design.md).
// Everything here runs on the UI thread as Reanimated worklets *and* in Jest:
// every function starts with the 'worklet' directive and only touches its
// arguments and the frozen constants below.
//
// Motion rule from the design review: one easing curve per motion axis, never
// a stop at an intermediate keyframe — per-segment easing made the first
// backflip prototype visibly choppy.

export type Ease = readonly [number, number, number, number];

export const LINEAR: Ease = [0, 0, 1, 1];
export const EASE_OUT: Ease = [0.2, 0.8, 0.4, 1];
export const EASE_IN_OUT: Ease = [0.4, 0, 0.45, 1];
/** Ballistic rise: decelerates upwards. */
export const RISE: Ease = [0.25, 0.6, 0.45, 1];
/** Ballistic fall: accelerates downwards. */
export const FALL: Ease = [0.55, 0, 0.75, 0.4];
export const OVERSHOOT: Ease = [0.34, 1.5, 0.64, 1];
export const OVERSHOOT_SOFT: Ease = [0.34, 1.4, 0.64, 1];
export const OVERSHOOT_PANEL: Ease = [0.34, 1.45, 0.64, 1];

/** One eased segment of a keyframe track (times in ms). */
export interface Seg {
  t0: number;
  t1: number;
  from: number;
  to: number;
  ease?: Ease;
}

/** Day / activity celebration timings in ms (fractions of the approved 3.2 s prototype). */
export const DAY = {
  DURATION: 3200,
  /** Switch to phase 2 (38 %). */
  P2: 1216,
  SHAKE_END: 2752,
  FADE_START: 2950,
  /** The pose that stands for the whole celebration: phase 2, every slam
   * settled, every one-shot flight (Capi's yuzu) finished. Reduced motion
   * shows it; the week finale freezes its panels on it. */
  HOLD: 2200,
} as const;

export const WEEK = {
  PANEL_T0: 350,
  PANEL_STEP: 350,
  PANEL_MS: 420,
  DIM_T0: 2150,
  BANNER_T0: 2200,
  BANNER_MS: 500,
  THUD_T0: 2300,
  THUD_MS: 350,
  CONFETTI_T0: 2250,
  STATS_T0: 3000,
  /** Show over: everything settled, stats visible, a tap closes. */
  END: 3500,
  /** Length of the week clock run — loops (tears, confetti) keep going after END. */
  RUN: 600000,
} as const;

function bez(a: number, b: number, s: number): number {
  'worklet';
  const u = 1 - s;
  return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s;
}

function bezSlope(a: number, b: number, s: number): number {
  'worklet';
  const u = 1 - s;
  return 3 * u * u * a + 6 * u * s * (b - a) + 3 * s * s * (1 - b);
}

/** CSS `cubic-bezier(x1, y1, x2, y2)` evaluated at progress p ∈ [0, 1]. */
export function cubicBezier(e: Ease, p: number): number {
  'worklet';
  if (p <= 0) return 0;
  if (p >= 1) return 1;
  let s = p;
  for (let i = 0; i < 8; i++) {
    const dx = bez(e[0], e[2], s) - p;
    if (Math.abs(dx) < 1e-6) break;
    const slope = bezSlope(e[0], e[2], s);
    if (Math.abs(slope) < 1e-6) break;
    s -= dx / slope;
  }
  if (s < 0 || s > 1 || Math.abs(bez(e[0], e[2], s) - p) > 1e-4) {
    let lo = 0;
    let hi = 1;
    for (let i = 0; i < 40; i++) {
      s = (lo + hi) / 2;
      if (bez(e[0], e[2], s) < p) lo = s;
      else hi = s;
    }
  }
  return bez(e[1], e[3], s);
}

/** Value of a piecewise track at t. Before the first segment → its `from`;
 * in gaps and after the end → the previous segment's `to`. t1 <= t0 is a step. */
export function track(segs: readonly Seg[], t: number): number {
  'worklet';
  if (segs.length === 0) return 0;
  if (t < segs[0].t0) return segs[0].from;
  let v = segs[0].from;
  for (let i = 0; i < segs.length; i++) {
    const s = segs[i];
    if (t < s.t0) return v;
    if (t >= s.t1) {
      v = s.to;
      continue;
    }
    const p = (t - s.t0) / (s.t1 - s.t0);
    return s.from + (s.to - s.from) * cubicBezier(s.ease ?? LINEAR, p);
  }
  return v;
}

export function ph1(t: number): number {
  'worklet';
  return t < DAY.P2 ? 1 : 0;
}

export function ph2(t: number): number {
  'worklet';
  return t < DAY.P2 ? 0 : 1;
}

const POP_MS = 450;

/** Character pop-in: 0 → 1 on one overshoot curve. */
export function popScale(t: number): number {
  'worklet';
  return cubicBezier(OVERSHOOT, Math.min(1, Math.max(0, t / POP_MS)));
}

/** Squash & stretch amount riding on the pop (0 at both ends). */
export function popSquash(t: number): number {
  'worklet';
  const p = Math.min(1, Math.max(0, t / POP_MS));
  return 0.12 * Math.sin(Math.PI * p);
}

export function dayFade(t: number): number {
  'worklet';
  if (t < DAY.FADE_START) return 1;
  return Math.max(
    0,
    1 - (t - DAY.FADE_START) / (DAY.DURATION - DAY.FADE_START),
  );
}

/** Text / banner slam: from `fromScale` down to 1 on one overshoot curve. */
export function slam(
  t: number,
  t0: number,
  ms: number,
  fromScale: number,
): {opacity: number; scale: number} {
  'worklet';
  if (t < t0) return {opacity: 0, scale: fromScale};
  const p = Math.min(1, (t - t0) / ms);
  // Exact settled value: 2.8 + (1 - 2.8) is 1.0000000000000002 in floats.
  if (p >= 1) return {opacity: 1, scale: 1};
  return {
    opacity: Math.min(1, p / 0.4),
    scale: fromScale + (1 - fromScale) * cubicBezier(OVERSHOOT, p),
  };
}

/** Week-finale panel slam: from 1.7× and tilted `rotDeg` to 1× and straight. */
export function slamPanel(
  t: number,
  t0: number,
  rotDeg: number,
): {opacity: number; scale: number; rot: number} {
  'worklet';
  if (t < t0) return {opacity: 0, scale: 1.7, rot: rotDeg};
  const p = Math.min(1, (t - t0) / WEEK.PANEL_MS);
  const e = cubicBezier(OVERSHOOT_PANEL, p);
  return {opacity: Math.min(1, p / 0.4), scale: 1.7 - 0.7 * e, rot: rotDeg * (1 - e)};
}

/** Manga shake (px): deterministic pseudo-noise, zero outside [t0, t1). */
export function shake(
  t: number,
  clock: number,
  t0: number,
  t1: number,
  amp: number,
): {x: number; y: number} {
  'worklet';
  if (t < t0 || t >= t1) return {x: 0, y: 0};
  return {
    x: amp * Math.sin(clock * 0.19) * Math.cos(clock * 0.071),
    y: amp * 0.75 * Math.sin(clock * 0.23 + 1.3),
  };
}

/** Decaying page shake when the week banner lands. */
export function thud(t: number): {x: number; y: number} {
  'worklet';
  if (t <= WEEK.THUD_T0 || t >= WEEK.THUD_T0 + WEEK.THUD_MS) return {x: 0, y: 0};
  const p = (t - WEEK.THUD_T0) / WEEK.THUD_MS;
  const d = 1 - p;
  return {x: 6 * d * Math.sin(p * Math.PI * 5), y: 4 * d * Math.sin(p * Math.PI * 7)};
}

/** 0 → 1 → 0 over `period` ms, smooth (CSS `alternate` look). */
export function pingPong(clock: number, period: number): number {
  'worklet';
  return 0.5 - 0.5 * Math.cos((2 * Math.PI * clock) / period);
}

/** 0 → 1 sawtooth over `period` ms; negative clocks wrap correctly. */
export function saw(clock: number, period: number): number {
  'worklet';
  return (((clock % period) + period) % period) / period;
}

/** Reduced motion pins the pose that stands for the whole celebration. */
export function effectiveT(
  kind: 'day' | 'week',
  reduced: boolean,
  t: number,
): number {
  'worklet';
  if (!reduced) return t;
  return kind === 'day' ? DAY.HOLD : WEEK.END;
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `node_modules/.bin/jest __tests__/celebrationTimeline.test.ts`
Expected: PASS. If Jest fails *while transforming* the file (worklets babel plugin), stop and report. Do not strip the `'worklet'` directives.

- [ ] **Step 5: Commit**

```bash
git add src/celebration/timeline.ts __tests__/celebrationTimeline.test.ts
git commit -m "feat(celebration): worklet timeline — easing, tracks, phases

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: `shapes.ts`: layer model + SVG path builders

**Files:**
- Create: `src/celebration/shapes.ts`
- Test: `__tests__/celebrationShapes.test.ts`

**Interfaces:**
- Consumes: `Seg` from `timeline.ts`.
- Produces:
  ```ts
  export const INK = '#111111'; export const WHITE = '#FFFFFF';
  export interface Shape { d: string; fill?: string; stroke?: string; sw?: number; cap?: 'round' | 'butt' | 'square'; join?: 'round' | 'miter' | 'bevel'; opacity?: number; dash?: {on: number; off: number; speed: number}; trimEnd?: readonly Seg[]; noOutline?: boolean }
  export interface LayerState { opacity?: number; tx?: number; ty?: number; rot?: number; sx?: number; sy?: number; ox?: number; oy?: number }
  export type LayerAnim = (t: number, clock: number) => LayerState;
  export interface Layer { shapes?: Shape[]; children?: Layer[]; anim?: LayerAnim; clip?: string }
  ellipse(cx, cy, rx, ry, rot = 0): string; circle(cx, cy, r): string; rect(x, y, w, h, r = 0): string
  polygon(pts: ReadonlyArray<readonly [number, number]>): string; dots(x0, y0, w, h, step, r): string
  star4(x, y, sc): string; star5(x, y, sc): string
  ink(d, fill, sw = 4): Shape; fill(d, color, opacity?): Shape; line(d, color, sw, cap = 'round'): Shape
  ```
  Transform semantics of `LayerState`: rotate (degrees) and scale about (ox, oy), then translate by (tx, ty).

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationShapes.test.ts`:

```ts
import {
  INK,
  circle,
  dots,
  ellipse,
  fill,
  ink,
  line,
  polygon,
  rect,
  star4,
  star5,
} from '../src/celebration/shapes';

describe('path builders', () => {
  it('builds an ellipse from two half arcs', () => {
    expect(ellipse(10, 20, 5, 3)).toBe(
      'M15 20 A5 3 0 1 0 5 20 A5 3 0 1 0 15 20 Z',
    );
  });
  it('rotates the ellipse start point with the arc rotation', () => {
    expect(ellipse(0, 0, 10, 5, 90)).toBe(
      'M0 10 A10 5 90 1 0 0 -10 A10 5 90 1 0 0 10 Z',
    );
  });
  it('builds a circle as a round ellipse', () => {
    expect(circle(1, 2, 3)).toBe(ellipse(1, 2, 3, 3));
  });
  it('builds sharp and rounded rects', () => {
    expect(rect(0, 0, 10, 5)).toBe('M0 0H10V5H0Z');
    expect(rect(0, 0, 10, 10, 2)).toBe(
      'M2 0H8A2 2 0 0 1 10 2V8A2 2 0 0 1 8 10H2A2 2 0 0 1 0 8V2A2 2 0 0 1 2 0Z',
    );
  });
  it('clamps the corner radius to half the short side', () => {
    expect(rect(0, 0, 10, 4, 9)).toBe(rect(0, 0, 10, 4, 2));
  });
  it('builds polygons', () => {
    expect(polygon([[0, 0], [1, 0], [1, 1]])).toBe('M0 0L1 0L1 1Z');
  });
  it('lays halftone dots on a grid offset by half a step', () => {
    const d = dots(0, 0, 20, 20, 10, 2);
    expect(d.match(/M/g)).toHaveLength(4);
    expect(d.startsWith(circle(5, 5, 2))).toBe(true);
  });
  it('scales stars around their centre', () => {
    expect(star4(0, 0, 1).startsWith('M0 -10L')).toBe(true);
    expect(star4(10, 10, 2).startsWith('M10 -10L')).toBe(true);
    expect(star5(0, 0, 1).match(/L/g)).toHaveLength(9);
  });
  it('never emits NaN', () => {
    expect(ellipse(1 / 3, 2 / 3, 1, 1, 33)).not.toMatch(/NaN/);
  });
});

describe('shape factories', () => {
  it('ink = filled shape with a 4px ink outline', () => {
    expect(ink('M0 0Z', '#FF0000')).toEqual({
      d: 'M0 0Z',
      fill: '#FF0000',
      stroke: INK,
      sw: 4,
      join: 'round',
    });
  });
  it('fill = fill only', () => {
    expect(fill('M0 0Z', '#00FF00', 0.5)).toEqual({
      d: 'M0 0Z',
      fill: '#00FF00',
      opacity: 0.5,
    });
  });
  it('line = round-capped stroke', () => {
    expect(line('M0 0L1 1', INK, 3)).toEqual({
      d: 'M0 0L1 1',
      stroke: INK,
      sw: 3,
      cap: 'round',
      join: 'round',
    });
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationShapes.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/shapes'`.

- [ ] **Step 3: Implement**

Create `src/celebration/shapes.ts`:

```ts
// src/celebration/shapes.ts
//
// Data model + SVG-path builders for the celebration art. Characters are
// plain data (layers of shapes) ported 1:1 from the approved prototypes in
// docs/superpowers/specs/2026-09-25-celebrations/; render/LayerView.tsx draws
// them with Skia. No React / Skia imports here, so it runs in Jest.

import type {Seg} from './timeline';

export const INK = '#111111';
export const WHITE = '#FFFFFF';

export interface Shape {
  /** SVG path data. */
  d: string;
  fill?: string;
  stroke?: string;
  /** Stroke width. */
  sw?: number;
  cap?: 'round' | 'butt' | 'square';
  join?: 'round' | 'miter' | 'bevel';
  opacity?: number;
  /** Marching dashes along the stroke: `speed` px per ms of clock. */
  dash?: {on: number; off: number; speed: number};
  /** Stroke drawn only up to track(trimEnd, t) ∈ [0, 1] of its length. */
  trimEnd?: readonly Seg[];
  /** Skipped by the white sticker-outline pass. */
  noOutline?: boolean;
}

/** Rotate (degrees) and scale about (ox, oy), then translate by (tx, ty). */
export interface LayerState {
  opacity?: number;
  tx?: number;
  ty?: number;
  rot?: number;
  sx?: number;
  sy?: number;
  ox?: number;
  oy?: number;
}

/** Must be a worklet: `(t, clock) => { 'worklet'; … }`. */
export type LayerAnim = (t: number, clock: number) => LayerState;

export interface Layer {
  shapes?: Shape[];
  children?: Layer[];
  anim?: LayerAnim;
  /** SVG path in the layer's own coordinates. */
  clip?: string;
}

const n = (x: number): string => String(Math.round(x * 100) / 100);

export function ellipse(
  cx: number,
  cy: number,
  rx: number,
  ry: number,
  rot = 0,
): string {
  const a = (rot * Math.PI) / 180;
  const dx = rx * Math.cos(a);
  const dy = rx * Math.sin(a);
  const arc = `A${n(rx)} ${n(ry)} ${n(rot)} 1 0`;
  const p0 = `${n(cx + dx)} ${n(cy + dy)}`;
  const p1 = `${n(cx - dx)} ${n(cy - dy)}`;
  return `M${p0} ${arc} ${p1} ${arc} ${p0} Z`;
}

export function circle(cx: number, cy: number, r: number): string {
  return ellipse(cx, cy, r, r);
}

export function rect(x: number, y: number, w: number, h: number, r = 0): string {
  if (r <= 0) return `M${n(x)} ${n(y)}H${n(x + w)}V${n(y + h)}H${n(x)}Z`;
  const k = Math.min(r, w / 2, h / 2);
  const a = `A${n(k)} ${n(k)} 0 0 1`;
  return (
    `M${n(x + k)} ${n(y)}H${n(x + w - k)}${a} ${n(x + w)} ${n(y + k)}` +
    `V${n(y + h - k)}${a} ${n(x + w - k)} ${n(y + h)}` +
    `H${n(x + k)}${a} ${n(x)} ${n(y + h - k)}` +
    `V${n(y + k)}${a} ${n(x + k)} ${n(y)}Z`
  );
}

export function polygon(pts: ReadonlyArray<readonly [number, number]>): string {
  return `M${pts.map(([x, y]) => `${n(x)} ${n(y)}`).join('L')}Z`;
}

/** Halftone dot grid as one path; dots sit at (x0 + step/2 + k·step, …). */
export function dots(
  x0: number,
  y0: number,
  w: number,
  h: number,
  step: number,
  r: number,
): string {
  let out = '';
  for (let y = y0 + step / 2; y < y0 + h; y += step) {
    for (let x = x0 + step / 2; x < x0 + w; x += step) out += circle(x, y, r);
  }
  return out;
}

const STAR4: ReadonlyArray<readonly [number, number]> = [
  [0, -10], [2.5, -2.5], [10, 0], [2.5, 2.5],
  [0, 10], [-2.5, 2.5], [-10, 0], [-2.5, -2.5],
];
const STAR5: ReadonlyArray<readonly [number, number]> = [
  [0, -10], [3, -3], [10, -3], [4.5, 2], [6.5, 9.5],
  [0, 5.2], [-6.5, 9.5], [-4.5, 2], [-10, -3], [-3, -3],
];

const placed = (
  pts: ReadonlyArray<readonly [number, number]>,
  x: number,
  y: number,
  sc: number,
) => polygon(pts.map(([px, py]) => [x + px * sc, y + py * sc] as const));

/** 4-point sparkle centred on (x, y). */
export function star4(x: number, y: number, sc: number): string {
  return placed(STAR4, x, y, sc);
}

/** 5-point star (star eyes) centred on (x, y). */
export function star5(x: number, y: number, sc: number): string {
  return placed(STAR5, x, y, sc);
}

/** Filled shape with the 4px ink outline of the sticker style. */
export function ink(d: string, fillColor: string, sw = 4): Shape {
  return {d, fill: fillColor, stroke: INK, sw, join: 'round'};
}

export function fill(d: string, color: string, opacity?: number): Shape {
  return opacity == null ? {d, fill: color} : {d, fill: color, opacity};
}

export function line(
  d: string,
  color: string,
  sw: number,
  cap: 'round' | 'butt' = 'round',
): Shape {
  return {d, stroke: color, sw, cap, join: 'round'};
}
```

(Prettier will reflow the `STAR4`/`STAR5` literals in Step 4; that is fine.)

- [ ] **Step 4: Run tests and lint**

Run: `node_modules/.bin/jest __tests__/celebrationShapes.test.ts && node_modules/.bin/eslint --fix src/celebration/shapes.ts`
Expected: tests PASS; eslint reports no errors after `--fix`.

- [ ] **Step 5: Commit**

```bash
git add src/celebration/shapes.ts __tests__/celebrationShapes.test.ts
git commit -m "feat(celebration): layer/shape model and SVG path builders

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: `scenes.ts`: events, picker, captions, recap, gate, glyphs

**Files:**
- Create: `src/celebration/scenes.ts`
- Test: `__tests__/celebrationScenes.test.ts`

**Interfaces:**
- Consumes: `activityColor` from `src/common/planColor.ts`; `type WeekRecap` from `src/common/databaseService.ts` (Task 2).
- Produces:
  ```ts
  export type CharacterId = 'taro' | 'mochi' | 'nami' | 'capi';
  export type CelebrationEvent =
    | {kind: 'day'; sessionName: string}
    | {kind: 'week'; weekId: number}
    | {kind: 'activity'; slug: string; activityId: number; name: string; durationMinutes: number | null};
  export interface SceneBg {color: string; dot: string}
  export interface DayScene {characterId: CharacterId; bg: SceneBg | null; word: string; caption: string}
  export const DAY_CAST, ACTIVITY_CHARACTER, FALLBACK_ACTIVITIES, WORDS, BANNER_WORD, SFX_GLYPHS
  export function pickNoRepeat<T>(pool: readonly T[], last: T | null, random: () => number): T
  export function createScenePicker(random?: () => number): {pick(e: Exclude<CelebrationEvent, {kind: 'week'}>): DayScene}
  export function fallbackBg(activityId: number): SceneBg
  export function dayCaption(sessionName: string): string
  export function activityCaption(name: string, durationMinutes: number | null): string
  export function finishOutcome(wasFinished: boolean, weekFinished: boolean): 'updated' | 'day' | 'week'
  export function recapColumns(r: WeekRecap): Array<{value: string; label: string}>
  export function weekHeader(r: WeekRecap): string
  export function createGate(): {tryOpen(): boolean; release(): void}
  ```

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationScenes.test.ts`:

```ts
import {ACTIVITIES} from '../src/seeds/activities';
import {
  ACTIVITY_CHARACTER,
  BANNER_WORD,
  FALLBACK_ACTIVITIES,
  SFX_GLYPHS,
  WORDS,
  activityCaption,
  createGate,
  createScenePicker,
  dayCaption,
  fallbackBg,
  finishOutcome,
  pickNoRepeat,
  recapColumns,
  weekHeader,
} from '../src/celebration/scenes';
import type {WeekRecap} from '../src/common/databaseService';

const RECAP: WeekRecap = {
  planName: 'Surf 2.0',
  weekNumber: 38,
  sessionsDone: 5,
  sessionsTotal: 5,
  activityCount: 3,
  kcal: 2340.4,
};

describe('pickNoRepeat', () => {
  it('never repeats back-to-back', () => {
    let last: string | null = null;
    for (let i = 0; i < 200; i++) {
      const next = pickNoRepeat(['a', 'b', 'c'], last, Math.random);
      expect(next).not.toBe(last);
      last = next;
    }
  });
  it('returns the only element of a single-item pool', () => {
    expect(pickNoRepeat(['a'], 'a', Math.random)).toBe('a');
  });
});

describe('createScenePicker', () => {
  it('alternates Taro and Mochi for days, never the same twice in a row', () => {
    const picker = createScenePicker();
    let last: string | null = null;
    for (let i = 0; i < 50; i++) {
      const scene = picker.pick({kind: 'day', sessionName: 'Foundation A'});
      expect(['taro', 'mochi']).toContain(scene.characterId);
      expect(scene.characterId).not.toBe(last);
      expect(scene.bg).toBeNull();
      expect(scene.caption).toBe('DAY CLEAR · FOUNDATION A');
      last = scene.characterId;
    }
  });
  it('sends surf to Nami and altinha to Capi', () => {
    const picker = createScenePicker();
    const surf = picker.pick({kind: 'activity', slug: 'surf', activityId: 1, name: 'Surfing', durationMinutes: 90});
    expect(surf).toMatchObject({characterId: 'nami', bg: null, caption: 'SURFING LOGGED · 90 MIN'});
    const altinha = picker.pick({kind: 'activity', slug: 'altinha', activityId: 2, name: 'Altinha', durationMinutes: null});
    expect(altinha).toMatchObject({characterId: 'capi', bg: null, caption: 'ALTINHA LOGGED'});
  });
  it('falls back to Taro/Mochi on the activity colour for unknown slugs', () => {
    const scene = createScenePicker().pick({kind: 'activity', slug: 'climbing', activityId: 3, name: 'Climbing', durationMinutes: 60});
    expect(['taro', 'mochi']).toContain(scene.characterId);
    expect(scene.bg).toEqual(fallbackBg(3));
  });
  it('never repeats an SFX word back-to-back for the same character', () => {
    const picker = createScenePicker();
    let last: string | null = null;
    for (let i = 0; i < 100; i++) {
      const scene = picker.pick({kind: 'activity', slug: 'surf', activityId: 1, name: 'Surfing', durationMinutes: null});
      expect(WORDS.nami).toContain(scene.word);
      expect(scene.word).not.toBe(last);
      last = scene.word;
    }
  });
});

describe('glyph coverage (Skia <Text> has no font fallback)', () => {
  it('uses only glyphs from the bundled font subset', () => {
    const all = [...Object.values(WORDS).flat(), BANNER_WORD].join('');
    for (const ch of all) expect(SFX_GLYPHS).toContain(ch);
  });
});

describe('activity mapping', () => {
  it('decides for every seeded activity: own character or deliberate fallback', () => {
    for (const a of ACTIVITIES) {
      expect(a.slug in ACTIVITY_CHARACTER || FALLBACK_ACTIVITIES.includes(a.slug)).toBe(true);
    }
  });
});

describe('captions', () => {
  it('formats day and activity captions', () => {
    expect(dayCaption('Foundation A')).toBe('DAY CLEAR · FOUNDATION A');
    expect(activityCaption('Surfing', 45)).toBe('SURFING LOGGED · 45 MIN');
    expect(activityCaption('Altinha', null)).toBe('ALTINHA LOGGED');
  });
});

describe('finishOutcome', () => {
  it('only celebrates a first finish', () => {
    expect(finishOutcome(true, false)).toBe('updated');
    expect(finishOutcome(true, true)).toBe('updated');
    expect(finishOutcome(false, false)).toBe('day');
    expect(finishOutcome(false, true)).toBe('week');
  });
});

describe('recap formatting', () => {
  it('renders three columns with a ~kcal', () => {
    expect(recapColumns(RECAP)).toEqual([
      {value: '5/5', label: 'SESSIONS'},
      {value: '3', label: 'ACTIVITIES'},
      {value: '~2340', label: 'KCAL'},
    ]);
  });
  it('omits kcal when unknown (never ~0) and singularises one activity', () => {
    expect(recapColumns({...RECAP, kcal: null, activityCount: 1})).toEqual([
      {value: '5/5', label: 'SESSIONS'},
      {value: '1', label: 'ACTIVITY'},
    ]);
  });
  it('builds the header line', () => {
    expect(weekHeader(RECAP)).toBe('WEEK 38 · SURF 2.0');
  });
});

describe('createGate', () => {
  it('drops a second celebration while one is running', () => {
    const gate = createGate();
    expect(gate.tryOpen()).toBe(true);
    expect(gate.tryOpen()).toBe(false);
    gate.release();
    expect(gate.tryOpen()).toBe(true);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationScenes.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/scenes'`.

- [ ] **Step 3: Implement**

Create `src/celebration/scenes.ts`:

```ts
// src/celebration/scenes.ts
//
// Pure celebration logic: which crew member celebrates what, the SFX word
// pools (drawn without immediate repetition — in-memory, resets on restart),
// captions, week-recap formatting and the "one show at a time" gate.

import {activityColor} from '../common/planColor';
import type {WeekRecap} from '../common/databaseService';

export type CharacterId = 'taro' | 'mochi' | 'nami' | 'capi';

export type CelebrationEvent =
  | {kind: 'day'; sessionName: string}
  | {kind: 'week'; weekId: number}
  | {
      kind: 'activity';
      slug: string;
      activityId: number;
      name: string;
      durationMinutes: number | null;
    };

export interface SceneBg {
  color: string;
  dot: string;
}

export interface DayScene {
  characterId: CharacterId;
  /** null = the character's own background. */
  bg: SceneBg | null;
  word: string;
  caption: string;
}

export const DAY_CAST: readonly CharacterId[] = ['taro', 'mochi'];

export const ACTIVITY_CHARACTER: Readonly<Record<string, CharacterId>> = {
  surf: 'nami',
  altinha: 'capi',
};

/** Seeded activities that deliberately use the Taro/Mochi fallback. */
export const FALLBACK_ACTIVITIES: readonly string[] = [];

export const WORDS: Readonly<Record<CharacterId, readonly string[]>> = {
  taro: ['ヤッタ!!', 'サイコー!!', 'カンペキ!!'],
  mochi: ['ムキムキ!!', 'パワー!!', 'ドーン!!'],
  nami: ['スゴイ!!', 'サイコー!!', 'ヤッタ!!'],
  capi: ['ヤバイ!!', 'スゴイ!!', 'ナイス!!'],
};

export const BANNER_WORD = '週クリア!!';

/** Every non-ASCII glyph the SFX font subset must contain
 * (assets/fonts/DelaGothicOne-celebration.ttf is cut to exactly this + ASCII). */
export const SFX_GLYPHS = 'ヤッタサイコーカンペキムパワドスゴバナ週クリア!';

export function pickNoRepeat<T>(
  pool: readonly T[],
  last: T | null,
  random: () => number,
): T {
  const candidates =
    pool.length > 1 && last != null ? pool.filter(x => x !== last) : pool;
  return candidates[Math.floor(random() * candidates.length)];
}

export function fallbackBg(activityId: number): SceneBg {
  const {bg, fg} = activityColor(activityId);
  return {color: bg, dot: `${fg}55`};
}

export function dayCaption(sessionName: string): string {
  return `DAY CLEAR · ${sessionName.toUpperCase()}`;
}

export function activityCaption(
  name: string,
  durationMinutes: number | null,
): string {
  const base = `${name.toUpperCase()} LOGGED`;
  return durationMinutes != null ? `${base} · ${durationMinutes} MIN` : base;
}

export function createScenePicker(random: () => number = Math.random) {
  let lastDay: CharacterId | null = null;
  const lastWord = new Map<CharacterId, string>();

  const word = (id: CharacterId): string => {
    const w = pickNoRepeat(WORDS[id], lastWord.get(id) ?? null, random);
    lastWord.set(id, w);
    return w;
  };
  const dayCharacter = (): CharacterId => {
    lastDay = pickNoRepeat(DAY_CAST, lastDay, random);
    return lastDay;
  };

  return {
    pick(event: Exclude<CelebrationEvent, {kind: 'week'}>): DayScene {
      if (event.kind === 'day') {
        const id = dayCharacter();
        return {characterId: id, bg: null, word: word(id), caption: dayCaption(event.sessionName)};
      }
      const mapped = ACTIVITY_CHARACTER[event.slug];
      const id = mapped ?? dayCharacter();
      return {
        characterId: id,
        bg: mapped ? null : fallbackBg(event.activityId),
        word: word(id),
        caption: activityCaption(event.name, event.durationMinutes),
      };
    },
  };
}

/** Session.tsx: what a "Finish Day" / "Update Day" press should show. */
export function finishOutcome(
  wasFinished: boolean,
  weekFinished: boolean,
): 'updated' | 'day' | 'week' {
  if (wasFinished) return 'updated';
  return weekFinished ? 'week' : 'day';
}

export function recapColumns(r: WeekRecap): Array<{value: string; label: string}> {
  const cols = [
    {value: `${r.sessionsDone}/${r.sessionsTotal}`, label: 'SESSIONS'},
    {value: String(r.activityCount), label: r.activityCount === 1 ? 'ACTIVITY' : 'ACTIVITIES'},
  ];
  if (r.kcal != null) cols.push({value: `~${Math.round(r.kcal)}`, label: 'KCAL'});
  return cols;
}

export function weekHeader(r: WeekRecap): string {
  return `WEEK ${r.weekNumber} · ${r.planName.toUpperCase()}`;
}

/** One show at a time: a second celebrate() while one runs is dropped, not queued. */
export function createGate() {
  let open = false;
  return {
    tryOpen(): boolean {
      if (open) return false;
      open = true;
      return true;
    },
    release(): void {
      open = false;
    },
  };
}
```

- [ ] **Step 4: Run tests and lint**

Run: `node_modules/.bin/jest __tests__/celebrationScenes.test.ts && node_modules/.bin/eslint --fix src/celebration/scenes.ts`
Expected: PASS; no eslint errors.

- [ ] **Step 5: Commit**

```bash
git add src/celebration/scenes.ts __tests__/celebrationScenes.test.ts
git commit -m "feat(celebration): scene picker, captions, recap formatting, gate

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: SFX font subset

**Files:**
- Create: `assets/fonts/DelaGothicOne-celebration.ttf`, `assets/fonts/OFL-DelaGothicOne.txt`

**Interfaces:**
- Consumes: `SFX_GLYPHS` from `src/celebration/scenes.ts`.
- Produces: the font file loaded by `src/celebration/fonts.ts` (Task 7).

- [ ] **Step 1: Download the font and license**

```bash
SCRATCH=$(mktemp -d)
rtk proxy curl -sSL -o "$SCRATCH/DelaGothicOne-Regular.ttf" https://github.com/google/fonts/raw/main/ofl/delagothicone/DelaGothicOne-Regular.ttf
mkdir -p assets/fonts
rtk proxy curl -sSL -o assets/fonts/OFL-DelaGothicOne.txt https://github.com/google/fonts/raw/main/ofl/delagothicone/OFL.txt
head -3 assets/fonts/OFL-DelaGothicOne.txt
```
Expected: the license header reads "Copyright … Dela Gothic One …" and "SIL OPEN FONT LICENSE". If a download fails (network or proxy), follow the `laptop-netz-debug` skill. Do not substitute a different font without asking.

- [ ] **Step 2: Subset to the SFX glyphs + ASCII**

```bash
GLYPHS=$(node_modules/.bin/tsx -e "import {SFX_GLYPHS} from './src/celebration/scenes'; process.stdout.write(SFX_GLYPHS)")
python3 -m fontTools.subset "$SCRATCH/DelaGothicOne-Regular.ttf" \
  --text="$GLYPHS" --unicodes="U+0020-007E" \
  --output-file=assets/fonts/DelaGothicOne-celebration.ttf
```

- [ ] **Step 3: Verify every glyph is present (tofu guard)**

```bash
GLYPHS="$GLYPHS" python3 - <<'EOF'
import os
from fontTools.ttLib import TTFont
f = TTFont('assets/fonts/DelaGothicOne-celebration.ttf')
cmap = f.getBestCmap()
need = os.environ['GLYPHS'] + 'WEEKCLAR '
missing = [c for c in need if ord(c) not in cmap]
print('missing:', missing)
print('size KB:', round(os.path.getsize('assets/fonts/DelaGothicOne-celebration.ttf') / 1024, 1))
assert not missing
EOF
```
Expected: `missing: []` and a size of a few dozen KB at most. If `週` is missing, stop and ask; the banner word would need to change.

- [ ] **Step 4: Commit**

```bash
git add assets/fonts/DelaGothicOne-celebration.ttf assets/fonts/OFL-DelaGothicOne.txt
git commit -m "feat(celebration): Dela Gothic One subset for katakana SFX (OFL)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Skia renderer + character helpers

**Files:**
- Create: `src/celebration/fonts.ts`, `src/celebration/render/LayerView.tsx`, `src/celebration/render/CharacterView.tsx`, `src/celebration/render/SfxText.tsx`, `src/celebration/characters/types.ts`, `src/celebration/characters/common.ts`

**Interfaces:**
- Consumes: `timeline.ts` (Task 3), `shapes.ts` (Task 4), `SceneBg` from `scenes.ts` (Task 5), the font (Task 6).
- Produces:
  - `SFX_FONT` (require'd asset), `SFX_SIZE = 36`, `BANNER_SIZE = 52`, `BANNER_SUB_SIZE = 15`
  - `LayerView: React.FC<{layer: Layer; t: SharedValue<number>; clock: SharedValue<number>; mode: 'normal' | 'outline'}>`
  - `CharacterView: React.FC<{def: CharacterDef; t: SharedValue<number>; clock: SharedValue<number>}>`
  - `SfxText: React.FC<{word: string; spec: SfxSpec; t: SharedValue<number>; font: SkFont | null}>`
  - `interface SfxSpec {x: number; y: number; fill: string; t0: number; size: number}`, `interface CharacterDef {bg: SceneBg; back: Layer[]; body: Layer[]; front: Layer[]; sfx: SfxSpec}`
  - common helpers: `TEAR_BLUE, MOUTH, TONGUE`, `phase1(children)`, `phase2(children)`, `popAndShake(children, ox = 120, oy = 230)`, `place(tx, ty, s, children)`, `sparkleEyes(xs, y, rx, ry): Layer[]`, `sparkle(x, y, sc, color): Layer`, `starEye(x, y, sc): Layer`, `hatch(lx, rx, y): Shape`, `drip(shape, delay, period = 500): Layer`, `flick(shapes, ox, oy): Layer`, `tearFountains(paths): Layer`

There is no Jest test for this task: Skia doesn't render meaningfully in Jest (see spec, Testing). The character-data tests in Task 9 exercise `common.ts`.

- [ ] **Step 1: Create `src/celebration/fonts.ts`**

```ts
// src/celebration/fonts.ts
//
// Subset of Dela Gothic One (SIL OFL, assets/fonts/OFL-DelaGothicOne.txt):
// only scenes.SFX_GLYPHS + printable ASCII. Skia's <Text> has no font
// fallback — Roboto has no katakana and would draw tofu boxes.
export const SFX_FONT = require('../../assets/fonts/DelaGothicOne-celebration.ttf');
export const SFX_SIZE = 36;
export const BANNER_SIZE = 52;
export const BANNER_SUB_SIZE = 15;
```

- [ ] **Step 2: Create `src/celebration/characters/types.ts`**

```ts
// src/celebration/characters/types.ts
import type {Layer} from '../shapes';
import type {SceneBg} from '../scenes';

/** Where and when the katakana SFX slams in (240×240 character space). */
export interface SfxSpec {
  x: number;
  y: number;
  fill: string;
  t0: number;
  size: number;
}

/** A crew member: background scenery (`back`), the sticker-outlined
 * character (`body`), overlays (`front`) — all in 240×240 space. */
export interface CharacterDef {
  bg: SceneBg;
  back: Layer[];
  body: Layer[];
  front: Layer[];
  sfx: SfxSpec;
}
```

- [ ] **Step 3: Create `src/celebration/characters/common.ts`**

```ts
// src/celebration/characters/common.ts
//
// Art helpers shared by the crew — ports of the prototype's sparkleEyes,
// star, hatch, drip, flick … helpers. Returns plain data; every anim is a
// worklet capturing only numbers.

import {INK, WHITE, circle, ellipse, fill, line, star4, star5} from '../shapes';
import type {Layer, Shape} from '../shapes';
import {DAY, pingPong, ph1, ph2, popScale, popSquash, saw, shake} from '../timeline';

export const TEAR_BLUE = '#5EC8FF';
export const MOUTH = '#6B1B1B';
export const TONGUE = '#FF7A7A';
const TEAR_POOL = '#7FD3FF';
const STAR_YELLOW = '#FFEB3B';
const HATCH_RED = '#E5533D';

export function phase1(children: Layer[]): Layer {
  return {
    children,
    anim: t => {
      'worklet';
      return {opacity: ph1(t)};
    },
  };
}

export function phase2(children: Layer[]): Layer {
  return {
    children,
    anim: t => {
      'worklet';
      return {opacity: ph2(t)};
    },
  };
}

/** Pop-in with squash & stretch around (ox, oy), then manga shake in phase 2. */
export function popAndShake(children: Layer[], ox = 120, oy = 230): Layer {
  return {
    anim: t => {
      'worklet';
      const s = popScale(t);
      const q = popSquash(t);
      return {sx: s * (1 + q), sy: s * (1 - q), ox, oy};
    },
    children: [
      {
        anim: (t, c) => {
          'worklet';
          const o = shake(t, c, DAY.P2, DAY.SHAKE_END, 4);
          return {tx: o.x, ty: o.y};
        },
        children,
      },
    ],
  };
}

/** Static SVG `translate(tx ty) scale(s)`. */
export function place(tx: number, ty: number, s: number, children: Layer[]): Layer {
  return {
    children,
    anim: () => {
      'worklet';
      return {tx, ty, sx: s, sy: s};
    },
  };
}

/** Big glossy anime eyes with a tear pool and two highlights; they wobble. */
export function sparkleEyes(xs: readonly number[], y: number, rx: number, ry: number): Layer[] {
  return xs.map(cx => ({
    anim: (_t: number, c: number) => {
      'worklet';
      const p = pingPong(c, 700);
      return {sx: 1 + 0.06 * p, sy: 1 - 0.04 * p, ox: cx, oy: y};
    },
    shapes: [
      fill(ellipse(cx, y, rx, ry), INK),
      fill(ellipse(cx, y + ry * 0.6, rx * 0.7, ry * 0.28), TEAR_POOL, 0.9),
      fill(circle(cx + rx * 0.35, y - ry * 0.42, rx * 0.38), WHITE),
      fill(circle(cx - rx * 0.35, y + ry * 0.33, rx * 0.18), WHITE),
    ],
  }));
}

const twinkle = (x: number, y: number) => (_t: number, c: number) => {
  'worklet';
  const p = pingPong(c, 1400);
  const s = 0.4 + 0.7 * p;
  return {sx: s, sy: s, rot: 25 * p, ox: x, oy: y};
};

/** 4-point sparkle that pulses and turns. */
export function sparkle(x: number, y: number, sc: number, color: string): Layer {
  return {
    anim: twinkle(x, y),
    shapes: [{d: star4(x, y, sc), fill: color, stroke: INK, sw: 2 * sc, join: 'round'}],
  };
}

/** Yellow 5-point star eye that pulses and turns. */
export function starEye(x: number, y: number, sc: number): Layer {
  return {
    anim: twinkle(x, y),
    shapes: [{d: star5(x, y, sc), fill: STAR_YELLOW, stroke: INK, sw: 3, join: 'round'}],
  };
}

/** Manga blush: three diagonal strokes under each eye. */
export function hatch(lx: number, rx: number, y: number): Shape {
  const seg = (x: number) => `M${x} ${y}l6 -8`;
  return line([lx, lx + 8, lx + 16, rx, rx + 8, rx + 16].map(seg).join(''), HATCH_RED, 2.5);
}

/** Falling droplet: drops 40px and fades over `period`, offset by `delay`. */
export function drip(shape: Shape, delay: number, period = 500): Layer {
  return {
    shapes: [shape],
    anim: (_t, c) => {
      'worklet';
      const p = saw(c - delay, period);
      return {ty: 40 * p, opacity: 1 - p};
    },
  };
}

/** Flame / splash flicker anchored at (ox, oy). */
export function flick(shapes: Shape[], ox: number, oy: number): Layer {
  return {
    shapes,
    anim: (_t, c) => {
      'worklet';
      const p = pingPong(c, 280);
      return {sx: 1 + 0.04 * p, sy: 1 + 0.09 * p, ox, oy};
    },
  };
}

/** Taro's tear fountains: ink rim, blue stream, marching white highlight. */
export function tearFountains(paths: readonly string[]): Layer {
  return {
    shapes: paths.flatMap(d => [
      line(d, INK, 19),
      line(d, TEAR_BLUE, 12),
      {d, stroke: WHITE, sw: 4, cap: 'round' as const, dash: {on: 10, off: 14, speed: 48 / 350}, noOutline: true},
    ]),
  };
}
```

- [ ] **Step 4: Create `src/celebration/render/LayerView.tsx`**

```tsx
// src/celebration/render/LayerView.tsx
//
// Draws celebration Layers with Skia. Transforms/opacity come from each
// layer's worklet `anim(t, clock)` via derived values, so frames never touch
// the JS thread. Static layers/shapes skip the derived values entirely —
// a character has ~100 shapes, drawn twice (sticker outline + normal).

import React from 'react';
import {DashPathEffect, Group, Path} from '@shopify/react-native-skia';
import {useDerivedValue, type SharedValue} from 'react-native-reanimated';

import {WHITE, type Layer, type Shape} from '../shapes';
import {track} from '../timeline';

/** Extra stroke width of the white sticker border (≈ 6px each side). */
export const OUTLINE_EXTRA = 12;

type Mode = 'normal' | 'outline';

interface LayerProps {
  layer: Layer;
  t: SharedValue<number>;
  clock: SharedValue<number>;
  mode: Mode;
}

interface ShapeProps {
  shape: Shape;
  t: SharedValue<number>;
  clock: SharedValue<number>;
  mode: Mode;
}

export const LayerView: React.FC<LayerProps> = props =>
  props.layer.anim ? <AnimatedLayer {...props} /> : <LayerBody {...props} />;

const AnimatedLayer: React.FC<LayerProps> = props => {
  const {layer, t, clock} = props;
  const anim = layer.anim!;
  const state = useDerivedValue(() => anim(t.value, clock.value));
  const transform = useDerivedValue(() => {
    const s = state.value;
    const ox = s.ox ?? 0;
    const oy = s.oy ?? 0;
    return [
      {translateX: (s.tx ?? 0) + ox},
      {translateY: (s.ty ?? 0) + oy},
      {rotate: ((s.rot ?? 0) * Math.PI) / 180},
      {scaleX: s.sx ?? 1},
      {scaleY: s.sy ?? 1},
      {translateX: -ox},
      {translateY: -oy},
    ];
  });
  const opacity = useDerivedValue(() => state.value.opacity ?? 1);
  return (
    <Group transform={transform} opacity={opacity}>
      <LayerBody {...props} />
    </Group>
  );
};

const LayerBody: React.FC<LayerProps> = ({layer, t, clock, mode}) => {
  const content = (
    <>
      {layer.shapes?.map((s, i) => (
        <ShapeView key={`s${i}`} shape={s} t={t} clock={clock} mode={mode} />
      ))}
      {layer.children?.map((c, i) => (
        <LayerView key={`c${i}`} layer={c} t={t} clock={clock} mode={mode} />
      ))}
    </>
  );
  return layer.clip ? <Group clip={layer.clip}>{content}</Group> : content;
};

const ShapeView: React.FC<ShapeProps> = props =>
  props.shape.dash || props.shape.trimEnd ? (
    <AnimatedShape {...props} />
  ) : (
    <StaticShape {...props} />
  );

const StaticShape: React.FC<ShapeProps> = ({shape, mode}) => {
  if (mode === 'outline') {
    if (shape.noOutline) return null;
    return (
      <>
        {shape.fill && <Path path={shape.d} color={WHITE} />}
        <Path
          path={shape.d}
          color={WHITE}
          style="stroke"
          strokeWidth={(shape.stroke ? shape.sw ?? 1 : 0) + OUTLINE_EXTRA}
          strokeJoin="round"
          strokeCap="round"
        />
      </>
    );
  }
  return (
    <>
      {shape.fill && <Path path={shape.d} color={shape.fill} opacity={shape.opacity} />}
      {shape.stroke && (
        <Path
          path={shape.d}
          color={shape.stroke}
          opacity={shape.opacity}
          style="stroke"
          strokeWidth={shape.sw ?? 1}
          strokeJoin={shape.join ?? 'round'}
          strokeCap={shape.cap ?? 'butt'}
        />
      )}
    </>
  );
};

const AnimatedShape: React.FC<ShapeProps> = ({shape, t, clock, mode}) => {
  const on = shape.dash?.on ?? 0;
  const off = shape.dash?.off ?? 0;
  const speed = shape.dash?.speed ?? 0;
  const trim = shape.trimEnd ?? null;
  const phase = useDerivedValue(() => {
    const period = on + off;
    return period > 0 ? period - ((clock.value * speed) % period) : 0;
  });
  const end = useDerivedValue(() => (trim ? track(trim, t.value) : 1));
  if (mode === 'outline') {
    if (shape.noOutline) return null;
    return (
      <Path
        path={shape.d}
        color={WHITE}
        style="stroke"
        strokeWidth={(shape.sw ?? 1) + OUTLINE_EXTRA}
        strokeJoin="round"
        strokeCap="round"
        end={end}
      />
    );
  }
  return (
    <Path
      path={shape.d}
      color={shape.stroke ?? WHITE}
      opacity={shape.opacity}
      style="stroke"
      strokeWidth={shape.sw ?? 1}
      strokeJoin={shape.join ?? 'round'}
      strokeCap={shape.cap ?? 'butt'}
      end={end}>
      {shape.dash && <DashPathEffect intervals={[on, off]} phase={phase} />}
    </Path>
  );
};
```

(Animated shapes are stroke-only by construction: tear highlights and Nami's trail. A fill on an animated shape is not supported and not needed.)

- [ ] **Step 5: Create `src/celebration/render/CharacterView.tsx`**

```tsx
// src/celebration/render/CharacterView.tsx
//
// back scenery → white sticker outline of the body → body → front overlays.
// The sticker border is the body drawn once more underneath with fat white
// strokes (no image filter): identical to the prototype's feMorphology dilate.

import React from 'react';
import {Group} from '@shopify/react-native-skia';
import type {SharedValue} from 'react-native-reanimated';

import type {CharacterDef} from '../characters/types';
import {LayerView} from './LayerView';

interface Props {
  def: CharacterDef;
  t: SharedValue<number>;
  clock: SharedValue<number>;
}

export const CharacterView: React.FC<Props> = ({def, t, clock}) => (
  <Group>
    {def.back.map((l, i) => (
      <LayerView key={`b${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
    {def.body.map((l, i) => (
      <LayerView key={`o${i}`} layer={l} t={t} clock={clock} mode="outline" />
    ))}
    {def.body.map((l, i) => (
      <LayerView key={`n${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
    {def.front.map((l, i) => (
      <LayerView key={`f${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
  </Group>
);
```

- [ ] **Step 6: Create `src/celebration/render/SfxText.tsx`**

```tsx
// src/celebration/render/SfxText.tsx
//
// Katakana SFX ("ヤッタ!!"): ink stroke under a coloured fill, −8° tilt,
// skewed for the italic look (Dela Gothic One has no italic), slams in from
// 2.8× at spec.t0. Renders nothing until/unless the font loaded.

import React from 'react';
import {Group, Text, type SkFont} from '@shopify/react-native-skia';
import {useDerivedValue, type SharedValue} from 'react-native-reanimated';

import type {SfxSpec} from '../characters/types';
import {INK} from '../shapes';
import {slam} from '../timeline';

const SLAM_MS = 256;
const TILT = (-8 * Math.PI) / 180;
const SKEW = -0.18;

interface Props {
  word: string;
  spec: SfxSpec;
  t: SharedValue<number>;
  font: SkFont | null;
}

export const SfxText: React.FC<Props> = ({word, spec, t, font}) => {
  const {x, y, t0, size} = spec;
  const cy = y - size * 0.35;
  const transform = useDerivedValue(() => {
    const s = slam(t.value, t0, SLAM_MS, 2.8);
    return [
      {translateX: x},
      {translateY: cy},
      {rotate: TILT},
      {scale: s.scale},
      {skewX: SKEW},
      {translateX: -x},
      {translateY: -cy},
    ];
  });
  const opacity = useDerivedValue(() => slam(t.value, t0, SLAM_MS, 2.8).opacity);
  const width = React.useMemo(
    () => (font ? font.measureText(word).width : 0),
    [font, word],
  );
  if (!font) return null;
  const left = x - width / 2;
  return (
    <Group transform={transform} opacity={opacity}>
      <Text x={left} y={y} text={word} font={font} color={INK} style="stroke" strokeWidth={6} strokeJoin="round" />
      <Text x={left} y={y} text={word} font={font} color={spec.fill} />
    </Group>
  );
};
```

- [ ] **Step 7: Type-check and lint the new files**

Run: `node_modules/.bin/eslint --fix src/celebration && node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: eslint clean; the tsc grep prints nothing. If tsc rejects a string for `<Group clip>` (Skia's `ClipDef`), memoize `Skia.Path.MakeFromSVGString(layer.clip)!` in `LayerBody` (and for `p.outline` in Task 11) instead of passing the string. Prove the grep can fail first: append `const probe: number = 'x';` to `src/celebration/fonts.ts`, rerun and confirm it prints the error, then delete that line with an Edit.

- [ ] **Step 8: Commit**

```bash
git add src/celebration
git commit -m "feat(celebration): Skia layer renderer, sticker outline, SFX text

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Taro and Mochi

**Files:**
- Create: `src/celebration/characters/taro.ts`, `src/celebration/characters/mochi.ts`

**Interfaces:**
- Consumes: `shapes.ts`, `timeline.ts`, `characters/common.ts`, `characters/types.ts`.
- Produces: `export const TARO: CharacterDef`, `export const MOCHI: CharacterDef`.

Geometry: `taro()` and `mochi()` in `docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html`. Mochi's flexing arms sit **after** the belly, so the body doesn't hide the biceps (a fix from the review).

- [ ] **Step 1: Create `src/celebration/characters/taro.ts`**

```ts
// src/celebration/characters/taro.ts — Taro the Shiba (training day).
// Ported 1:1 from taro() in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 2 big effect: twin tear fountains.

import {INK, WHITE, circle, ellipse, fill, ink, line, polygon} from '../shapes';
import {DAY} from '../timeline';
import {
  MOUTH,
  TEAR_BLUE,
  TONGUE,
  drip,
  hatch,
  phase1,
  phase2,
  popAndShake,
  sparkle,
  sparkleEyes,
  tearFountains,
} from './common';
import type {CharacterDef} from './types';

const FUR = '#F29A38';
const CREAM = '#FFF1DC';
const EAR = '#FFB4A2';
const GOLD = '#FFD54F';

export const TARO: CharacterDef = {
  bg: {color: '#FF9800', dot: '#E68A00'},
  back: [
    phase1([
      sparkle(38, 60, 1.3, GOLD),
      sparkle(205, 110, 1, GOLD),
      sparkle(212, 40, 1.2, WHITE),
    ]),
  ],
  body: [
    popAndShake([
      {
        shapes: [
          ink(circle(170, 200, 14), FUR),
          fill(circle(170, 200, 6), CREAM),
          ink(ellipse(120, 198, 44, 34), FUR),
          fill(ellipse(120, 206, 24, 20), CREAM),
        ],
      },
      phase1([
        {shapes: [ink(ellipse(82, 200, 11, 9), CREAM), ink(ellipse(158, 200, 11, 9), CREAM)]},
      ]),
      {
        shapes: [
          ink(polygon([[60, 88], [66, 30], [104, 62]]), FUR),
          fill(polygon([[68, 74], [71, 44], [92, 62]]), EAR),
          ink(polygon([[180, 88], [174, 30], [136, 62]]), FUR),
          fill(polygon([[172, 74], [169, 44], [148, 62]]), EAR),
          ink(ellipse(120, 112, 78, 62), FUR),
          fill('M62 124 Q120 70 178 124 Q170 172 120 172 Q70 172 62 124 Z', CREAM),
          fill(ellipse(94, 80, 7, 4.5), CREAM),
          fill(ellipse(146, 80, 7, 4.5), CREAM),
          hatch(60, 158, 146),
          fill(ellipse(120, 128, 7, 5), INK),
        ],
      },
      phase1([
        ...sparkleEyes([92, 148], 110, 17, 21),
        {shapes: [line('M106 137 Q113 146 120 137 Q127 146 134 137', INK, 3.5)]},
      ]),
      phase2([
        {
          shapes: [
            line('M78 100 L104 112 L78 124', INK, 6),
            line('M162 100 L136 112 L162 124', INK, 6),
            ink('M100 138 Q120 132 140 138 Q136 170 120 170 Q104 170 100 138 Z', MOUTH, 3.5),
            fill('M108 162 Q120 153 132 162 Q126 169 120 169 Q114 169 108 162 Z', TONGUE),
            ink(ellipse(62, 168, 11, 9), CREAM),
            ink(ellipse(178, 168, 11, 9), CREAM),
          ],
        },
        tearFountains([
          'M80 114 C 58 86, 28 98, 16 176',
          'M160 114 C 182 86, 212 98, 224 176',
        ]),
        drip(fill(circle(16, 186, 5), TEAR_BLUE), 0),
        drip(fill(circle(224, 186, 5), TEAR_BLUE), 250),
      ]),
    ]),
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: WHITE, t0: DAY.P2, size: 36},
};
```

- [ ] **Step 2: Create `src/celebration/characters/mochi.ts`**

```ts
// src/celebration/characters/mochi.ts — Mochi the hamster gym bro (training day).
// Ported 1:1 from mochi() in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 2 big effect: flame aura. Flexed arms are drawn after the belly so the
// body doesn't hide the biceps (review fix).

import {INK, WHITE, circle, ellipse, fill, ink, line, polygon, rect} from '../shapes';
import {DAY} from '../timeline';
import {MOUTH, flick, hatch, phase1, phase2, popAndShake, sparkle, sparkleEyes} from './common';
import type {CharacterDef} from './types';

const FUR = '#E9A95B';
const CREAM = '#FFF6E8';
const EAR = '#FFB4A2';
const RED = '#E53935';
const FLAME = '#FF5722';
const YELLOW = '#FFEB3B';

function auraPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 26; i++) {
    const a = (i / 26) * Math.PI * 2 - Math.PI / 2;
    const up = Math.max(0, -Math.sin(a));
    const r = i % 2 ? 100 : 118 + up * 40;
    pts.push([120 + Math.cos(a) * r, 150 + Math.sin(a) * r * (i % 2 ? 1 : 1.05)]);
  }
  return pts;
}

const FLAME_L = 'M95 104 C 106 116 110 124 106 134 C 102 142 88 142 84 134 C 80 126 86 118 91 112 C 92 120 97 120 95 104 Z';
const FLAME_L_CORE = 'M95 118 C 101 124 102 130 99 135 C 96 139 92 139 90 135 C 88 131 91 127 95 118 Z';
const FLAME_R = 'M145 104 C 156 116 160 124 156 134 C 152 142 138 142 134 134 C 130 126 136 118 141 112 C 142 120 147 120 145 104 Z';
const FLAME_R_CORE = 'M145 118 C 151 124 152 130 149 135 C 146 139 142 139 140 135 C 138 131 141 127 145 118 Z';

export const MOCHI: CharacterDef = {
  bg: {color: '#FF9800', dot: '#E68A00'},
  back: [phase1([sparkle(30, 40, 1.2, '#FFD54F'), sparkle(212, 176, 1, WHITE)])],
  body: [
    popAndShake([
      phase2([flick([ink(polygon(auraPoints()), YELLOW)], 120, 250)]),
      {
        shapes: [
          ink(circle(62, 76, 18), FUR),
          fill(circle(62, 76, 9), EAR),
          ink(circle(178, 76, 18), FUR),
          fill(circle(178, 76, 9), EAR),
          ink(ellipse(120, 142, 80, 78), FUR),
          fill(ellipse(120, 168, 54, 50), CREAM),
        ],
      },
      phase2([
        {
          shapes: [
            ink(ellipse(44, 150, 24, 17, -25), FUR),
            ink(ellipse(30, 116, 12, 22, 10), FUR),
            ink(circle(32, 92, 13), CREAM),
            line('M40 144 q6 -8 14 -6', INK, 2.5),
            ink(ellipse(196, 150, 24, 17, 25), FUR),
            ink(ellipse(210, 116, 12, 22, -10), FUR),
            ink(circle(208, 92, 13), CREAM),
            line('M200 144 q-6 -8 -14 -6', INK, 2.5),
          ],
        },
      ]),
      {
        shapes: [
          ink('M46 104 Q120 70 194 104 L192 120 Q120 88 48 120 Z', RED),
          ink(polygon([[190, 108], [218, 94], [212, 116]]), RED, 3),
          ink(polygon([[190, 114], [214, 126], [200, 134]]), RED, 3),
          hatch(60, 158, 158),
          ink(polygon([[114, 146], [126, 146], [120, 153]]), '#FF8A9A', 2.5),
        ],
      },
      phase1([
        ...sparkleEyes([95, 145], 132, 14, 17),
        {
          shapes: [
            line('M110 157 Q115 162 120 157 Q125 162 130 157', INK, 3),
            ink(rect(114, 159, 6, 8), WHITE, 2),
            ink(rect(120, 159, 6, 8), WHITE, 2),
            ink(rect(72, 202, 96, 7), '#555555', 2.5),
            ink(rect(64, 190, 14, 30), '#333333'),
            ink(rect(162, 190, 14, 30), '#333333'),
            ink(ellipse(96, 205, 11, 9), CREAM),
            ink(ellipse(144, 205, 11, 9), CREAM),
          ],
        },
      ]),
      phase2([
        {
          shapes: [
            ink(FLAME_L, FLAME, 3),
            fill(FLAME_L_CORE, YELLOW),
            ink(FLAME_R, FLAME, 3),
            fill(FLAME_R_CORE, YELLOW),
            ink('M100 156 Q120 150 140 156 Q138 196 120 198 Q102 196 100 156 Z', MOUTH, 3.5),
            ink(rect(113, 154, 7, 10), WHITE, 2),
            ink(rect(120, 154, 7, 10), WHITE, 2),
            line('M154 80 q6 6 0 12 M170 80 q-6 6 0 12 M156 78 q6 -6 12 0 M156 94 q6 6 12 0', RED, 3.5),
          ],
        },
      ]),
    ]),
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: YELLOW, t0: DAY.P2, size: 36},
};
```

- [ ] **Step 3: Type-check and lint**

Run: `node_modules/.bin/eslint --fix src/celebration/characters && node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: clean.

- [ ] **Step 4: Commit**

```bash
git add src/celebration/characters
git commit -m "feat(celebration): Taro and Mochi

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Nami, Nami close-up, Capi, registry + character-data tests

**Files:**
- Create: `src/celebration/characters/nami.ts`, `src/celebration/characters/capi.ts`, `src/celebration/characters/index.ts`
- Test: `__tests__/celebrationCharacters.test.ts`

**Interfaces:**
- Consumes: Tasks 3, 4, 7, 8.
- Produces: `NAMI`, `NAMI_CLOSE`, `CAPI`: `CharacterDef`; `flyOff(ox: number, oy: number): LayerAnim` (exported from `capi.ts` for the test); `CHARACTERS: Readonly<Record<CharacterId, CharacterDef>>` plus re-exports `TARO, MOCHI, NAMI, NAMI_CLOSE, CAPI` from `characters/index.ts`.

Geometry: `nami()` (v3/v4: ride + backflip + inset) and `capi()` (v2, ball at 216/118, notes drawn instead of ♪ text: the subset font has no ♪) in `crew-prototype.html`. `namiClose()` comes from `week-finale-prototype.html`. `NAMI_CLOSE` is only ever rendered at `DAY.HOLD` (week finale), so it contains the phase-2 pose only.

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationCharacters.test.ts`:

```ts
import {CHARACTERS, NAMI_CLOSE} from '../src/celebration/characters';
import {flyOff} from '../src/celebration/characters/capi';
import type {CharacterDef} from '../src/celebration/characters/types';
import type {Layer} from '../src/celebration/shapes';
import {DAY} from '../src/celebration/timeline';

const ALL: Array<[string, CharacterDef]> = [
  ...Object.entries(CHARACTERS),
  ['namiClose', NAMI_CLOSE],
];
const SAMPLE_T = [0, 200, DAY.P2 - 1, DAY.P2, 1600, 2016, DAY.HOLD, DAY.DURATION];
const SAMPLE_CLOCK = [0, 777, 123456];

function walk(layers: Layer[], visit: (l: Layer) => void): void {
  for (const l of layers) {
    visit(l);
    if (l.children) walk(l.children, visit);
  }
}

describe.each(ALL)('%s', (_name, def) => {
  const layers = [...def.back, ...def.body, ...def.front];

  it('has only well-formed SVG paths', () => {
    walk(layers, l => {
      for (const s of l.shapes ?? []) {
        expect(s.d).toMatch(/^M/);
        expect(s.d).not.toMatch(/NaN|undefined|Infinity/);
      }
      if (l.clip) expect(l.clip).toMatch(/^M/);
    });
  });

  it('animates to finite numbers at every sample time', () => {
    walk(layers, l => {
      if (!l.anim) return;
      for (const t of SAMPLE_T) {
        for (const c of SAMPLE_CLOCK) {
          for (const v of Object.values(l.anim(t, c))) {
            expect(Number.isFinite(v)).toBe(true);
          }
        }
      }
    });
  });

  it('has its SFX settled by DAY.HOLD (the finale freezes there)', () => {
    expect(def.sfx.t0 + 256).toBeLessThanOrEqual(DAY.HOLD);
  });

  it('has a body to outline', () => {
    expect(def.body.length).toBeGreaterThan(0);
  });
});

describe("Capi's yuzu/ball flight", () => {
  it('stays put before phase 2', () => {
    expect(flyOff(120, 52)(DAY.P2 - 1, 0)).toEqual({});
  });
  it('is gone by DAY.HOLD so the frozen finale panel shows no mid-air yuzu', () => {
    expect(flyOff(120, 52)(DAY.HOLD, 0).opacity).toBe(0);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationCharacters.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/characters'`.

- [ ] **Step 3: Create `src/celebration/characters/nami.ts`**

```ts
// src/celebration/characters/nami.ts — Nami the otter (activity: surf).
//
// NAMI: small rider on a Hokusai wave → backflip with board off the lip →
// landing splash → close-up inset panel with star eyes (the phase-2 big
// effect). Ported from nami() (v4) in crew-prototype.html. The flip follows
// the motion rule: X linear, Y rise/fall, one continuous rotation curve.
//
// NAMI_CLOSE: close-up with splash crown, used only by the week finale and
// only rendered at DAY.HOLD — phase-2 pose only. From namiClose() in
// week-finale-prototype.html.

import {INK, WHITE, circle, ellipse, fill, ink, line, polygon, rect} from '../shapes';
import type {Layer, LayerAnim, Shape} from '../shapes';
import {
  DAY,
  EASE_IN_OUT,
  EASE_OUT,
  FALL,
  OVERSHOOT,
  OVERSHOOT_SOFT,
  RISE,
  cubicBezier,
  pingPong,
  shake,
  track,
  type Seg,
} from '../timeline';
import {MOUTH, TONGUE, drip, flick, hatch, phase1, phase2, place, sparkleEyes, starEye} from './common';
import type {CharacterDef} from './types';

const FUR = '#8D5B3E';
const LIGHT = '#E8CBA0';
const SEA = '#0277BD';
const SEA_LIGHT = '#4FC3F7';
const BOARD = '#FFEB3B';
const STRIPE = '#E53935';
const NOSE = '#3E2723';
const EAR_INNER = '#C48B6A';
const BG = {color: '#B3E5FC', dot: '#81D4FA'};

const WAVE =
  'M0 240 L0 70 C 20 30, 80 20, 115 50 C 118 54, 116 60, 110 60 C 92 56, 76 66, 78 86 C 80 104, 98 110, 108 104 C 96 140, 96 180, 120 214 L240 214 L240 240 Z';
const TRAIL = 'M128 150 C 110 40, 210 30, 196 196';

// Timings = prototype percentages of 3.2 s.
const FX: Seg[] = [{t0: 1216, t1: 2016, from: 0, to: 66}];
const FY: Seg[] = [
  {t0: 1216, t1: 1600, from: 0, to: -90, ease: RISE},
  {t0: 1600, t1: 2016, from: -90, to: 30, ease: FALL},
];
const FR: Seg[] = [{t0: 1216, t1: 1984, from: 0, to: -360, ease: EASE_IN_OUT}];
const SQX: Seg[] = [
  {t0: 1984, t1: 2080, from: 1, to: 1.18, ease: EASE_OUT},
  {t0: 2080, t1: 2304, from: 1.18, to: 1, ease: OVERSHOOT},
];
const SQY: Seg[] = [
  {t0: 1984, t1: 2080, from: 1, to: 0.8, ease: EASE_OUT},
  {t0: 2080, t1: 2304, from: 0.8, to: 1, ease: OVERSHOOT},
];
const TRAIL_END: Seg[] = [{t0: 1248, t1: 1920, from: 0, to: 1}];
const TRAIL_OPACITY: Seg[] = [
  {t0: 1216, t1: 1248, from: 0, to: 1},
  {t0: 1920, t1: 2400, from: 1, to: 0},
];
const LAUNCH_OPACITY: Seg[] = [
  {t0: 1216, t1: 1248, from: 0, to: 1},
  {t0: 1760, t1: 1920, from: 1, to: 0},
];
const LAND_SCALE: Seg[] = [{t0: 1984, t1: 2304, from: 0, to: 1, ease: OVERSHOOT}];
const INSET_T0 = 2048;
const INSET_MS = 288;

const foam = (x: number, y: number, r: number): Shape => ({d: circle(x, y, r), fill: WHITE, stroke: INK, sw: 2.5});

const fx: LayerAnim = t => {
  'worklet';
  return {tx: track(FX, t)};
};
const fy: LayerAnim = t => {
  'worklet';
  return {ty: track(FY, t)};
};
const fr: LayerAnim = t => {
  'worklet';
  return {rot: track(FR, t), ox: 128, oy: 146};
};
const squash: LayerAnim = t => {
  'worklet';
  return {sx: track(SQX, t), sy: track(SQY, t), ox: 128, oy: 182};
};
const carve: LayerAnim = (_t, c) => {
  'worklet';
  const p = pingPong(c, 2200);
  return {ty: -4 * p, rot: -3 + 7 * p, ox: 128, oy: 180};
};

/** Full-body rider in its own 240² space (board centre ≈ 146,204). */
function rider(): Layer[] {
  return [
    {
      shapes: [
        ink(ellipse(146, 204, 74, 12, -10), BOARD),
        line('M86 212 L206 191', STRIPE, 4, 'butt'),
        ink('M126 186 Q100 194 90 206 Q112 206 132 196 Z', FUR),
        ink(ellipse(138, 200, 10, 6), FUR),
        ink(ellipse(164, 196, 10, 6), FUR),
        ink(ellipse(150, 168, 30, 32), FUR),
        fill(ellipse(150, 174, 18, 21), LIGHT),
      ],
    },
    phase1([{shapes: [ink(ellipse(112, 160, 18, 8, -20), FUR), ink(ellipse(188, 158, 18, 8, 20), FUR)]}]),
    phase2([
      {
        shapes: [
          ink(ellipse(114, 136, 8, 20, -35), FUR),
          ink(ellipse(186, 136, 8, 20, 35), FUR),
          ink(circle(104, 118, 8), LIGHT),
          ink(circle(196, 118, 8), LIGHT),
        ],
      },
    ]),
    {
      shapes: [
        ink(circle(116, 92, 10), FUR),
        ink(circle(184, 92, 10), FUR),
        ink(ellipse(150, 118, 42, 36), FUR),
        fill(ellipse(150, 130, 30, 21), LIGHT),
        fill(rect(126, 90, 20, 9, 3), INK),
        fill(rect(154, 90, 20, 9, 3), INK),
        line('M146 94 L154 94', INK, 3, 'butt'),
        fill(ellipse(150, 126, 7, 5), NOSE),
      ],
    },
    phase1([
      ...sparkleEyes([136, 164], 114, 8, 10),
      {shapes: [line('M142 134 Q146 139 150 134 Q154 139 158 134', INK, 3)]},
    ]),
    phase2([
      starEye(136, 116, 1.2),
      starEye(164, 116, 1.2),
      {shapes: [ink('M138 134 Q150 130 162 134 Q160 154 150 154 Q140 154 138 134 Z', MOUTH, 3)]},
    ]),
  ];
}

/** Star-eyed close-up face (240² space) — inset panel and NAMI_CLOSE. */
function faceStar(): Layer[] {
  return [
    {
      shapes: [
        ink(circle(58, 70, 16), FUR),
        fill(circle(58, 70, 7), EAR_INNER),
        ink(circle(182, 70, 16), FUR),
        fill(circle(182, 70, 7), EAR_INNER),
        ink(ellipse(120, 112, 74, 60), FUR),
        fill(ellipse(120, 134, 54, 34), LIGHT),
        fill(rect(76, 62, 36, 15, 6), INK),
        fill(rect(128, 62, 36, 15, 6), INK),
        line('M112 68 L128 68', INK, 4, 'butt'),
        line('M82 66 l8 0', SEA_LIGHT, 3),
        line('M134 66 l8 0', SEA_LIGHT, 3),
        hatch(58, 160, 148),
        fill(ellipse(120, 130, 11, 7.5), NOSE),
        fill(ellipse(116, 127, 3.5, 2), WHITE, 0.8),
        line('M74 140 L46 134 M74 146 L46 150 M166 140 L194 134 M166 146 L194 150', INK, 2.5),
      ],
    },
    starEye(90, 112, 2.1),
    starEye(150, 112, 2.1),
    {
      shapes: [
        ink('M98 142 Q120 136 142 142 Q138 174 120 174 Q102 174 98 142 Z', MOUTH, 3.5),
        fill('M108 164 Q120 155 132 164 Q128 172 120 172 Q112 172 108 164 Z', TONGUE),
      ],
    },
  ];
}

function panelFocusLines(): Shape[] {
  const out: Shape[] = [];
  for (let i = 0; i < 36; i++) {
    const a = (i / 36) * Math.PI * 2;
    const w = 0.03;
    const p = (ang: number, r: number) => [50 + Math.cos(ang) * r, 46 + Math.sin(ang) * r] as const;
    out.push(fill(polygon([p(a - w, 90), p(a + w, 90), p(a, 30 + (i % 3) * 6)]), INK));
  }
  return out;
}

/** Inset panel: 100×92, `translate(132 10) rotate(5 50 46)`, slams in after landing. */
const INSET: Layer = {
  anim: t => {
    'worklet';
    if (t < INSET_T0) return {opacity: 0};
    const p = Math.min(1, (t - INSET_T0) / INSET_MS);
    const e = cubicBezier(OVERSHOOT_SOFT, p);
    const s = 2.4 - 1.4 * e;
    return {opacity: Math.min(1, p / 0.4), sx: s, sy: s, rot: -12 * (1 - e), ox: 182, oy: 56};
  },
  children: [
    {
      anim: () => {
        'worklet';
        return {tx: 132, ty: 10, rot: 5, ox: 50, oy: 46};
      },
      children: [
        {
          clip: rect(0, 0, 100, 92),
          shapes: [fill(rect(0, 0, 100, 92), WHITE), ...panelFocusLines()],
          children: [place(-3, -14, 0.44, faceStar())],
        },
        {shapes: [{d: rect(0, 0, 100, 92), stroke: INK, sw: 5, join: 'miter'}]},
      ],
    },
  ],
};

const BURST: ReadonlyArray<readonly [number, number, number]> = [
  [-14, -10, 5], [-4, -18, 6], [8, -14, 4], [14, -4, 5], [-10, 4, 4],
];

export const NAMI: CharacterDef = {
  bg: BG,
  back: [
    {
      shapes: [
        ink(WAVE, SEA),
        line('M14 80 C 30 50, 70 42, 100 54', SEA_LIGHT, 5),
        line('M20 130 C 30 110, 50 104, 66 110', SEA_LIGHT, 5),
        foam(112, 56, 6),
        foam(102, 46, 5),
        foam(90, 41, 4),
        line('M118 214 Q150 206 180 214 T240 212', WHITE, 5),
      ],
    },
    {
      anim: t => {
        'worklet';
        return {opacity: track(TRAIL_OPACITY, t)};
      },
      shapes: [
        {d: TRAIL, stroke: INK, sw: 12, cap: 'round', trimEnd: TRAIL_END},
        {d: TRAIL, stroke: WHITE, sw: 7, cap: 'round', trimEnd: TRAIL_END},
      ],
    },
    {
      anim: t => {
        'worklet';
        return {opacity: track(LAUNCH_OPACITY, t)};
      },
      children: BURST.map(([dx, dy, r], i) =>
        drip({d: circle(116 + dx, 104 + dy, r), fill: WHITE, stroke: INK, sw: 2}, i * 70),
      ),
    },
    {
      anim: t => {
        'worklet';
        const s = track(LAND_SCALE, t);
        return {opacity: t >= 1984 ? 1 : 0, sx: s, sy: s, ox: 192, oy: 214};
      },
      shapes: [ink(polygon([[170, 214], [176, 190], [184, 206], [192, 184], [200, 206], [208, 188], [214, 214]]), WHITE, 3)],
    },
  ],
  body: [
    {
      anim: fx,
      children: [
        {
          anim: fy,
          children: [
            {
              anim: fr,
              children: [
                {anim: squash, children: [{anim: carve, children: [place(37.5, 49.5, 0.62, rider())]}]},
              ],
            },
          ],
        },
      ],
    },
  ],
  front: [INSET],
  sfx: {x: 66, y: 40, fill: WHITE, t0: 1472, size: 36},
};

function crownPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 30; i++) {
    const a = (i / 30) * Math.PI * 2;
    const r = i % 2 ? 92 : 124 + (i % 4 === 0 ? 14 : 0);
    pts.push([120 + Math.cos(a) * r, 140 + Math.sin(a) * r]);
  }
  return pts;
}

const DROPS: ReadonlyArray<readonly [number, number, number]> = [
  [30, 60, 7], [206, 70, 6], [22, 150, 5], [218, 150, 7], [60, 20, 5], [184, 18, 5],
];

export const NAMI_CLOSE: CharacterDef = {
  bg: BG,
  back: [
    flick([ink(polygon(crownPoints()), '#E1F5FE')], 120, 260),
    {shapes: [fill(circle(120, 140, 84), SEA_LIGHT, 0.55)]},
    ...DROPS.map(([x, y, r], i) =>
      drip({d: circle(x, y, r), fill: SEA_LIGHT, stroke: INK, sw: 2.5}, i * 80),
    ),
    {shapes: [ink('M0 222 Q30 212 60 222 T120 222 T180 222 T240 222 V240 H0 Z', SEA)]},
  ],
  body: [
    {
      anim: (t, c) => {
        'worklet';
        const o = shake(t, c, DAY.P2, DAY.SHAKE_END, 4);
        return {tx: o.x, ty: -18 + o.y, rot: -5, ox: 120, oy: 230};
      },
      children: [
        {
          shapes: [
            ink(ellipse(120, 230, 100, 13, -5), BOARD),
            line('M26 236 L214 220', STRIPE, 4, 'butt'),
            ink(ellipse(120, 200, 42, 30), FUR),
            fill(ellipse(120, 206, 24, 20), LIGHT),
            ink(ellipse(60, 166, 9, 24, -40), FUR),
            ink(ellipse(180, 166, 9, 24, 40), FUR),
            ink(circle(44, 148, 11), LIGHT),
            ink(circle(196, 148, 11), LIGHT),
          ],
        },
        ...faceStar(),
      ],
    },
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: WHITE, t0: DAY.P2, size: 36},
};
```

- [ ] **Step 4: Create `src/celebration/characters/capi.ts`**

```ts
// src/celebration/characters/capi.ts — Capi the capybara (activity: altinha).
// Ported from capi() (v2, beach) in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 1: zen on the beach, humming (drawn eighth notes — the SFX font subset
// has no ♪), ball bouncing on his knee. Phase 2 big effect: rotating gold
// sunburst + sand burst; yuzu and ball fly off.

import {INK, WHITE, circle, ellipse, fill, ink, line, polygon, rect} from '../shapes';
import type {Layer, LayerAnim, Shape} from '../shapes';
import {DAY, EASE_OUT, cubicBezier, pingPong, saw} from '../timeline';
import {MOUTH, TONGUE, flick, hatch, phase1, phase2, popAndShake, sparkleEyes} from './common';
import type {CharacterDef} from './types';

const FUR = '#A1734B';
const SNOUT = '#B88A5F';
const DARK = '#6D4C41';
const NOSE = '#3E2723';
const SAND = '#FFE082';
const GOLD = '#FFCA28';
const LEAF = '#66BB6A';

function rays(): Shape[] {
  const out: Shape[] = [];
  const p = (a: number) => [120 + Math.cos(a) * 260, 120 + Math.sin(a) * 260] as const;
  for (let i = 0; i < 16; i++) {
    const a0 = (i / 16) * Math.PI * 2;
    out.push(fill(polygon([[120, 120], p(a0), p(a0 + Math.PI / 16)]), GOLD));
  }
  return out;
}

function sandPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 18; i++) {
    const a = Math.PI + (i / 17) * Math.PI;
    const r = i % 2 ? 50 : 84;
    pts.push([120 + Math.cos(a) * r * 1.5, 236 + Math.sin(a) * r]);
  }
  return pts;
}

function ball(x: number, y: number): Shape[] {
  return [
    ink(circle(x, y, 17), WHITE, 3.5),
    fill(`M${x} ${y - 6}L${x + 6} ${y - 2}L${x + 3.6} ${y + 5.4}L${x - 3.6} ${y + 5.4}L${x - 6} ${y - 2}Z`, INK),
    line(
      `M${x} ${y - 6}L${x} ${y - 16}M${x + 6} ${y - 2}L${x + 15} ${y - 6}M${x + 3.6} ${y + 5.4}L${x + 9} ${y + 13}` +
        `M${x - 3.6} ${y + 5.4}L${x - 9} ${y + 13}M${x - 6} ${y - 2}L${x - 15} ${y - 6}`,
      INK,
      2.2,
      'butt',
    ),
  ];
}

/** Eighth note that floats up and down (the prototype's ♪). */
function note(x: number, y: number, s: number, offset: number): Layer {
  return {
    anim: (_t, c) => {
      'worklet';
      return {ty: -10 * pingPong(c + offset, 4000)};
    },
    shapes: [
      fill(ellipse(x, y, 5 * s, 3.6 * s, -20), INK),
      line(`M${x + 4.5 * s} ${y}L${x + 4.5 * s} ${y - 16 * s}`, INK, 2.2 * s, 'butt'),
      line(`M${x + 4.5 * s} ${y - 16 * s}q${6 * s} ${3 * s} ${5 * s} ${9 * s}`, INK, 2.2 * s),
    ],
  };
}

const FLIGHT_MS = 880;

/** Yuzu / ball flight off-screen from P2. Must be over before DAY.HOLD — the
 * week finale renders Capi frozen at HOLD (see celebrationCharacters.test.ts). */
export function flyOff(ox: number, oy: number): LayerAnim {
  return t => {
    'worklet';
    if (t < DAY.P2) return {};
    const p = Math.min(1, (t - DAY.P2) / FLIGHT_MS);
    return {
      tx: 120 * p,
      ty: -170 * cubicBezier(EASE_OUT, p),
      rot: 520 * p,
      ox,
      oy,
      opacity: p >= 1 ? 0 : 1,
    };
  };
}

export const CAPI: CharacterDef = {
  bg: {color: '#FFF59D', dot: '#F9A825'},
  back: [
    phase2([
      {
        anim: (_t, c) => {
          'worklet';
          return {rot: 360 * saw(c, 6000), ox: 120, oy: 120};
        },
        shapes: rays(),
      },
    ]),
    phase1([
      {
        shapes: [
          ink(circle(200, 40, 24), '#FFB300'),
          ink('M0 150 H240 V178 H0 Z', '#4FC3F7'),
          line('M150 160 q8 -5 16 0 M190 166 q8 -5 16 0 M16 162 q8 -5 16 0', WHITE, 3),
          ink('M0 176 Q120 164 240 176 V240 H0 Z', SAND),
          line('M-4 150 C 6 110 10 70 22 40', DARK, 10),
          ink(
            'M22 40 C 40 22 64 26 74 40 C 56 34 40 36 22 40 Z M22 40 C 30 18 18 4 0 2 C 12 14 16 26 22 40 Z M22 40 C 50 44 60 62 58 78 C 48 62 36 50 22 40 Z',
            LEAF,
            3,
          ),
        ],
      },
      note(150, 34, 1, 0),
      note(170, 22, 0.8, 1600),
      {
        anim: (_t, c) => {
          'worklet';
          const p = pingPong(c, 1000);
          return {ty: 70 * p * p};
        },
        shapes: ball(216, 118),
      },
    ]),
  ],
  body: [
    popAndShake([
      phase2([flick([ink(polygon(sandPoints()), SAND)], 120, 236)]),
      {shapes: [ink(rect(64, 170, 112, 80, 34), FUR)]},
      phase1([{shapes: [ink(ellipse(60, 204, 11, 20, 20), FUR), ink(ellipse(184, 214, 20, 11, -20), FUR)]}]),
      phase2([
        {
          shapes: [
            ink(ellipse(42, 150, 10, 26, -35), FUR),
            ink(ellipse(198, 150, 10, 26, 35), FUR),
            ink(circle(30, 130, 11), SNOUT),
            ink(circle(210, 130, 11), SNOUT),
          ],
        },
      ]),
      {
        shapes: [
          ink(circle(64, 70, 13), FUR),
          fill(circle(64, 70, 6), DARK),
          ink(circle(176, 70, 13), FUR),
          fill(circle(176, 70, 6), DARK),
          ink(rect(46, 64, 148, 112, 52), FUR),
          ink(ellipse(120, 150, 50, 26), SNOUT),
          fill(ellipse(106, 142, 5, 3.5), NOSE),
          fill(ellipse(134, 142, 5, 3.5), NOSE),
          hatch(52, 166, 136),
        ],
      },
      {
        anim: flyOff(120, 52),
        shapes: [ink(circle(120, 52, 18), '#FFA726'), ink('M120 35 q9 -11 18 -4 q-9 7 -18 4 Z', LEAF, 2)],
      },
      phase1([
        {
          shapes: [
            line('M76 110 Q90 122 104 110', INK, 5),
            line('M136 110 Q150 122 164 110', INK, 5),
            line('M110 160 Q120 167 130 160', INK, 3.5),
          ],
        },
      ]),
      phase2([
        ...sparkleEyes([90, 150], 106, 21, 25),
        {
          shapes: [
            ink('M100 158 Q120 152 140 158 Q144 206 120 210 Q96 206 100 158 Z', MOUTH, 3.5),
            fill('M106 192 Q120 180 134 192 Q130 207 120 207 Q110 207 106 192 Z', TONGUE),
          ],
        },
      ]),
    ]),
  ],
  front: [phase2([{anim: flyOff(186, 150), shapes: ball(186, 150)}])],
  sfx: {x: 120, y: 40, fill: '#FF9800', t0: DAY.P2, size: 36},
};
```

- [ ] **Step 5: Create `src/celebration/characters/index.ts`**

```ts
// src/celebration/characters/index.ts — the crew registry.
import type {CharacterId} from '../scenes';
import {CAPI} from './capi';
import {MOCHI} from './mochi';
import {NAMI, NAMI_CLOSE} from './nami';
import {TARO} from './taro';
import type {CharacterDef} from './types';

export const CHARACTERS: Readonly<Record<CharacterId, CharacterDef>> = {
  taro: TARO,
  mochi: MOCHI,
  nami: NAMI,
  capi: CAPI,
};

export {CAPI, MOCHI, NAMI, NAMI_CLOSE, TARO};
```

- [ ] **Step 6: Run the tests**

Run: `node_modules/.bin/jest __tests__/celebrationCharacters.test.ts`
Expected: PASS (5 characters × 4 tests + 2 flight tests).

- [ ] **Step 7: Type-check and lint**

Run: `node_modules/.bin/eslint --fix src/celebration/characters && node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: clean.

- [ ] **Step 8: Commit**

```bash
git add src/celebration/characters __tests__/celebrationCharacters.test.ts
git commit -m "feat(celebration): Nami (backflip + close-up) and Capi

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: `DayCelebration` overlay

**Files:**
- Create: `src/celebration/DayCelebration.tsx`

**Interfaces:**
- Consumes: `CHARACTERS` (Task 9), `CharacterView`/`SfxText`/fonts (Task 7), `dots` (Task 4), `DAY, OVERSHOOT, dayFade, track, type Seg` (Task 3), `DayScene` (Task 5).
- Produces: `default export DayCelebration: React.FC<{scene: DayScene; onClose: () => void}>`. It calls `onClose` exactly when the show ends or on tap; the caller owns the Modal.

- [ ] **Step 1: Create the component**

```tsx
// src/celebration/DayCelebration.tsx
//
// Day / activity celebration: one crew member on a square sticker panel,
// ~3.2 s, auto-closes; tap anywhere skips. Lives inside the
// CelebrationProvider's Modal. Reduced motion shows the DAY.HOLD pose, still.

import React from 'react';
import {Pressable, StyleSheet, useWindowDimensions, Vibration, View} from 'react-native';
import Animated, {
  Easing,
  cancelAnimation,
  runOnJS,
  useAnimatedStyle,
  useReducedMotion,
  useSharedValue,
  withTiming,
} from 'react-native-reanimated';
import {Canvas, Group, Path, Rect, useFont} from '@shopify/react-native-skia';

import AppText from '../components/AppText';
import {colors} from '../common/theme';
import {CHARACTERS} from './characters';
import {SFX_FONT, SFX_SIZE} from './fonts';
import {CharacterView} from './render/CharacterView';
import {SfxText} from './render/SfxText';
import type {DayScene} from './scenes';
import {dots} from './shapes';
import {DAY, OVERSHOOT, dayFade, effectiveT, track, type Seg} from './timeline';

const DOTS_240 = dots(0, 0, 240, 240, 10, 2.2);
const PANEL_POP: Seg[] = [{t0: 0, t1: 300, from: 0.6, to: 1, ease: OVERSHOOT}];
const BORDER = 4;

interface Props {
  scene: DayScene;
  onClose: () => void;
}

const DayCelebration: React.FC<Props> = ({scene, onClose}) => {
  const {width} = useWindowDimensions();
  const size = Math.min(width - 32, 380);
  const def = CHARACTERS[scene.characterId];
  const bg = scene.bg ?? def.bg;
  const reduced = useReducedMotion();
  const t = useSharedValue<number>(effectiveT('day', reduced, 0));
  const font = useFont(SFX_FONT, SFX_SIZE, err =>
    console.log('celebration font', err),
  );

  React.useEffect(() => {
    if (reduced) {
      const timer = setTimeout(onClose, DAY.DURATION);
      return () => clearTimeout(timer);
    }
    t.value = withTiming(
      DAY.DURATION,
      {duration: DAY.DURATION, easing: Easing.linear},
      finished => {
        if (finished) runOnJS(onClose)();
      },
    );
    const buzz = setTimeout(() => Vibration.vibrate([0, 40]), DAY.P2);
    return () => {
      clearTimeout(buzz);
      cancelAnimation(t);
    };
  }, [onClose, reduced, t]);

  const fade = useAnimatedStyle(() => ({opacity: dayFade(t.value)}));
  const pop = useAnimatedStyle(() => ({
    transform: [{scale: track(PANEL_POP, t.value)}],
  }));

  return (
    <Pressable
      style={styles.root}
      onPress={onClose}
      accessibilityRole="button"
      accessibilityLabel="Close celebration">
      <Animated.View style={[styles.center, fade]}>
        <View style={styles.backdrop} />
        <Animated.View
          style={[styles.panel, {width: size + 2 * BORDER, height: size + 2 * BORDER}, pop]}>
          <Canvas style={{width: size, height: size}}>
            <Rect x={0} y={0} width={size} height={size} color={bg.color} />
            <Group transform={[{scale: size / 240}]}>
              <Path path={DOTS_240} color={bg.dot} />
              <CharacterView def={def} t={t} clock={t} />
              <SfxText word={scene.word} spec={def.sfx} t={t} font={font} />
            </Group>
          </Canvas>
        </Animated.View>
        <View style={[styles.caption, {width: size + 2 * BORDER}]}>
          <AppText bold style={styles.captionText}>
            {scene.caption}
          </AppText>
        </View>
      </Animated.View>
    </Pressable>
  );
};

const styles = StyleSheet.create({
  root: {flex: 1},
  center: {flex: 1, alignItems: 'center', justifyContent: 'center'},
  backdrop: {
    ...StyleSheet.absoluteFillObject,
    backgroundColor: colors.ink,
    opacity: 0.6,
  },
  panel: {borderWidth: BORDER, borderColor: colors.ink},
  caption: {
    marginTop: 12,
    backgroundColor: colors.ink,
    borderTopWidth: 3,
    borderTopColor: colors.primary,
    paddingVertical: 10,
    paddingHorizontal: 14,
  },
  captionText: {color: colors.cream, letterSpacing: 1.6, fontSize: 13},
});

export default DayCelebration;
```

- [ ] **Step 2: Type-check and lint**

Run: `node_modules/.bin/eslint --fix src/celebration && node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: clean. If `runOnJS` is flagged as deprecated, keep it; it still ships in Reanimated 4.3.1. Only switch to `scheduleOnRN` from `react-native-worklets` if tsc reports it missing.

- [ ] **Step 3: Commit**

```bash
git add src/celebration/DayCelebration.tsx
git commit -m "feat(celebration): day/activity overlay

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: `WeekFinale` manga page

**Files:**
- Create: `src/celebration/finaleArt.ts`, `src/celebration/WeekFinale.tsx`

**Interfaces:**
- Consumes: `fetchWeekRecap`, `getDBConnection`, `type WeekRecap` (Task 2); `isoDate`, `startOfWeek` from `src/components/heatmapMath.ts`; `TARO, MOCHI, NAMI_CLOSE, CAPI` (Task 9); `LayerView`, `CharacterView`, `SfxText`, fonts (Task 7); `BANNER_WORD, WORDS, recapColumns, weekHeader` (Task 5); `DAY, WEEK, slam, slamPanel, thud, track` (Task 3).
- Produces: `default export WeekFinale: React.FC<{weekId: number; onClose: () => void}>`. First tap during the show jumps to `WEEK.END`; a tap after `END` calls `onClose`. No auto-close.

- [ ] **Step 1: Create `src/celebration/finaleArt.ts`**

```ts
// src/celebration/finaleArt.ts — static + timed layers of the week finale,
// ported from docs/superpowers/specs/2026-09-25-celebrations/week-finale-prototype.html.
// Page space is 300×640 (scaled to the screen by WeekFinale).

import {INK, WHITE, polygon, rect, type Layer} from './shapes';
import {EASE_OUT, WEEK, track, type Seg} from './timeline';

export const PAGE_W = 300;
export const PAGE_H = 640;
export const BANNER_BAR = rect(-60, 262, 420, 104);
export const BANNER_SUB = 'W E E K   C L E A R';

const PAGE = rect(0, 0, PAGE_W, PAGE_H);
const FLASH_IN: Seg[] = [{t0: 0, t1: 500, from: 1, to: 0, ease: EASE_OUT}];
const FLASH2_IN: Seg[] = [
  {t0: WEEK.BANNER_T0, t1: WEEK.BANNER_T0, from: 0, to: 0.95},
  {t0: WEEK.BANNER_T0, t1: WEEK.BANNER_T0 + 350, from: 0.95, to: 0, ease: EASE_OUT},
];
const DIM_IN: Seg[] = [{t0: WEEK.DIM_T0, t1: WEEK.DIM_T0 + 400, from: 0, to: 0.45, ease: EASE_OUT}];

export const PAGE_BG: Layer = {shapes: [{d: PAGE, fill: INK}]};

export const DIM: Layer = {
  shapes: [{d: PAGE, fill: INK}],
  anim: t => {
    'worklet';
    return {opacity: track(DIM_IN, t)};
  },
};

export const FLASH: Layer = {
  shapes: [{d: PAGE, fill: WHITE}],
  anim: t => {
    'worklet';
    return {opacity: track(FLASH_IN, t)};
  },
};

export const FLASH2: Layer = {
  shapes: [{d: PAGE, fill: WHITE}],
  anim: t => {
    'worklet';
    return {opacity: track(FLASH2_IN, t)};
  },
};

/** Deterministic LCG so the confetti layout is stable across renders. */
function lcg(seed: number): () => number {
  let s = seed >>> 0;
  return () => {
    s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
    return s / 4294967296;
  };
}

const CONFETTI_COLORS = ['#FF9800', '#FFFFFF', '#111111', '#E53935', '#4FC3F7', '#FFEB3B', '#66BB6A'];

export const CONFETTI: Layer[] = (() => {
  const r = lcg(7);
  return Array.from({length: 46}, (_, i): Layer => {
    const x = r() * PAGE_W;
    const dur = 1800 + r() * 1600;
    const delay = WEEK.CONFETTI_T0 + r() * 1200;
    const dx = r() * 80 - 40;
    const spin = r() * 900 - 450;
    const d =
      i % 3 === 0
        ? polygon([[x, -6], [x + 6, 5], [x - 6, 5]])
        : rect(x - 5, -3, 10, 6);
    return {
      shapes: [{d, fill: CONFETTI_COLORS[i % CONFETTI_COLORS.length], stroke: INK, sw: 1.5}],
      anim: t => {
        'worklet';
        if (t < delay) return {opacity: 0};
        const p = ((t - delay) % dur) / dur;
        return {tx: dx * p, ty: -40 + 740 * p, rot: spin * p, ox: x, oy: 0};
      },
    };
  });
})();
```

- [ ] **Step 2: Create `src/celebration/WeekFinale.tsx`**

```tsx
// src/celebration/WeekFinale.tsx
//
// Week finale "manga page": flash → header → four panels slam in (Taro,
// Mochi, Nami close-up, Capi — each frozen at DAY.HOLD while its loops keep
// running on the week clock) → dim + banner 週クリア!! + page thud + confetti
// → stats bar. First tap during the show jumps to the end; a tap after the
// end closes. No auto-close. Reduced motion renders the finished page, still.

import React from 'react';
import {Pressable, StyleSheet, useWindowDimensions, Vibration, View} from 'react-native';
import Animated, {
  Easing,
  cancelAnimation,
  useAnimatedStyle,
  useDerivedValue,
  useReducedMotion,
  useSharedValue,
  withTiming,
  type SharedValue,
} from 'react-native-reanimated';
import {Canvas, Group, Path, Rect, Text, useFont, type SkFont} from '@shopify/react-native-skia';
import {useSafeAreaInsets} from 'react-native-safe-area-context';

import AppText from '../components/AppText';
import {colors} from '../common/theme';
import {fetchWeekRecap, getDBConnection, type WeekRecap} from '../common/databaseService';
import {isoDate, startOfWeek} from '../components/heatmapMath';
import {CAPI, MOCHI, NAMI_CLOSE, TARO} from './characters';
import type {CharacterDef} from './characters/types';
import {BANNER_BAR, BANNER_SUB, CONFETTI, DIM, FLASH, FLASH2, PAGE_BG, PAGE_H, PAGE_W} from './finaleArt';
import {BANNER_SIZE, BANNER_SUB_SIZE, SFX_FONT, SFX_SIZE} from './fonts';
import {CharacterView} from './render/CharacterView';
import {LayerView} from './render/LayerView';
import {SfxText} from './render/SfxText';
import {BANNER_WORD, WORDS, recapColumns, weekHeader} from './scenes';
import {dots, polygon} from './shapes';
import {DAY, WEEK, effectiveT, slam, slamPanel, thud, track, type Seg} from './timeline';

type Pt = readonly [number, number];

interface PanelSpec {
  def: CharacterDef;
  word: string;
  pts: readonly Pt[];
  /** meet = whole character visible (wide panels); slice = fill (tall panels). */
  fit: 'meet' | 'slice';
  rot: number;
}

const PANEL_SPECS: PanelSpec[] = [
  {def: TARO, word: WORDS.taro[0], fit: 'meet', rot: -6, pts: [[10, 66], [290, 66], [290, 214], [10, 240]]},
  {def: MOCHI, word: WORDS.mochi[0], fit: 'slice', rot: 7, pts: [[10, 252], [144, 236], [136, 404], [10, 404]]},
  {def: NAMI_CLOSE, word: WORDS.nami[0], fit: 'slice', rot: -5, pts: [[156, 234], [290, 218], [290, 404], [148, 404]]},
  {def: CAPI, word: WORDS.capi[0], fit: 'meet', rot: 6, pts: [[10, 416], [290, 416], [290, 560], [10, 560]]},
];

function layoutPanel(p: PanelSpec) {
  const xs = p.pts.map(q => q[0]);
  const ys = p.pts.map(q => q[1]);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  const w = Math.max(...xs) - x;
  const h = Math.max(...ys) - y;
  const sc = (p.fit === 'meet' ? Math.min(w, h) : Math.max(w, h)) / 240;
  const x0 = x + (w - 240 * sc) / 2;
  const y0 = y + (h - 240 * sc) / 2;
  // Continue the character's 10-unit dot grid outside its 240² viewport.
  const step = 10 * sc;
  const dx = x0 - Math.ceil((x0 - x) / step) * step;
  const dy = y0 - Math.ceil((y0 - y) / step) * step;
  return {
    ...p,
    x, y, w, h, sc, x0, y0,
    cx: x + w / 2,
    cy: y + h / 2,
    outline: polygon(p.pts),
    dotsPath: dots(dx, dy, w + 2 * step, h + 2 * step, step, 2.2 * sc),
  };
}

const PANELS = PANEL_SPECS.map(layoutPanel);
type Panel = (typeof PANELS)[number];

const HEADER_IN: Seg[] = [{t0: 0, t1: 450, from: -140, to: 0, ease: [0.3, 1.3, 0.6, 1]}];
const STATS_IN: Seg[] = [{t0: WEEK.STATS_T0, t1: WEEK.STATS_T0 + 500, from: 180, to: 0, ease: [0.3, 1.2, 0.6, 1]}];
const TAU = Math.PI / 180;
const ITALIC_324 = [{translateX: 150}, {translateY: 324}, {skewX: -0.18}, {translateX: -150}, {translateY: -324}];

const PanelView: React.FC<{
  p: Panel;
  index: number;
  t: SharedValue<number>;
  charT: SharedValue<number>;
  font: SkFont | null;
}> = ({p, index, t, charT, font}) => {
  const t0 = WEEK.PANEL_T0 + index * WEEK.PANEL_STEP;
  const {cx, cy, rot} = p;
  const transform = useDerivedValue(() => {
    const s = slamPanel(t.value, t0, rot);
    return [
      {translateX: cx},
      {translateY: cy},
      {rotate: s.rot * TAU},
      {scale: s.scale},
      {translateX: -cx},
      {translateY: -cy},
    ];
  });
  const opacity = useDerivedValue(() => slamPanel(t.value, t0, rot).opacity);
  return (
    <Group transform={transform} opacity={opacity}>
      <Group clip={p.outline}>
        <Rect x={p.x} y={p.y} width={p.w} height={p.h} color={p.def.bg.color} />
        <Path path={p.dotsPath} color={p.def.bg.dot} />
        <Group transform={[{translateX: p.x0}, {translateY: p.y0}, {scale: p.sc}]}>
          <CharacterView def={p.def} t={charT} clock={t} />
          <SfxText word={p.word} spec={p.def.sfx} t={charT} font={font} />
        </Group>
      </Group>
      <Path path={p.outline} color={colors.cream} style="stroke" strokeWidth={4} strokeJoin="miter" />
    </Group>
  );
};

const BannerView: React.FC<{t: SharedValue<number>; font: SkFont | null; subFont: SkFont | null}> = ({
  t,
  font,
  subFont,
}) => {
  const transform = useDerivedValue(() => {
    const s = slam(t.value, WEEK.BANNER_T0, WEEK.BANNER_MS, 3);
    return [
      {translateX: 150},
      {translateY: 314},
      {rotate: -12 * TAU},
      {scale: s.scale},
      {translateX: -150},
      {translateY: -314},
    ];
  });
  const opacity = useDerivedValue(() => slam(t.value, WEEK.BANNER_T0, WEEK.BANNER_MS, 3).opacity);
  const w = font ? font.measureText(BANNER_WORD).width : 0;
  const sw = subFont ? subFont.measureText(BANNER_SUB).width : 0;
  return (
    <Group transform={transform} opacity={opacity}>
      <Path path={BANNER_BAR} color={colors.primary} />
      <Path path={BANNER_BAR} color={colors.ink} style="stroke" strokeWidth={6} />
      {font && (
        <Group transform={ITALIC_324}>
          <Text x={150 - w / 2} y={324} text={BANNER_WORD} font={font} color={colors.ink} style="stroke" strokeWidth={7} strokeJoin="round" />
          <Text x={150 - w / 2} y={324} text={BANNER_WORD} font={font} color={colors.cream} />
        </Group>
      )}
      {subFont && <Text x={150 - sw / 2} y={352} text={BANNER_SUB} font={subFont} color={colors.ink} />}
    </Group>
  );
};

interface Props {
  weekId: number;
  onClose: () => void;
}

const WeekFinale: React.FC<Props> = ({weekId, onClose}) => {
  const {width, height} = useWindowDimensions();
  const insets = useSafeAreaInsets();
  const scale = Math.min(width / PAGE_W, height / PAGE_H);
  const reduced = useReducedMotion();
  const t = useSharedValue<number>(effectiveT('week', reduced, 0));
  const charT = useSharedValue<number>(DAY.HOLD);
  const timers = React.useRef<ReturnType<typeof setTimeout>[]>([]);
  const [recap, setRecap] = React.useState<WeekRecap | null>(null);

  const font = useFont(SFX_FONT, SFX_SIZE);
  const bannerFont = useFont(SFX_FONT, BANNER_SIZE);
  const subFont = useFont(SFX_FONT, BANNER_SUB_SIZE);

  React.useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const db = await getDBConnection();
        const monday = startOfWeek(new Date());
        const sunday = new Date(monday);
        sunday.setDate(monday.getDate() + 6);
        const r = await fetchWeekRecap(db, weekId, isoDate(monday), isoDate(sunday));
        if (alive) setRecap(r);
      } catch (err) {
        // The finale still plays — just without the stats bar.
        console.log('week recap', err);
      }
    })();
    return () => {
      alive = false;
    };
  }, [weekId]);

  const run = React.useCallback(
    (from: number) => {
      t.value = from;
      t.value = withTiming(from + WEEK.RUN, {duration: WEEK.RUN, easing: Easing.linear});
    },
    [t],
  );

  React.useEffect(() => {
    if (reduced) return;
    run(0);
    const hits = [0, 1, 2, 3].map(i =>
      setTimeout(() => Vibration.vibrate([0, 30]), WEEK.PANEL_T0 + i * WEEK.PANEL_STEP),
    );
    hits.push(setTimeout(() => Vibration.vibrate([0, 60, 60, 90]), WEEK.BANNER_T0));
    timers.current = hits;
    return () => {
      hits.forEach(clearTimeout);
      cancelAnimation(t);
    };
  }, [reduced, run, t]);

  function onTap() {
    if (t.value < WEEK.END) {
      timers.current.forEach(clearTimeout);
      cancelAnimation(t);
      run(WEEK.END);
    } else {
      onClose();
    }
  }

  const pageTransform = useDerivedValue(() => {
    const o = thud(t.value);
    return [{translateX: o.x}, {translateY: o.y}];
  });
  const headerStyle = useAnimatedStyle(() => ({transform: [{translateY: track(HEADER_IN, t.value)}]}));
  const statsStyle = useAnimatedStyle(() => ({transform: [{translateY: track(STATS_IN, t.value)}]}));
  const blinkStyle = useAnimatedStyle(() => {
    const since = t.value - WEEK.STATS_T0 - 400;
    return {opacity: since < 0 ? 0 : Math.floor(since / 500) % 2 ? 0.25 : 1};
  });

  return (
    <Pressable style={styles.root} onPress={onTap} accessibilityRole="button" accessibilityLabel="Week clear — tap to continue">
      <Canvas style={{width: PAGE_W * scale, height: PAGE_H * scale}}>
        <Group transform={[{scale}]}>
          <Group transform={pageTransform}>
            <LayerView layer={PAGE_BG} t={t} clock={t} mode="normal" />
            {PANELS.map((p, i) => (
              <PanelView key={i} p={p} index={i} t={t} charT={charT} font={font} />
            ))}
            <LayerView layer={DIM} t={t} clock={t} mode="normal" />
          </Group>
          <BannerView t={t} font={bannerFont} subFont={subFont} />
          {CONFETTI.map((c, i) => (
            <LayerView key={i} layer={c} t={t} clock={t} mode="normal" />
          ))}
          <LayerView layer={FLASH} t={t} clock={t} mode="normal" />
          <LayerView layer={FLASH2} t={t} clock={t} mode="normal" />
        </Group>
      </Canvas>

      <Animated.View style={[styles.header, {paddingTop: insets.top + 10}, headerStyle]}>
        <AppText bold style={styles.kicker}>
          MISSION ACCOMPLISHED
        </AppText>
        <AppText bold style={styles.headline}>
          {recap ? weekHeader(recap) : 'WEEK CLEAR'}
        </AppText>
      </Animated.View>

      {recap && (
        <Animated.View style={[styles.stats, {paddingBottom: insets.bottom + 10}, statsStyle]}>
          <View style={styles.statsRow}>
            {recapColumns(recap).map(c => (
              <View key={c.label} style={styles.statCol}>
                <AppText bold style={styles.statValue}>
                  {c.value}
                </AppText>
                <AppText bold style={styles.statLabel}>
                  {c.label}
                </AppText>
              </View>
            ))}
          </View>
          <Animated.View style={blinkStyle}>
            <AppText bold style={styles.tap}>
              TAP TO CLOSE
            </AppText>
          </Animated.View>
        </Animated.View>
      )}
    </Pressable>
  );
};

const styles = StyleSheet.create({
  root: {flex: 1, backgroundColor: colors.ink, alignItems: 'center', justifyContent: 'center'},
  header: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    backgroundColor: colors.ink,
    paddingHorizontal: 16,
    paddingBottom: 10,
  },
  kicker: {color: colors.primary, fontSize: 11, letterSpacing: 2},
  headline: {color: colors.cream, fontSize: 18, letterSpacing: 2},
  stats: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: colors.ink,
    borderTopWidth: 3,
    borderTopColor: colors.primary,
    paddingHorizontal: 16,
    paddingTop: 10,
  },
  statsRow: {flexDirection: 'row'},
  statCol: {flex: 1},
  statValue: {color: colors.cream, fontSize: 22},
  statLabel: {color: colors.faint, fontSize: 9, letterSpacing: 1.8},
  tap: {color: colors.primary, fontSize: 9, letterSpacing: 2.4, textAlign: 'center', marginTop: 6},
});

export default WeekFinale;
```

- [ ] **Step 3: Type-check and lint**

Run: `node_modules/.bin/eslint --fix src/celebration && node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: clean. `max-lines` (500) is a warning only; `WeekFinale.tsx` stays below it.

- [ ] **Step 4: Commit**

```bash
git add src/celebration/finaleArt.ts src/celebration/WeekFinale.tsx
git commit -m "feat(celebration): week finale manga page

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 12: Provider + wiring into App, Session, Activities

**Files:**
- Create: `src/celebration/CelebrationProvider.tsx`
- Modify: `src/App.tsx` (wrap `<Routes />`), `src/screens/Session.tsx` (`handleFinish`, `success` state, toast), `src/screens/Activities.tsx` (`handleSave`)

**Interfaces:**
- Consumes: `DayCelebration` (Task 10), `WeekFinale` (Task 11), `createGate, createScenePicker, finishOutcome, type CelebrationEvent, type DayScene` (Task 5), `finishSession → {weekFinished}` (Task 1).
- Produces: `CelebrationProvider: React.FC<{children: React.ReactNode}>`, `useCelebrate(): (e: CelebrationEvent) => void`.

- [ ] **Step 1: Create `src/celebration/CelebrationProvider.tsx`**

```tsx
// src/celebration/CelebrationProvider.tsx
//
// Hosts the celebrations in a transparent RN <Modal>. It must be a Modal, not
// an absolute overlay: a native Modal layers above the whole host view, so an
// overlay would be invisible when a day is finished from the Weeks
// session-detail modal. One show at a time — a second event is dropped.

import React from 'react';
import {Modal} from 'react-native';

import DayCelebration from './DayCelebration';
import WeekFinale from './WeekFinale';
import {
  createGate,
  createScenePicker,
  type CelebrationEvent,
  type DayScene,
} from './scenes';

/** The activity sheet is itself a Modal; opening ours while it is still
 * animating out stacks two Modal transitions, which Android handles badly.
 * Tune on device. */
const ACTIVITY_OPEN_DELAY_MS = 350;

type Active = {kind: 'day'; scene: DayScene} | {kind: 'week'; weekId: number};

const CelebrationContext = React.createContext<(e: CelebrationEvent) => void>(
  () => {},
);

export function useCelebrate(): (e: CelebrationEvent) => void {
  return React.useContext(CelebrationContext);
}

export const CelebrationProvider: React.FC<{children: React.ReactNode}> = ({
  children,
}) => {
  const [active, setActive] = React.useState<Active | null>(null);
  const gate = React.useRef(createGate()).current;
  const picker = React.useRef(createScenePicker()).current;

  const celebrate = React.useCallback(
    (e: CelebrationEvent) => {
      if (!gate.tryOpen()) return;
      const show = () =>
        setActive(
          e.kind === 'week'
            ? {kind: 'week', weekId: e.weekId}
            : {kind: 'day', scene: picker.pick(e)},
        );
      if (e.kind === 'activity') setTimeout(show, ACTIVITY_OPEN_DELAY_MS);
      else show();
    },
    [gate, picker],
  );

  const close = React.useCallback(() => {
    setActive(null);
    gate.release();
  }, [gate]);

  return (
    <CelebrationContext.Provider value={celebrate}>
      {children}
      <Modal
        visible={active != null}
        transparent
        statusBarTranslucent
        animationType="none"
        onRequestClose={close}>
        {active?.kind === 'day' && (
          <DayCelebration scene={active.scene} onClose={close} />
        )}
        {active?.kind === 'week' && (
          <WeekFinale weekId={active.weekId} onClose={close} />
        )}
      </Modal>
    </CelebrationContext.Provider>
  );
};
```

- [ ] **Step 2: Wrap `Routes` in `src/App.tsx`**

Add the import after `import Routes from './Routes';`:

```tsx
import {CelebrationProvider} from './celebration/CelebrationProvider';
```

Replace `<Routes />` inside `GestureHandlerRootView` with:

```tsx
        <CelebrationProvider>
          <Routes />
        </CelebrationProvider>
```

- [ ] **Step 3: Trigger from `src/screens/Session.tsx`**

Add imports after `import AppText from '../components/AppText';`:

```tsx
import {useCelebrate} from '../celebration/CelebrationProvider';
import {finishOutcome} from '../celebration/scenes';
```

Replace `const [success, setSuccess] = React.useState(false);` with:

```tsx
  const [updated, setUpdated] = React.useState(false);
  const celebrate = useCelebrate();
```

In `handleFinish`, replace the line `await finishSession(db, currentSession.id);` with:

```tsx
      const wasFinished = freshSession.finished === 1;
      const {weekFinished} = await finishSession(db, currentSession.id);
```

and replace `setSuccess(true);` with:

```tsx
      const outcome = finishOutcome(wasFinished, weekFinished);
      if (outcome === 'updated') setUpdated(true);
      else if (outcome === 'week')
        celebrate({kind: 'week', weekId: freshWeek!.id});
      else celebrate({kind: 'day', sessionName: freshSession.session_name});
```

Replace the success toast block

```tsx
      {success && (
        <Toast
          message="Put your cheeso in my taco, bro"
          onClose={() => setSuccess(false)}
        />
      )}
```

with:

```tsx
      {updated && (
        <Toast message="DAY UPDATED" onClose={() => setUpdated(false)} />
      )}
```

- [ ] **Step 4: Trigger from `src/screens/Activities.tsx`**

Add import after `import ActivityWeeklyBars from '../components/ActivityWeeklyBars';`:

```tsx
import {useCelebrate} from '../celebration/CelebrationProvider';
```

Add after the `error` state line:

```tsx
  const celebrate = useCelebrate();
```

Replace the body of `handleSave`'s `try` block with:

```tsx
      const db = await getDBConnection();
      // Only a *new* entry celebrates — correcting duration/spot of an
      // existing one must not replay the show.
      const created = editing == null;
      if (editing) await updateActivitySession(db, editing.id, draft);
      else await createActivitySession(db, draft);
      setModalVisible(false);
      setEditing(null);
      if (created) {
        const activity = activities.find(a => a.id === draft.activityId);
        if (activity)
          celebrate({
            kind: 'activity',
            slug: activity.slug,
            activityId: activity.id,
            name: activity.name,
            durationMinutes: draft.durationMinutes,
          });
      }
      await refresh();
```

- [ ] **Step 5: Full test suite, lint, type-check**

Run: `node_modules/.bin/jest && node_modules/.bin/eslint --fix src/celebration src/App.tsx src/screens/Session.tsx src/screens/Activities.tsx`
Expected: all Jest suites PASS; eslint clean. Existing pre-existing lint output on other files is out of scope.

Run: `node_modules/.bin/tsc --noEmit 2>&1 | grep -E 'src/celebration|src/App.tsx|src/screens/(Session|Activities).tsx'`
Expected: nothing new. (`App.tsx` has no known pre-existing errors; if any appear, diff against HEAD per CLAUDE.md "TypeScript errors" before assuming they're new.)

- [ ] **Step 6: Commit**

```bash
git add src/celebration/CelebrationProvider.tsx src/App.tsx src/screens/Session.tsx src/screens/Activities.tsx
git commit -m "feat(celebration): wire celebrations into Finish Day and activity logging

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 13: Docs, full verification, release build, device check

**Files:**
- Modify: `CLAUDE.md` (project, `/home/pascal/Code/workout-warden/CLAUDE.md`), `package.json` + `android/app/build.gradle` (version bump)

- [ ] **Step 1: Document in `CLAUDE.md`**

In `CLAUDE.md` under `### UI conventions`, add this bullet after the "Errors while a `<Modal>` is open" bullet:

```markdown
- **Celebrations** (`src/celebration/`, spec `docs/superpowers/specs/2026-09-25-celebrations-design.md`): manga-sticker crew — Taro/Mochi on a newly finished day, Nami (`surf`) / Capi (`altinha`) on a newly *created* activity, the manga-page `WeekFinale` when `finishSession` returns `weekFinished: true`. "Update Day" and activity edits never celebrate. Characters are plain data (`characters/*.ts`: layers of SVG-path shapes + worklet `anim(t, clock)`), ported 1:1 from the approved prototypes next to the spec — change art there first, then port. Rules: every phase 2 has one big effect element; one easing curve per motion axis (no stops at intermediate keyframes — `timeline.track` + `cubicBezier`); worklets capture only primitives/plain data (never a whole `CharacterDef`). The week finale freezes characters at `DAY.HOLD` with loops on the week clock — anything one-shot (Capi's `flyOff`) must be finished by then (`celebrationCharacters.test.ts`). SFX text uses the bundled Dela Gothic One **subset**: Skia `<Text>` has no font fallback, so a new katakana/kanji word needs its glyphs added to `scenes.SFX_GLYPHS` *and* the font re-subset (Task 6 of `docs/superpowers/plans/2026-09-25-celebrations.md`), or it renders tofu. Hosted in a transparent `<Modal>` by `CelebrationProvider` (a plain overlay would hide behind the Weeks session modal); one show at a time.
```

- [ ] **Step 2: Full checks**

Run: `node_modules/.bin/jest`
Expected: all suites PASS.

Run the `tsc` diff against HEAD exactly as described in CLAUDE.md "TypeScript errors": use a worktree of `master` (`git worktree add --detach /tmp/ww-head master`) and symlink `node_modules`. Run tsc there and, **as a separate command**, from the repo root. Strip the `node_modules` prefixes, then diff the two lists.
Expected: the only new lines are the blanket-exempt jest-typing noise in the new `__tests__/celebration*.test.ts` files (TS2304/TS2593/TS2708) and line-shifted duplicates of known errors. Anything else in `src/` must be fixed. Remove the worktree afterwards (`git worktree remove /tmp/ww-head`).

- [ ] **Step 3: Commit docs**

```bash
git add CLAUDE.md
git commit -m "docs: celebrations conventions in CLAUDE.md

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 4: Bump version, build release, sideload**

```bash
npm version patch --no-git-tag-version && node update-android-version.js
(cd android && ./gradlew assembleRelease)
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r android/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden | grep -E "versionName|lastUpdateTime"
```
Expected: `versionName` equals the new `package.json` version. The install prints `failed: Performing Streamed Install` even on success; trust `dumpsys`. If it shows the old version, run `adb kill-server && adb start-server` and re-check (CLAUDE.md "Sideloading").

- [ ] **Step 5: Device checklist (with the user, on the Pixel 7)**

Ask the user to run through the list and report. Record the results:
1. Finish a day → Taro or Mochi, ~3 s, auto-close; finish another → the other character.
2. Press "Update Day" on that finished day → only the `DAY UPDATED` toast.
3. Finish the last open day of a week → week finale; first tap jumps to the end, second tap closes; stats show sessions / activities / `~kcal` (kcal column absent if unknown).
4. Log a new surf session → Nami rides, backflips, inset panel; log altinha → Capi on the beach.
5. Edit an existing activity → no celebration.
6. Finish a day from the Weeks tab's session-detail modal → the celebration shows **on top** of that modal.
7. Android Settings → Accessibility → "Remove animations" on → static pose, still closes (tap / after ~3 s).
8. Katakana render as glyphs, not boxes; motion looks smooth (no stutter in the backflip or the panel slams).

If item 4 shows the celebration behind or glitching with the closing sheet, raise `ACTIVITY_OPEN_DELAY_MS` in `CelebrationProvider.tsx` and repeat Step 4. If item 1 or 3 visibly stutters, report which character or which moment before optimising.

- [ ] **Step 6: Commit the version bump**

```bash
git add package.json android/app/build.gradle
git commit -m "chore: bump version for celebrations release

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
