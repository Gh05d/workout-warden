// src/celebration/characters/nami.ts — Nami the otter (activity: surf).
//
// NAMI: small rider on a Hokusai wave → backflip with board off the lip →
// landing splash → close-up inset panel with star eyes (the phase-2 big
// effect). Ported from nami() (v4) in crew-prototype.html. The flip follows
// the motion rule: X linear, Y rise/fall, one continuous rotation curve.
//
// NAMI_CLOSE: close-up with splash crown, used only by the week finale and
// only rendered at DAY.HOLD — phase-2 pose only. From namiClose() in
// week-finale-prototype.html.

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
import {
  DAY,
  EASE_IN_OUT,
  EASE_OUT,
  FALL,
  OVERSHOOT,
  OVERSHOOT_SOFT,
  RISE,
  cubicBezier,
  pingPong,
  shake,
  track,
  type Seg,
} from '../timeline';
import {
  MOUTH,
  TONGUE,
  drip,
  flick,
  hatch,
  phase1,
  phase2,
  place,
  sparkleEyes,
  starEye,
} from './common';
import type {CharacterDef} from './types';

const FUR = '#8D5B3E';
const LIGHT = '#E8CBA0';
const SEA = '#0277BD';
const SEA_LIGHT = '#4FC3F7';
const BOARD = '#FFEB3B';
const STRIPE = '#E53935';
const NOSE = '#3E2723';
const EAR_INNER = '#C48B6A';
const BG = {color: '#B3E5FC', dot: '#81D4FA'};

const WAVE =
  'M0 240 L0 70 C 20 30, 80 20, 115 50 C 118 54, 116 60, 110 60 C 92 56, 76 66, 78 86 C 80 104, 98 110, 108 104 C 96 140, 96 180, 120 214 L240 214 L240 240 Z';
const TRAIL = 'M128 150 C 110 40, 210 30, 196 196';

// Timings = prototype percentages of 3.2 s.
const FX: Seg[] = [{t0: 1216, t1: 2016, from: 0, to: 66}];
const FY: Seg[] = [
  {t0: 1216, t1: 1600, from: 0, to: -90, ease: RISE},
  {t0: 1600, t1: 2016, from: -90, to: 30, ease: FALL},
];
const FR: Seg[] = [{t0: 1216, t1: 1984, from: 0, to: -360, ease: EASE_IN_OUT}];
const SQX: Seg[] = [
  {t0: 1984, t1: 2080, from: 1, to: 1.18, ease: EASE_OUT},
  {t0: 2080, t1: 2304, from: 1.18, to: 1, ease: OVERSHOOT},
];
const SQY: Seg[] = [
  {t0: 1984, t1: 2080, from: 1, to: 0.8, ease: EASE_OUT},
  {t0: 2080, t1: 2304, from: 0.8, to: 1, ease: OVERSHOOT},
];
const TRAIL_END: Seg[] = [{t0: 1248, t1: 1920, from: 0, to: 1}];
const TRAIL_OPACITY: Seg[] = [
  {t0: 1216, t1: 1248, from: 0, to: 1},
  {t0: 1920, t1: 2400, from: 1, to: 0},
];
const LAUNCH_OPACITY: Seg[] = [
  {t0: 1216, t1: 1248, from: 0, to: 1},
  {t0: 1760, t1: 1920, from: 1, to: 0},
];
const LAND_SCALE: Seg[] = [
  {t0: 1984, t1: 2304, from: 0, to: 1, ease: OVERSHOOT},
];
const INSET_T0 = 2048;
const INSET_MS = 288;

const foam = (x: number, y: number, r: number): Shape => ({
  d: circle(x, y, r),
  fill: WHITE,
  stroke: INK,
  sw: 2.5,
});

const fx: LayerAnim = t => {
  'worklet';
  return {tx: track(FX, t)};
};
const fy: LayerAnim = t => {
  'worklet';
  return {ty: track(FY, t)};
};
const fr: LayerAnim = t => {
  'worklet';
  return {rot: track(FR, t), ox: 128, oy: 146};
};
const squash: LayerAnim = t => {
  'worklet';
  return {sx: track(SQX, t), sy: track(SQY, t), ox: 128, oy: 182};
};
const carve: LayerAnim = (_t, c) => {
  'worklet';
  const p = pingPong(c, 2200);
  return {ty: -4 * p, rot: -3 + 7 * p, ox: 128, oy: 180};
};

/** Full-body rider in its own 240² space (board centre ≈ 146,204). */
function rider(): Layer[] {
  return [
    {
      shapes: [
        ink(ellipse(146, 204, 74, 12, -10), BOARD),
        line('M86 212 L206 191', STRIPE, 4, 'butt'),
        ink('M126 186 Q100 194 90 206 Q112 206 132 196 Z', FUR),
        ink(ellipse(138, 200, 10, 6), FUR),
        ink(ellipse(164, 196, 10, 6), FUR),
        ink(ellipse(150, 168, 30, 32), FUR),
        fill(ellipse(150, 174, 18, 21), LIGHT),
      ],
    },
    phase1([
      {
        shapes: [
          ink(ellipse(112, 160, 18, 8, -20), FUR),
          ink(ellipse(188, 158, 18, 8, 20), FUR),
        ],
      },
    ]),
    phase2([
      {
        shapes: [
          ink(ellipse(114, 136, 8, 20, -35), FUR),
          ink(ellipse(186, 136, 8, 20, 35), FUR),
          ink(circle(104, 118, 8), LIGHT),
          ink(circle(196, 118, 8), LIGHT),
        ],
      },
    ]),
    {
      shapes: [
        ink(circle(116, 92, 10), FUR),
        ink(circle(184, 92, 10), FUR),
        ink(ellipse(150, 118, 42, 36), FUR),
        fill(ellipse(150, 130, 30, 21), LIGHT),
        fill(rect(126, 90, 20, 9, 3), INK),
        fill(rect(154, 90, 20, 9, 3), INK),
        line('M146 94 L154 94', INK, 3, 'butt'),
        fill(ellipse(150, 126, 7, 5), NOSE),
      ],
    },
    phase1([
      ...sparkleEyes([136, 164], 114, 8, 10),
      {shapes: [line('M142 134 Q146 139 150 134 Q154 139 158 134', INK, 3)]},
    ]),
    phase2([
      starEye(136, 116, 1.2),
      starEye(164, 116, 1.2),
      {
        shapes: [
          ink(
            'M138 134 Q150 130 162 134 Q160 154 150 154 Q140 154 138 134 Z',
            MOUTH,
            3,
          ),
        ],
      },
    ]),
  ];
}

/** Star-eyed close-up face (240² space) — inset panel and NAMI_CLOSE. */
function faceStar(): Layer[] {
  return [
    {
      shapes: [
        ink(circle(58, 70, 16), FUR),
        fill(circle(58, 70, 7), EAR_INNER),
        ink(circle(182, 70, 16), FUR),
        fill(circle(182, 70, 7), EAR_INNER),
        ink(ellipse(120, 112, 74, 60), FUR),
        fill(ellipse(120, 134, 54, 34), LIGHT),
        fill(rect(76, 62, 36, 15, 6), INK),
        fill(rect(128, 62, 36, 15, 6), INK),
        line('M112 68 L128 68', INK, 4, 'butt'),
        line('M82 66 l8 0', SEA_LIGHT, 3),
        line('M134 66 l8 0', SEA_LIGHT, 3),
        hatch(58, 160, 148),
        fill(ellipse(120, 130, 11, 7.5), NOSE),
        fill(ellipse(116, 127, 3.5, 2), WHITE, 0.8),
        line(
          'M74 140 L46 134 M74 146 L46 150 M166 140 L194 134 M166 146 L194 150',
          INK,
          2.5,
        ),
      ],
    },
    starEye(90, 112, 2.1),
    starEye(150, 112, 2.1),
    {
      shapes: [
        ink(
          'M98 142 Q120 136 142 142 Q138 174 120 174 Q102 174 98 142 Z',
          MOUTH,
          3.5,
        ),
        fill(
          'M108 164 Q120 155 132 164 Q128 172 120 172 Q112 172 108 164 Z',
          TONGUE,
        ),
      ],
    },
  ];
}

function panelFocusLines(): Shape[] {
  const out: Shape[] = [];
  for (let i = 0; i < 36; i++) {
    const a = (i / 36) * Math.PI * 2;
    const w = 0.03;
    const p = (ang: number, r: number) =>
      [50 + Math.cos(ang) * r, 46 + Math.sin(ang) * r] as const;
    out.push(
      fill(polygon([p(a - w, 90), p(a + w, 90), p(a, 30 + (i % 3) * 6)]), INK),
    );
  }
  return out;
}

/** Inset panel: 100×92, `translate(132 10) rotate(5 50 46)`, slams in after landing. */
const INSET: Layer = {
  anim: t => {
    'worklet';
    if (t < INSET_T0) return {opacity: 0};
    const p = Math.min(1, (t - INSET_T0) / INSET_MS);
    const e = cubicBezier(OVERSHOOT_SOFT, p);
    const s = 2.4 - 1.4 * e;
    return {
      opacity: Math.min(1, p / 0.4),
      sx: s,
      sy: s,
      rot: -12 * (1 - e),
      ox: 182,
      oy: 56,
    };
  },
  children: [
    {
      anim: () => {
        'worklet';
        return {tx: 132, ty: 10, rot: 5, ox: 50, oy: 46};
      },
      children: [
        {
          clip: rect(0, 0, 100, 92),
          shapes: [fill(rect(0, 0, 100, 92), WHITE), ...panelFocusLines()],
          children: [place(-3, -14, 0.44, faceStar())],
        },
        {shapes: [{d: rect(0, 0, 100, 92), stroke: INK, sw: 5, join: 'miter'}]},
      ],
    },
  ],
};

const BURST: ReadonlyArray<readonly [number, number, number]> = [
  [-14, -10, 5],
  [-4, -18, 6],
  [8, -14, 4],
  [14, -4, 5],
  [-10, 4, 4],
];

export const NAMI: CharacterDef = {
  bg: BG,
  back: [
    {
      shapes: [
        ink(WAVE, SEA),
        line('M14 80 C 30 50, 70 42, 100 54', SEA_LIGHT, 5),
        line('M20 130 C 30 110, 50 104, 66 110', SEA_LIGHT, 5),
        foam(112, 56, 6),
        foam(102, 46, 5),
        foam(90, 41, 4),
        line('M118 214 Q150 206 180 214 T240 212', WHITE, 5),
      ],
    },
    {
      anim: t => {
        'worklet';
        return {opacity: track(TRAIL_OPACITY, t)};
      },
      shapes: [
        {d: TRAIL, stroke: INK, sw: 12, cap: 'round', trimEnd: TRAIL_END},
        {d: TRAIL, stroke: WHITE, sw: 7, cap: 'round', trimEnd: TRAIL_END},
      ],
    },
    {
      anim: t => {
        'worklet';
        return {opacity: track(LAUNCH_OPACITY, t)};
      },
      children: BURST.map(([dx, dy, r], i) =>
        drip(
          {d: circle(116 + dx, 104 + dy, r), fill: WHITE, stroke: INK, sw: 2},
          i * 70,
        ),
      ),
    },
    {
      anim: t => {
        'worklet';
        const s = track(LAND_SCALE, t);
        return {opacity: t >= 1984 ? 1 : 0, sx: s, sy: s, ox: 192, oy: 214};
      },
      shapes: [
        ink(
          polygon([
            [170, 214],
            [176, 190],
            [184, 206],
            [192, 184],
            [200, 206],
            [208, 188],
            [214, 214],
          ]),
          WHITE,
          3,
        ),
      ],
    },
  ],
  body: [
    {
      anim: fx,
      children: [
        {
          anim: fy,
          children: [
            {
              anim: fr,
              children: [
                {
                  anim: squash,
                  children: [
                    {anim: carve, children: [place(37.5, 49.5, 0.62, rider())]},
                  ],
                },
              ],
            },
          ],
        },
      ],
    },
  ],
  front: [INSET],
  sfx: {x: 66, y: 40, fill: WHITE, t0: 1472, size: 36},
};

function crownPoints(): Array<[number, number]> {
  const pts: Array<[number, number]> = [];
  for (let i = 0; i < 30; i++) {
    const a = (i / 30) * Math.PI * 2;
    const r = i % 2 ? 92 : 124 + (i % 4 === 0 ? 14 : 0);
    pts.push([120 + Math.cos(a) * r, 140 + Math.sin(a) * r]);
  }
  return pts;
}

const DROPS: ReadonlyArray<readonly [number, number, number]> = [
  [30, 60, 7],
  [206, 70, 6],
  [22, 150, 5],
  [218, 150, 7],
  [60, 20, 5],
  [184, 18, 5],
];

export const NAMI_CLOSE: CharacterDef = {
  bg: BG,
  back: [
    flick([ink(polygon(crownPoints()), '#E1F5FE')], 120, 260),
    {shapes: [fill(circle(120, 140, 84), SEA_LIGHT, 0.55)]},
    ...DROPS.map(([x, y, r], i) =>
      drip({d: circle(x, y, r), fill: SEA_LIGHT, stroke: INK, sw: 2.5}, i * 80),
    ),
    {
      shapes: [
        ink('M0 222 Q30 212 60 222 T120 222 T180 222 T240 222 V240 H0 Z', SEA),
      ],
    },
  ],
  body: [
    {
      anim: (t, c) => {
        'worklet';
        const o = shake(t, c, DAY.P2, DAY.SHAKE_END, 4);
        return {tx: o.x, ty: -18 + o.y, rot: -5, ox: 120, oy: 230};
      },
      children: [
        {
          shapes: [
            ink(ellipse(120, 230, 100, 13, -5), BOARD),
            line('M26 236 L214 220', STRIPE, 4, 'butt'),
            ink(ellipse(120, 200, 42, 30), FUR),
            fill(ellipse(120, 206, 24, 20), LIGHT),
            ink(ellipse(60, 166, 9, 24, -40), FUR),
            ink(ellipse(180, 166, 9, 24, 40), FUR),
            ink(circle(44, 148, 11), LIGHT),
            ink(circle(196, 148, 11), LIGHT),
          ],
        },
        ...faceStar(),
      ],
    },
  ],
  front: [],
  sfx: {x: 120, y: 40, fill: WHITE, t0: DAY.P2, size: 36},
};
