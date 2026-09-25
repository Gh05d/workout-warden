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
        return {
          characterId: id,
          bg: null,
          word: word(id),
          caption: dayCaption(event.sessionName),
        };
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

export function recapColumns(
  r: WeekRecap,
): Array<{value: string; label: string}> {
  const cols = [
    {value: `${r.sessionsDone}/${r.sessionsTotal}`, label: 'SESSIONS'},
    {
      value: String(r.activityCount),
      label: r.activityCount === 1 ? 'ACTIVITY' : 'ACTIVITIES',
    },
  ];
  if (r.kcal != null)
    cols.push({value: `~${Math.round(r.kcal)}`, label: 'KCAL'});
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
