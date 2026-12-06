# Statistics dashboard — design

Date: 2026-12-06. Status: draft, awaiting approval.

## Intent

The Statistics tab is boring: an exercise picker, a lifetime kcal line, and a chart that
only appears after picking an exercise. Activities (surf, altinha, run, climb) show up
only inside the kcal sum. The user wants a tab that is worth opening: graphs right away,
activities on equal footing with strength training, things that reward progress
("dopamine"), and rows to tap for browsing.

The user picked mockup variant **A · Dashboard** out of three
(`.superpowers/brainstorm/615096-1796562401/content/stats-varianten.html`, local only).

## Goals

- The tab shows a full dashboard on open, with no selection needed.
- Strength sessions and activities appear together in the numbers and in one chart.
- Progress is visible: each headline number is compared with the period before, and
  fresh records are marked.
- Every list row leads somewhere: exercise → its progress chart, activity → its detail.

## Non-goals

- Milestones/badges (variant B) and a free metric/source chip lab (variant C).
- Changes to the Activities tab (its weekly bars stay as they are) or to Home.
- New stored data: no schema change, no seed change, no `SEED_REVISION` bump.
- Handling histories longer than about three years (monthly buckets get narrow; revisit then).

## Anti-goals

- No network, no chart library; charts are drawn on `Canvas` like `StatsChart`.
- No averaged colours (see CLAUDE.md, day colours). One colour per source.
- No number that pretends to be measured when it is estimated: estimated values carry `~`.

## Constraints

- Offline, `minSdk 36`, existing UI pattern: decisions as pure functions in
  `ui/statistics/*Models.kt` (JUnit), ViewModel loads via `container.withDb`
  (Robolectric), composables only render.
- Visual language "Tactical Logbook": `cream` background, `paper` cards with 1 px `rule`
  border, square corners, ALL-CAPS labels with wide tracking, `TabularNums`. Colours only
  from `WardenColors`, `planColor(planId)`, `activityColor(slug)`.
- UI text is English like the rest of the app (the mockup was German).
- A session's day is `trainedAtLocalDay(trained_at, zone)`; an activity's day is
  `performed_at` parsed with `LocalDate.parse`.
- Only finished sessions with a parseable `trained_at` count anywhere.

## Approaches

1. **Load raw rows once, aggregate in pure functions (chosen).** One read returns a
   snapshot: finished sessions (id, plan id, `trained_at`, kcal), their sets (exercise
   slug/name, weight, reps, `per_side`), all activity sessions, plan and activity
   catalogues, the profile. Every tile, bar, record and list is a pure function of
   (snapshot, range, today, zone). Switching the range needs no query. Fits the repo's
   pattern and puts all logic under plain JUnit. Cost: the whole set history is in memory
   (about 10 k small rows per year; fine).
2. **SQL aggregation per range.** Less memory, but each range switch re-queries, the
   logic lives in SQL strings that only Robolectric can test, and local-day bucketing has
   to be redone in SQL for every query.
3. **Hybrid** (SQL for sums, Kotlin for records). Two places for the same date rules.

The user left the how to the builder; 1 is the builder's call.

## The screen

A scrolling column (`LazyColumn` or `verticalScroll`), top to bottom:

### 1. Range switch

Four equal segments: `4W` `12W` `YEAR` `ALL`. Default `12W`. The choice survives leaving
and re-entering the tab while the process lives (not persisted to settings).

Period definitions (`today` = device-local date):

| Range | Current period | Previous period | Buckets |
|---|---|---|---|
| 4W / 12W | Monday of the week N−1 weeks ago … today | same, shifted back N weeks (so it also ends mid-week) | ISO weeks, N bars |
| YEAR | 1st of the month 11 months ago … today | same, shifted back 12 months | calendar months, 12 bars |
| ALL | 1st of the month of the earliest entry … today | none | calendar months |

Shifting both ends keeps the comparison fair on a Monday.

### 2. Four tiles (2 × 2)

| Tile | Value |
|---|---|
| TRAINING DAYS | distinct local days with a finished session or an activity session |
| HOURS | activity `duration_minutes` (untimed = 0) + finished sessions × the profile's `sessionMinutes` (60 when no profile, as `fetchProfile` defaults). Shown `~31.5`. Strength sessions store no duration; the profile value is the same one the kcal estimate uses. |
| KCAL | sum of the stored `kcal` snapshots (sessions + activities), shown `~18 400` |
| MOVED | Σ weight × reps (× 2 when `per_side`) over sets with both values; `64.2 T` from 1000 kg, else `850 KG` |

Under each value the change against the previous period: `▲ +6` (absolute) for days,
`▲ +12 %` for the others; green (`secondary`) up, `warn` down, nothing when equal, when
the previous value is 0, or in `ALL`.

The old "TOTAL BURNED" card goes away (KCAL at `ALL` is the same number).

### 3. PER WEEK / PER MONTH chart

Stacked bars, one per bucket, oldest left, empty buckets present. Toggle `HRS | KCAL`
(default HRS). Segments: one per plan in `planColor(planId).fg`, one per activity in
`activityColor(slug).fg`, plans first (by id), then activities (by id). Legend below
lists only the sources present in the period. Bucket labels `W48` / `DEC`; with many
buckets (ALL) label only as many as fit.

Tapping a bar selects it (others dim) and shows one line under the chart, e.g.
`W48 · STRENGTH 3× · SURF 2× / 4.0H · ~2 100 KCAL`; tapping again deselects.

### 4. RECORDS

All-time, independent of the range (say so with a small `ALL-TIME` tag in the header).

Record kinds:
- per exercise: highest weight; for exercises with no weight ever logged, most reps
  (per-side doubled, as `fetchExerciseStats` does). Date = first day that value was reached.
- per activity: longest session (minutes → `3.0 H`).
- run: longest distance; fastest pace (`formatPace`, sessions with duration and
  distance ≥ 1 km only).
- longest week streak (consecutive ISO weeks with at least one training day, plan ∪
  activity days, same rule as `currentWeekStreak`); date = last day of that streak.

`NEW` tag: reached within the last 14 days **and** it beat an earlier value (a first-ever
entry is a record but not NEW; this keeps a new plan from flooding the list).

The card shows the 5 most recent records (NEW first, then by date descending) and a
footer `ALL n RECORDS ›` opening a plain full list. A record row opens its exercise or
activity detail; the streak row does nothing.

### 5. ACTIVITIES

One row per activity with at least one session in the period, ordered by activity id:
colour rail, name, `14× · 22.0 H · ★ 4.1` (hours omitted when nothing was timed, rating
omitted when none given); run instead shows `6× · 31 KM · Ø 5:02 /KM` (total duration /
total distance over sessions that have both). Card hidden when the period has none.
Row → activity detail.

### 6. EXERCISES

One row per exercise with at least one logged set in the period, most recently trained
first: name, best value in the period (`82.5 KG` or `24 REPS`), and the change from the
first training day in the period to the last (`▲ +5`; nothing when equal or only one
day). Row → exercise detail. This replaces the picker; `ExercisePickerSheet` is deleted.

### Empty and error states

- No finished session and no activity at all: the range switch plus one centred line
  ("Nothing logged yet."). No empty cards.
- Period without data: tiles show 0 without deltas, chart shows empty buckets, the
  activity and exercise cards are hidden, records stay.
- A load failure shows the existing `ErrorBanner` as today.

## Detail screens

New routes under the Statistics tab (tab stays highlighted, system back returns to the
dashboard with its range intact): `statistics/exercise/{slug}`,
`statistics/activity/{slug}`, `statistics/records`.

- **Exercise detail:** title = exercise name; the existing `StatsChart` (max weight per
  day, else reps) over the whole history, filling the screen; above it one line with
  the record and its date.
- **Activity detail:** all-time header (sessions, hours, kcal; run adds km); a chart
  with a small metric switch — `DURATION` per session for every activity, run adds
  `DISTANCE` and `PACE`, `RATING` when any rating exists — drawn with the existing chart
  component (generalised to other units as needed); below it `SPOTS`: up to 5 spots by
  session count with their average rating (hidden when no spot was ever entered).
- **Records list:** every record, same row layout as the card.

## What stays

- `chartSeries`, `StatsChart` and their tests (reused by the exercise detail).
- `load()` on every entry of the tab, so a just-finished session shows up.

## Builder's calls (from the review of this document)

- **Local days everywhere.** `fetchExerciseStats` buckets by UTC `DATE(trained_at)`;
  the user is at UTC+7, so a session before 07:00 lands on the previous day. The
  exercise chart is fed local days (from the snapshot or a corrected query), so the
  dashboard, records and chart agree.
- **Spots** are free text: trimmed and compared case-insensitively when grouped; the
  most recent spelling is shown.
- **A null `kcal`** counts as 0 in sums.

## Left to the builder

- File split, names, whether the detail screens get their own ViewModels or share the
  snapshot.
- Exact sizes, spacing, bar widths, label thinning, number formatting helpers.
- How the chart component is generalised for pace/rating/duration axes.
- Whether `fetchKcalTotals` is removed once unused.

## Testing

Pure-function tests for: period bounds incl. the shifted previous period, year/month
edges, each tile incl. per-side tonnage and the no-profile default, bucket stacking and
order, record detection incl. the NEW rule and the pace filter, streak record, activity
and exercise rows, empty states. ViewModel test on a real DB with a fixed `Clock`. Full
check: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`.
