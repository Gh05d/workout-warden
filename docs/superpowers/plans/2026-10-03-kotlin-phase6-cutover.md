# Kotlin Rewrite — Phase 6: Cutover Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The native Kotlin app becomes *the* Workout Warden. Version 3.0.0 is installed as `com.workoutwarden` over the RN app on the Pixel, with every recorded week, set and activity intact. Afterwards the RN code is gone and the Kotlin project lives at the repo root.

**Architecture:** Two halves with a hard gate in between.

1. **Device cutover (Tasks 1–3).** It runs in this order:
   - A safety net: a tag, the way-back APK, a fresh RN backup, the compat test on that backup, and a release-variant smoke test.
   - A build-identity change: release = the real package from now on.
   - The install over the RN app, proven by a row-for-row comparison of the user tables before and after.
2. **Repo restructure (Tasks 4–7).** It only starts once the user has confirmed the app on the phone:
   - Delete the RN code and the RN-sync guards.
   - Move `kotlin/` to the root.
   - Gradle-based version tooling.
   - Kotlin-first CLAUDE.md/README.

**Tech Stack:** Gradle/AGP 9 (Kotlin app), adb, `aapt2`/`apksigner` (build-tools 36.0.0), Python 3 (`sqlite3`, `unittest`), git.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — "Cutover (Phase 6)" (steps 1–5 + "Way back"), "Behavior that comes from bug lessons", "Carry-overs" (Phase 6 lines).

## Scope decisions

1. **The release build becomes the real package permanently; debug stays `com.workoutwarden.kt`.**
   - The `-Pcutover` switch and `BuildConfig.CUTOVER` existed only to make the cutover deliberate. After it, a release install over `com.workoutwarden` is the normal update path.
   - A debug build stays a debuggable dev copy next to the real app. It has its own data, and `run-as` works on it.
   - `BuildSmokeTest` pins both.
2. **Version 3.0.0, versionCode 50.** The spec requires > 40; 49 is the last dev build.
3. **The way back is prepared, not improvised:**
   - Local tag `rn-final` on the last commit with the RN code.
   - The RN release APK that is installed on the phone right now (`android/app/build/outputs/apk/release/app-release.apk`: verified `versionCode 40`, `versionName 2.2.19`, cert SHA-256 `fac61745…91033b9c`, built 2026-09-26 15:30 = the phone's `lastUpdateTime`) is copied to `.backups/rn-2.2.19-app-release.apk`.
   - The fresh RN export goes to `.backups/warden-pre-3.0.0.db`.
   - Neither tag nor backups are pushed.
4. **The RN backup may be incomplete.** Android 9+ opens app DBs in compatibility WAL, and the RN export copies `warden.db` without its `-wal`. The Kotlin app reads the live file plus `-wal` on the phone, so it sees everything.
   - Before the install, the plan records the newest entries the RN UI shows and checks that they are in the backup.
   - After the install, the Kotlin export is compared against the backup: identical rows, newer rows allowed only appended at the end.
   - Any other difference stops the cutover.
5. **`version-update.sh` keeps its commit + push semantics** (the user's release tool). It now runs `scripts/bump-version.py` and Gradle. Claude only uses `bump-version.py` and never runs `version-update.sh` unless asked.
6. **Out of scope:**
   - Own clips for Hayate/Yama (carry-over "after the cutover", separate work).
   - Optional icon/splash polish.
   - Uninstalling the `.kt` dev app from the phone (it stays as the debug install target).

## Global Constraints

- **The install over `com.workoutwarden` (Task 3 Step 6) is irreversible in practice.** Going back means uninstall + RN APK + import. It happens **only after the user's explicit go in that moment**, never on a plan approval alone.
- Signing key for everything: `kotlin/app/debug.keystore` (moves to `app/debug.keystore` in Task 5). Cert SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. Never change it.
- Device: Pixel 7 `adb -s 34061FDH2005AW` (`~/Android/Sdk/platform-tools/adb`). The screen must be on and unlocked: GrapheneOS cuts USB data when locked.
  - Before tapping, check `dumpsys window | grep isKeyguardShowing` → `false`.
  - Tap coordinates come from a fresh screenshot (`exec-out screencap -p`; screenshots downscaled by 3 → multiply by 3).
  - The user's own data in `com.workoutwarden` is never edited by Claude. Only reading, exporting, and the install.
- Personal data (exports, the compat fixture, `.backups/`) is never committed. Clips `res/raw/cel_*` are never committed.
- Never push; never push the tag.
- Work happens in the worktree `.claude/worktrees/kotlin-phase6` on branch `kotlin-phase6`, created from local master. Use `/usr/bin/git`. Keep shell commands simple; anything with pipes, variables or heredocs goes into a helper script in the plan workspace.
- Test command:
  - Before Task 5: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`.
  - From Task 5 on: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`.
  - Python: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'` before Task 5, `-s scripts` after.
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **A recent entry exists only in RN's `-wal` and is missing from the backup.** A rollback would lose it silently. → Task 1 Step 4 (newest RN entries checked in the backup) and Task 3 Step 9 (`compare-dbs.py`: backup rows identical, extra rows only appended).
2. **The install fails on signature or version, or it changes settings** (active plan, profile, sound switch, seed revision going down). → Task 3:
   - Step 4: `apksigner` cert equals the RN APK's, `aapt2` shows `com.workoutwarden` 50 / 3.0.0.
   - Step 9: settings compare.
3. **A build lands on the wrong package.** A debug build must never replace the real app; a release build must never be `.kt` again. → Task 2 (`BuildSmokeTest`, both variants).
4. **A stale `kotlin/` path survives the move.** Worst case, `.gitignore` no longer covers `app/src/main/res/raw/cel_*` and the licensed clips get committed, or the compat fixture with personal data does. → Task 5 Steps 5–6 (`git check-ignore` on both, plus a grep that finds no `kotlin/` path outside `docs/`).
5. **The release APK ships without clips, so celebrations are silent.** → Task 3 Step 4 (`unzip -l` shows `res/raw/cel_*`).

---

## Task 1: Safety net before the cutover

**Files:**
- No repo files change. The work produces local artifacts: tag `rn-final`, `.backups/rn-2.2.19-app-release.apk`, `.backups/warden-pre-3.0.0.db`, and the compat fixture `kotlin/app/src/test/resources/compat/warden-device.db` (git-ignored) in the main checkout **and** the worktree.
- Helper scripts live in the plan workspace (`.superpowers/sdd/2026-10-03-kotlin-phase6-cutover/`).

**Interfaces:**
- Produces:
  - `.backups/warden-pre-3.0.0.db` (consumed by Task 3 Step 9)
  - `.backups/rn-2.2.19-app-release.apk` (the way back)
  - tag `rn-final`

- [ ] **Step 1: Tag the last RN state and park the way-back APK** (main checkout, master)

```bash
/usr/bin/git -C /home/pascal/Code/workout-warden tag rn-final master
cp /home/pascal/Code/workout-warden/android/app/build/outputs/apk/release/app-release.apk /home/pascal/Code/workout-warden/.backups/rn-2.2.19-app-release.apk
~/Android/Sdk/build-tools/36.0.0/aapt2 dump badging /home/pascal/Code/workout-warden/.backups/rn-2.2.19-app-release.apk
```
Expected: the first line reads `package: name='com.workoutwarden' versionCode='40' versionName='2.2.19'`.

- [ ] **Step 2: Create the worktree** (from local master, never origin)

```bash
/usr/bin/git -C /home/pascal/Code/workout-warden worktree add .claude/worktrees/kotlin-phase6 -b kotlin-phase6 master
```
Then `EnterWorktree path=/home/pascal/Code/workout-warden/.claude/worktrees/kotlin-phase6`. Copy the git-ignored clips in: `cp /home/pascal/Code/workout-warden/kotlin/app/src/main/res/raw/cel_* kotlin/app/src/main/res/raw/`.

- [ ] **Step 3: Fresh RN export.** On the phone (check that it is unlocked):
  - Launch the RN app: `adb -s 34061FDH2005AW shell monkey -p com.workoutwarden -c android.intent.category.LAUNCHER 1`.
  - Screenshot the Activities tab, Weeks tab and Home. Write down the **newest activity** (type, date, duration) and the **newest finished session** (week, day) as they appear in the RN UI.
  - Home → EXPORT (DATA MANAGEMENT, bottom left) → OK on the success alert.
  - Then:
```bash
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW pull /sdcard/Download/warden-exported.db /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db
```
Expected: `1 file pulled`. Before pulling, `ls -l /sdcard/Download/warden-exported.db` on the device must show today's timestamp (RNFS overwrites; an old timestamp means the export did not run).

- [ ] **Step 4: Check that the backup contains the newest entries** (Review Focus 1). Create `.superpowers/sdd/2026-10-03-kotlin-phase6-cutover/newest.py`:

```python
"""Newest user entries in a warden.db — compare with what the app's UI shows."""
import sqlite3
import sys

db = sqlite3.connect(f'file:{sys.argv[1]}?mode=ro', uri=True)
print('activity_sessions:', db.execute(
    'SELECT a.slug, s.performed_at, s.duration_minutes FROM activity_sessions s '
    'JOIN activities a ON a.id = s.activity_id ORDER BY s.id DESC LIMIT 3').fetchall())
print('finished sessions:', db.execute(
    'SELECT week_id, day_index, session_name, trained_at FROM sessions '
    'WHERE finished = 1 ORDER BY trained_at DESC LIMIT 3').fetchall())
for t in ('weeks', 'sessions', 'session_exercises', 'sets', 'activity_sessions'):
    print(t, db.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0])
print('integrity:', db.execute('PRAGMA quick_check').fetchone()[0])
```
Run: `python3 .superpowers/sdd/2026-10-03-kotlin-phase6-cutover/newest.py /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db`
Expected:
- The first row of each list matches the newest activity and finished session noted in Step 3.
- `integrity: ok`.

If anything noted in Step 3 is missing, **stop**: the backup lacks WAL data. Report to the user; do not continue.

- [ ] **Step 5: Run the compat test against this backup.** Copy it as the fixture: `mkdir -p kotlin/app/src/test/resources/compat`, then `cp /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db kotlin/app/src/test/resources/compat/warden-device.db`. Do the same in the main checkout's path, so master's `DeviceCompatTest` also uses the newest export.
Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests com.workoutwarden.data.DeviceCompatTest`
Expected: PASS, with **0 skipped**. Check the XML: `tests="N" skipped="0"`.

- [ ] **Step 6: Release-variant smoke test as `.kt`** (current config: release = `com.workoutwarden.kt`)

```bash
kotlin/gradlew -p kotlin :app:assembleRelease
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell am start -n com.workoutwarden.kt/com.workoutwarden.MainActivity
```
Expected:
- `Success`.
- `dumpsys package com.workoutwarden.kt` shows `versionName=3.0.0-dev.10` and **no** `DEBUGGABLE` in `flags`.
- A screenshot shows Home rendered (active plan card, no error screen).
- Tapping Weeks, Activities, Sessions and Statistics renders each one.

This proves the non-debuggable release build type runs before the same build type goes onto the real package.

- [ ] **Step 7: Ledger.** No commit (nothing in the repo changed). Ledger line: `Task 1: complete — rn-final=<sha>, backup counts <weeks/sessions/session_exercises/sets/activity_sessions>, newest entries matched, DeviceCompatTest N/0 skipped, release .kt smoke OK`.

---

## Task 2: Build identity after the cutover

**Files:**
- Modify: `kotlin/app/src/test/java/com/workoutwarden/BuildSmokeTest.kt`
- Modify: `kotlin/app/build.gradle.kts`
- Modify: `kotlin/gradle.properties` (comment)

**Interfaces:**
- Produces:
  - release `applicationId` = `com.workoutwarden`, debug = `com.workoutwarden.kt`
  - `versionCode = 50`, `versionName = "3.0.0"`
  - no `cutover` property, no `BuildConfig.CUTOVER`

- [ ] **Step 1: Write the failing test.** Replace the whole content of `BuildSmokeTest.kt`:

```kotlin
package com.workoutwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun `release is the real app, debug lives next to it`() {
        // Runs for both variants (testDebugUnitTest + testReleaseUnitTest). A debug build on
        // com.workoutwarden would replace the real app with a debuggable dev copy; a release
        // build on .kt would never reach the user's data.
        val expected = if (BuildConfig.DEBUG) "com.workoutwarden.kt" else "com.workoutwarden"
        assertEquals(expected, BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `version is above the last RN release`() {
        // RN shipped versionCode 40; every install over com.workoutwarden must be an upgrade —
        // a downgrade means uninstalling = losing warden.db.
        assertTrue("versionCode ${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 40)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest --tests com.workoutwarden.BuildSmokeTest --continue`
Expected:
- debug PASS.
- release FAIL: `expected:<com.workoutwarden[]> but was:<com.workoutwarden[.kt]>`.

- [ ] **Step 3: Change the build.** In `kotlin/app/build.gradle.kts`:
  - Delete the `cutover` val and its two comment lines.
  - Delete `buildConfigField("boolean", "CUTOVER", cutover.toString())`.
  - Set `versionCode = 50`, `versionName = "3.0.0"`.
  - Replace the `buildTypes` block with:

```kotlin
    buildTypes {
        debug {
            // Dev copy next to the real app on the phone: own data, debuggable (run-as works).
            applicationIdSuffix = ".kt"
            signingConfig = signingConfigs.getByName("warden")
        }
        release {
            // The real app since 3.0.0 (Phase 6 cutover): installs over com.workoutwarden.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("warden")
        }
    }
```
Update the signing comment to: `// The key of every release since the RN app (android/app/debug.keystore until 3.0.0). An update signed with any other key fails to install; switching keys means uninstall = losing warden.db.`

In `kotlin/gradle.properties`, change the comment above `android.onlyEnableUnitTestForTheTestedBuildType` to `# Unit tests for release too: BuildSmokeTest guards the applicationId of both build types`.

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, everything green, no `CUTOVER` reference left (`grep -rn CUTOVER kotlin/app` → nothing).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add kotlin/app/build.gradle.kts kotlin/gradle.properties kotlin/app/src/test/java/com/workoutwarden/BuildSmokeTest.kt
/usr/bin/git commit -m "feat(kotlin): 3.0.0 — release is com.workoutwarden, debug stays .kt" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Task 3: Install 3.0.0 over the RN app

**Files:** none in the repo. Helper `compare-dbs.py` goes in the plan workspace.

**Interfaces:**
- Consumes: Task 1 (`.backups/warden-pre-3.0.0.db`, the clips in the worktree), Task 2 (release = `com.workoutwarden` 50/3.0.0).
- Produces: `com.workoutwarden` 3.0.0 on the phone; `.backups/warden-post-3.0.0.db` (Kotlin export right after the install).

- [ ] **Step 1: Write the comparison helper** `.superpowers/sdd/2026-10-03-kotlin-phase6-cutover/compare-dbs.py`:

```python
"""Compare the RN backup with the Kotlin app's first export after the cutover.

User tables: every backup row must be identical in the Kotlin export (RN's columns; Kotlin
may only add columns). Extra rows are allowed only *after* the backup's rows — data that sat
in RN's -wal and missed the backup. Settings: every backup key keeps its value, except
seed_revision, which may only go up. Exit 1 on any other difference.
"""
import sqlite3
import sys

before = sqlite3.connect(f'file:{sys.argv[1]}?mode=ro', uri=True)
after = sqlite3.connect(f'file:{sys.argv[2]}?mode=ro', uri=True)
ok = True
for t in ('weeks', 'sessions', 'session_exercises', 'sets', 'activity_sessions'):
    cols = [r[1] for r in before.execute(f'PRAGMA table_info({t})')]
    q = f'SELECT {", ".join(cols)} FROM {t} ORDER BY id'
    rb, ra = before.execute(q).fetchall(), after.execute(q).fetchall()
    if ra[:len(rb)] != rb:
        ok = False
        diff = next(i for i, (x, y) in enumerate(zip(rb, ra + [None] * len(rb))) if x != y)
        print(f'{t}: DIFFERS at row {diff}: backup {rb[diff]} / kotlin {ra[diff] if diff < len(ra) else None}')
    else:
        extra = len(ra) - len(rb)
        print(f'{t}: {len(rb)} rows identical' + (f', +{extra} newer (from RN -wal)' if extra else ''))
sb = dict(before.execute('SELECT key, value FROM settings').fetchall())
sa = dict(after.execute('SELECT key, value FROM settings').fetchall())
for k, v in sb.items():
    if k == 'seed_revision':
        if int(sa.get(k) or 0) < int(v or 0):
            ok = False
            print(f'settings.{k}: went down {v} -> {sa.get(k)}')
    elif sa.get(k) != v:
        ok = False
        print(f'settings.{k}: {v!r} -> {sa.get(k)!r}')
print('settings:', 'identical' if ok else 'see above', f'({len(sb)} keys)')
sys.exit(0 if ok else 1)
```
Self-check: `python3 .superpowers/sdd/2026-10-03-kotlin-phase6-cutover/compare-dbs.py /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db` → every table `identical`, exit 0.

Then prove it can fail:
- Copy the backup to the scratchpad.
- Run `UPDATE sets SET reps = 999 WHERE id = (SELECT MIN(id) FROM sets)` on the **copy** (python `sqlite3`).
- Compare backup vs copy → `sets: DIFFERS`, exit 1.
- Delete the copy.

- [ ] **Step 2: Clips present.** `ls kotlin/app/src/main/res/raw/ | grep -c '^cel_'` → equals the number of non-comment lines in `kotlin/scripts/celebration-sounds.txt`. If not, run `bash kotlin/scripts/fetch-celebration-sounds.sh`.

- [ ] **Step 3: Build the release**

Run: `kotlin/gradlew -p kotlin :app:assembleRelease`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Verify the APK before it goes near the phone** (Review Focus 2 + 5)

```bash
~/Android/Sdk/build-tools/36.0.0/aapt2 dump badging kotlin/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs kotlin/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs /home/pascal/Code/workout-warden/.backups/rn-2.2.19-app-release.apk
unzip -l kotlin/app/build/outputs/apk/release/app-release.apk res/raw/cel_kira1.mp3 res/raw/cel_doon1.mp3
```
Expected:
- `package: name='com.workoutwarden' versionCode='50' versionName='3.0.0'`.
- Both `Signer #1 certificate SHA-256 digest` lines read `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`.
- Both clips are listed.

Any mismatch: stop.

- [ ] **Step 5: Ask the user for the go** (Global Constraint). Message:
  - The APK is verified.
  - The backup is in `.backups/` and contains the newest entries.
  - The way back is `rn-final` + `rn-2.2.19-app-release.apk` + import.
  - Ask the user to make sure **no timer is running and no session is open** in the RN app, and to answer "go".
  - Wait. Without an explicit go in this moment, nothing is installed.

- [ ] **Step 6: Install over the RN app**

```bash
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden
```
Expected:
- dumpsys shows `versionCode=50` and `versionName=3.0.0`, with **no** `DEBUGGABLE` flag.
- The install itself may print `failed: Performing Streamed Install` even on success; dumpsys is the proof.
- If dumpsys still shows 2.2.19: `adb kill-server`, `adb start-server`, then re-check.
- If it really failed: stop and report (nothing changed on the phone).

- [ ] **Step 7: First start.**
  - `adb -s 34061FDH2005AW shell monkey -p com.workoutwarden -c android.intent.category.LAUNCHER 1`.
  - Screenshot after the splash. Expected: Home with the active plan card (the same plan the RN app showed in Task 1 Step 3) and no startup error screen.

- [ ] **Step 8: Kotlin export right away**, before anyone uses the app:
  - Home → EXPORT → the system "Save" picker opens with `warden-exported.db` in Downloads (or the last folder used).
  - Save. If the name already exists, Android names it `warden-exported (1).db`.
  - Read the newest file name with `adb -s 34061FDH2005AW shell ls -t /sdcard/Download`, then pull it to `/home/pascal/Code/workout-warden/.backups/warden-post-3.0.0.db`.

- [ ] **Step 9: Compare** (Review Focus 1 + 2)

Run: `python3 .superpowers/sdd/2026-10-03-kotlin-phase6-cutover/compare-dbs.py /home/pascal/Code/workout-warden/.backups/warden-pre-3.0.0.db /home/pascal/Code/workout-warden/.backups/warden-post-3.0.0.db`
Expected:
- Exit 0.
- All five tables `identical`, settings `identical`.
- `+N newer (from RN -wal)` is acceptable, but list those rows to the user.

Exit 1: stop, show the output to the user, and decide together. The way back is in the spec ("Way back").

- [ ] **Step 10: Device check, then the user's verdict.** Screenshot-check:
  - Weeks (newest week, sets of one finished session)
  - Activities (newest entries from Task 1 Step 3)
  - Home profile (PROFILE sheet values present)
  - the active plan
  - the SOUND switch state (same as in RN)

Then hand over to the user: "3.0.0 is installed; please check your data and the app". **Task 4 starts only after the user confirms.** Ledger: `Task 3: complete — 3.0.0 on device, compare exit 0 (<summary>), user confirmed`.

---

## Task 4: Delete the RN code and the RN-sync guards

**Files:**
- Delete (RN):
  - `src/`, `__tests__/`, `__mocks__/`, `android/`, `ios/`, `.bundle/`, `assets/`
  - `index.js`, `package.json`, `package-lock.json`, `patches/`
  - `app.json`, `babel.config.js`, `metro.config.js`, `jest.config.js`, `react-native.config.js`, `tsconfig.json`, `eslint.config.js`, `.prettierrc.js`, `.watchmanconfig`, `.yarnrc.yml`, `Gemfile`
  - `warden.db` (RN-era fixture, unused by Kotlin)
  - `version-update.sh`, `update-android-version.js` (replaced in Task 6)
  - `scripts/import-legacy.ts`, `scripts/schema-v2.sql`, `scripts/celebration-sounds.txt`, `scripts/fetch-celebration-sounds.sh` (the Kotlin copies in `kotlin/scripts/` stay)
- Delete (Kotlin RN-sync, per carry-overs):
  - `kotlin/scripts/gen-seeds.ts`, `kotlin/scripts/export-celebration-golden.ts`
  - `kotlin/app/src/test/java/com/workoutwarden/seeds/RnSeedsInSyncTest.kt`, `.../seeds/SeedParityTest.kt`
  - `kotlin/app/src/test/resources/seeds/rn-seeds.json`
- Modify:
  - `kotlin/app/src/test/java/com/workoutwarden/ui/theme/WardenColorsTest.kt`: drop the `theme.ts` test.
  - `kotlin/app/src/test/java/com/workoutwarden/celebration/CuesTest.kt`: drop the RN-manifest test.
  - Headers of `kotlin/app/src/main/java/com/workoutwarden/seeds/Exercises.kt` and `seeds/plans/*.kt`.
  - Comments in `kotlin/scripts/fetch-celebration-sounds.sh`, `CelebrationGoldenTest.kt`/`GoldenSupport.kt`.

**Interfaces:**
- Consumes: Task 3 confirmed by the user.
- Produces: a repo without RN code. The Kotlin seed files are the source of truth.

- [ ] **Step 1: Delete the RN tree**

```bash
/usr/bin/git rm -r -q src __tests__ __mocks__ android ios .bundle assets patches
/usr/bin/git rm -q index.js package.json package-lock.json app.json babel.config.js metro.config.js jest.config.js react-native.config.js tsconfig.json eslint.config.js .prettierrc.js .watchmanconfig .yarnrc.yml Gemfile warden.db version-update.sh update-android-version.js
/usr/bin/git rm -q scripts/import-legacy.ts scripts/schema-v2.sql scripts/celebration-sounds.txt scripts/fetch-celebration-sounds.sh
/usr/bin/git rm -q kotlin/scripts/gen-seeds.ts kotlin/scripts/export-celebration-golden.ts kotlin/app/src/test/java/com/workoutwarden/seeds/RnSeedsInSyncTest.kt kotlin/app/src/test/java/com/workoutwarden/seeds/SeedParityTest.kt kotlin/app/src/test/resources/seeds/rn-seeds.json
```
Expected: no error. Afterwards `/usr/bin/git ls-files scripts` lists nothing, and `ls` shows `android/`/`ios/`/`src/` only if untracked build leftovers remain. Remove those with `rm -rf android ios src __tests__ __mocks__ .bundle assets patches` (worktree only: build outputs and caches).

- [ ] **Step 2: Drop the RN-sync tests inside kept files.**
  - `WardenColorsTest.kt`: delete the test `` `every theme_ts token exists with the same hex` ``, the `themeTs` val, and the now unused imports `org.junit.Assume.assumeTrue` and `java.io.File`.
  - `CuesTest.kt`: delete the test `` `the Kotlin clip manifest equals the RN one while RN exists` `` and the `rnManifestFile` val; remove `assumeTrue` from the imports if unused.

- [ ] **Step 3: Rewrite the generated-seed headers.** In `Exercises.kt` and in each `seeds/plans/*.kt`, replace the two-line header that starts `// GENERATED from src/seeds/` with:

```kotlin
// Seed data — the source of truth since the 3.0.0 cutover (until then generated from the RN
// seeds). Changing a shipped plan's prescriptions or days: bump SEED_REVISION (seeds/Seeds.kt).
```
In `kotlin/scripts/fetch-celebration-sounds.sh`, delete the two comment lines starting `# Until the Phase 6 cutover the RN app keeps its own copy`. In `CelebrationGoldenTest.kt`/`GoldenSupport.kt`, replace any sentence naming `export-celebration-golden.ts` with `golden.json is the frozen 1:1 oracle of the RN art (exporter deleted with the RN code at the 3.0.0 cutover).`
In `ui/home/Quotes.kt` line 1 write `// Copied from the RN app's quotes.ts (Phase 3a, tag rn-final). Edit here.`; in `ui/theme/WardenColors.kt` change `ported 1:1 from src/common/theme.ts` to `ported 1:1 from the RN app's theme.ts (tag rn-final)`.

- [ ] **Step 4: Verify nothing still points into the RN tree**

Run: `/usr/bin/git grep -n -E 'src/seeds|src/common|src/celebration|gen-seeds|export-celebration-golden|rn-seeds|RnSeedsInSync|SeedParity|\.\./\.\./' -- kotlin`
Expected: no output.

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, 0 failures, 0 skipped (the compat fixture is present in the worktree since Task 1).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add -A kotlin
/usr/bin/git commit -m "chore: remove the React Native app (replaced by the Kotlin app in 3.0.0)" -m "The last RN state is tagged rn-final. Kotlin seed files are now the source of truth; the RN-sync guards (gen-seeds, SeedParityTest, RnSeedsInSyncTest, theme.ts and manifest equality) go with it." -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Task 5: Move the Kotlin project to the repo root

**Files:**
- Move: `kotlin/{app,art,gradle,licenses,scripts,build.gradle.kts,settings.gradle.kts,gradle.properties,gradlew}` → root; untracked `kotlin/{local.properties,.gradle,.kotlin}` along.
- Modify:
  - `.gitignore`
  - `scripts/*.py` usage strings and `OUT` path
  - `scripts/test_*.py` docstrings
  - generated drawable headers in `app/src/main/res/drawable/*.xml`
  - comments in `app/src/main/java/**` that name `kotlin/…` paths

**Interfaces:**
- Consumes: Task 4 (root `scripts/` is empty, so no collisions).
- Produces: `./gradlew` at the root; module dir `app/`; scripts in `scripts/`.

- [ ] **Step 1: Write the failing check** — the root build does not exist yet.

Run: `./gradlew --version`
Expected: FAIL — `No such file or directory`.

- [ ] **Step 2: Move**

```bash
/usr/bin/git mv kotlin/app app
/usr/bin/git mv kotlin/art art
/usr/bin/git mv kotlin/gradle gradle
/usr/bin/git mv kotlin/licenses licenses
/usr/bin/git mv kotlin/scripts scripts
/usr/bin/git mv kotlin/build.gradle.kts build.gradle.kts
/usr/bin/git mv kotlin/settings.gradle.kts settings.gradle.kts
/usr/bin/git mv kotlin/gradle.properties gradle.properties
/usr/bin/git mv kotlin/gradlew gradlew
```
Then move the untracked leftovers: `mv kotlin/local.properties local.properties`. Delete the caches instead of moving them: `rm -rf kotlin/.gradle kotlin/.kotlin`. Delete the Python cache `rm -rf scripts/__pycache__`. Finally `rmdir kotlin`.
Expected: `rmdir` succeeds (empty). If it fails, list what is left and move it deliberately; never `rm -rf kotlin` blindly.

- [ ] **Step 3: Fix paths.** Write `.superpowers/sdd/2026-10-03-kotlin-phase6-cutover/fix_paths.py`:

```python
"""Rewrite kotlin/-prefixed paths after the move to the repo root (code, scripts, resources)."""
import re
import subprocess
from pathlib import Path

ROOT = Path('/home/pascal/Code/workout-warden/.claude/worktrees/kotlin-phase6')
files = subprocess.run(['/usr/bin/git', 'ls-files', 'app', 'scripts', 'art', 'gradle.properties', 'build.gradle.kts', 'settings.gradle.kts'],
                       cwd=ROOT, capture_output=True, text=True, check=True).stdout.split()
RULES = [
    (re.compile(r'kotlin/gradlew -p kotlin'), './gradlew'),
    (re.compile(r'\bkotlin/(app|scripts|art|licenses|gradle)/'), r'\1/'),
]
changed = 0
for f in files:
    p = ROOT / f
    if p.suffix not in {'.kt', '.kts', '.py', '.sh', '.xml', '.txt', '.properties', '.md'}:
        continue
    s = p.read_text(encoding='utf-8')
    t = s
    for rx, rep in RULES:
        t = rx.sub(rep, t)
    if t != s:
        p.write_text(t, encoding='utf-8')
        changed += 1
        print('fixed', f)
print('files changed:', changed)
```
Run it. Then fix `scripts/fetch-icons.py` line `OUT = Path('kotlin/app/src/main/res/drawable')`; the rule above already turned it into `Path('app/src/main/res/drawable')`. Check it with `grep -n "OUT = " scripts/fetch-icons.py`.

- [ ] **Step 4: `.gitignore`.**
  - Replace the two clip lines (`android/app/src/main/res/raw/cel_*`, `kotlin/app/src/main/res/raw/cel_*`) with `app/src/main/res/raw/cel_*`.
  - Replace `kotlin/app/src/test/resources/compat/` with `app/src/test/resources/compat/`.
  - Replace the comment `# Kotlin 2.x compiler caches (kotlin/ Gradle project)` with `# Kotlin 2.x compiler caches`.
  - Delete the RN-only blocks: `# Xcode` (through `**/.xcode.env.local`), `# node.js`, `# fastlane`, `# Bundle artifact`, `# Ruby / CocoaPods`, `# Temporary files created by Metro`, `# testing`, `# Yarn`.
  - Keep `build/`, `# Android/IntelliJ` (with `*.keystore` / `!debug.keystore`), `.DS_Store`, and everything from `# Claude Code / CodeGraph` down.

- [ ] **Step 5: Verify the ignore rules** (Review Focus 4)

```bash
/usr/bin/git check-ignore -v app/src/main/res/raw/cel_kira1.mp3
/usr/bin/git check-ignore -v app/src/test/resources/compat/warden-device.db
/usr/bin/git status --short --ignored app/src/main/res/raw
```
Expected:
- The first two print a matching `.gitignore` rule.
- The status shows the clips only as `!!` (ignored).
- `git status --short` lists no `cel_` file and no `warden-device.db`.

- [ ] **Step 6: Verify that no `kotlin/` path is left outside docs**

Run: `/usr/bin/git grep -n -E '\bkotlin/(app|scripts|art|gradle|licenses)\b|gradlew -p kotlin' -- . ':!docs' ':!CLAUDE.md'`
Expected: no output. (Package names like `org.jetbrains.kotlin` do not match; CLAUDE.md is rewritten in Task 7 and checked there.)

- [ ] **Step 7: Run everything from the root**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
python3 -m unittest discover -s scripts -p 'test_*.py'
```
Expected: BUILD SUCCESSFUL with the same test count as Task 4 Step 4 and 0 skipped; Python `OK`.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add -A
/usr/bin/git status --short
/usr/bin/git commit -m "chore: move the Kotlin project to the repo root" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
Before committing, check that `status` shows renames and modifications only: no `cel_*`, no `warden-device.db`, no `local.properties`.

---

## Task 6: Version tooling for Gradle

**Files:**
- Create: `scripts/bump-version.py`, `scripts/test_bump_version.py`, `version-update.sh` (new content)

**Interfaces:**
- Produces:
  - `python3 scripts/bump-version.py patch|minor|major` → edits `app/build.gradle.kts` (`versionName` X.Y.Z bumped, `versionCode` + 1) and prints the new name.
  - `bump(text, part) -> (text, name)` for tests.

- [ ] **Step 1: Write the failing test** `scripts/test_bump_version.py`:

```python
"""Run: python3 -m unittest discover -s scripts -p 'test_*.py'"""
import importlib.util
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('bump_version', HERE / 'bump-version.py')
bv = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bv)

GRADLE = '''        versionCode = 50
        versionName = "3.0.0"
        minSdk = 24
'''


class BumpVersionTest(unittest.TestCase):
    def test_patch_minor_major_and_version_code(self):
        for part, name in (('patch', '3.0.1'), ('minor', '3.1.0'), ('major', '4.0.0')):
            text, got = bv.bump(GRADLE, part)
            self.assertEqual(name, got)
            self.assertIn(f'versionName = "{name}"', text)
            self.assertIn('versionCode = 51', text)
            self.assertIn('minSdk = 24', text)

    def test_refuses_unknown_part_and_non_semver_names(self):
        with self.assertRaises(ValueError):
            bv.bump(GRADLE, 'dev')
        with self.assertRaises(ValueError):
            bv.bump(GRADLE.replace('"3.0.0"', '"3.0.0-dev.10"'), 'patch')

    def test_the_real_build_file_parses(self):
        _, name = bv.bump(bv.GRADLE.read_text(encoding='utf-8'), 'patch')
        self.assertRegex(name, r'^\d+\.\d+\.\d+$')


if __name__ == '__main__':
    unittest.main()
```

- [ ] **Step 2: Run to verify it fails**

Run: `python3 -m unittest discover -s scripts -p 'test_bump*.py'`
Expected: ERROR — `FileNotFoundError` … `bump-version.py`.

- [ ] **Step 3: Implement** `scripts/bump-version.py`:

```python
#!/usr/bin/env python3
"""Bump the app version in app/build.gradle.kts: versionName X.Y.Z by patch|minor|major,
versionCode + 1. Prints the new versionName.

Usage: python3 scripts/bump-version.py patch|minor|major
Bump before every install to the phone: versionName in `dumpsys package` is the proof of
which build is on the device. versionCode only ever goes up (a downgrade = uninstall =
losing warden.db).
"""
import re
import sys
from pathlib import Path

GRADLE = Path(__file__).resolve().parent.parent / 'app/build.gradle.kts'
NAME = re.compile(r'versionName = "([^"]*)"')
CODE = re.compile(r'versionCode = (\d+)')


def bump(text: str, part: str) -> tuple[str, str]:
    name, code = NAME.search(text), CODE.search(text)
    if not name or not code:
        raise ValueError('versionName / versionCode not found')
    m = re.fullmatch(r'(\d+)\.(\d+)\.(\d+)', name.group(1))
    if not m:
        raise ValueError(f'versionName {name.group(1)!r} is not X.Y.Z')
    major, minor, patch = map(int, m.groups())
    if part == 'major':
        major, minor, patch = major + 1, 0, 0
    elif part == 'minor':
        minor, patch = minor + 1, 0
    elif part == 'patch':
        patch += 1
    else:
        raise ValueError(f'unknown part {part!r} (patch|minor|major)')
    new = f'{major}.{minor}.{patch}'
    text = NAME.sub(f'versionName = "{new}"', text, count=1)
    text = CODE.sub(f'versionCode = {int(code.group(1)) + 1}', text, count=1)
    return text, new


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    try:
        updated, version = bump(GRADLE.read_text(encoding='utf-8'), sys.argv[1])
    except ValueError as e:
        sys.exit(str(e))
    GRADLE.write_text(updated, encoding='utf-8')
    print(version)
```

- [ ] **Step 4: Run to verify it passes**

Run: `python3 -m unittest discover -s scripts -p 'test_*.py'`
Expected: OK (all script tests).

- [ ] **Step 5: `version-update.sh`** (root, executable, the user's release flow on Gradle):

```bash
#!/bin/bash
# Release flow: bump the version, fetch the celebration clips, build the release APK,
# commit the version and push. Usage: ./version-update.sh patch|minor|major
set -euo pipefail
cd "$(dirname "$0")"

if [ $# -ne 1 ]; then
  echo -e "\033[1;31m❌ Usage: ./version-update.sh [patch|minor|major]\033[0m"
  exit 1
fi

VERSION=$(python3 scripts/bump-version.py "$1")
echo -e "\033[1;34mℹ️  Version $VERSION\033[0m"

bash scripts/fetch-celebration-sounds.sh
./gradlew :app:testReleaseUnitTest :app:assembleRelease

git add app/build.gradle.kts
git commit -m "chore: release $VERSION"
git push

echo -e "\033[1;32m✅ $VERSION built: app/build/outputs/apk/release/app-release.apk\033[0m"
```
`chmod +x version-update.sh`. Check: `bash -n version-update.sh` → no output. Do **not** run it (it commits and pushes).

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add scripts/bump-version.py scripts/test_bump_version.py version-update.sh
/usr/bin/git commit -m "feat: Gradle-based version tooling (bump-version.py, version-update.sh)" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

## Task 7: Docs, carry-overs, lint

**Files:**
- Rewrite: `CLAUDE.md`, `README.md`
- Modify: `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` (carry-overs)
- Outside the repo (memory): `device-db-inspection.md`, `feedback_version_bump.md`, delete `seed-file-lint-style.md`, update `MEMORY.md`

**Interfaces:**
- Consumes: the final layout (Tasks 4–6).

- [ ] **Step 1: Check that the symbols named in the new CLAUDE.md exist**

Run: `/usr/bin/git grep -n -E 'fun (initDB|seedDB|createWeek|finishSession|fetchTodayKcal|fetchKcalTotals|saveProfile|activityColor|trainedAtLocalDay|dayPaintBands|startShowCues|scheduleShow)\b|const val (SEED_REVISION|SFX_GLYPHS|STRENGTH_MET|DB_NAME)\b|class (WardenDb|AppContainer|TimerController|TimerEngine|TimerService|Celebrations|LifoDispatcher|DeviceCompatTest)\b' -- app`
Expected: one hit per name. If a name is missing, find its real name and use that in Step 2 (ledger a ruling).

- [ ] **Step 2: Write `CLAUDE.md`** (replaces the whole file):

````markdown
# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Native Android app (Kotlin, Jetpack Compose) for tracking strength + surf-conditioning workouts and free activities (surf, altinha, run, climb). Package `com.workoutwarden`. All data lives in one local SQLite file, `warden.db`. Since 3.0.0 (2026-10-03) it replaces the former React Native app: same package, same signing key, same database file, so the cutover was an in-place update. The RN code is gone; its last state is the local tag `rn-final`. Design history: `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` and the phase plans in `docs/superpowers/plans/2026-10-03-kotlin-phase*`.

**The app must work fully offline.** The only network call is the decorative dog image in `ui/home/VibeCard.kt` (5 s timeout, never on the startup path, never passed down from above). `AppContainer.initialize()` (= `initDB`) is the only thing that may hold the splash.

## Commands

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug   # full check
./gradlew :app:compileDebugKotlin                     # fast compile check
python3 -m unittest discover -s scripts -p 'test_*.py' # script tests
bash scripts/fetch-celebration-sounds.sh              # BEFORE a release build: clips into res/raw (never committed)
python3 scripts/bump-version.py patch|minor|major     # versionName X.Y.Z + versionCode+1 in app/build.gradle.kts
./version-update.sh patch|minor|major                 # user's release flow: bump → clips → assembleRelease → commit → push (don't run unasked)
```

- AGP 9 compiles Kotlin itself — never add the `org.jetbrains.kotlin.android` plugin or `kotlinOptions {}`. `compileSdk 37`, `targetSdk 36`, JDK 17.
- Robolectric tests use `sdk=35` (`app/src/test/resources/robolectric.properties`); SDK 36 needs Java 21.

## Builds, signing, installing

- **release = `com.workoutwarden`** (the real app). **debug = `com.workoutwarden.kt`**, a debuggable dev copy next to it with its own data (`run-as com.workoutwarden.kt` works). `BuildSmokeTest` pins both for both variants.
- Signing: `app/debug.keystore` (cert SHA-256 `fac61745…91033b9c`) — the key of every release since the RN days. Never change it: an update with another key fails, switching keys = uninstall = losing `warden.db`.
- `versionCode` only goes up (a downgrade needs an uninstall). Bump before **every** install to the phone (`bump-version.py`) — `versionName` in `dumpsys` is the proof of what is installed.
- Sideload to the Pixel 7: `adb -s 34061FDH2005AW install -r app/build/outputs/apk/release/app-release.apk`. It reliably prints `failed: Performing Streamed Install` even on success; verify with `adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden | grep -E "versionName|lastUpdateTime"`. If it still shows the previous version, the USB connection dropped: `adb kill-server && adb start-server`, re-check (same fix when `adb devices` lists nothing).
- The release build is not debuggable — read its DB via the in-app EXPORT (SAF "Save" dialog → Downloads), then `adb pull`.

## Architecture

- **Data** (`data/`): SQL as top-level functions taking `db` first. `WardenDb` opens `databases/warden.db` with **WAL disabled** (the file is always complete for backup/import). `initDB` = schema + seeds in **one transaction**, run single-flight on IO by `AppContainer.initialize()`. Reads bind args as text, writes use typed binding. App code reaches the DB only via `container.withDb { db -> … }` (read side of a file lock); init/import/export take the write side.
- **Schema** (`data/Schema.kt`, `CREATE TABLE IF NOT EXISTS`, foreign keys on): template side `plans`, `session_templates`, `plan_days`, `exercises`, `session_template_exercises` (from seeds); user side `weeks` → `sessions` → `session_exercises` (a *copy* of the prescription taken by `createWeek`) → `sets`; `settings` (key/value: `active_plan_id`, `seed_revision`, `profile_*`, `sound_enabled`); `activities` + `activity_sessions` (plan-independent log, `performed_at` = local `YYYY-MM-DD` string). New columns: idempotent `ALTER TABLE … ADD COLUMN` in `seedDB`.
- **Seeds** (`seeds/`) are the source of truth: `Exercises.kt`, `plans/*.kt`, `Activities.kt`, `Seeds.kt` (`SEED_REVISION`), checked by `SeedValidator` at every start before anything is written. Templates are **write-once per slug** — a device that seeded a plan never sees edits to it unless `SEED_REVISION` goes up. **Bump it whenever you change exercise selection, sets, reps, order, circuits, hints or a plan's days**; not needed for exercise name/video/description (upserted every start). User data is safe: weeks hang off the `session_exercises` copy.
- **Activity ids are not dense** (every `ON CONFLICT` upsert burns an AUTOINCREMENT value; `run`/`climb` are 181/182 on the Pixel). Key colours, MET, characters on the slug, never on the id.
- **Domain** (`domain/`, JUnit-only): `Palette` (`activityColor(slug)`, plan colours), `HeatmapMath`, `ActivityStats`, `Calories` (BMR-corrected MET; `STRENGTH_MET`), `NumberInput` (comma decimals, invalid text never written). Dates are `LocalDate`; `trainedAtLocalDay(…, zone)` converts the UTC `trained_at` to the device zone (the user is at UTC+7).
- **UI pattern:** `ui/<screen>/<Screen>Models.kt` holds every decision as pure JUnit-tested functions; `<Screen>ViewModel` (Robolectric-tested on a real DB, test dispatcher, fixed `Clock`) loads and acts; composables only render. Icons are generated vector drawables (`python3 scripts/fetch-icons.py`); icon/splash bitmaps come from `python3 scripts/make-icons.py` (`art/splash-master.png`) — never edit those PNGs by hand.
- **Sessions:** a session page writes through one `Mutex` per `SessionViewModel` — keystrokes and MARK COMPLETE commit in order, Finish Day waits for them, writes run `NonCancellable`. Keep new writes on that path; `LifoDispatcher` (test root) proves ordering races. The Sessions tab always resolves newest week + first open day; any week's day has its own route `session/{weekId}/{dayIndex}`.
- **Backup:** raw SQLite file via SAF. Import copies to `warden.db.import-tmp`, validates (tables + `PRAGMA quick_check`), runs `initDB` on the copy, then swaps by rename (old file kept as `.import-bak` until the swap succeeded) — a wrong or damaged file never touches the live DB.
- **Timer** (`timer/`): `TimerController` is the only state (wall-clock `StateFlow`); service, exact expiry alarm and alarm sound/vibration are derived from it via `TimerEngine` diffs. Never call the alarm/service directly from UI or controller code. The expiry alarm carries the whole timer, so a killed process restores it. `stopService()` is deliberately a no-op (the service stops itself on IDLE; an explicit stop racing `startForegroundService()` crashes).
- **Celebrations** (`celebration/`): characters are plain data (`characters/*.kt`, `Layer`/`Shape`), drawn by `render/` on a `DrawScope`. Taro/Mochi on a newly finished day, Nami (`surf`), Capi (`altinha`), Hayate (`run`), Yama (`climb`) on a newly created activity, the week finale when a week completes; an activity without its own character gets Taro/Mochi on its colour. `golden.json` is the frozen oracle for the RN-era art (Taro, Mochi, Nami, Capi, finale); crew 2 is pinned by `CrewTwoRenderTest` pixels. Rules: one big effect per phase 2, one easing curve per motion axis, everything one-shot settles by `DayShow.HOLD` (the finale freezes there). Sound only via cue tables (`Cues.kt`, `startShowCues`/`scheduleShow`); clips `res/raw/cel_*` from `scripts/fetch-celebration-sounds.sh` (licence forbids redistribution, repo is public — never commit; a fresh clone builds and stays silent). The Home sound switch is the only mute (ringer mode ignored). New SFX word with new glyphs → add them to `SFX_GLYPHS`, then `python3 scripts/subset-sfx-font.py <full DelaGothicOne-Regular.ttf>` (`SfxFontTest` fails until then).
- `DeviceCompatTest` runs `initDB` on a real device export at `app/src/test/resources/compat/warden-device.db` (git-ignored, personal data; skipped without it).

## Behavior that comes from bug lessons (keep it)

- Offline startup (see Project). Home loads through one `HomeViewModel.load()` including the self-heal path — no second fan-out.
- Errors while a bottom sheet or dialog is open render *inside* it, never as a root toast behind it.
- Day colours: one colour per source (dominant plan first, activities sorted by id inside the function), **never averaged** — multi-source days are hard-edged diagonal bands (`diagonalBandsBrush`); one source = plain fill. Heatmap bands `fg` from 2 entries; the week strip bands `bg` for the cell and `fg` for the rail, `bands[0].fg` for border/label/mark.
- Week strip: ✓ per *scheduled* weekday whose session is finished with `trained_at` in the current ISO week; the progress bar counts scheduled days only; activities only widen the unscheduled branch. Streak and 30-day count run over plan ∪ activity days.
- Heatmap: 16 × 7, `cellSize` subtracts every horizontal chrome element.
- Statistics: only non-null points into the chart; `max_weight` if present, else `max_reps`.
- Collapsing content is removed, and the timer alarm stops via `DisposableEffect` on removal. Vibration patterns start with `0`.
- `performed_at` stays a `YYYY-MM-DD` string parsed with `LocalDate.parse`, never via a UTC timestamp. The activity date field is a ±1-day stepper capped at today.

## Visual language

"Tactical Logbook": dark `ink` surfaces, orange `primary`, green for completion, square corners, 1 px `rule` hairlines, ALL-CAPS labels with wide letter spacing. No soft shadows or rounded pastel cards. Colours only from `WardenColors` and the palette (`Palette.kt`) — no new hex literals in components. `Text()` has no `fontFeatureSettings` parameter — use `style = TabularNums`.
````

- [ ] **Step 3: Write `README.md`** (replaces the RN template):

```markdown
# Workout Warden

Offline Android app for strength + surf-conditioning training plans and a free activity log (surf, altinha, run, climb), with a calorie estimate and manga-sticker celebrations. Kotlin + Jetpack Compose, local SQLite.

## Build

    ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
    bash scripts/fetch-celebration-sounds.sh   # optional: celebration clips (not redistributable, not in the repo)
    ./gradlew :app:assembleRelease

Requires JDK 17 and the Android SDK (compileSdk 37). Version 3.0.0 replaced the earlier React Native app (tag `rn-final`).

## Licences

Code: see `LICENSE`. Dela Gothic One (SFX font subset): SIL OFL, `licenses/OFL-DelaGothicOne.txt`. Material icons: Apache-2.0.
```

- [ ] **Step 4: Spec carry-overs.** In the spec's "Carry-overs" list:
  - Replace the line `- **Phase 6:** delete \`kotlin/scripts/gen-seeds.ts\`…` and the line `- **Phase 6 (from 5a):** …` with:

```
- **Phase 6:** done (2026-10-03) — 3.0.0 installed over the RN app (row-for-row compare of backup vs first Kotlin export); release = `com.workoutwarden`, debug = `.kt`; RN code deleted (tag `rn-final`), RN-sync guards and exporters deleted (`golden.json` stays as the oracle), `kotlin/` moved to the root, Gradle version tooling (`scripts/bump-version.py`, `version-update.sh`), Kotlin-first CLAUDE.md.
```
  - Change `- **After the cutover (from 5b):** … once the RN-manifest equality test is gone, add them to \`kotlin/scripts/celebration-sounds.txt\`` → `… add them to \`scripts/celebration-sounds.txt\``.

- [ ] **Step 5: Lint (spec: per phase without new errors)**

Run: `./gradlew :app:lintDebug`
Expected:
- BUILD SUCCESSFUL.
- Errors in the report (`app/build/reports/lint-results-debug.txt`) → ruling per error: fix it if it is real, otherwise ledger why it stands. Warnings are not gating.

- [ ] **Step 6: Full verification and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
python3 -m unittest discover -s scripts -p 'test_*.py'
/usr/bin/git grep -n -E '\bkotlin/(app|scripts|art|gradle|licenses)\b|gradlew -p kotlin|npm run|node_modules|yarn' -- . ':!docs'
/usr/bin/git add CLAUDE.md README.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md
/usr/bin/git commit -m "docs: Kotlin-first CLAUDE.md and README; Phase 6 carry-overs done" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

The grep must print nothing (no stale path or RN tooling left anywhere outside the historical docs).

- [ ] **Step 7: Memory (outside the repo, after the merge).** In `/home/pascal/.claude/projects/-home-pascal-Code-workout-warden/memory/`:
  - **`device-db-inspection.md`:** rewrite the body for 3.0.0.
    - The release app is not debuggable. Export goes via Home → EXPORT → SAF "Save" (Downloads) → `adb pull` the newest file from `ls -t /sdcard/Download`.
    - The debug `.kt` app allows `run-as`.
    - Old exports in Downloads mislead (keep that lesson).
  - **`feedback_version_bump.md`:** keep the rule and its why. Replace the "How to apply" tooling with `python3 scripts/bump-version.py patch` before an install, plus `./version-update.sh` (commits + pushes — only when asked).
  - **Delete `seed-file-lint-style.md`** (the RN seed files are gone) and its line in `MEMORY.md`.
  - **`worktree-rtk-git.md`:** unchanged.

---

## Task 8: After the merge — the main checkout's untracked leftovers

Merging moves tracked files only. In the main checkout `/home/pascal/Code/workout-warden`, these remain under the old paths:
- the git-ignored clips (`kotlin/app/src/main/res/raw/cel_*`);
- the compat fixture (`kotlin/app/src/test/resources/compat/warden-device.db`);
- `kotlin/local.properties`, plus Gradle caches and build outputs;
- the RN build leftovers (`node_modules/`, `android/**/build`, `android/.gradle`, `ios/Pods` if present).

**Files:** none tracked.

- [ ] **Step 1: List what is left** (after the merge, main checkout): `/usr/bin/git -C /home/pascal/Code/workout-warden status --short --ignored`. Read the output; every `!!` entry under `kotlin/`, `android/`, `ios/`, `src/`, `node_modules/` gets handled below.

- [ ] **Step 2: Move the files that still matter to their new paths**

```bash
mkdir -p /home/pascal/Code/workout-warden/app/src/test/resources/compat
mv /home/pascal/Code/workout-warden/kotlin/app/src/main/res/raw/cel_* /home/pascal/Code/workout-warden/app/src/main/res/raw/
mv /home/pascal/Code/workout-warden/kotlin/app/src/test/resources/compat/warden-device.db /home/pascal/Code/workout-warden/app/src/test/resources/compat/
mv /home/pascal/Code/workout-warden/kotlin/local.properties /home/pascal/Code/workout-warden/local.properties
```

- [ ] **Step 3: Delete only regenerable leftovers.**
  - Delete: `kotlin/` once it contains nothing but `.gradle`, `.kotlin`, `app/build` and empty dirs (check with `find kotlin -type f -not -path '*/build/*' -not -path '*/.gradle/*' -not -path '*/.kotlin/*'` → empty), `android/`, `ios/` (build outputs only), `node_modules/` (restorable from `rn-final` with `npm ci`).
  - Anything else in Step 1's list (a file that is not build output, cache or dependency) → ask the user; never delete it on your own.

- [ ] **Step 4: Verify the main checkout**

```bash
/usr/bin/git -C /home/pascal/Code/workout-warden status --short
cd /home/pascal/Code/workout-warden && ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
```
Expected:
- `status` is clean.
- BUILD SUCCESSFUL with 0 skipped, so `DeviceCompatTest` found the moved fixture.
- `unzip -l app/build/outputs/apk/debug/app-debug.apk res/raw/cel_kira1.mp3` lists the clip.

---

## Self-Review notes

- **Spec coverage (Cutover section):**
  - step 1 (export + pull) → T1 S3–S4
  - step 2 (release, `com.workoutwarden`, the keystore, versionCode > 40, 3.0.0) → T2 + T3 S3–S4. The `-Pcutover` mechanism is retired by scope decision 1; its purpose, a deliberate cutover, is kept by the explicit-go gate.
  - step 3 (install + dumpsys) → T3 S6
  - step 4 (device check: weeks, sets, activities, profile, active plan, sound switch) → T3 S9–S10
  - step 5 (delete RN, move `kotlin/`, version scripts, CLAUDE.md with the bug-lesson rules) → T4–T7
  - Way back → scope decision 3 + T1 S1
  - Carry-overs (gen-seeds/SeedParity/RnSeedsInSync/rn-seeds.json; golden exporter + manifest equality; own clips path) → T4, T7 S4
  - Per-phase lint → T7 S5
  - Main-checkout leftovers after the merge (clips, fixture, local.properties) → T8
- **Type/name consistency:** `compare-dbs.py`/`newest.py` paths are the same in T1/T3. The `bump(text, part)` signature matches between test and implementation. `GRADLE` is used by `test_the_real_build_file_parses`. The test paths after the move are module-relative and unchanged (`../scripts/celebration-sounds.txt`, `src/main/res/font/...`).
- **Review Focus:** (1) T1 S4 + T3 S9; (2) T3 S4 + S9; (3) T2; (4) T5 S5–S6; (5) T3 S4.
