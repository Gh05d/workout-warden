// src/celebration/sound.ts
//
// Thin JS bridge for the native `CelebrationSound` module
// (android/app/src/main/java/com/workoutwarden/CelebrationSoundModule.kt):
// SoundPool on the media stream, clips resolved by name (fetched by scripts/fetch-celebration-sounds.sh,
// never committed — a missing clip is silence). iOS / Jest: no-op.

import {NativeModules, Platform, Vibration} from 'react-native';

import type {CueRunner} from './cues';

interface CelebrationSoundBridge {
  preload(names: string[]): void;
  play(name: string): void;
  stopAll(): void;
  fadeOutAll(ms: number): void;
}

const noop: CelebrationSoundBridge = {
  preload() {},
  play() {},
  stopAll() {},
  fadeOutAll() {},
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

/** settings key of the in-app sound switch on Home ('1' / '0'). */
export const SOUND_SETTING_KEY = 'sound_enabled';

/** The switch defaults to on: nothing stored yet means sound. */
export function soundEnabledFromSetting(value: string | null): boolean {
  return value !== '0';
}

// The only mute: the user keeps the phone on vibrate permanently, so the
// ringer mode deliberately does NOT silence celebrations.
let enabled = true;

export function setSoundEnabled(on: boolean): void {
  enabled = on;
  if (!on) bridge.stopAll();
}

export function preloadCelebrationSounds(names: readonly string[]): void {
  bridge.preload([...names]);
}

export function playSound(name: string): void {
  if (enabled) bridge.play(name);
}

export function stopAllSounds(): void {
  bridge.stopAll();
}

export const CUE_RUNNER: CueRunner = {
  sound: playSound,
  vibrate: pattern => Vibration.vibrate([...pattern]),
  stopAll: stopAllSounds,
  fadeOut: ms => bridge.fadeOutAll(ms),
};
