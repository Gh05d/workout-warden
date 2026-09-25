// src/celebration/characters/taro.ts — Taro the Shiba (training day).
// Ported 1:1 from taro() in docs/superpowers/specs/2026-09-25-celebrations/crew-prototype.html.
// Phase 2 big effect: twin tear fountains.

import {INK, WHITE, circle, ellipse, fill, ink, line, polygon} from '../shapes';
import {DAY} from '../timeline';
import {
  MOUTH,
  TEAR_BLUE,
  TONGUE,
  drip,
  hatch,
  phase1,
  phase2,
  popAndShake,
  sparkle,
  sparkleEyes,
  tearFountains,
} from './common';
import type {CharacterDef} from './types';

const FUR = '#F29A38';
const CREAM = '#FFF1DC';
const EAR = '#FFB4A2';
const GOLD = '#FFD54F';

export const TARO: CharacterDef = {
  bg: {color: '#FF9800', dot: '#E68A00'},
  back: [
    phase1([
      sparkle(38, 60, 1.3, GOLD),
      sparkle(205, 110, 1, GOLD),
      sparkle(212, 40, 1.2, WHITE),
    ]),
  ],
  body: [
    popAndShake([
      {
        shapes: [
          ink(circle(170, 200, 14), FUR),
          fill(circle(170, 200, 6), CREAM),
          ink(ellipse(120, 198, 44, 34), FUR),
          fill(ellipse(120, 206, 24, 20), CREAM),
        ],
      },
      phase1([
        {
          shapes: [
            ink(ellipse(82, 200, 11, 9), CREAM),
            ink(ellipse(158, 200, 11, 9), CREAM),
          ],
        },
      ]),
      {
        shapes: [
          ink(
            polygon([
              [60, 88],
              [66, 30],
              [104, 62],
            ]),
            FUR,
          ),
          fill(
            polygon([
              [68, 74],
              [71, 44],
              [92, 62],
            ]),
            EAR,
          ),
          ink(
            polygon([
              [180, 88],
              [174, 30],
              [136, 62],
            ]),
            FUR,
          ),
          fill(
            polygon([
              [172, 74],
              [169, 44],
              [148, 62],
            ]),
            EAR,
          ),
          ink(ellipse(120, 112, 78, 62), FUR),
          fill(
            'M62 124 Q120 70 178 124 Q170 172 120 172 Q70 172 62 124 Z',
            CREAM,
          ),
          fill(ellipse(94, 80, 7, 4.5), CREAM),
          fill(ellipse(146, 80, 7, 4.5), CREAM),
          hatch(60, 158, 146),
          fill(ellipse(120, 128, 7, 5), INK),
        ],
      },
      phase1([
        ...sparkleEyes([92, 148], 110, 17, 21),
        {
          shapes: [
            line('M106 137 Q113 146 120 137 Q127 146 134 137', INK, 3.5),
          ],
        },
      ]),
      phase2([
        {
          shapes: [
            line('M78 100 L104 112 L78 124', INK, 6),
            line('M162 100 L136 112 L162 124', INK, 6),
            ink(
              'M100 138 Q120 132 140 138 Q136 170 120 170 Q104 170 100 138 Z',
              MOUTH,
              3.5,
            ),
            fill(
              'M108 162 Q120 153 132 162 Q126 169 120 169 Q114 169 108 162 Z',
              TONGUE,
            ),
            ink(ellipse(62, 168, 11, 9), CREAM),
            ink(ellipse(178, 168, 11, 9), CREAM),
          ],
        },
        tearFountains([
          'M80 114 C 58 86, 28 98, 16 176',
          'M160 114 C 182 86, 212 98, 224 176',
        ]),
        drip(fill(circle(16, 186, 5), TEAR_BLUE), 0),
        drip(fill(circle(224, 186, 5), TEAR_BLUE), 250),
      ]),
    ]),
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: WHITE, t0: DAY.P2, size: 36},
};
