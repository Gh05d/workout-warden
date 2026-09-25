import {CHARACTERS, NAMI_CLOSE} from '../src/celebration/characters';
import {flyOff} from '../src/celebration/characters/capi';
import type {CharacterDef} from '../src/celebration/characters/types';
import type {Layer} from '../src/celebration/shapes';
import {DAY} from '../src/celebration/timeline';

const ALL: Array<[string, CharacterDef]> = [
  ...Object.entries(CHARACTERS),
  ['namiClose', NAMI_CLOSE],
];
const SAMPLE_T = [
  0,
  200,
  DAY.P2 - 1,
  DAY.P2,
  1600,
  2016,
  DAY.HOLD,
  DAY.DURATION,
];
const SAMPLE_CLOCK = [0, 777, 123456];

function walk(layers: Layer[], visit: (l: Layer) => void): void {
  for (const l of layers) {
    visit(l);
    if (l.children) walk(l.children, visit);
  }
}

describe.each(ALL)('%s', (_name, def) => {
  const layers = [...def.back, ...def.body, ...def.front];

  it('has only well-formed SVG paths', () => {
    walk(layers, l => {
      for (const s of l.shapes ?? []) {
        expect(s.d).toMatch(/^M/);
        expect(s.d).not.toMatch(/NaN|undefined|Infinity/);
      }
      if (l.clip) expect(l.clip).toMatch(/^M/);
    });
  });

  it('animates to finite numbers at every sample time', () => {
    walk(layers, l => {
      if (!l.anim) return;
      for (const t of SAMPLE_T) {
        for (const c of SAMPLE_CLOCK) {
          for (const v of Object.values(l.anim(t, c))) {
            expect(Number.isFinite(v)).toBe(true);
          }
        }
      }
    });
  });

  it('has its SFX settled by DAY.HOLD (the finale freezes there)', () => {
    expect(def.sfx.t0 + 256).toBeLessThanOrEqual(DAY.HOLD);
  });

  it('has a body to outline', () => {
    expect(def.body.length).toBeGreaterThan(0);
  });
});

describe("Capi's yuzu/ball flight", () => {
  it('stays put before phase 2', () => {
    expect(flyOff(120, 52)(DAY.P2 - 1, 0)).toEqual({});
  });
  it('is gone by DAY.HOLD so the frozen finale panel shows no mid-air yuzu', () => {
    expect(flyOff(120, 52)(DAY.HOLD, 0).opacity).toBe(0);
  });
});
