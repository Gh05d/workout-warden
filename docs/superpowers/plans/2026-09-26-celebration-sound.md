# Celebration Sound & Haptics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give the celebrations anime voice shouts, Japanese/anime SFX and strong choreographed vibration, timed to the animations, silent unless the ringer is on Normal.

**Architecture:** A pure cue table (`cues.ts`: per character/week a list of `{at, sound?, vibrate?, stopAll?}`) plus a pure, timer-injectable scheduler replaces the ad-hoc `Vibration` timers in `DayCelebration`/`WeekFinale`. Sounds play through a small native `SoundPool` module (`CelebrationSoundModule.kt`) that resolves clips by name at runtime. The clips come from 効果音ラボ and are downloaded by a script, never committed (public repo, licence forbids redistribution).

**Tech Stack:** React Native 0.85 (legacy `ReactPackage` native module, Kotlin), Android `SoundPool`/`AudioManager`, TypeScript, Jest (fake timers).

**Spec:** `docs/superpowers/specs/2026-09-26-celebration-sound-design.md` (builds on `2026-09-25-celebrations-design.md`)

## Global Constraints

- The clips are **never committed**. `.gitignore` excludes `android/app/src/main/res/raw/cel_*`, and `scripts/fetch-celebration-sounds.sh` downloads them from `scripts/celebration-sounds.txt`.
- No compile-time `R.raw.cel_*` references anywhere. Resolve clips by name, and let a missing clip be silent.
- Resource names are `cel_` + the library name with `-` replaced by `_`, matching `^cel_[a-z0-9_]+$`.
- Sound plays only when `AudioManager.ringerMode == RINGER_MODE_NORMAL`, on `USAGE_GAME` (media volume). Vibration always plays. Reduced motion means no sound and one `[0, 80]` buzz.
- Every vibration pattern starts with `0` (the first element is a wait; see the CLAUDE.md Android quirks).
- The timer's `TimerSound` module (alarm stream) is untouched.
- Never use `yarn`; use `npm run …` / `node_modules/.bin/…`. Prettier: `singleQuote`, `bracketSpacing: false`, `bracketSameLine: true`, `arrowParens: 'avoid'`, `trailingComma: 'all'`.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. **Phone in Vibrate or Silent mode** → no sound, vibration still plays. The check lives in native code and is verified on the device (Task 5).
2. **Tap-skip or auto-close mid-show** → no sound keeps playing and no cue fires afterwards. Covered by the `cancel()` test in Task 2 and the unmount `stopAllSounds()` in Task 4.
3. **Fresh clone without clips** → the app builds and runs silently. Covered by the `R.raw.cel_` grep guard in Task 3.
4. **A download returns an HTML page instead of an MP3** (blocked/redirected) → silent clip. Covered by the `file` check in Task 1.
5. **Manifest/cue drift** (typo in a cue name, or a downloaded clip no cue uses) → covered by the manifest tests in Task 2.

---

### Task 1: Clip manifest, fetch script, gitignore

**Files:**
- Create: `scripts/celebration-sounds.txt`, `scripts/fetch-celebration-sounds.sh`
- Modify: `.gitignore`

**Interfaces:**
- Produces: `scripts/celebration-sounds.txt`, one line per clip: `<resource-name> <url>` (lines starting with `#` are comments). Task 2's tests parse it.

- [ ] **Step 1: Create `scripts/celebration-sounds.txt`**

```text
# Celebration clips — 効果音ラボ (https://soundeffect-lab.info/), free incl.
# commercial use, no credit needed. Embedding in an app is allowed, but
# redistributing the files is NOT: never commit them (this repo is public).
# Fetch with scripts/fetch-celebration-sounds.sh. Format: <resource> <url>
cel_kira1 https://soundeffect-lab.info/sound/anime/mp3/kira1.mp3
cel_line_girl1_yattaa1 https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-yattaa1.mp3
cel_drum_japanese1 https://soundeffect-lab.info/sound/anime/mp3/drum-japanese1.mp3
cel_line_girl1_ueeen1 https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-ueeen1.mp3
cel_teardrop1 https://soundeffect-lab.info/sound/anime/mp3/teardrop1.mp3
cel_jean1 https://soundeffect-lab.info/sound/anime/mp3/jean1.mp3
cel_mens_katsu1 https://soundeffect-lab.info/sound/anime/mp3/mens-katsu1.mp3
cel_gong_played1 https://soundeffect-lab.info/sound/anime/mp3/gong-played1.mp3
cel_mens_yeah1 https://soundeffect-lab.info/sound/anime/mp3/mens-yeah1.mp3
cel_koto_glissando1 https://soundeffect-lab.info/sound/anime/mp3/koto-glissando1.mp3
cel_mens_yahoo1 https://soundeffect-lab.info/sound/anime/mp3/mens-yahoo1.mp3
cel_doon1 https://soundeffect-lab.info/sound/anime/mp3/doon1.mp3
cel_eye_shine1 https://soundeffect-lab.info/sound/anime/mp3/eye-shine1.mp3
cel_line_girl1_wow1 https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-wow1.mp3
cel_shakuhachi1 https://soundeffect-lab.info/sound/anime/mp3/shakuhachi1.mp3
cel_kotsudumi1 https://soundeffect-lab.info/sound/anime/mp3/kotsudumi1.mp3
cel_air_horn1 https://soundeffect-lab.info/sound/anime/mp3/air-horn1.mp3
cel_line_girl1_gyaaa1 https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-gyaaa1.mp3
cel_hyoushigi1 https://soundeffect-lab.info/sound/anime/mp3/hyoushigi1.mp3
cel_drum_japanese2 https://soundeffect-lab.info/sound/anime/mp3/drum-japanese2.mp3
cel_gong_played2 https://soundeffect-lab.info/sound/anime/mp3/gong-played2.mp3
cel_people_stadium_cheer1 https://soundeffect-lab.info/sound/voice/mp3/people/people-stadium-cheer1.mp3
cel_line_girl1_banzai1 https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-banzai1.mp3
```

- [ ] **Step 2: Create `scripts/fetch-celebration-sounds.sh`** (and `chmod +x` it)

```bash
#!/usr/bin/env bash
# Downloads the celebration clips (効果音ラボ) into res/raw/. They must NOT be
# committed: the licence allows embedding them in an app but forbids
# redistributing the files, and this repo is public (.gitignore excludes
# res/raw/cel_*). Without them the app still builds — celebrations are silent.
set -euo pipefail
cd "$(dirname "$0")/.."
DEST=android/app/src/main/res/raw
MANIFEST=scripts/celebration-sounds.txt
mkdir -p "$DEST"
fail=0
while read -r name url; do
  [[ -z "${name:-}" || "$name" == \#* ]] && continue
  out="$DEST/$name.mp3"
  [[ -s "$out" ]] && continue
  if curl -fsSL --retry 2 -m 30 -e https://soundeffect-lab.info/ -o "$out.tmp" "$url"; then
    mv "$out.tmp" "$out"
    echo "fetched $name"
  else
    rm -f "$out.tmp"
    echo "FAILED $name ($url)" >&2
    fail=1
  fi
done < "$MANIFEST"
exit $fail
```

- [ ] **Step 3: Ignore the clips**

Append to `.gitignore`:

```text
# Celebration clips (効果音ラボ) — licence forbids redistribution; fetched by
# scripts/fetch-celebration-sounds.sh, never committed.
android/app/src/main/res/raw/cel_*
```

- [ ] **Step 4: Fetch and verify**

Run: `chmod +x scripts/fetch-celebration-sounds.sh && rtk proxy bash scripts/fetch-celebration-sounds.sh`
Expected: 23 `fetched cel_…` lines, exit 0.

Run: `rtk proxy bash -c 'file android/app/src/main/res/raw/cel_*.mp3 | grep -vc "Audio file"'`
Expected: `0`. Every file must be real audio; an HTML error page would play as silence (Review Focus 4).

Run: `git status --short`
Expected: `.gitignore` and the two new scripts only. No `res/raw/cel_*` files may appear.

- [ ] **Step 5: Commit**

```bash
git add .gitignore scripts/celebration-sounds.txt scripts/fetch-celebration-sounds.sh
git commit -m "chore(celebration): clip manifest + fetch script (clips stay out of git)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Cue table + scheduler

**Files:**
- Create: `src/celebration/cues.ts`
- Test: `__tests__/celebrationCues.test.ts`

**Interfaces:**
- Consumes: `CharacterId` from `src/celebration/scenes.ts`; `DAY`, `WEEK` from `src/celebration/timeline.ts`; the manifest from Task 1.
- Produces:
  ```ts
  export interface Cue {at: number; sound?: string; vibrate?: readonly number[]; stopAll?: true}
  export type CueKey = CharacterId | 'week';
  export const CUES: Readonly<Record<CueKey, readonly Cue[]>>;
  export const REDUCED_CUES: readonly Cue[];
  export const ALL_SOUNDS: readonly string[];
  export interface CueRunner {sound(name: string): void; vibrate(pattern: readonly number[]): void; stopAll(): void}
  export function scheduleCues(cues: readonly Cue[], fromT: number, run: CueRunner, setTimer?: SetTimer, clearTimer?: ClearTimer): () => void
  ```
  `scheduleCues` fires each cue with `at >= fromT` after `at - fromT` ms. Within one cue the order is stopAll, then sound, then vibrate. The returned function cancels every pending cue.

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationCues.test.ts`:

```ts
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {
  ALL_SOUNDS,
  CUES,
  REDUCED_CUES,
  scheduleCues,
  type Cue,
} from '../src/celebration/cues';
import {DAY, WEEK} from '../src/celebration/timeline';

const manifest = readFileSync(
  resolve(__dirname, '../scripts/celebration-sounds.txt'),
  'utf8',
)
  .split('\n')
  .map(l => l.trim())
  .filter(l => l.length > 0 && !l.startsWith('#'))
  .map(l => l.split(/\s+/));
const MANIFEST_NAMES = manifest.map(([name]) => name);

const DAY_KEYS = ['taro', 'mochi', 'nami', 'capi'] as const;

describe('cue table', () => {
  it('has cues for every crew member and the week', () => {
    for (const k of [...DAY_KEYS, 'week' as const]) {
      expect(CUES[k].length).toBeGreaterThan(0);
    }
  });

  it('keeps day cues inside the day show and week cues before the end', () => {
    for (const k of DAY_KEYS) {
      for (const c of CUES[k]) {
        expect(c.at).toBeGreaterThanOrEqual(0);
        expect(c.at).toBeLessThan(DAY.DURATION);
      }
    }
    for (const c of CUES.week) {
      expect(c.at).toBeGreaterThanOrEqual(0);
      expect(c.at).toBeLessThan(WEEK.END);
    }
  });

  it('starts every vibration pattern with a zero wait', () => {
    const all: Cue[] = [...Object.values(CUES).flat(), ...REDUCED_CUES];
    for (const c of all) {
      if (!c.vibrate) continue;
      expect(c.vibrate[0]).toBe(0);
      expect(c.vibrate.length).toBeGreaterThanOrEqual(2);
      for (const d of c.vibrate.slice(1)) expect(d).toBeGreaterThan(0);
    }
  });

  it('cuts the zen flute before Capi freaks out', () => {
    const stop = CUES.capi.find(c => c.stopAll);
    const firstPhase2Sound = CUES.capi.find(c => c.sound && c.at >= DAY.P2);
    expect(stop).toBeDefined();
    expect(stop!.at).toBeLessThan(firstPhase2Sound!.at);
  });

  it('plays no sound with reduced motion, just one buzz', () => {
    expect(REDUCED_CUES.some(c => c.sound)).toBe(false);
    expect(REDUCED_CUES.filter(c => c.vibrate)).toHaveLength(1);
  });
});

describe('clip manifest', () => {
  it('uses Android-safe resource names and 効果音ラボ urls', () => {
    for (const [name, url] of manifest) {
      expect(name).toMatch(/^cel_[a-z0-9_]+$/);
      expect(url).toMatch(/^https:\/\/soundeffect-lab\.info\/.+\.mp3$/);
    }
  });

  it('lists every clip a cue references (a typo would be silence)', () => {
    for (const s of ALL_SOUNDS) expect(MANIFEST_NAMES).toContain(s);
  });

  it('downloads nothing that no cue uses', () => {
    for (const name of MANIFEST_NAMES) expect(ALL_SOUNDS).toContain(name);
  });
});

describe('scheduleCues', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  const runner = () => ({
    sound: jest.fn(),
    vibrate: jest.fn(),
    stopAll: jest.fn(),
  });

  it('fires cues relative to fromT and skips earlier ones', () => {
    const run = runner();
    scheduleCues(
      [
        {at: 50, sound: 'early'},
        {at: 100, sound: 'a'},
        {at: 300, vibrate: [0, 10]},
      ],
      60,
      run,
    );
    jest.advanceTimersByTime(39);
    expect(run.sound).not.toHaveBeenCalled();
    jest.advanceTimersByTime(1);
    expect(run.sound).toHaveBeenCalledWith('a');
    jest.advanceTimersByTime(200);
    expect(run.vibrate).toHaveBeenCalledWith([0, 10]);
    jest.advanceTimersByTime(10000);
    expect(run.sound).not.toHaveBeenCalledWith('early');
  });

  it('cancel() stops every pending cue', () => {
    const run = runner();
    const cancel = scheduleCues(
      [
        {at: 10, sound: 'a'},
        {at: 500, sound: 'b', vibrate: [0, 20]},
      ],
      0,
      run,
    );
    jest.advanceTimersByTime(10);
    cancel();
    jest.advanceTimersByTime(10000);
    expect(run.sound).toHaveBeenCalledTimes(1);
    expect(run.vibrate).not.toHaveBeenCalled();
  });

  it('runs stopAll before the sound of the same cue', () => {
    const order: string[] = [];
    scheduleCues([{at: 0, stopAll: true, sound: 'x'}], 0, {
      sound: () => order.push('sound'),
      vibrate: () => order.push('vibrate'),
      stopAll: () => order.push('stopAll'),
    });
    jest.advanceTimersByTime(0);
    expect(order).toEqual(['stopAll', 'sound']);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationCues.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/cues'`.

- [ ] **Step 3: Implement `src/celebration/cues.ts`**

```ts
// src/celebration/cues.ts
//
// Sound + vibration choreography of the celebrations
// (docs/superpowers/specs/2026-09-26-celebration-sound-design.md). Pure data
// and a pure scheduler — no RN imports, so it runs in Jest. Clip names are
// res/raw resources listed in scripts/celebration-sounds.txt (fetched, never
// committed); swapping a clip is a one-line change here + in the manifest.
// Vibration patterns start with 0: the first element is a wait.

import type {CharacterId} from './scenes';
import {DAY} from './timeline';

export interface Cue {
  at: number;
  sound?: string;
  vibrate?: readonly number[];
  stopAll?: true;
}

export type CueKey = CharacterId | 'week';

const P2 = DAY.P2;

export const CUES: Readonly<Record<CueKey, readonly Cue[]>> = {
  taro: [
    {at: 0, sound: 'cel_kira1'},
    {at: P2, sound: 'cel_line_girl1_yattaa1'},
    {
      at: P2,
      sound: 'cel_drum_japanese1',
      vibrate: [0, 60, 50, 60, 50, 60, 50, 60, 50, 60, 50, 250],
    },
    {at: 1700, sound: 'cel_line_girl1_ueeen1'},
    {at: 1900, sound: 'cel_teardrop1'},
  ],
  mochi: [
    {at: 0, sound: 'cel_jean1'},
    {at: P2, sound: 'cel_mens_katsu1'},
    {
      at: P2,
      sound: 'cel_gong_played1',
      vibrate: [0, 70, 90, 140, 300, 70, 90, 140],
    },
    {at: 1900, sound: 'cel_mens_yeah1'},
  ],
  nami: [
    {at: 0, sound: 'cel_koto_glissando1'},
    {at: P2, sound: 'cel_mens_yahoo1', vibrate: [0, 30, 40, 40, 30, 60]},
    {at: 1984, sound: 'cel_doon1', vibrate: [0, 120]},
    {at: 2048, sound: 'cel_eye_shine1'},
    {at: 2100, sound: 'cel_line_girl1_wow1'},
  ],
  capi: [
    {at: 0, sound: 'cel_shakuhachi1'},
    // The zen flute cuts off the instant Capi loses it.
    {at: P2 - 6, stopAll: true},
    {at: P2, sound: 'cel_kotsudumi1'},
    {at: P2, sound: 'cel_air_horn1', vibrate: [0, 90, 60, 90, 120, 400]},
    {at: 1500, sound: 'cel_line_girl1_gyaaa1'},
  ],
  week: [
    {at: 0, sound: 'cel_hyoushigi1'},
    ...[350, 700, 1050, 1400].map(
      (at): Cue => ({at, sound: 'cel_drum_japanese2', vibrate: [0, 50]}),
    ),
    {at: 2200, sound: 'cel_gong_played2'},
    {
      at: 2200,
      sound: 'cel_people_stadium_cheer1',
      vibrate: [0, 40, 60, 80, 60, 120, 60, 400],
    },
    {at: 2350, sound: 'cel_line_girl1_banzai1'},
  ],
};

/** Reduced motion: no sound, one buzz. */
export const REDUCED_CUES: readonly Cue[] = [{at: 0, vibrate: [0, 80]}];

export const ALL_SOUNDS: readonly string[] = [
  ...new Set(
    Object.values(CUES)
      .flat()
      .map(c => c.sound)
      .filter((s): s is string => s != null),
  ),
];

export interface CueRunner {
  sound(name: string): void;
  vibrate(pattern: readonly number[]): void;
  stopAll(): void;
}

type TimerId = ReturnType<typeof setTimeout>;
type SetTimer = (fn: () => void, ms: number) => TimerId;
type ClearTimer = (id: TimerId) => void;

/** Schedules every cue with `at >= fromT` at `at - fromT` ms; returns cancel. */
export function scheduleCues(
  cues: readonly Cue[],
  fromT: number,
  run: CueRunner,
  setTimer: SetTimer = (fn, ms) => setTimeout(fn, ms),
  clearTimer: ClearTimer = id => clearTimeout(id),
): () => void {
  const ids = cues
    .filter(c => c.at >= fromT)
    .map(c =>
      setTimer(() => {
        if (c.stopAll) run.stopAll();
        if (c.sound) run.sound(c.sound);
        if (c.vibrate) run.vibrate(c.vibrate);
      }, c.at - fromT),
    );
  return () => ids.forEach(id => clearTimer(id));
}
```

- [ ] **Step 4: Run tests, lint**

Run: `node_modules/.bin/jest __tests__/celebrationCues.test.ts && node_modules/.bin/eslint --fix src/celebration/cues.ts __tests__/celebrationCues.test.ts`
Expected: PASS (11 tests); eslint clean.

- [ ] **Step 5: Commit**

```bash
git add src/celebration/cues.ts __tests__/celebrationCues.test.ts
git commit -m "feat(celebration): sound + vibration cue tables and scheduler

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Native `CelebrationSound` module + JS bridge

**Files:**
- Create: `android/app/src/main/java/com/workoutwarden/CelebrationSoundModule.kt`, `src/celebration/sound.ts`
- Modify: `android/app/src/main/java/com/workoutwarden/TimerSoundPackage.kt`
- Test: `__tests__/celebrationSound.test.ts`

**Interfaces:**
- Consumes: `CueRunner` type from `cues.ts` (Task 2).
- Produces: `NativeModules.CelebrationSound` with `preload(names: string[])`, `play(name: string)`, `stopAll()`; JS `preloadCelebrationSounds(names: readonly string[]): void`, `playSound(name: string): void`, `stopAllSounds(): void`, `CUE_RUNNER: CueRunner`.

- [ ] **Step 1: Write the failing test**

Create `__tests__/celebrationSound.test.ts`:

```ts
const vibrate = jest.fn();
jest.mock('react-native', () => ({
  NativeModules: {},
  Platform: {OS: 'ios'},
  Vibration: {vibrate: (p: number[]) => vibrate(p)},
}));

import {
  CUE_RUNNER,
  playSound,
  preloadCelebrationSounds,
  stopAllSounds,
} from '../src/celebration/sound';

describe('celebration sound bridge without a native module (iOS / Jest)', () => {
  it('is a silent no-op', () => {
    expect(() => {
      preloadCelebrationSounds(['cel_kira1']);
      playSound('cel_kira1');
      stopAllSounds();
    }).not.toThrow();
  });

  it('still vibrates through the cue runner', () => {
    CUE_RUNNER.vibrate([0, 80]);
    expect(vibrate).toHaveBeenCalledWith([0, 80]);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node_modules/.bin/jest __tests__/celebrationSound.test.ts`
Expected: FAIL: `Cannot find module '../src/celebration/sound'`.

- [ ] **Step 3: Implement `src/celebration/sound.ts`**

```ts
// src/celebration/sound.ts
//
// Thin JS bridge for the native `CelebrationSound` module
// (android/app/src/main/java/com/workoutwarden/CelebrationSoundModule.kt):
// SoundPool on the media stream, silent unless the ringer mode is Normal,
// clips resolved by name (fetched by scripts/fetch-celebration-sounds.sh,
// never committed — a missing clip is silence). iOS / Jest: no-op.

import {NativeModules, Platform, Vibration} from 'react-native';

import type {CueRunner} from './cues';

interface CelebrationSoundBridge {
  preload(names: string[]): void;
  play(name: string): void;
  stopAll(): void;
}

const noop: CelebrationSoundBridge = {
  preload() {},
  play() {},
  stopAll() {},
};

const native = NativeModules.CelebrationSound as
  | CelebrationSoundBridge
  | undefined;

if (native == null && Platform.OS === 'android') {
  console.warn(
    'CelebrationSound: native module not found — celebrations will be silent. ' +
      'Check TimerSoundPackage registration in MainApplication.kt.',
  );
}

const bridge = native ?? noop;

export function preloadCelebrationSounds(names: readonly string[]): void {
  bridge.preload([...names]);
}

export function playSound(name: string): void {
  bridge.play(name);
}

export function stopAllSounds(): void {
  bridge.stopAll();
}

export const CUE_RUNNER: CueRunner = {
  sound: playSound,
  vibrate: pattern => Vibration.vibrate([...pattern]),
  stopAll: stopAllSounds,
};
```

- [ ] **Step 4: Run test to verify it passes**

Run: `node_modules/.bin/jest __tests__/celebrationSound.test.ts`
Expected: PASS (2 tests).

- [ ] **Step 5: Create `CelebrationSoundModule.kt`**

```kotlin
package com.workoutwarden

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray

/**
 * Short celebration clips (voices + SFX) via SoundPool on the media stream.
 * Silent unless the ringer mode is Normal. Clips are res/raw/cel_* files
 * fetched by scripts/fetch-celebration-sounds.sh and never committed, so
 * they're resolved by name at runtime — a missing clip is just silence and
 * the app still builds without them.
 */
class CelebrationSoundModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

  // Guarded by `this`: @ReactMethod calls run on the NativeModulesQueue
  // thread, SoundPool's load-complete listener on another one.
  private var pool: SoundPool? = null
  private val soundIds = HashMap<String, Int>()
  private val loaded = HashSet<Int>()
  private val streams = ArrayList<Int>()

  override fun getName(): String = NAME

  @Synchronized
  private fun ensurePool(): SoundPool {
    pool?.let { return it }
    val p = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
        .build()
    p.setOnLoadCompleteListener { _, sampleId, status ->
      synchronized(this) { if (status == 0) loaded.add(sampleId) }
    }
    pool = p
    return p
  }

  // getIdentifier is deliberate: the clips are optional (not in git), so a
  // compile-time R.raw reference would break fresh clones.
  @SuppressLint("DiscouragedApi")
  @ReactMethod
  @Synchronized
  fun preload(names: ReadableArray) {
    val p = ensurePool()
    val ctx = reactApplicationContext
    for (i in 0 until names.size()) {
      val name = names.getString(i) ?: continue
      if (soundIds.containsKey(name)) continue
      val res = ctx.resources.getIdentifier(name, "raw", ctx.packageName)
      if (res == 0) continue
      soundIds[name] = p.load(ctx, res, 1)
    }
  }

  @ReactMethod
  @Synchronized
  fun play(name: String) {
    val audio =
        reactApplicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
    val p = pool ?: return
    val id = soundIds[name] ?: return
    if (id !in loaded) return
    val stream = p.play(id, 1f, 1f, 1, 0, 1f)
    if (stream == 0) return
    streams.add(stream)
    if (streams.size > MAX_TRACKED) streams.removeAt(0)
  }

  @ReactMethod
  @Synchronized
  fun stopAll() {
    val p = pool ?: return
    for (s in streams) p.stop(s)
    streams.clear()
  }

  companion object {
    const val NAME = "CelebrationSound"
    private const val MAX_STREAMS = 6
    private const val MAX_TRACKED = 32
  }
}
```

- [ ] **Step 6: Register it in `TimerSoundPackage.kt`**

Replace

```kotlin
      listOf(TimerSoundModule(reactContext), TimerTickModule(reactContext))
```

with

```kotlin
      listOf(
          TimerSoundModule(reactContext),
          TimerTickModule(reactContext),
          CelebrationSoundModule(reactContext),
      )
```

and extend the comment's module list: `` `NativeModules.TimerSound` / `NativeModules.TimerTick` / `NativeModules.CelebrationSound` ``.

- [ ] **Step 7: Compile check + no-R.raw guard**

Run: `(cd android && ./gradlew :app:compileDebugKotlin) 2>&1 | tail -3`
Expected: `BUILD SUCCESSFUL`.

Run: `rtk proxy grep -rn "R.raw.cel_" android/app/src src`
Expected: no output (Review Focus 3: fresh clones without clips must still build).

- [ ] **Step 8: Commit**

```bash
git add android/app/src/main/java/com/workoutwarden/CelebrationSoundModule.kt android/app/src/main/java/com/workoutwarden/TimerSoundPackage.kt src/celebration/sound.ts __tests__/celebrationSound.test.ts
git commit -m "feat(celebration): native SoundPool module + JS bridge

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Play the cues in the celebrations

**Files:**
- Modify: `src/celebration/DayCelebration.tsx` (the effect around line 55), `src/celebration/WeekFinale.tsx` (the `timers` ref, the vibration effect around line 118, `onTap`), `src/celebration/CelebrationProvider.tsx`

**Interfaces:**
- Consumes: `CUES`, `REDUCED_CUES`, `ALL_SOUNDS`, `scheduleCues` (Task 2); `CUE_RUNNER`, `stopAllSounds`, `preloadCelebrationSounds` (Task 3).

- [ ] **Step 1: `DayCelebration.tsx`**

Add imports:

```tsx
import {CUES, REDUCED_CUES, scheduleCues} from './cues';
import {CUE_RUNNER, stopAllSounds} from './sound';
```

Replace the whole `React.useEffect(() => { if (reduced) { … } … }, [onClose, reduced, t]);` block with:

```tsx
  React.useEffect(() => {
    const cancelCues = scheduleCues(
      reduced ? REDUCED_CUES : CUES[scene.characterId],
      0,
      CUE_RUNNER,
    );
    let closeTimer: ReturnType<typeof setTimeout> | null = null;
    if (reduced) {
      closeTimer = setTimeout(onClose, DAY.DURATION);
    } else {
      t.value = withTiming(
        DAY.DURATION,
        {duration: DAY.DURATION, easing: Easing.linear},
        finished => {
          if (finished) runOnJS(onClose)();
        },
      );
    }
    return () => {
      // Auto-close and tap-skip both unmount us: nothing may keep sounding.
      cancelCues();
      stopAllSounds();
      if (closeTimer) clearTimeout(closeTimer);
      cancelAnimation(t);
    };
  }, [onClose, reduced, scene.characterId, t]);
```

Remove `Vibration` from the `react-native` import if it is now unused.

- [ ] **Step 2: `WeekFinale.tsx`**

Add imports:

```tsx
import {CUES, REDUCED_CUES, scheduleCues} from './cues';
import {CUE_RUNNER, stopAllSounds} from './sound';
```

Replace `const timers = React.useRef<ReturnType<typeof setTimeout>[]>([]);` with:

```tsx
  const cancelCues = React.useRef<() => void>(() => {});
```

Replace the effect that starts with `if (reduced) return;` and the `hits` vibration timers with:

```tsx
  React.useEffect(() => {
    if (!reduced) run(0);
    cancelCues.current = scheduleCues(
      reduced ? REDUCED_CUES : CUES.week,
      0,
      CUE_RUNNER,
    );
    return () => {
      cancelCues.current();
      stopAllSounds();
      cancelAnimation(t);
    };
  }, [reduced, run, t]);
```

In `onTap`, replace `timers.current.forEach(clearTimeout);` with `cancelCues.current();` (already-playing sounds keep going; skipped cues never fire). Remove `Vibration` from the `react-native` import if it is now unused.

- [ ] **Step 3: Preload in `CelebrationProvider.tsx`**

Add imports:

```tsx
import {ALL_SOUNDS} from './cues';
import {preloadCelebrationSounds} from './sound';
```

Add directly after the `picker` line:

```tsx
  // Decode the clips at app start, long before the first celebration.
  React.useEffect(() => preloadCelebrationSounds(ALL_SOUNDS), []);
```

- [ ] **Step 4: Full suite, lint, type-check**

Run: `node_modules/.bin/jest`
Expected: all suites PASS.

Run: `node_modules/.bin/eslint --fix src/celebration`
Expected: no errors.

Run: `node_modules/.bin/tsc --noEmit 2>&1 | grep 'src/celebration'`
Expected: no output. Prove the grep can fail first: append `const probe: number = 'x';` to `src/celebration/sound.ts`, confirm the line shows up, then delete it with an Edit.

- [ ] **Step 5: Commit**

```bash
git add src/celebration/DayCelebration.tsx src/celebration/WeekFinale.tsx src/celebration/CelebrationProvider.tsx
git commit -m "feat(celebration): play sound + vibration cues in day and week shows

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Docs, release build, device check

**Files:**
- Modify: `CLAUDE.md`, `package.json`, `package-lock.json`, `android/app/build.gradle`

- [ ] **Step 1: Document**

In `CLAUDE.md`:

- Under `## Commands`, after the `yarn build-prod:android` line, add:
  ```bash
  bash scripts/fetch-celebration-sounds.sh   # BEFORE a release build: downloads the celebration clips into res/raw (never committed)
  ```
- Under `### Native modules`, add a bullet after `TimerTick`:
  ```markdown
  - **`CelebrationSound`** (`CelebrationSoundModule.kt`, registered in `TimerSoundPackage.kt`) — SoundPool on the media stream (`USAGE_GAME`) for the celebration clips; `play` is a no-op unless `AudioManager.ringerMode` is Normal. Clips are `res/raw/cel_*` from 効果音ラボ, fetched by `scripts/fetch-celebration-sounds.sh` from `scripts/celebration-sounds.txt` and **never committed** (licence forbids redistribution, the repo is public; `.gitignore` covers them) — hence resolved by name via `getIdentifier`, never `R.raw.cel_*`, so a fresh clone builds and just stays silent. JS side: `src/celebration/sound.ts`; choreography lives in `src/celebration/cues.ts` (cue tables per character + week, `scheduleCues`).
  ```
- In the **Celebrations** bullet under UI conventions, append: `Sound + vibration are cue tables in cues.ts (swap a clip there and in scripts/celebration-sounds.txt — celebrationCues.test.ts keeps both in sync); sound only in ringer mode Normal, reduced motion = one buzz, no sound.`

- [ ] **Step 2: Full checks**

Run: `node_modules/.bin/jest`
Expected: all PASS.

- [ ] **Step 3: Commit docs**

```bash
git add CLAUDE.md
git commit -m "docs: celebration sound conventions in CLAUDE.md

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 4: Fetch clips, bump, build, sideload**

```bash
rtk proxy bash scripts/fetch-celebration-sounds.sh
npm version patch --no-git-tag-version && node update-android-version.js
(cd android && ./gradlew assembleRelease)
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW install -r android/app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/platform-tools/adb -s 34061FDH2005AW shell dumpsys package com.workoutwarden | grep -E "versionName|lastUpdateTime"
```
Expected: `versionName` equals the new `package.json` version. If `dumpsys` shows the old one, run `adb kill-server && adb start-server` and re-check.

- [ ] **Step 5: Commit the version bump**

```bash
git add package.json package-lock.json android/app/build.gradle
git commit -m "chore: bump version for celebration sound

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 6: Device checklist (with the user)**

1. Ringer Normal, media volume up → finish a day: voice + SFX + a clearly felt vibration pattern.
2. Ringer on Vibrate → vibration only, no sound.
3. Tap to skip mid-show → sound stops immediately, nothing fires afterwards.
4. Log surf (Nami: koto → "yahoo" at the jump → "doon" at the landing) and altinha (Capi: shakuhachi cuts off → tsuzumi + air horn).
5. Week finale: a taiko hit per panel, gong + cheer + "banzai" on the banner.
6. The workout timer alarm still rings as before.
7. Reduced motion on → one buzz, no sound.

Note which clips feel wrong. Swaps are one-line changes in `cues.ts` plus `scripts/celebration-sounds.txt`.
