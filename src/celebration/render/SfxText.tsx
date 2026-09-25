// src/celebration/render/SfxText.tsx
//
// Katakana SFX ("ヤッタ!!"): ink stroke under a coloured fill, −8° tilt,
// skewed for the italic look (Dela Gothic One has no italic), slams in from
// 2.8× at spec.t0. Renders nothing until/unless the font loaded.

import React from 'react';
import {Group, Text, type SkFont} from '@shopify/react-native-skia';
import {useDerivedValue, type SharedValue} from 'react-native-reanimated';

import type {SfxSpec} from '../characters/types';
import {INK, sfxCenter} from '../shapes';
import {slam} from '../timeline';

const SLAM_MS = 256;
const TILT = (-8 * Math.PI) / 180;
const SKEW = -0.18;

interface Props {
  word: string;
  spec: SfxSpec;
  t: SharedValue<number>;
  font: SkFont | null;
}

export const SfxText: React.FC<Props> = ({word, spec, t, font}) => {
  const {y, t0, size} = spec;
  const width = React.useMemo(
    () => (font ? font.measureText(word).width : 0),
    [font, word],
  );
  // Long words would run off the canvas at the character's anchor.
  const x = sfxCenter(spec.x, width);
  const cy = y - size * 0.35;
  const transform = useDerivedValue(() => {
    const s = slam(t.value, t0, SLAM_MS, 2.8);
    return [
      {translateX: x},
      {translateY: cy},
      {rotate: TILT},
      {scale: s.scale},
      {skewX: SKEW},
      {translateX: -x},
      {translateY: -cy},
    ];
  });
  const opacity = useDerivedValue(
    () => slam(t.value, t0, SLAM_MS, 2.8).opacity,
  );
  if (!font) return null;
  const left = x - width / 2;
  return (
    <Group transform={transform} opacity={opacity}>
      <Text
        x={left}
        y={y}
        text={word}
        font={font}
        color={INK}
        style="stroke"
        strokeWidth={6}
        strokeJoin="round"
      />
      <Text x={left} y={y} text={word} font={font} color={spec.fill} />
    </Group>
  );
};
