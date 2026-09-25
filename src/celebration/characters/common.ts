// src/celebration/characters/common.ts
//
// Art helpers shared by the crew — ports of the prototype's sparkleEyes,
// star, hatch, drip, flick … helpers. Returns plain data; every anim is a
// worklet capturing only numbers.

import {INK, WHITE, circle, ellipse, fill, line, star4, star5} from '../shapes';
import type {Layer, Shape} from '../shapes';
import {
  DAY,
  pingPong,
  ph1,
  ph2,
  popScale,
  popSquash,
  saw,
  shake,
} from '../timeline';

export const TEAR_BLUE = '#5EC8FF';
export const MOUTH = '#6B1B1B';
export const TONGUE = '#FF7A7A';
const TEAR_POOL = '#7FD3FF';
const STAR_YELLOW = '#FFEB3B';
const HATCH_RED = '#E5533D';

export function phase1(children: Layer[]): Layer {
  return {
    children,
    anim: t => {
      'worklet';
      return {opacity: ph1(t)};
    },
  };
}

export function phase2(children: Layer[]): Layer {
  return {
    children,
    anim: t => {
      'worklet';
      return {opacity: ph2(t)};
    },
  };
}

/** Pop-in with squash & stretch around (ox, oy), then manga shake in phase 2. */
export function popAndShake(children: Layer[], ox = 120, oy = 230): Layer {
  return {
    anim: t => {
      'worklet';
      const s = popScale(t);
      const q = popSquash(t);
      return {sx: s * (1 + q), sy: s * (1 - q), ox, oy};
    },
    children: [
      {
        anim: (t, c) => {
          'worklet';
          const o = shake(t, c, DAY.P2, DAY.SHAKE_END, 4);
          return {tx: o.x, ty: o.y};
        },
        children,
      },
    ],
  };
}

/** Static SVG `translate(tx ty) scale(s)`. */
export function place(
  tx: number,
  ty: number,
  s: number,
  children: Layer[],
): Layer {
  return {
    children,
    anim: () => {
      'worklet';
      return {tx, ty, sx: s, sy: s};
    },
  };
}

/** Big glossy anime eyes with a tear pool and two highlights; they wobble. */
export function sparkleEyes(
  xs: readonly number[],
  y: number,
  rx: number,
  ry: number,
): Layer[] {
  return xs.map(cx => ({
    anim: (_t: number, c: number) => {
      'worklet';
      const p = pingPong(c, 700);
      return {sx: 1 + 0.06 * p, sy: 1 - 0.04 * p, ox: cx, oy: y};
    },
    shapes: [
      fill(ellipse(cx, y, rx, ry), INK),
      fill(ellipse(cx, y + ry * 0.6, rx * 0.7, ry * 0.28), TEAR_POOL, 0.9),
      fill(circle(cx + rx * 0.35, y - ry * 0.42, rx * 0.38), WHITE),
      fill(circle(cx - rx * 0.35, y + ry * 0.33, rx * 0.18), WHITE),
    ],
  }));
}

const twinkle = (x: number, y: number) => (_t: number, c: number) => {
  'worklet';
  const p = pingPong(c, 1400);
  const s = 0.4 + 0.7 * p;
  return {sx: s, sy: s, rot: 25 * p, ox: x, oy: y};
};

/** 4-point sparkle that pulses and turns. */
export function sparkle(
  x: number,
  y: number,
  sc: number,
  color: string,
): Layer {
  return {
    anim: twinkle(x, y),
    shapes: [
      {d: star4(x, y, sc), fill: color, stroke: INK, sw: 2 * sc, join: 'round'},
    ],
  };
}

/** Yellow 5-point star eye that pulses and turns. */
export function starEye(x: number, y: number, sc: number): Layer {
  return {
    anim: twinkle(x, y),
    shapes: [
      {
        d: star5(x, y, sc),
        fill: STAR_YELLOW,
        stroke: INK,
        sw: 3,
        join: 'round',
      },
    ],
  };
}

/** Manga blush: three diagonal strokes under each eye. */
export function hatch(lx: number, rx: number, y: number): Shape {
  const seg = (x: number) => `M${x} ${y}l6 -8`;
  return line(
    [lx, lx + 8, lx + 16, rx, rx + 8, rx + 16].map(seg).join(''),
    HATCH_RED,
    2.5,
  );
}

/** Falling droplet: drops 40px and fades over `period`, offset by `delay`. */
export function drip(shape: Shape, delay: number, period = 500): Layer {
  return {
    shapes: [shape],
    anim: (_t, c) => {
      'worklet';
      const p = saw(c - delay, period);
      return {ty: 40 * p, opacity: 1 - p};
    },
  };
}

/** Flame / splash flicker anchored at (ox, oy). */
export function flick(shapes: Shape[], ox: number, oy: number): Layer {
  return {
    shapes,
    anim: (_t, c) => {
      'worklet';
      const p = pingPong(c, 280);
      return {sx: 1 + 0.04 * p, sy: 1 + 0.09 * p, ox, oy};
    },
  };
}

/** Taro's tear fountains: ink rim, blue stream, marching white highlight. */
export function tearFountains(paths: readonly string[]): Layer {
  return {
    shapes: paths.flatMap(d => [
      line(d, INK, 19),
      line(d, TEAR_BLUE, 12),
      {
        d,
        stroke: WHITE,
        sw: 4,
        cap: 'round' as const,
        dash: {on: 10, off: 14, speed: 48 / 350},
        noOutline: true,
      },
    ]),
  };
}
