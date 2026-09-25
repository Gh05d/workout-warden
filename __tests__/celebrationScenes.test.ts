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
    const surf = picker.pick({
      kind: 'activity',
      slug: 'surf',
      activityId: 1,
      name: 'Surfing',
      durationMinutes: 90,
    });
    expect(surf).toMatchObject({
      characterId: 'nami',
      bg: null,
      caption: 'SURFING LOGGED · 90 MIN',
    });
    const altinha = picker.pick({
      kind: 'activity',
      slug: 'altinha',
      activityId: 2,
      name: 'Altinha',
      durationMinutes: null,
    });
    expect(altinha).toMatchObject({
      characterId: 'capi',
      bg: null,
      caption: 'ALTINHA LOGGED',
    });
  });
  it('falls back to Taro/Mochi on the activity colour for unknown slugs', () => {
    const scene = createScenePicker().pick({
      kind: 'activity',
      slug: 'climbing',
      activityId: 3,
      name: 'Climbing',
      durationMinutes: 60,
    });
    expect(['taro', 'mochi']).toContain(scene.characterId);
    expect(scene.bg).toEqual(fallbackBg(3));
  });
  it('never repeats an SFX word back-to-back for the same character', () => {
    const picker = createScenePicker();
    let last: string | null = null;
    for (let i = 0; i < 100; i++) {
      const scene = picker.pick({
        kind: 'activity',
        slug: 'surf',
        activityId: 1,
        name: 'Surfing',
        durationMinutes: null,
      });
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
      expect(
        a.slug in ACTIVITY_CHARACTER || FALLBACK_ACTIVITIES.includes(a.slug),
      ).toBe(true);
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
