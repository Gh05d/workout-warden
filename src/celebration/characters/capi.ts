// src/celebration/characters/capi.ts — Capi the capybara (activity: altinha).
// Ported from capi() (v2, beach) in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 1: zen on the beach, humming (drawn eighth notes — the SFX font subset
// has no ♪), ball bouncing on his knee. Phase 2 big effect: rotating gold
// sunburst + sand burst; yuzu and ball fly off.

import {
  INK,
  WHITE,
  circle,
  ellipse,
  fill,
  ink,
  line,
  polygon,
  rect,
} from '../shapes';
import type {Layer, LayerAnim, Shape} from '../shapes';
import {DAY, EASE_OUT, cubicBezier, pingPong, saw} from '../timeline';
import {
  MOUTH,
  TONGUE,
  flick,
  hatch,
  phase1,
  phase2,
  popAndShake,
  sparkleEyes,
} from './common';
import type {CharacterDef} from './types';

const FUR = '#A1734B';
const SNOUT = '#B88A5F';
const DARK = '#6D4C41';
const NOSE = '#3E2723';
const SAND = '#FFE082';
const GOLD = '#FFCA28';
const LEAF = '#66BB6A';

function rays(): Shape[] {
  const out: Shape[] = [];
  const p = (a: number) =>
    [120 + Math.cos(a) * 260, 120 + Math.sin(a) * 260] as const;
  for (let i = 0; i < 16; i++) {
    const a0 = (i / 16) * Math.PI * 2;
    out.push(fill(polygon([[120, 120], p(a0), p(a0 + Math.PI / 16)]), GOLD));
  }
  return out;
}

function sandPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 18; i++) {
    const a = Math.PI + (i / 17) * Math.PI;
    const r = i % 2 ? 50 : 84;
    pts.push([120 + Math.cos(a) * r * 1.5, 236 + Math.sin(a) * r]);
  }
  return pts;
}

function ball(x: number, y: number): Shape[] {
  return [
    ink(circle(x, y, 17), WHITE, 3.5),
    fill(
      `M${x} ${y - 6}L${x + 6} ${y - 2}L${x + 3.6} ${y + 5.4}L${x - 3.6} ${y + 5.4}L${x - 6} ${y - 2}Z`,
      INK,
    ),
    line(
      `M${x} ${y - 6}L${x} ${y - 16}M${x + 6} ${y - 2}L${x + 15} ${y - 6}M${x + 3.6} ${y + 5.4}L${x + 9} ${y + 13}` +
        `M${x - 3.6} ${y + 5.4}L${x - 9} ${y + 13}M${x - 6} ${y - 2}L${x - 15} ${y - 6}`,
      INK,
      2.2,
      'butt',
    ),
  ];
}

/** Eighth note that floats up and down (the prototype's ♪). */
function note(x: number, y: number, s: number, offset: number): Layer {
  return {
    anim: (_t, c) => {
      'worklet';
      return {ty: -10 * pingPong(c + offset, 4000)};
    },
    shapes: [
      fill(ellipse(x, y, 5 * s, 3.6 * s, -20), INK),
      line(
        `M${x + 4.5 * s} ${y}L${x + 4.5 * s} ${y - 16 * s}`,
        INK,
        2.2 * s,
        'butt',
      ),
      line(
        `M${x + 4.5 * s} ${y - 16 * s}q${6 * s} ${3 * s} ${5 * s} ${9 * s}`,
        INK,
        2.2 * s,
      ),
    ],
  };
}

const FLIGHT_MS = 880;

/** Yuzu / ball flight off-screen from P2. Must be over before DAY.HOLD — the
 * week finale renders Capi frozen at HOLD (see celebrationCharacters.test.ts). */
export function flyOff(ox: number, oy: number): LayerAnim {
  return t => {
    'worklet';
    if (t < DAY.P2) return {};
    const p = Math.min(1, (t - DAY.P2) / FLIGHT_MS);
    return {
      tx: 120 * p,
      ty: -170 * cubicBezier(EASE_OUT, p),
      rot: 520 * p,
      ox,
      oy,
      opacity: p >= 1 ? 0 : 1,
    };
  };
}

export const CAPI: CharacterDef = {
  bg: {color: '#FFF59D', dot: '#F9A825'},
  back: [
    phase2([
      {
        anim: (_t, c) => {
          'worklet';
          return {rot: 360 * saw(c, 6000), ox: 120, oy: 120};
        },
        shapes: rays(),
      },
    ]),
    phase1([
      {
        shapes: [
          ink(circle(200, 40, 24), '#FFB300'),
          ink('M0 150 H240 V178 H0 Z', '#4FC3F7'),
          line(
            'M150 160 q8 -5 16 0 M190 166 q8 -5 16 0 M16 162 q8 -5 16 0',
            WHITE,
            3,
          ),
          ink('M0 176 Q120 164 240 176 V240 H0 Z', SAND),
          line('M-4 150 C 6 110 10 70 22 40', DARK, 10),
          ink(
            'M22 40 C 40 22 64 26 74 40 C 56 34 40 36 22 40 Z M22 40 C 30 18 18 4 0 2 C 12 14 16 26 22 40 Z M22 40 C 50 44 60 62 58 78 C 48 62 36 50 22 40 Z',
            LEAF,
            3,
          ),
        ],
      },
      note(150, 34, 1, 0),
      note(170, 22, 0.8, 1600),
      {
        anim: (_t, c) => {
          'worklet';
          const p = pingPong(c, 1000);
          return {ty: 70 * p * p};
        },
        shapes: ball(216, 118),
      },
    ]),
  ],
  body: [
    popAndShake([
      phase2([flick([ink(polygon(sandPoints()), SAND)], 120, 236)]),
      {shapes: [ink(rect(64, 170, 112, 80, 34), FUR)]},
      phase1([
        {
          shapes: [
            ink(ellipse(60, 204, 11, 20, 20), FUR),
            ink(ellipse(184, 214, 20, 11, -20), FUR),
          ],
        },
      ]),
      phase2([
        {
          shapes: [
            ink(ellipse(42, 150, 10, 26, -35), FUR),
            ink(ellipse(198, 150, 10, 26, 35), FUR),
            ink(circle(30, 130, 11), SNOUT),
            ink(circle(210, 130, 11), SNOUT),
          ],
        },
      ]),
      {
        shapes: [
          ink(circle(64, 70, 13), FUR),
          fill(circle(64, 70, 6), DARK),
          ink(circle(176, 70, 13), FUR),
          fill(circle(176, 70, 6), DARK),
          ink(rect(46, 64, 148, 112, 52), FUR),
          ink(ellipse(120, 150, 50, 26), SNOUT),
          fill(ellipse(106, 142, 5, 3.5), NOSE),
          fill(ellipse(134, 142, 5, 3.5), NOSE),
          hatch(52, 166, 136),
        ],
      },
      {
        anim: flyOff(120, 52),
        shapes: [
          ink(circle(120, 52, 18), '#FFA726'),
          ink('M120 35 q9 -11 18 -4 q-9 7 -18 4 Z', LEAF, 2),
        ],
      },
      phase1([
        {
          shapes: [
            line('M76 110 Q90 122 104 110', INK, 5),
            line('M136 110 Q150 122 164 110', INK, 5),
            line('M110 160 Q120 167 130 160', INK, 3.5),
          ],
        },
      ]),
      phase2([
        ...sparkleEyes([90, 150], 106, 21, 25),
        {
          shapes: [
            ink(
              'M100 158 Q120 152 140 158 Q144 206 120 210 Q96 206 100 158 Z',
              MOUTH,
              3.5,
            ),
            fill(
              'M106 192 Q120 180 134 192 Q130 207 120 207 Q110 207 106 192 Z',
              TONGUE,
            ),
          ],
        },
      ]),
    ]),
  ],
  front: [phase2([{anim: flyOff(186, 150), shapes: ball(186, 150)}])],
  sfx: {x: 120, y: 40, fill: '#FF9800', t0: DAY.P2, size: 36},
};
