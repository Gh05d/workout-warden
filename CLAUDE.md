# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Native Android app (Kotlin, Jetpack Compose) for tracking strength + surf-conditioning workouts and free activities (surf, altinha, run, climb). Package `com.workoutwarden`. All data lives in one local SQLite file, `warden.db`. Since 3.0.0 (2026-10-03) it replaces the former React Native app: same package, same signing key, same database file, so the cutover was an in-place update. The RN code is gone; its last state is the local tag `rn-final`. Design history: `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` and the phase plans in `docs/superpowers/plans/2026-10-03-kotlin-phase*`.

**The app must work fully offline.** The only network call is the decorative dog image in `ui/home/VibeCard.kt` (5 s timeout, never on the startup path, never passed down from above). `AppContainer.initialize()` (= `initDB`) is the only thing that may hold the splash.

Trainingspläne für andere Leute oder andere Geräte gehören nicht in die Seeds dieser App: Die iPhone-Variante ist ein eigenes Repo, `~/Code/warden-pwa` (statische PWA, eigener Plan im Code).

Die Webversion für Freunde, `~/Code/warden-web` (https://gh05d.github.io/warden-web/), übernimmt dagegen genau diese Seeds: `SeedExportTest` schreibt bei jedem Unit-Test-Lauf `app/build/seed-export/seeds.json`, dort holt `bun run seeds` sie ab. Nach einer Planänderung also Export laufen lassen, in warden-web `bun run seeds`, committen, pushen. Eine Übung nie aus `EXERCISES` löschen: die Webversion schlägt Video und Beschreibung alter Wochen über den Slug nach.

## Commands

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug   # full check
./gradlew :app:compileDebugKotlin                     # fast compile check
./gradlew :app:testDebugUnitTest --tests 'com.workoutwarden.ui.statistics.DashboardModelsTest'   # one test class (wildcards work: '…statistics.*ModelsTest')
python3 -m unittest discover -s scripts -p 'test_*.py' # script tests
bash scripts/fetch-celebration-sounds.sh              # BEFORE a release build: clips into res/raw (never committed)
python3 scripts/bump-version.py patch|minor|major     # versionName X.Y.Z + versionCode+1 in app/build.gradle.kts
./version-update.sh patch|minor|major                 # user's release flow: bump → clips → assembleRelease → commit → push (don't run unasked)
```

- AGP 9 compiles Kotlin itself — never add the `org.jetbrains.kotlin.android` plugin or `kotlinOptions {}`. `compileSdk 37`, `targetSdk 36`, **`minSdk 36`** — the app only runs on the user's Pixel (Android 17); no `Build.VERSION` branches or backports for older Androids. App code compiles for Java 17.
- Unit tests run on a **Java 25 toolchain** (downloaded by the foojay resolver in `settings.gradle.kts`): Robolectric refuses to run below `minSdk`, so `robolectric.properties` says `sdk=36`, and SDK 36 sandboxes need Java 21+. The `--add-exports/--add-opens` JVM args in `app/build.gradle.kts` are what Robolectric's native-SQLite FileDescriptor interceptor needs on those JDKs.

## Builds, signing, installing

- **release = `com.workoutwarden`** (the real app). **debug = `com.workoutwarden.kt`**, a debuggable dev copy next to it with its own data (`run-as com.workoutwarden.kt` works). `BuildSmokeTest` pins both for both variants.
- Signing: `app/debug.keystore` (cert SHA-256 `fac61745…91033b9c`) — the key of every release since the RN days. Never change it: an update with another key fails, switching keys = uninstall = losing `warden.db`.
- `versionCode` only goes up (a downgrade needs an uninstall). Bump before **every** install to the phone (`bump-version.py`) — `versionName` in `dumpsys` is the proof of what is installed.
- Sideload to the Pixel 7: `adb -s 34061FDH2005AW install -r app/build/outputs/apk/release/app-release.apk`. It may print `failed: Performing Streamed Install` even on success; always verify with `adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden | grep -E "versionName|lastUpdateTime"`. If it still shows the previous version, the USB connection dropped: `adb kill-server && adb start-server`, re-check (same fix when `adb devices` lists nothing).
- No Compose UI tests: a screen is only proven by looking at it. After the install: `adb -s 34061FDH2005AW shell monkey -p com.workoutwarden -c android.intent.category.LAUNCHER 1`, `adb … shell input tap <x> <y>` (bottom tabs at y≈2250 of 1080×2400: Home x≈108, Weeks 324, Activities 540, Sessions 756, Statistics 972; Home's plan switch icon at 966,404), `adb … exec-out screencap -p > shot.png`. Needs the phone unlocked; say that you touched the screen.
- Looking at a screen in the debug copy: it starts with empty data and the first plan (Surf) and stays in the foreground — say so, switch the plan on Home first, and `adb uninstall com.workoutwarden.kt` when done.
- The release build is not debuggable — read its DB via the in-app EXPORT (SAF "Save" dialog → Downloads), then `adb pull`.
- Release APKs shorten resource paths (`res/raw/cel_kira1.mp3` → `res/vX.mp3`): check packaged clips with `aapt2 dump resources <apk> | grep raw/cel_`, not `unzip -l`. Lookup by name (`getIdentifier`) is unaffected.

## Architecture

- **Data** (`data/`): SQL as top-level functions taking `db` first. `WardenDb` opens `databases/warden.db` with **WAL disabled** (the file is always complete for backup/import). `initDB` = schema + seeds in **one transaction**, run single-flight on IO by `AppContainer.initialize()`. Reads bind args as text, writes use typed binding. App code reaches the DB only via `container.withDb { db -> … }` (read side of a file lock); init/import/export take the write side.
- **Schema** (`data/Schema.kt`, `CREATE TABLE IF NOT EXISTS`, foreign keys on): template side `plans`, `session_templates`, `plan_days`, `exercises`, `session_template_exercises` (from seeds); user side `weeks` → `sessions` → `session_exercises` (a *copy* of the prescription taken by `createWeek`) → `sets`; `settings` (key/value: `active_plan_id`, `seed_revision`, `profile_*`, `sound_enabled`); `activities` + `activity_sessions` (plan-independent log, `performed_at` = local `YYYY-MM-DD` string). New columns: idempotent `ALTER TABLE … ADD COLUMN` in `seedDB`.
- **Seeds** (`seeds/`) are the source of truth: `Exercises.kt`, `plans/*.kt`, `Activities.kt`, `Seeds.kt` (`SEED_REVISION`), checked by `validateSeed` (`seeds/SeedValidator.kt`) at every start before anything is written. Templates are **write-once per slug** — a device that seeded a plan never sees edits to it unless `SEED_REVISION` goes up. **Bump it whenever you change exercise selection, sets, reps, order, circuits, hints or a plan's days**; not needed for exercise name/video/description or a template's `equipment` list (the strip on top of the day page), which are written on every start; a plan with a new slug seeds without a bump too. User data is safe: weeks hang off the `session_exercises` copy.
- **Adding a plan:** append it to `PLANS` (its position decides the plan colour via the id). Tests pin the plan list and count — `SeedsTest`, `PlansDaoTest`, `AppContainerTest`, `BackupTest`, `HomeViewModelTest`. New exercises get a `video` only from a link the user supplied. Commit the feature before `./version-update.sh` (it commits only `app/build.gradle.kts`).
- **Altinha drills:** an altinha entry can carry a practice log (`activity_session_drills`: name, side, songs/minutes/reps; `ui/activities/DrillModels.kt`). Names are plain text, suggestions come from history plus `ALTINHA_ROUTINES`, no catalogue table. Routines are only filled in by a tap (a plain game stays without drills), and changing them needs no `SEED_REVISION`. Switching the entry to another activity drops the drills.
- **Activity ids are not dense** (every `ON CONFLICT` upsert burns an AUTOINCREMENT value; `run`/`climb` are 181/182 on the Pixel). Key colours, MET, characters on the slug, never on the id.
- **Domain** (`domain/`, JUnit-only): `Palette` (`activityColor(slug)`, plan colours), `HeatmapMath`, `ActivityStats`, `Calories` (BMR-corrected MET; `STRENGTH_MET`), `NumberInput` (comma decimals, invalid text never written). Dates are `LocalDate`; `trainedAtLocalDay(…, zone)` converts the UTC `trained_at` to the device zone (the user is at UTC+7).
- **UI pattern:** `ui/<screen>/<Screen>Models.kt` holds every decision as pure JUnit-tested functions; `<Screen>ViewModel` (Robolectric-tested on a real DB, test dispatcher, fixed `Clock`) loads and acts; composables only render. Icons are generated vector drawables (`python3 scripts/fetch-icons.py`); icon/splash bitmaps come from `python3 scripts/make-icons.py` (`art/splash-master.png`; adaptive foreground only, the icon XML lives in `mipmap-anydpi`) — never edit those PNGs by hand.
- **Sessions:** a session page writes through one `Mutex` per `SessionViewModel` — keystrokes and MARK COMPLETE commit in order, Finish Day waits for them, writes run `NonCancellable`. Keep new writes on that path; `LifoDispatcher` (test root) proves ordering races. The Sessions tab always resolves newest week + first open day; any week's day has its own route `session/{weekId}/{dayIndex}`.
- **Backup:** raw SQLite file via SAF. With WAL disabled there is never a `-wal` file — checkable on the device only via the debug app (`adb shell run-as com.workoutwarden.kt ls databases`; Robolectric reports `journal_mode=memory`). Import copies to `warden.db.import-tmp`, validates (tables + `PRAGMA quick_check`), runs `initDB` on the copy, then swaps by rename (old file kept as `.import-bak` until the swap succeeded) — a wrong or damaged file never touches the live DB.
- **Timer** (`timer/`): `TimerController` is the only state (wall-clock `StateFlow`); service, exact expiry alarm and alarm sound/vibration are derived from it via `TimerEngine` diffs. Never call the alarm/service directly from UI or controller code; notification buttons and in-app buttons both just call controller methods. Only the expired notification has a delete intent (swipe = Stop). The expiry alarm carries the whole timer, so a killed process restores it. `stopService()` is deliberately a no-op (the service stops itself on IDLE; an explicit stop racing `startForegroundService()` crashes).
- **Celebrations** (`celebration/`): characters are plain data (`characters/*.kt`, `Layer`/`Shape`), drawn by `render/` on a `DrawScope`. `Celebrations` (in `AppContainer`) holds the one active show; `ui/celebration/CelebrationHost` renders it in a full-screen `Dialog` so it sits above open sheets (a plain overlay would hide behind them). Taro/Mochi on a newly finished day, Nami (`surf`), Capi (`altinha`), Hayate (`run`), Yama (`climb`) on a newly created activity, the week finale when a week completes; an activity without its own character gets Taro/Mochi on its colour. `golden.json` is the frozen oracle for the RN-era art (Taro, Mochi, Nami, Capi, finale); crew 2 is pinned by `CrewTwoRenderTest` pixels. Rules: one big effect per phase 2, one easing curve per motion axis, everything one-shot settles by `DayShow.HOLD` (the finale freezes there). Sound only via cue tables (`Cues.kt`, `startShowCues`/`scheduleShow`); clips `res/raw/cel_*` from `scripts/fetch-celebration-sounds.sh` (licence forbids redistribution, repo is public — never commit; a fresh clone builds and stays silent). The Home sound switch is the only mute (ringer mode ignored). New SFX word with new glyphs → add them to `SFX_GLYPHS`, then `python3 scripts/subset-sfx-font.py <full DelaGothicOne-Regular.ttf>` (`SfxFontTest` fails until then).
- `DeviceCompatTest` runs `initDB` on a real device export at `app/src/test/resources/compat/warden-device.db` (git-ignored, personal data; skipped without it).

## Behavior that comes from bug lessons (keep it)

- Offline startup (see Project). Home loads through one `HomeViewModel.load()` including the self-heal path — no second fan-out.
- Errors while a bottom sheet or dialog is open render *inside* it, never as a root toast behind it.
- Day colours: one colour per source (dominant plan first, activities sorted by id inside the function), **never averaged** — multi-source days are hard-edged diagonal bands (`diagonalBandsBrush`); one source = plain fill. Heatmap bands `fg` from 2 entries; the week strip bands `bg` for the cell and `fg` for the rail, `bands[0].fg` for border/label/mark.
- Week strip: ✓ per *scheduled* weekday whose session is finished with `trained_at` in the current ISO week; the progress bar counts scheduled days only; activities only widen the unscheduled branch. Streak and 30-day count run over plan ∪ activity days.
- Heatmap: 16 × 7, `cellSize` subtracts every horizontal chrome element.
- Statistics: everything derives from one snapshot (`fetchStatsSnapshot` → `statsData`) bucketed by **local** day; records are all-time, NEW only when an earlier value was beaten within 14 days; exercise charts show weight when any was logged, else reps. One Activity-scoped `StatisticsViewModel` (`statisticsViewModel()`) serves the dashboard and its detail routes.
- Every screen reloads on entry (`LaunchedEffect(Unit) { vm.load() }`), detail routes too: a tab switch restores a tab's whole stack as it was (`saveState`/`restoreState` in `goToTab`), so "load only when empty" shows stale data after a session was finished in another tab.
- Collapsing content is removed, and the timer alarm stops via `DisposableEffect` on removal. Vibration patterns start with `0`.
- `performed_at` stays a `YYYY-MM-DD` string parsed with `LocalDate.parse`, never via a UTC timestamp. The activity date field is a ±1-day stepper capped at today.

## Visual language

"Tactical Logbook": dark `ink` surfaces, orange `primary`, green for completion, square corners, 1 px `rule` hairlines, ALL-CAPS labels with wide letter spacing. No soft shadows or rounded pastel cards. Colours only from `WardenColors` and the palette (`Palette.kt`) — no new hex literals in components. `Text()` has no `fontFeatureSettings` parameter — use `style = TabularNums`.
