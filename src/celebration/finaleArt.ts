// src/celebration/finaleArt.ts — static + timed layers of the week finale,
// ported from docs/superpowers/specs/2026-09-25-celebrations/week-finale-prototype.html.
// Page space is 300×640 (scaled to the screen by WeekFinale).

import {INK, WHITE, polygon, rect, type Layer} from './shapes';
import {EASE_OUT, WEEK, track, type Seg} from './timeline';

export const PAGE_W = 300;
export const PAGE_H = 640;
export const BANNER_BAR = rect(-60, 262, 420, 104);
export const BANNER_SUB = 'W E E K   C L E A R';

const PAGE = rect(0, 0, PAGE_W, PAGE_H);
const FLASH_IN: Seg[] = [{t0: 0, t1: 500, from: 1, to: 0, ease: EASE_OUT}];
const FLASH2_IN: Seg[] = [
  {t0: WEEK.BANNER_T0, t1: WEEK.BANNER_T0, from: 0, to: 0.95},
  {
    t0: WEEK.BANNER_T0,
    t1: WEEK.BANNER_T0 + 350,
    from: 0.95,
    to: 0,
    ease: EASE_OUT,
  },
];
const DIM_IN: Seg[] = [
  {t0: WEEK.DIM_T0, t1: WEEK.DIM_T0 + 400, from: 0, to: 0.45, ease: EASE_OUT},
];

export const PAGE_BG: Layer = {shapes: [{d: PAGE, fill: INK}]};

export const DIM: Layer = {
  shapes: [{d: PAGE, fill: INK}],
  anim: t => {
    'worklet';
    return {opacity: track(DIM_IN, t)};
  },
};

export const FLASH: Layer = {
  shapes: [{d: PAGE, fill: WHITE}],
  anim: t => {
    'worklet';
    return {opacity: track(FLASH_IN, t)};
  },
};

export const FLASH2: Layer = {
  shapes: [{d: PAGE, fill: WHITE}],
  anim: t => {
    'worklet';
    return {opacity: track(FLASH2_IN, t)};
  },
};

/** Deterministic LCG so the confetti layout is stable across renders. */
function lcg(seed: number): () => number {
  let s = seed % 4294967296;
  return () => {
    // < 2^53 before the modulo, so the arithmetic stays exact.
    s = (s * 1664525 + 1013904223) % 4294967296;
    return s / 4294967296;
  };
}

const CONFETTI_COLORS = [
  '#FF9800',
  '#FFFFFF',
  '#111111',
  '#E53935',
  '#4FC3F7',
  '#FFEB3B',
  '#66BB6A',
];

export const CONFETTI: Layer[] = (() => {
  const r = lcg(7);
  return Array.from({length: 46}, (_, i): Layer => {
    const x = r() * PAGE_W;
    const dur = 1800 + r() * 1600;
    const delay = WEEK.CONFETTI_T0 + r() * 1200;
    const dx = r() * 80 - 40;
    const spin = r() * 900 - 450;
    const d =
      i % 3 === 0
        ? polygon([
            [x, -6],
            [x + 6, 5],
            [x - 6, 5],
          ])
        : rect(x - 5, -3, 10, 6);
    return {
      shapes: [
        {
          d,
          fill: CONFETTI_COLORS[i % CONFETTI_COLORS.length],
          stroke: INK,
          sw: 1.5,
        },
      ],
      anim: t => {
        'worklet';
        if (t < delay) return {opacity: 0};
        const p = ((t - delay) % dur) / dur;
        return {tx: dx * p, ty: -40 + 740 * p, rot: spin * p, ox: x, oy: 0};
      },
    };
  });
})();
