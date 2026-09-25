import {
  DAY,
  LINEAR,
  OVERSHOOT,
  WEEK,
  cubicBezier,
  dayFade,
  effectiveT,
  ph1,
  ph2,
  pingPong,
  popScale,
  saw,
  shake,
  slam,
  slamPanel,
  thud,
  track,
} from '../src/celebration/timeline';

describe('cubicBezier', () => {
  it('pins the endpoints', () => {
    expect(cubicBezier(OVERSHOOT, 0)).toBe(0);
    expect(cubicBezier(OVERSHOOT, 1)).toBe(1);
  });
  it('is the identity for linear', () => {
    expect(cubicBezier(LINEAR, 0.3)).toBeCloseTo(0.3, 4);
  });
  it('is symmetric for CSS ease-in-out', () => {
    expect(cubicBezier([0.42, 0, 0.58, 1], 0.5)).toBeCloseTo(0.5, 3);
  });
  it('overshoots above 1 for the overshoot curve', () => {
    const samples = Array.from({length: 99}, (_, i) =>
      cubicBezier(OVERSHOOT, (i + 1) / 100),
    );
    expect(Math.max(...samples)).toBeGreaterThan(1.05);
  });
});

describe('track', () => {
  const segs = [
    {t0: 100, t1: 200, from: 0, to: 10},
    {t0: 300, t1: 400, from: 10, to: 20},
  ];
  it('holds the first value before the first segment', () => {
    expect(track(segs, 0)).toBe(0);
  });
  it('interpolates inside a segment', () => {
    expect(track(segs, 150)).toBeCloseTo(5);
  });
  it('holds the previous value in gaps', () => {
    expect(track(segs, 250)).toBe(10);
  });
  it('holds the last value after the end', () => {
    expect(track(segs, 999)).toBe(20);
  });
  it('is continuous at segment ends', () => {
    expect(track(segs, 199.999)).toBeCloseTo(10, 2);
  });
  it('treats t1 <= t0 as a step', () => {
    const step = [{t0: 50, t1: 50, from: 0, to: 1}];
    expect(track(step, 49)).toBe(0);
    expect(track(step, 50)).toBe(1);
  });
  it('returns 0 for an empty track', () => {
    expect(track([], 10)).toBe(0);
  });
});

describe('day phases', () => {
  it('switches from phase 1 to phase 2 exactly at P2', () => {
    expect([ph1(DAY.P2 - 1), ph2(DAY.P2 - 1)]).toEqual([1, 0]);
    expect([ph1(DAY.P2), ph2(DAY.P2)]).toEqual([0, 1]);
  });
  it('places HOLD inside phase 2, after the slams settle, before the fade', () => {
    expect(DAY.HOLD).toBeGreaterThan(DAY.P2 + 400);
    expect(DAY.HOLD).toBeLessThan(DAY.FADE_START);
  });
  it('pops in from nothing to full size', () => {
    expect(popScale(0)).toBe(0);
    expect(popScale(450)).toBe(1);
    expect(popScale(5000)).toBe(1);
  });
  it('fades out only at the end', () => {
    expect(dayFade(DAY.FADE_START)).toBe(1);
    expect(dayFade(DAY.DURATION)).toBe(0);
  });
});

describe('slams', () => {
  it('hides a slam before its start and settles it after', () => {
    expect(slam(0, 100, 200, 2.8)).toEqual({opacity: 0, scale: 2.8});
    expect(slam(400, 100, 200, 2.8)).toEqual({opacity: 1, scale: 1});
  });
  it('rotates a panel in from its tilt and settles straight', () => {
    expect(slamPanel(0, 350, -6)).toEqual({opacity: 0, scale: 1.7, rot: -6});
    const settled = slamPanel(350 + WEEK.PANEL_MS, 350, -6);
    expect(settled.opacity).toBe(1);
    expect(settled.scale).toBeCloseTo(1);
    expect(settled.rot).toBeCloseTo(0);
  });
});

describe('loops and shakes', () => {
  it('pingPong goes 0 → 1 → 0 over one period', () => {
    expect(pingPong(0, 1000)).toBeCloseTo(0);
    expect(pingPong(500, 1000)).toBeCloseTo(1);
    expect(pingPong(1000, 1000)).toBeCloseTo(0);
  });
  it('saw wraps into [0, 1) even for negative clocks', () => {
    expect(saw(250, 1000)).toBeCloseTo(0.25);
    expect(saw(-250, 1000)).toBeCloseTo(0.75);
  });
  it('shake is zero outside its window and bounded inside', () => {
    expect(shake(0, 123, 100, 200, 4)).toEqual({x: 0, y: 0});
    for (let c = 0; c < 2000; c += 37) {
      const o = shake(150, c, 100, 200, 4);
      expect(Math.abs(o.x)).toBeLessThanOrEqual(4);
      expect(Math.abs(o.y)).toBeLessThanOrEqual(3);
    }
  });
  it('thud is zero outside its window and starts from rest', () => {
    expect(thud(0)).toEqual({x: 0, y: 0});
    expect(thud(WEEK.THUD_T0)).toEqual({x: 0, y: 0});
    expect(thud(WEEK.THUD_T0 + WEEK.THUD_MS)).toEqual({x: 0, y: 0});
  });
});

describe('effectiveT', () => {
  it('passes show time through without reduced motion', () => {
    expect(effectiveT('day', false, 42)).toBe(42);
  });
  it('pins the representative pose with reduced motion', () => {
    expect(effectiveT('day', true, 0)).toBe(DAY.HOLD);
    expect(effectiveT('week', true, 0)).toBe(WEEK.END);
  });
});
