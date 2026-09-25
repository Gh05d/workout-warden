// src/celebration/characters/mochi.ts — Mochi the hamster gym bro (training day).
// Ported 1:1 from mochi() in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 2 big effect: flame aura. Flexed arms are drawn after the belly so the
// body doesn't hide the biceps (review fix).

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
import {DAY} from '../timeline';
import {
  MOUTH,
  flick,
  hatch,
  phase1,
  phase2,
  popAndShake,
  sparkle,
  sparkleEyes,
} from './common';
import type {CharacterDef} from './types';

const FUR = '#E9A95B';
const CREAM = '#FFF6E8';
const EAR = '#FFB4A2';
const RED = '#E53935';
const FLAME = '#FF5722';
const YELLOW = '#FFEB3B';

function auraPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 26; i++) {
    const a = (i / 26) * Math.PI * 2 - Math.PI / 2;
    const up = Math.max(0, -Math.sin(a));
    const r = i % 2 ? 100 : 118 + up * 40;
    pts.push([
      120 + Math.cos(a) * r,
      150 + Math.sin(a) * r * (i % 2 ? 1 : 1.05),
    ]);
  }
  return pts;
}

const FLAME_L =
  'M95 104 C 106 116 110 124 106 134 C 102 142 88 142 84 134 C 80 126 86 118 91 112 C 92 120 97 120 95 104 Z';
const FLAME_L_CORE =
  'M95 118 C 101 124 102 130 99 135 C 96 139 92 139 90 135 C 88 131 91 127 95 118 Z';
const FLAME_R =
  'M145 104 C 156 116 160 124 156 134 C 152 142 138 142 134 134 C 130 126 136 118 141 112 C 142 120 147 120 145 104 Z';
const FLAME_R_CORE =
  'M145 118 C 151 124 152 130 149 135 C 146 139 142 139 140 135 C 138 131 141 127 145 118 Z';

export const MOCHI: CharacterDef = {
  bg: {color: '#FF9800', dot: '#E68A00'},
  back: [
    phase1([sparkle(30, 40, 1.2, '#FFD54F'), sparkle(212, 176, 1, WHITE)]),
  ],
  body: [
    popAndShake([
      phase2([flick([ink(polygon(auraPoints()), YELLOW)], 120, 250)]),
      {
        shapes: [
          ink(circle(62, 76, 18), FUR),
          fill(circle(62, 76, 9), EAR),
          ink(circle(178, 76, 18), FUR),
          fill(circle(178, 76, 9), EAR),
          ink(ellipse(120, 142, 80, 78), FUR),
          fill(ellipse(120, 168, 54, 50), CREAM),
        ],
      },
      phase2([
        {
          shapes: [
            ink(ellipse(44, 150, 24, 17, -25), FUR),
            ink(ellipse(30, 116, 12, 22, 10), FUR),
            ink(circle(32, 92, 13), CREAM),
            line('M40 144 q6 -8 14 -6', INK, 2.5),
            ink(ellipse(196, 150, 24, 17, 25), FUR),
            ink(ellipse(210, 116, 12, 22, -10), FUR),
            ink(circle(208, 92, 13), CREAM),
            line('M200 144 q-6 -8 -14 -6', INK, 2.5),
          ],
        },
      ]),
      {
        shapes: [
          ink('M46 104 Q120 70 194 104 L192 120 Q120 88 48 120 Z', RED),
          ink(
            polygon([
              [190, 108],
              [218, 94],
              [212, 116],
            ]),
            RED,
            3,
          ),
          ink(
            polygon([
              [190, 114],
              [214, 126],
              [200, 134],
            ]),
            RED,
            3,
          ),
          hatch(60, 158, 158),
          ink(
            polygon([
              [114, 146],
              [126, 146],
              [120, 153],
            ]),
            '#FF8A9A',
            2.5,
          ),
        ],
      },
      phase1([
        ...sparkleEyes([95, 145], 132, 14, 17),
        {
          shapes: [
            line('M110 157 Q115 162 120 157 Q125 162 130 157', INK, 3),
            ink(rect(114, 159, 6, 8), WHITE, 2),
            ink(rect(120, 159, 6, 8), WHITE, 2),
            ink(rect(72, 202, 96, 7), '#555555', 2.5),
            ink(rect(64, 190, 14, 30), '#333333'),
            ink(rect(162, 190, 14, 30), '#333333'),
            ink(ellipse(96, 205, 11, 9), CREAM),
            ink(ellipse(144, 205, 11, 9), CREAM),
          ],
        },
      ]),
      phase2([
        {
          shapes: [
            ink(FLAME_L, FLAME, 3),
            fill(FLAME_L_CORE, YELLOW),
            ink(FLAME_R, FLAME, 3),
            fill(FLAME_R_CORE, YELLOW),
            ink(
              'M100 156 Q120 150 140 156 Q138 196 120 198 Q102 196 100 156 Z',
              MOUTH,
              3.5,
            ),
            ink(rect(113, 154, 7, 10), WHITE, 2),
            ink(rect(120, 154, 7, 10), WHITE, 2),
            line(
              'M154 80 q6 6 0 12 M170 80 q-6 6 0 12 M156 78 q6 -6 12 0 M156 94 q6 6 12 0',
              RED,
              3.5,
            ),
          ],
        },
      ]),
    ]),
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: YELLOW, t0: DAY.P2, size: 36},
};
