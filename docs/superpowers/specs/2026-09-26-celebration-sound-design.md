# Celebration Sound & Haptics — Design

Date: 2026-09-26
Status: approved (design review in chat)
Builds on: `2026-09-25-celebrations-design.md` (same branch `feat/celebrations`)

## Goal

The celebrations look great but are silent, and the existing haptics (one
40 ms tick at the phase-2 moment) are too weak to notice. Add absurd,
Japanese-flavoured sound — anime voice shouts plus Japanese/anime effects
(taiko, gong, tsuzumi, shakuhachi, air horn) — and strong, choreographed
vibration, both timed to the animations. Keep it simple ("nicht übertreiben").

## Decisions (made in design review)

1. **Voices + SFX**, taken from an existing free library — no TTS, no own
   recordings. Voices therefore don't always match the on-screen katakana
   word (Taro's does: ヤッタ + "yattaa").
2. **Mute = in-app switch on Home** (revised 2026-09-26 after the first
   device test: the user keeps the phone on vibrate permanently, and the
   ringer-mode rule made the celebrations always silent). A "SOUND: ON/OFF"
   button in Home's data section, persisted as `settings.sound_enabled`
   ('1'/'0', default on). The ringer mode is ignored. Volume = media volume.
3. **Vibration always plays** (it is the haptic half of the celebration),
   stronger and patterned per character.
4. **Reduced motion** ("Remove animations"): no sound, a single short buzz.
5. Clip choice is by name (the implementer can't listen); the mapping is a
   plain data table so swapping a clip is a one-line change after the
   device check.

## Source & licence

効果音ラボ (soundeffect-lab.info) — free incl. commercial, no credit needed.
Embedding sounds in an app as UI/operation sounds is explicitly allowed;
**redistributing the files is forbidden**, and the repo
`Gh05d/workout-warden` is **public**. Therefore:

- Clips are **never committed**. `scripts/fetch-celebration-sounds.sh`
  downloads them into `android/app/src/main/res/raw/` before a build;
  `.gitignore` excludes `android/app/src/main/res/raw/cel_*`.
- The manifest `scripts/celebration-sounds.txt` lists one clip per line:
  `<resource-name> <url>`. Resource names are `cel_` + the library name with
  `-` → `_` (Android raw names: lowercase, digits, underscores).
- Missing clips (fresh clone, script not run) → the app builds and runs,
  just silently. No compile-time `R.raw.cel_*` references anywhere.

Clips (23):

| resource | url |
|---|---|
| cel_kira1 | https://soundeffect-lab.info/sound/anime/mp3/kira1.mp3 |
| cel_line_girl1_yattaa1 | https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-yattaa1.mp3 |
| cel_drum_japanese1 | https://soundeffect-lab.info/sound/anime/mp3/drum-japanese1.mp3 |
| cel_line_girl1_ueeen1 | https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-ueeen1.mp3 |
| cel_teardrop1 | https://soundeffect-lab.info/sound/anime/mp3/teardrop1.mp3 |
| cel_jean1 | https://soundeffect-lab.info/sound/anime/mp3/jean1.mp3 |
| cel_mens_katsu1 | https://soundeffect-lab.info/sound/anime/mp3/mens-katsu1.mp3 |
| cel_gong_played1 | https://soundeffect-lab.info/sound/anime/mp3/gong-played1.mp3 |
| cel_mens_yeah1 | https://soundeffect-lab.info/sound/anime/mp3/mens-yeah1.mp3 |
| cel_koto_glissando1 | https://soundeffect-lab.info/sound/anime/mp3/koto-glissando1.mp3 |
| cel_mens_yahoo1 | https://soundeffect-lab.info/sound/anime/mp3/mens-yahoo1.mp3 |
| cel_doon1 | https://soundeffect-lab.info/sound/anime/mp3/doon1.mp3 |
| cel_eye_shine1 | https://soundeffect-lab.info/sound/anime/mp3/eye-shine1.mp3 |
| cel_line_girl1_wow1 | https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-wow1.mp3 |
| cel_shakuhachi1 | https://soundeffect-lab.info/sound/anime/mp3/shakuhachi1.mp3 |
| cel_kotsudumi1 | https://soundeffect-lab.info/sound/anime/mp3/kotsudumi1.mp3 |
| cel_air_horn1 | https://soundeffect-lab.info/sound/anime/mp3/air-horn1.mp3 |
| cel_line_girl1_gyaaa1 | https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-gyaaa1.mp3 |
| cel_hyoushigi1 | https://soundeffect-lab.info/sound/anime/mp3/hyoushigi1.mp3 |
| cel_drum_japanese2 | https://soundeffect-lab.info/sound/anime/mp3/drum-japanese2.mp3 |
| cel_gong_played2 | https://soundeffect-lab.info/sound/anime/mp3/gong-played2.mp3 |
| cel_people_stadium_cheer1 | https://soundeffect-lab.info/sound/voice/mp3/people/people-stadium-cheer1.mp3 |
| cel_line_girl1_banzai1 | https://soundeffect-lab.info/sound/voice/mp3/line-girl1/line-girl1-banzai1.mp3 |

## Choreography (cue tables)

A cue is `{at: ms, sound?: resourceName, vibrate?: pattern, stopAll?: true}`.
Times are show time `t` (day: `DAY.P2 = 1216`, landing 1984, inset 2048;
week: panels at 350/700/1050/1400, banner at 2200). Every vibration pattern
starts with `0` (the first element is a *wait*, see CLAUDE.md Android quirks).

| Scene | Cues |
|---|---|
| **Taro** | 0 `kira1` · 1216 `yattaa1` + `drum_japanese1` + vibrate sob `[0,60,50,60,50,60,50,60,50,60,50,250]` · 1700 `ueeen1` · 1900 `teardrop1` |
| **Mochi** | 0 `jean1` · 1216 `mens_katsu1` + `gong_played1` + vibrate heartbeat `[0,70,90,140,300,70,90,140]` · 1900 `mens_yeah1` |
| **Nami** | 0 `koto_glissando1` · 1216 `mens_yahoo1` + vibrate run-up `[0,30,40,40,30,60]` · 1984 `doon1` + vibrate `[0,120]` · 2048 `eye_shine1` · 2100 `line_girl1_wow1` |
| **Capi** | 0 `shakuhachi1` · 1210 stopAll (the zen flute cuts off) · 1216 `kotsudumi1` + `air_horn1` + vibrate `[0,90,60,90,120,400]` · 1500 `line_girl1_gyaaa1` |
| **Week** | 0 `hyoushigi1` · 350/700/1050/1400 `drum_japanese2` + vibrate `[0,50]` each · 2200 `gong_played2` + `people_stadium_cheer1` + vibrate crescendo `[0,40,60,80,60,120,60,400]` · 2350 `line_girl1_banzai1` |

Unknown future activities use the cue table of the character they fall
back to (Taro/Mochi).

## Architecture

- **Native `CelebrationSoundModule.kt`** (registered in the existing
  `TimerSoundPackage`): one `SoundPool` (max 6 streams, `USAGE_GAME`,
  `CONTENT_TYPE_SONIFICATION` → media volume). Methods:
  `preload(names: ReadableArray)` loads each name via
  `resources.getIdentifier(name, "raw", packageName)` (0 → skipped);
  `play(name)` plays a loaded clip at full volume and records the stream
  id (the ringer mode is ignored; the in-app switch gates `playSound` in JS);
  `stopAll()` stops every recorded stream. The timer's `TimerSound`
  (alarm stream) is untouched.
- **`src/celebration/sound.ts`**: thin JS bridge like `timerSound.ts`;
  no-op when `NativeModules.CelebrationSound` is undefined (iOS, Jest).
  `preloadCelebrationSounds()`, `playSound(name)`, `stopAllSounds()`.
- **`src/celebration/cues.ts`** (pure data + pure scheduler):
  `CUES: Record<CharacterId | 'week', Cue[]>`, `REDUCED_CUES`,
  `ALL_SOUNDS` (derived), and
  `scheduleCues(cues, fromT, run: {sound, vibrate, stopAll}, setTimer, clearTimer) → cancel()`
  — schedules every cue with `at >= fromT` at `at - fromT` ms; `cancel()`
  clears all pending timers. Injectable timer functions make it testable.
- **`CelebrationProvider`** calls `preloadCelebrationSounds()` once on mount
  (app start), so clips are decoded long before the first celebration.
- **`DayCelebration`**: replaces its `Vibration` timer with
  `scheduleCues(reduced ? REDUCED_CUES : CUES[scene.characterId], 0, …)`;
  unmount (auto-close or tap-skip) → cancel + `stopAllSounds()`.
- **`WeekFinale`**: replaces its `Vibration` timers with
  `scheduleCues(reduced ? REDUCED_CUES : CUES.week, 0, …)`; tap-jump to the
  end cancels the pending cues (already-playing sounds continue); unmount →
  cancel + `stopAllSounds()`.

## Error handling

- Clip missing or failed to load → `play` silently does nothing.
- Native module missing on Android → a `console.warn` like `timerSound.ts`,
  celebrations continue without sound.
- Sound never blocks or delays the animation; everything is fire-and-forget.

## Testing

Jest:
- `CUES` has an entry for every `CharacterId` and `week`; every `at` lies
  in `[0, DAY.DURATION)` (day) / `[0, WEEK.END)` (week); every vibration
  pattern starts with 0 and has only positive durations afterwards.
- Every sound referenced in `CUES`/`REDUCED_CUES` is listed in
  `scripts/celebration-sounds.txt`, and every manifest name matches
  `^cel_[a-z0-9_]+$` (typo → silence guard).
- `REDUCED_CUES` contains no sound cue.
- `scheduleCues`: fires cues at `at - fromT`, skips cues before `fromT`,
  `cancel()` prevents pending cues from firing.

Device (Pixel 7, after `scripts/fetch-celebration-sounds.sh` + release build):
switch ON → sound + vibration (also in Vibrate mode); switch OFF → vibration only; tap-skip →
no sound lingers; timer alarm still works; reduced motion → one buzz, no
sound.

## Out of scope

- Own recordings / TTS voices, per-word voice matching.
- An in-app sound toggle.
- iOS audio.
