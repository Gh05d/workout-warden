// src/celebration/timeline.ts
//
// Timing for the celebrations (docs/superpowers/specs/2026-09-25-celebrations-design.md).
// Everything here runs on the UI thread as Reanimated worklets *and* in Jest:
// every function starts with the 'worklet' directive and only touches its
// arguments and the frozen constants below.
//
// Motion rule from the design review: one easing curve per motion axis, never
// a stop at an intermediate keyframe — per-segment easing made the first
// backflip prototype visibly choppy.

export type Ease = readonly [number, number, number, number];

export const LINEAR: Ease = [0, 0, 1, 1];
export const EASE_OUT: Ease = [0.2, 0.8, 0.4, 1];
export const EASE_IN_OUT: Ease = [0.4, 0, 0.45, 1];
/** Ballistic rise: decelerates upwards. */
export const RISE: Ease = [0.25, 0.6, 0.45, 1];
/** Ballistic fall: accelerates downwards. */
export const FALL: Ease = [0.55, 0, 0.75, 0.4];
export const OVERSHOOT: Ease = [0.34, 1.5, 0.64, 1];
export const OVERSHOOT_SOFT: Ease = [0.34, 1.4, 0.64, 1];
export const OVERSHOOT_PANEL: Ease = [0.34, 1.45, 0.64, 1];

/** One eased segment of a keyframe track (times in ms). */
export interface Seg {
  t0: number;
  t1: number;
  from: number;
  to: number;
  ease?: Ease;
}

/** Day / activity celebration timings in ms (fractions of the approved 3.2 s prototype). */
export const DAY = {
  DURATION: 3200,
  /** Switch to phase 2 (38 %). */
  P2: 1216,
  SHAKE_END: 2752,
  FADE_START: 2950,
  /** The pose that stands for the whole celebration: phase 2, every slam
   * settled, every one-shot flight (Capi's yuzu) finished. Reduced motion
   * shows it; the week finale freezes its panels on it. */
  HOLD: 2200,
} as const;

export const WEEK = {
  PANEL_T0: 350,
  PANEL_STEP: 350,
  PANEL_MS: 420,
  DIM_T0: 2150,
  BANNER_T0: 2200,
  BANNER_MS: 500,
  THUD_T0: 2300,
  THUD_MS: 350,
  CONFETTI_T0: 2250,
  STATS_T0: 3000,
  /** Show over: everything settled, stats visible, a tap closes. */
  END: 3500,
  /** Length of the week clock run — loops (tears, confetti) keep going after END. */
  RUN: 600000,
} as const;

function bez(a: number, b: number, s: number): number {
  'worklet';
  const u = 1 - s;
  return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s;
}

function bezSlope(a: number, b: number, s: number): number {
  'worklet';
  const u = 1 - s;
  return 3 * u * u * a + 6 * u * s * (b - a) + 3 * s * s * (1 - b);
}

/** CSS `cubic-bezier(x1, y1, x2, y2)` evaluated at progress p ∈ [0, 1]. */
export function cubicBezier(e: Ease, p: number): number {
  'worklet';
  if (p <= 0) return 0;
  if (p >= 1) return 1;
  let s = p;
  for (let i = 0; i < 8; i++) {
    const dx = bez(e[0], e[2], s) - p;
    if (Math.abs(dx) < 1e-6) break;
    const slope = bezSlope(e[0], e[2], s);
    if (Math.abs(slope) < 1e-6) break;
    s -= dx / slope;
  }
  if (s < 0 || s > 1 || Math.abs(bez(e[0], e[2], s) - p) > 1e-4) {
    let lo = 0;
    let hi = 1;
    for (let i = 0; i < 40; i++) {
      s = (lo + hi) / 2;
      if (bez(e[0], e[2], s) < p) lo = s;
      else hi = s;
    }
  }
  return bez(e[1], e[3], s);
}

/** Value of a piecewise track at t. Before the first segment → its `from`;
 * in gaps and after the end → the previous segment's `to`. t1 <= t0 is a step. */
export function track(segs: readonly Seg[], t: number): number {
  'worklet';
  if (segs.length === 0) return 0;
  if (t < segs[0].t0) return segs[0].from;
  let v = segs[0].from;
  for (let i = 0; i < segs.length; i++) {
    const s = segs[i];
    if (t < s.t0) return v;
    if (t >= s.t1) {
      v = s.to;
      continue;
    }
    const p = (t - s.t0) / (s.t1 - s.t0);
    return s.from + (s.to - s.from) * cubicBezier(s.ease ?? LINEAR, p);
  }
  return v;
}

export function ph1(t: number): number {
  'worklet';
  return t < DAY.P2 ? 1 : 0;
}

export function ph2(t: number): number {
  'worklet';
  return t < DAY.P2 ? 0 : 1;
}

const POP_MS = 450;

/** Character pop-in: 0 → 1 on one overshoot curve. */
export function popScale(t: number): number {
  'worklet';
  return cubicBezier(OVERSHOOT, Math.min(1, Math.max(0, t / POP_MS)));
}

/** Squash & stretch amount riding on the pop (0 at both ends). */
export function popSquash(t: number): number {
  'worklet';
  const p = Math.min(1, Math.max(0, t / POP_MS));
  return 0.12 * Math.sin(Math.PI * p);
}

export function dayFade(t: number): number {
  'worklet';
  if (t < DAY.FADE_START) return 1;
  return Math.max(
    0,
    1 - (t - DAY.FADE_START) / (DAY.DURATION - DAY.FADE_START),
  );
}

/** Text / banner slam: from `fromScale` down to 1 on one overshoot curve. */
export function slam(
  t: number,
  t0: number,
  ms: number,
  fromScale: number,
): {opacity: number; scale: number} {
  'worklet';
  if (t < t0) return {opacity: 0, scale: fromScale};
  const p = Math.min(1, (t - t0) / ms);
  // Exact settled value: 2.8 + (1 - 2.8) is 1.0000000000000002 in floats.
  if (p >= 1) return {opacity: 1, scale: 1};
  return {
    opacity: Math.min(1, p / 0.4),
    scale: fromScale + (1 - fromScale) * cubicBezier(OVERSHOOT, p),
  };
}

/** Week-finale panel slam: from 1.7× and tilted `rotDeg` to 1× and straight. */
export function slamPanel(
  t: number,
  t0: number,
  rotDeg: number,
): {opacity: number; scale: number; rot: number} {
  'worklet';
  if (t < t0) return {opacity: 0, scale: 1.7, rot: rotDeg};
  const p = Math.min(1, (t - t0) / WEEK.PANEL_MS);
  const e = cubicBezier(OVERSHOOT_PANEL, p);
  return {
    opacity: Math.min(1, p / 0.4),
    scale: 1.7 - 0.7 * e,
    rot: rotDeg * (1 - e),
  };
}

/** Manga shake (px): deterministic pseudo-noise, zero outside [t0, t1). */
export function shake(
  t: number,
  clock: number,
  t0: number,
  t1: number,
  amp: number,
): {x: number; y: number} {
  'worklet';
  if (t < t0 || t >= t1) return {x: 0, y: 0};
  return {
    x: amp * Math.sin(clock * 0.19) * Math.cos(clock * 0.071),
    y: amp * 0.75 * Math.sin(clock * 0.23 + 1.3),
  };
}

/** Decaying page shake when the week banner lands. */
export function thud(t: number): {x: number; y: number} {
  'worklet';
  if (t <= WEEK.THUD_T0 || t >= WEEK.THUD_T0 + WEEK.THUD_MS)
    return {x: 0, y: 0};
  const p = (t - WEEK.THUD_T0) / WEEK.THUD_MS;
  const d = 1 - p;
  return {
    x: 6 * d * Math.sin(p * Math.PI * 5),
    y: 4 * d * Math.sin(p * Math.PI * 7),
  };
}

/** 0 → 1 → 0 over `period` ms, smooth (CSS `alternate` look). */
export function pingPong(clock: number, period: number): number {
  'worklet';
  return 0.5 - 0.5 * Math.cos((2 * Math.PI * clock) / period);
}

/** 0 → 1 sawtooth over `period` ms; negative clocks wrap correctly. */
export function saw(clock: number, period: number): number {
  'worklet';
  return (((clock % period) + period) % period) / period;
}

/** Reduced motion pins the pose that stands for the whole celebration. */
export function effectiveT(
  kind: 'day' | 'week',
  reduced: boolean,
  t: number,
): number {
  'worklet';
  if (!reduced) return t;
  return kind === 'day' ? DAY.HOLD : WEEK.END;
}
