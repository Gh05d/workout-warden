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

  it('fades the sound out together with the visual fade of every day show', () => {
    for (const k of DAY_KEYS) {
      const fade = CUES[k].find(c => c.fadeOut != null);
      expect(fade).toEqual({
        at: DAY.FADE_START,
        fadeOut: DAY.DURATION - DAY.FADE_START,
      });
    }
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
    fadeOut: jest.fn(),
  });

  it('passes a fade-out duration to the runner', () => {
    const run = runner();
    scheduleCues([{at: 5, fadeOut: 250}], 0, run);
    jest.advanceTimersByTime(5);
    expect(run.fadeOut).toHaveBeenCalledWith(250);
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
      fadeOut: () => order.push('fadeOut'),
    });
    jest.advanceTimersByTime(0);
    expect(order).toEqual(['stopAll', 'sound']);
  });
});
