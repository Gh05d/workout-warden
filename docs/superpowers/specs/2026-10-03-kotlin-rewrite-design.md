# Kotlin Rewrite — Design

Date: 2026-10-03
Status: approved section by section in chat (+ visual companion for the icon)

## Goal

Replace the React Native app with a native Kotlin/Jetpack Compose app. The app
is Android-only, and RN brings a build chain (Metro, Babel, patch-package,
broken yarn berry), interop hacks (legacy `ReactPackage`, `TimerTick` because
JS `setInterval` pauses in the background, `experimental_backgroundImage`) and
dependencies that a native app doesn't need.

Success = the Kotlin app installs **over** the RN app, opens the existing
`warden.db` in place with no data loss, and is functionally equivalent to the
RN app, plus these additions:

1. **New activities**: running (`run`) and climbing (`climb`). Running gets an
   optional distance and shows a pace.
2. **Two new celebration characters**: Roadrunner (running) and Mountain Goat
   (climbing).
3. **One unified motif for icon + splash**: the existing splash image
   (`assets/splash.png`, gray-haired hero on a winged bear) also becomes the
   launcher icon. Today icon and splash are two different AI images.

## Decisions and rationale

| Decision | Choice | Why / discarded alternative |
|---|---|---|
| Migration approach | **Parallel Gradle project `kotlin/` in the same repo, hard cutover** | Incremental Compose-in-RN (brownfield) = weeks of two UI worlds, two navigations, double DB access. New repo = loses history/specs. |
| UI | Jetpack Compose, custom Tactical theme | Material 3 only where it can be fully recolored. |
| DB | `SQLiteOpenHelper` + SQL ported 1:1 from `databaseService.ts`, no ORM | Room rejects an existing DB it didn't create (schema hash, `room_master_table`). The SQL is proven. |
| DI | Manual `AppContainer` | Hilt/Koin is overkill at this size. |
| Charts | Hand-drawn with Compose `Canvas` | No dependency, fully in the Tactical style; Vico was discarded. |
| Timer | Own foreground service + coroutine tick | notifee + `TimerTick` become unnecessary. |
| Backup | Storage Access Framework (`CreateDocument`/`OpenDocument`) | Instead of the hardcoded Downloads path; file format unchanged (raw SQLite file). |
| Icon/splash | Existing splash image, **WIDE** crop | User decision after vector drafts (emblem / manga / silhouette) were rejected — the painted image stays. |
| Activity colors | Keyed by **slug**, not `activityId` | Under the current ID keying, run/climb would get teal/cyan on the device — too close to surf blue. |
| v1 import | Not ported | `scripts/import-legacy.ts` stays until cutover, then gets deleted. |

## Phases

One spec, **one implementation plan per phase** (written with
writing-plans, one after another).

| Phase | Contents | Done when |
|---|---|---|
| **0 Foundation** | Gradle project `kotlin/` (AGP 9.4.1 with built-in Kotlin, Gradle 9.6.0, Kotlin 2.4.20, Compose BOM 2026.09.00, minSdk 24, **compileSdk 37** — current AndroidX requires it —, targetSdk 36), `WardenColors` tokens from `theme.ts`, debug build with `applicationIdSuffix ".kt"` + its own app label, signing config with a copy of `android/app/debug.keystore` in `kotlin/app/`, **icon + splash** | Empty app with the correct icon + splash installs next to the RN app on the Pixel |
| **1 Data layer** | Schema DDL 1:1, seeds (exercises, 3 plans, activities **incl. run/climb**), `validateSeed`, `seedDB` incl. `SEED_REVISION` logic and the `ALTER TABLE` pattern, all DB functions, `calories` (`slugify` dropped: only the unported v1 importer used it) | DB tests + compatibility test against a real device DB green |
| **2 Pure logic** | `heatmapMath`, `activityStats`, `activityLog`, `planColor` (incl. diagonal bands → `Brush`), activity colors by slug, celebration `timeline`/`scenes`/`cues` | JUnit tests ported; activity palette checked rendered at 15 px |
| **3 Screens** | Home, Weeks, Sessions, Activities (+ distance/pace), Statistics; backup/import | Functionally equivalent without celebrations and background timer; smoke test with a copy of the real DB |
| **4 Timer** | `TimerController`, `TimerService` (FGS), notification with actions, alarm sound + vibration, keep-screen-on | Timer runs with the phone locked/app in background, alarm fires, notification buttons work |
| **5 Celebrations** | Taro, Mochi, Nami, Capi, week finale ported 1:1; then Roadrunner + Mountain Goat (prototype → approval → port) | Golden tests green, user approves visually on the device |
| **6 Cutover** | Release with real ID, install over the RN app, delete RN, `kotlin/` → root | Only Kotlin is left; CLAUDE.md + release script updated |

## Architecture

Single activity. Package `com.workoutwarden` under
`kotlin/app/src/main/java/com/workoutwarden/`:

| Package | Contents | Today |
|---|---|---|
| `data/` | `WardenDb` (`SQLiteOpenHelper`; `PRAGMA foreign_keys = ON` in `onConfigure`), `Schema.kt` (DDL), DB functions as top-level functions with `db: SQLiteDatabase` as the first parameter, row types | `databaseService.ts`, `types.ts` (DB side) |
| `seeds/` | `Exercises.kt`, `plans/Surf.kt`, `plans/Surf2.kt`, `plans/Strength.kt`, `Activities.kt`, `SeedRevision.kt`, `SeedValidator.kt` | `src/seeds/`, `seedValidator.ts` |
| `domain/` | Pure logic **without Android imports**: `Calories`, `HeatmapMath`, `ActivityStats`, `ActivityLog`, `PlanColor`, `Slugify` | the corresponding TS modules |
| `ui/theme/` | `WardenColors`, typography (ALL-CAPS labels, `letterSpacing` 1.4–2), shapes (square) | `theme.ts`, `styles.ts` |
| `ui/components/` | `TacticalButton`, `Accordion`, `AppInput`, `Toast`, `PlanPill`, … | `components/` |
| `ui/<screen>/` | One package per screen: `XxxScreen.kt` + `XxxViewModel.kt` (`StateFlow<UiState>`) | `screens/` |
| `timer/` | `TimerController`, `TimerService`, `TimerNotification`, `Alarm` | `timerController`, `timerNotification`, `timerSound`, native modules |
| `celebration/` | Character data, timeline, renderer, sound, cues | `src/celebration/` |
| `AppContainer.kt` | Holds `WardenDb`, `TimerController`, `CelebrationSound` | — |

DB calls run on `Dispatchers.IO`. Like today there is no cached connection
layer: `WardenDb.writableDatabase` is cached by `SQLiteOpenHelper` anyway.

**Open-in-place compatibility:** `react-native-sqlite-storage` doesn't set a
`user_version`, so `SQLiteOpenHelper` (version 1) calls `onCreate` on the
existing DB → that only runs `CREATE … IF NOT EXISTS`, which is a no-op on
existing tables. The actual initialization stays `initDB()` = DDL +
`seedDB()`, called on every start. The DB name stays `warden.db` in the
standard `databases/` directory (= the path RN uses today).

## Data model

Schema stays **v2**, tables identical to `databaseService.ts:SCHEMA` (the
`scripts/schema-v2.sql` rule doesn't apply to the Kotlin DDL, because the
import script isn't ported). Additive changes:

1. **`activity_sessions.distance_km REAL`** (nullable). In the `CREATE TABLE`
   DDL **and** as `try { ALTER TABLE activity_sessions ADD COLUMN distance_km REAL } catch {}`
   at the start of `seedDB` (existing pattern). Only shown in the UI for
   `run`.
2. **Activity seeds**:
   ```
   {slug: 'surf',    name: 'Surfing'}
   {slug: 'altinha', name: 'Altinha'}
   {slug: 'run',     name: 'Running'}
   {slug: 'climb',   name: 'Climbing'}
   ```
   English names like "Surfing" — they share legend space with plan names and
   must stay distinct from them.

**Pace:** displayed in the activity list when `duration_minutes` and
`distance_km > 0` are set: `m:ss /km`, otherwise no pace. Distance input in
`ActivitySessionModal` only for `run`: decimal field (one decimal place),
optional.

**Calories:** `ACTIVITY_MET` gets `run: 8.0`, `climb: 7.5` (Compendium
guideline values). The formula stays MET × duration (BMR-corrected); distance
deliberately does **not** feed in. Snapshot semantics unchanged (`kcal` on
save, NULL = unknown, `saveProfile` backfills only gaps).

**Activity colors** (`activityColor(slug)`), cool/nature tones, hue-distant
from the warm plan palette (orange, red, violet, magenta, bronze, slate):

| Slug | bg | fg |
|---|---|---|
| `surf` | `#B3E5FC` | `#0277BD` |
| `altinha` | `#FFF59D` | `#F9A825` |
| `run` | `#DCEDC8` | `#689F38` |
| `climb` | `#B2DFDB` | `#00897B` |
| unknown slug | fallback palette via a stable hash of the slug | |

Teal (`climb`) is closest to ocean blue: checked once in Phase 2 rendered as
15 px heatmap cells and as a two-band day (surf + climb); if it's too close,
the climb tone moves toward green.

## UI and navigation

**Navigation:** `NavHost` with a bottom bar (Home / Weeks / Activities /
Sessions / Statistics).

- **Sessions tab:** `TabRow` + `HorizontalPager`, built from `fetchPlanDays`
  of the active plan; label = `session_template_name` (+ `weekday_label`).
  Rebuilds when `active_plan_id` changes (the ViewModel observes the
  setting).
- **Historical/cross-plan sessions:** their own route `session/{weekId}/{dayIndex}`.
  This structurally removes the RN trap "`navigate('Sessions', {screen})`
  silently no-ops for a different plan or after a `SEED_REVISION` bump".
  `sessionRouteLabel` is no longer needed.

**Behavior that comes from bug lessons (must be preserved):**

- **Offline:** only `initDB()` holds the splash. The dog image loads in
  `VibeCard` (5 s timeout), never on the startup path,
  never as a result passed in from above. Error/timeout = the card stays
  without an image (quote only), like today.
- **Home data:** a single `HomeViewModel.load()` that also runs the self-heal
  path (`initDB` and reload when the summary is null). No second fan-out.
- **Errors in bottom sheets** (`ModalBottomSheet`/`Dialog`) are rendered
  inside the sheet, not as a root toast behind it.
- **Day bands (heatmap / week strip):** `dayPaintBands` semantics 1:1 (one
  color per source, dominant plan first, activities sorted by ID
  *inside the function*, **never** averaged). Multi-source = hard diagonal
  bands via `Brush.linearGradient` (135°, each color at both ends of its slice
  as a double stop). One source = plain fill. The heatmap bands `fg` from
  `dayTotalCount >= 2`; the week strip bands `bg` for the cell and `fg` for
  the rail, and uses `bands[0].fg` for border/label/mark.
- **Week strip:** checklist semantics for scheduled days (✓ per *scheduled*
  weekday whose session is finished, `trained_at` within the current ISO
  week), progress bar counts only scheduled days, activities widen only the
  unscheduled branch. Streak and 30-day count run over the union of plan and
  activity days.
- **Heatmap:** 16 weeks × 7 days, `cellSize` subtracts every horizontal chrome
  element; in Compose measured via `BoxWithConstraints`.
- **Statistics:** only non-null points into the chart; `max_weight` if
  present, otherwise `max_reps` (y suffix kg/reps).
- **Accordion** removes content on collapse (`AnimatedVisibility`); the
  timer alarm stops via `DisposableEffect` on removal.
- **Vibration patterns** start with `0` (immediate buzz).
- **Dates:** `performed_at` stays a `YYYY-MM-DD` string; parsing via
  `LocalDate.parse`, never through a UTC timestamp.
- **Activity date field:** day stepper (±1 day, capped at today), no date
  picker.

**Look:** Tactical Logbook (dark `ink` surfaces, orange `primary`, green for
completion, square corners, 1 px `rule` hairlines, ALL-CAPS labels). No new
hex literals in components — only `WardenColors` and `PlanColor`.

## Icon and splash

**Source:** `assets/splash.png` (369 × 646 px), copied in Phase 0 to `kotlin/art/splash-master.png` (survives deleting the RN `assets/` in Phase 6). There's no higher-resolution
original (user confirmed) — the full-screen splash stays as soft as today,
accepted.

**Icon (WIDE crop, approved; reference `2026-10-03-kotlin-rewrite/icon-wide-reference.png`):**
- Visible circle (central 72 of 108 dp) = in `splash.png` coordinates centered
  at **(185, 315)**, diameter **369 px** (full image width, incl. wings).
- Canvas = 369 × 108/72 = 553 px square; the area beyond the image width is
  filled with a blurred cover-fit of the image (Gaussian ~18 px), so no hard
  edge appears in squircle/square masks.
- Adaptive icon: `foreground` = this canvas full-bleed (108 dp), `background`
  = `ink` `#111111` (fully covered by the opaque foreground). Legacy mipmaps `ic_launcher` /
  `ic_launcher_round` at 48/72/96/144/192 px, foreground at
  108/162/216/324/432 px.
- Generated by a reproducible Python/PIL script
  `kotlin/scripts/make-icons.py` from `kotlin/art/splash-master.png`. No themed/monochrome
  icon.

**Splash:** `androidx.core:core-splashscreen` shows the icon on a dark
background and stays via `setKeepOnScreenCondition` until `initDB()` is done.
Then a Compose splash with the full image (`ContentScale.Crop`) and the title
overlay as today ("WORKOUT WARDEN" orange 34 sp / "STRENGTH JOURNAL"): image
fade in 750 ms → hold 750 ms → whole splash fades out 750 ms → app. Same timings as today's
`Splash.tsx`. Initialization errors show an error state with a retry button
instead of a splash that hangs forever.

## Timer (Phase 4)

- **`TimerController`** (singleton in `AppContainer`): `StateFlow<TimerSnapshot>`
  with `status ∈ {idle, running, paused, expired}`, `target`, `remaining`,
  `ownerKey`. Wall-clock based: `start()` stores an absolute end time;
  `remaining` is always derived from `System.currentTimeMillis()`. Exactly one
  global timer; a new start replaces it. API identical to
  `timerController.ts` (`start`/`pause`/`resume`/`reset`/`restart`/`stop`;
  `subscribe`/`getSnapshot` → `StateFlow`).
- **Expiry:** `AlarmManager.setExactAndAllowWhileIdle` → `BroadcastReceiver`
  → `TimerController.expire()`. Permissions as today: `USE_EXACT_ALARM`,
  `SCHEDULE_EXACT_ALARM` (maxSdk 32), `POST_NOTIFICATIONS` (requested at the
  first timer start), `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`,
  `VIBRATE`.
- **`TimerService`**: FGS with `foregroundServiceType="specialUse"` +
  `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`. Coroutine refreshes the notification
  every second. Actions as today: running → Pause / Reset / Stop; paused →
  Resume / Stop; tapping opens the app. Actions go through `PendingIntent` to
  the controller, so in-app UI and the notification stay in sync by
  construction. `stopForeground` + `stopSelf` on idle.
- **Alarm:** `MediaPlayer` on `USAGE_ALARM` with `res/raw/timer_done.mp3`
  (`play()` idempotent, `@Synchronized`), plus `Vibrator` pattern
  `[0, 600, 250, 600, 250, 1200]` repeating. `startAlarm()`/`stopAlarm()` are
  driven only by the status (`expired`), never from inside a state update.
- **Keep-screen-on:** `FLAG_KEEP_SCREEN_ON` while an `InlineTimer`/`CountdownTimer`
  is in the composition (`DisposableEffect`).

## Celebrations (Phase 5)

Behavior identical to `2026-09-25-celebrations-design.md` and
`2026-09-26-celebration-sound-design.md`: Taro/Mochi on a newly finished day,
the activity's character on a newly *created* activity, the week finale when
`finishSession` returns `weekFinished: true`; "Update Day" and activity edits
never celebrate; one show at a time.

- **Data:** `CharacterDef` as Kotlin data — layers of shapes (`circle`,
  `ellipse`, `polygon`, `path` with ink/fill style) + per layer
  `anim: (t: Float, clock: Float) -> LayerTransform`. Port 1:1 from
  `src/celebration/characters/*.ts`.
- **Motion:** `timeline.track` + `cubicBezier` 1:1; one easing curve per motion
  axis; everything one-shot is finished by `DAY.HOLD` (the week finale
  freezes characters there).
- **Rendering:** Compose `Canvas`, frame clock via `withFrameMillis`. Host =
  `Dialog` with a transparent, full-screen window (sits above open sheets),
  held by a `CelebrationHost` in the app root.
- **SFX text:** Dela Gothic One subset via `TextMeasurer`/`drawText`. Android
  falls back to another font for missing glyphs (no tofu as with Skia), but
  `SFX_GLYPHS` + re-subsetting stay mandatory for new words so everything
  looks consistent.
- **Sound:** `SoundPool` on `USAGE_GAME`, ignores the ringer mode; the only
  mute is the Home switch (`settings.sound_enabled`, default on). Clips
  `res/raw/cel_*` are fetched by `kotlin/scripts/fetch-celebration-sounds.sh`
  (moved, list file `celebration-sounds.txt` included), **never committed**,
  resolved via `getIdentifier`. A fresh clone builds and just stays silent.
  Cue tables from `cues.ts` 1:1.
- **Reduced motion** (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`, = RN's
  `useReducedMotion`): `effectiveT` pins the representative pose
  (`DAY.HOLD` / `WEEK.END`) as a still image, one buzz, no sound.
- **Port verification:** a Node script (`kotlin/scripts/export-celebration-golden.ts`,
  run while the RN code still exists) evaluates every TS character and the
  finale at fixed times and writes the resolved shapes + transforms as JSON
  fixtures into `kotlin/app/src/test/resources/celebration/`. Kotlin tests
  compare numerically against them (tolerance 1e-3). Then a visual check on
  the device by the user.

**New characters** (after the 1:1 port):

- **Roadrunner** (`run`): phase-2 big effect = dust cloud + speed lines as it
  shoots past.
- **Mountain Goat** (`climb`): phase-2 big effect = chalk cloud on the rock
  summit.
- Process as with Nami/Capi: HTML prototype in
  `docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html`
  (same style: LINE sticker, 4 px ink outlines, flat fills) → user approval →
  port. Character IDs, colors (consistent with the activity palette) and SFX
  words (katakana) get fixed in the prototype; new glyphs → `SFX_GLYPHS` +
  re-subset the font.
- Done in Phase 5b: Hayate (`run`) and Yama (`climb`); `FALLBACK_ACTIVITIES` is
  gone, an activity without its own character still gets Taro/Mochi on its colour.

## Tests and verification

- **JUnit (pure):** everything in `domain/`, `seeds/` (`validateSeed`, seed
  integrity), celebration `timeline`/`scenes`/`cues`/characters (golden).
  Test cases ported from the 24 Jest files: `activityLog`, `activityStats`,
  `calories` (incl. "MET map in sync with the activity seed"), `heatmapMath`,
  `planColor`, `seedValidator`, `seeds`, `slugify`, `celebration*`,
  `timerController`.
- **Robolectric (SQLite):** `seedMigration` (fresh install, idempotence,
  stale-revision rewrite, recorded sets survive the refresh, `distance_km`
  `ALTER` idempotent), `activityService`, `profileService`, `fetchHeatmapData`,
  `fetchHomeSummary`, `celebrationDb`, `timerNotification` (notification
  content per status).
- **Compatibility test:** fixture = export of the real device DB (pulled via
  the in-app export, see memory `device-db-inspection`). Checked before
  committing whether it contains anything sensitive (spots/notes) — if so,
  keep it out of git and run the test locally only (skipped if the fixture is
  missing). Test: open → `initDB` → counts of weeks/sessions/sets/
  activity_sessions and profile unchanged, `distance_km` present, `run`/`climb`
  seeded, existing activity IDs unchanged.
- **No automated UI tests.** Per phase: a manual smoke test on the Pixel 7
  with the `.kt` debug app.
- **Per phase:** `./gradlew test` green, `./gradlew lint` without new errors,
  install + `dumpsys package` versionName verified.

## Cutover (Phase 6)

1. Export in the RN app (mandatory backup) + pull it to the laptop via adb.
2. Release build with `-Pcutover` (without it, release also carries the `.kt`
   suffix — guard against accidentally installing over the RN app):
   `applicationId com.workoutwarden`, signed with
   `kotlin/app/debug.keystore` (copy of `android/app/debug.keystore` from Phase 0, same key as all RN releases — otherwise the
   update fails with a signature conflict), `versionCode` > 40, `versionName`
   `3.0.0`.
3. `adb install -r` over the RN app; verify via `dumpsys` that 3.0.0 is
   installed.
4. Check on the device: weeks, sets, activities, profile, active plan,
   sound switch.
5. Only then: delete the RN code (`src/`, `__tests__/`, `android/`, `ios/`,
   `index.js`, `package.json` & co., `patches/`, `scripts/import-legacy.ts`,
   `scripts/schema-v2.sql`), move `kotlin/` to the root,
   adapt `version-update.sh` / `update-android-version.js` to Gradle, rewrite
   CLAUDE.md for Kotlin (carry over the bug-lesson rules from this spec).

**Way back** if something's missing after step 3: install the RN app from the
Git state before step 5 (`adb uninstall` necessary, because of the
versionCode downgrade) and import the backup.

The public `debug.keystore` stays the signing key: for a privately sideloaded
app the risk (third parties can sign "updates") is acceptable; changing the
key would force an uninstall plus import.

## Out of scope

iOS; themed/monochrome icon; distance in the calorie formula; climbing grades;
new statistics features; porting `useFetchData.tsx` (dead) and
`import-legacy.ts` (v1 is history); any feature the RN app doesn't have today,
except for the additions listed under "Goal".

## Carry-overs from the Phase 0 review

Deferred, not forgotten — the plan of the named phase must pick these up:

- **Phase 1:** done (2026-10-03) — `initDB` on `Dispatchers.IO`, single-flight `AppContainer.initialize()`, `catch (Throwable)`, scrollable error screen. No content providers exist yet; any future authority must use `${applicationId}`.
- **Phase 3a:** done (2026-10-03) — WAL disabled + SAF raw-file backup with validated, rename-swapped import; nullable `created_at`, NULL `DATE()` rows skipped; every M3 role on Warden tokens (reflection test); FullSplash swallows input/semantics; TacticalButton icon + loading description; ink system bars; Home/Weeks take `today` and `zone` from one injected `Clock`; `slugOf` built from `fetchActivities`.
- **Phase 3b:** done (2026-10-03) — Sessions/Activities/Statistics; Sessions tab always opens fresh; serialised session writes; videos via intent; timed-exercise placeholder until Phase 4.
- **Phase 6:** done (2026-10-03) — 3.0.0 installed over the RN app (row-for-row compare of backup vs first Kotlin export: identical); release = `com.workoutwarden`, debug = `.kt`; RN code deleted (tag `rn-final`), RN-sync guards and exporters deleted (`golden.json` stays as the oracle), `kotlin/` moved to the root, Gradle version tooling (`scripts/bump-version.py`, `version-update.sh`), Kotlin-first CLAUDE.md. **minSdk 24 → 36** (user decision 2026-10-03: the app only runs on the user's Pixel, Android 17) — supersedes the Phase 0 "minSdk 24"; all `Build.VERSION` branches and the pre-Android-8 launcher bitmaps are gone, unit tests run on a Java 25 toolchain (Robolectric `sdk=36`).
- **Phase 5a:** done (2026-10-03) — 1:1 port (Taro, Mochi, Nami, Capi, week finale) golden-checked against the RN art; shows scheduled via `scheduleShow`; the sound manifest is *copied* to `kotlin/scripts/` (RN keeps its own until Phase 6, `CuesTest` keeps both equal).
- **Phase 5b:** done (2026-10-03) — Hayate (`run`) and Yama (`climb`) from the approved `crew-2-prototype.html`; `FALLBACK_ACTIVITIES` replaced by `ACTIVITY_CHARACTER` entries (the fallback for future activities stays); cue tables reuse existing clips (manifest unchanged); SFX font re-subset via `kotlin/scripts/subset-sfx-font.py`.
- **After the cutover (from 5b):** own clips for Hayate and Yama (user wish 2026-10-03) — once the RN-manifest equality test is gone, add them to `scripts/celebration-sounds.txt` and the HAYATE/YAMA cue tables.
- **Phase 4:** done (2026-10-03) — state-derived timer platform (engine diff + service rendering), singleTask, keep-screen-on, alarm stops on card removal.
- **Optional:** splash subtitle `#F5F5F5` @ 0.85 instead of white; `make-icons.py` rounding (`math.floor`, centre 185/315 exactly); a test that the committed PNGs equal the script output; cold start of the debug build holds the system splash ~2 s — measure release/baseline profile before calling it a problem.
