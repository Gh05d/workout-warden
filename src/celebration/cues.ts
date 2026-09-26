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
  /** Fade every playing clip out over this many ms, then stop it. */
  fadeOut?: number;
}

export type CueKey = CharacterId | 'week';

const {P2} = DAY;

/** Clips longer than the show fade out with the visual fade instead of being
 * chopped mid-word when the overlay closes (Taro's cry runs ~1.4 s past it). */
const FADE: Cue = {at: DAY.FADE_START, fadeOut: DAY.DURATION - DAY.FADE_START};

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
    FADE,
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
    FADE,
  ],
  nami: [
    {at: 0, sound: 'cel_koto_glissando1'},
    {at: P2, sound: 'cel_mens_yahoo1', vibrate: [0, 30, 40, 40, 30, 60]},
    {at: 1984, sound: 'cel_doon1', vibrate: [0, 120]},
    {at: 2048, sound: 'cel_eye_shine1'},
    {at: 2100, sound: 'cel_line_girl1_wow1'},
    FADE,
  ],
  capi: [
    {at: 0, sound: 'cel_shakuhachi1'},
    // The zen flute cuts off the instant Capi loses it.
    {at: P2 - 6, stopAll: true},
    {at: P2, sound: 'cel_kotsudumi1'},
    {at: P2, sound: 'cel_air_horn1', vibrate: [0, 90, 60, 90, 120, 400]},
    {at: 1500, sound: 'cel_line_girl1_gyaaa1'},
    FADE,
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
  fadeOut(ms: number): void;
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
        if (c.fadeOut != null) run.fadeOut(c.fadeOut);
      }, c.at - fromT),
    );
  return () => ids.forEach(id => clearTimer(id));
}
