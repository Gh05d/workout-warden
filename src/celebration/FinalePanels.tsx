// src/celebration/FinalePanels.tsx
//
// Week-finale pieces drawn on the Skia page: the four slanted manga panels
// (each character frozen at DAY.HOLD, loops on the week clock) and the
// 週クリア!! banner. Split out of WeekFinale.tsx to keep both files small.

import React from 'react';
import {useDerivedValue, type SharedValue} from 'react-native-reanimated';
import {Group, Path, Rect, Text, type SkFont} from '@shopify/react-native-skia';

import {colors} from '../common/theme';
import {CAPI, MOCHI, NAMI_CLOSE, TARO} from './characters';
import type {CharacterDef} from './characters/types';
import {BANNER_BAR, BANNER_SUB} from './finaleArt';
import {CharacterView} from './render/CharacterView';
import {SfxText} from './render/SfxText';
import {BANNER_WORD, WORDS} from './scenes';
import {dots, polygon} from './shapes';
import {WEEK, slam, slamPanel} from './timeline';

type Pt = readonly [number, number];

interface PanelSpec {
  def: CharacterDef;
  word: string;
  pts: readonly Pt[];
  /** meet = whole character visible (wide panels); slice = fill (tall panels). */
  fit: 'meet' | 'slice';
  rot: number;
}

const PANEL_SPECS: PanelSpec[] = [
  {
    def: TARO,
    word: WORDS.taro[0],
    fit: 'meet',
    rot: -6,
    pts: [
      [10, 66],
      [290, 66],
      [290, 214],
      [10, 240],
    ],
  },
  {
    def: MOCHI,
    word: WORDS.mochi[0],
    fit: 'slice',
    rot: 7,
    pts: [
      [10, 252],
      [144, 236],
      [136, 404],
      [10, 404],
    ],
  },
  {
    def: NAMI_CLOSE,
    word: WORDS.nami[0],
    fit: 'slice',
    rot: -5,
    pts: [
      [156, 234],
      [290, 218],
      [290, 404],
      [148, 404],
    ],
  },
  {
    def: CAPI,
    word: WORDS.capi[0],
    fit: 'meet',
    rot: 6,
    pts: [
      [10, 416],
      [290, 416],
      [290, 560],
      [10, 560],
    ],
  },
];

function layoutPanel(p: PanelSpec) {
  const xs = p.pts.map(q => q[0]);
  const ys = p.pts.map(q => q[1]);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  const w = Math.max(...xs) - x;
  const h = Math.max(...ys) - y;
  const sc = (p.fit === 'meet' ? Math.min(w, h) : Math.max(w, h)) / 240;
  const x0 = x + (w - 240 * sc) / 2;
  const y0 = y + (h - 240 * sc) / 2;
  // Continue the character's 10-unit dot grid outside its 240² viewport.
  const step = 10 * sc;
  const dx = x0 - Math.ceil((x0 - x) / step) * step;
  const dy = y0 - Math.ceil((y0 - y) / step) * step;
  return {
    ...p,
    x,
    y,
    w,
    h,
    sc,
    x0,
    y0,
    cx: x + w / 2,
    cy: y + h / 2,
    outline: polygon(p.pts),
    dotsPath: dots(dx, dy, w + 2 * step, h + 2 * step, step, 2.2 * sc),
  };
}

export const PANELS = PANEL_SPECS.map(layoutPanel);
type Panel = (typeof PANELS)[number];

const TAU = Math.PI / 180;
const ITALIC_324 = [
  {translateX: 150},
  {translateY: 324},
  {skewX: -0.18},
  {translateX: -150},
  {translateY: -324},
];

export const PanelView: React.FC<{
  p: Panel;
  index: number;
  t: SharedValue<number>;
  charT: SharedValue<number>;
  font: SkFont | null;
}> = ({p, index, t, charT, font}) => {
  const t0 = WEEK.PANEL_T0 + index * WEEK.PANEL_STEP;
  const {cx, cy, rot} = p;
  const transform = useDerivedValue(() => {
    const s = slamPanel(t.value, t0, rot);
    return [
      {translateX: cx},
      {translateY: cy},
      {rotate: s.rot * TAU},
      {scale: s.scale},
      {translateX: -cx},
      {translateY: -cy},
    ];
  });
  const opacity = useDerivedValue(() => slamPanel(t.value, t0, rot).opacity);
  return (
    <Group transform={transform} opacity={opacity}>
      <Group clip={p.outline}>
        <Rect x={p.x} y={p.y} width={p.w} height={p.h} color={p.def.bg.color} />
        <Path path={p.dotsPath} color={p.def.bg.dot} />
        <Group
          transform={[{translateX: p.x0}, {translateY: p.y0}, {scale: p.sc}]}>
          <CharacterView def={p.def} t={charT} clock={t} />
          <SfxText word={p.word} spec={p.def.sfx} t={charT} font={font} />
        </Group>
      </Group>
      <Path
        path={p.outline}
        color={colors.cream}
        style="stroke"
        strokeWidth={4}
        strokeJoin="miter"
      />
    </Group>
  );
};

export const BannerView: React.FC<{
  t: SharedValue<number>;
  font: SkFont | null;
  subFont: SkFont | null;
}> = ({t, font, subFont}) => {
  const transform = useDerivedValue(() => {
    const s = slam(t.value, WEEK.BANNER_T0, WEEK.BANNER_MS, 3);
    return [
      {translateX: 150},
      {translateY: 314},
      {rotate: -12 * TAU},
      {scale: s.scale},
      {translateX: -150},
      {translateY: -314},
    ];
  });
  const opacity = useDerivedValue(
    () => slam(t.value, WEEK.BANNER_T0, WEEK.BANNER_MS, 3).opacity,
  );
  const w = font ? font.measureText(BANNER_WORD).width : 0;
  const sw = subFont ? subFont.measureText(BANNER_SUB).width : 0;
  return (
    <Group transform={transform} opacity={opacity}>
      <Path path={BANNER_BAR} color={colors.primary} />
      <Path
        path={BANNER_BAR}
        color={colors.ink}
        style="stroke"
        strokeWidth={6}
      />
      {font && (
        <Group transform={ITALIC_324}>
          <Text
            x={150 - w / 2}
            y={324}
            text={BANNER_WORD}
            font={font}
            color={colors.ink}
            style="stroke"
            strokeWidth={7}
            strokeJoin="round"
          />
          <Text
            x={150 - w / 2}
            y={324}
            text={BANNER_WORD}
            font={font}
            color={colors.cream}
          />
        </Group>
      )}
      {subFont && (
        <Text
          x={150 - sw / 2}
          y={352}
          text={BANNER_SUB}
          font={subFont}
          color={colors.ink}
        />
      )}
    </Group>
  );
};
