// src/celebration/render/CharacterView.tsx
//
// back scenery → white sticker outline of the body → body → front overlays.
// The sticker border is the body drawn once more underneath with fat white
// strokes (no image filter): identical to the prototype's feMorphology dilate.

import React from 'react';
import {Group} from '@shopify/react-native-skia';
import type {SharedValue} from 'react-native-reanimated';

import type {CharacterDef} from '../characters/types';
import {LayerView} from './LayerView';

interface Props {
  def: CharacterDef;
  t: SharedValue<number>;
  clock: SharedValue<number>;
}

export const CharacterView: React.FC<Props> = ({def, t, clock}) => (
  <Group>
    {def.back.map((l, i) => (
      <LayerView key={`b${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
    {def.body.map((l, i) => (
      <LayerView key={`o${i}`} layer={l} t={t} clock={clock} mode="outline" />
    ))}
    {def.body.map((l, i) => (
      <LayerView key={`n${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
    {def.front.map((l, i) => (
      <LayerView key={`f${i}`} layer={l} t={t} clock={clock} mode="normal" />
    ))}
  </Group>
);
