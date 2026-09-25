// src/celebration/render/LayerView.tsx
//
// Draws celebration Layers with Skia. Transforms/opacity come from each
// layer's worklet `anim(t, clock)` via derived values, so frames never touch
// the JS thread. Static layers/shapes skip the derived values entirely —
// a character has ~100 shapes, drawn twice (sticker outline + normal).

import React from 'react';
import {DashPathEffect, Group, Path} from '@shopify/react-native-skia';
import {useDerivedValue, type SharedValue} from 'react-native-reanimated';

import {WHITE, type Layer, type Shape} from '../shapes';
import {track} from '../timeline';

/** Extra stroke width of the white sticker border (≈ 6px each side). */
export const OUTLINE_EXTRA = 12;

type Mode = 'normal' | 'outline';

interface LayerProps {
  layer: Layer;
  t: SharedValue<number>;
  clock: SharedValue<number>;
  mode: Mode;
}

interface ShapeProps {
  shape: Shape;
  t: SharedValue<number>;
  clock: SharedValue<number>;
  mode: Mode;
}

export const LayerView: React.FC<LayerProps> = props =>
  props.layer.anim ? <AnimatedLayer {...props} /> : <LayerBody {...props} />;

const AnimatedLayer: React.FC<LayerProps> = props => {
  const {layer, t, clock} = props;
  const anim = layer.anim!;
  const state = useDerivedValue(() => anim(t.value, clock.value));
  const transform = useDerivedValue(() => {
    const s = state.value;
    const ox = s.ox ?? 0;
    const oy = s.oy ?? 0;
    return [
      {translateX: (s.tx ?? 0) + ox},
      {translateY: (s.ty ?? 0) + oy},
      {rotate: ((s.rot ?? 0) * Math.PI) / 180},
      {scaleX: s.sx ?? 1},
      {scaleY: s.sy ?? 1},
      {translateX: -ox},
      {translateY: -oy},
    ];
  });
  const opacity = useDerivedValue(() => state.value.opacity ?? 1);
  return (
    <Group transform={transform} opacity={opacity}>
      <LayerBody {...props} />
    </Group>
  );
};

const LayerBody: React.FC<LayerProps> = ({layer, t, clock, mode}) => {
  const content = (
    <>
      {layer.shapes?.map((s, i) => (
        <ShapeView key={`s${i}`} shape={s} t={t} clock={clock} mode={mode} />
      ))}
      {layer.children?.map((c, i) => (
        <LayerView key={`c${i}`} layer={c} t={t} clock={clock} mode={mode} />
      ))}
    </>
  );
  return layer.clip ? <Group clip={layer.clip}>{content}</Group> : content;
};

const ShapeView: React.FC<ShapeProps> = props =>
  props.shape.dash || props.shape.trimEnd ? (
    <AnimatedShape {...props} />
  ) : (
    <StaticShape {...props} />
  );

const StaticShape: React.FC<ShapeProps> = ({shape, mode}) => {
  if (mode === 'outline') {
    if (shape.noOutline) return null;
    return (
      <>
        {shape.fill && <Path path={shape.d} color={WHITE} />}
        <Path
          path={shape.d}
          color={WHITE}
          style="stroke"
          strokeWidth={(shape.stroke ? (shape.sw ?? 1) : 0) + OUTLINE_EXTRA}
          strokeJoin="round"
          strokeCap="round"
        />
      </>
    );
  }
  return (
    <>
      {shape.fill && (
        <Path path={shape.d} color={shape.fill} opacity={shape.opacity} />
      )}
      {shape.stroke && (
        <Path
          path={shape.d}
          color={shape.stroke}
          opacity={shape.opacity}
          style="stroke"
          strokeWidth={shape.sw ?? 1}
          strokeJoin={shape.join ?? 'round'}
          strokeCap={shape.cap ?? 'butt'}
        />
      )}
    </>
  );
};

const AnimatedShape: React.FC<ShapeProps> = ({shape, t, clock, mode}) => {
  const on = shape.dash?.on ?? 0;
  const off = shape.dash?.off ?? 0;
  const speed = shape.dash?.speed ?? 0;
  const trim = shape.trimEnd ?? null;
  const phase = useDerivedValue(() => {
    const period = on + off;
    return period > 0 ? period - ((clock.value * speed) % period) : 0;
  });
  const end = useDerivedValue(() => (trim ? track(trim, t.value) : 1));
  if (mode === 'outline') {
    if (shape.noOutline) return null;
    return (
      <Path
        path={shape.d}
        color={WHITE}
        style="stroke"
        strokeWidth={(shape.sw ?? 1) + OUTLINE_EXTRA}
        strokeJoin="round"
        strokeCap="round"
        end={end}
      />
    );
  }
  return (
    <Path
      path={shape.d}
      color={shape.stroke ?? WHITE}
      opacity={shape.opacity}
      style="stroke"
      strokeWidth={shape.sw ?? 1}
      strokeJoin={shape.join ?? 'round'}
      strokeCap={shape.cap ?? 'butt'}
      end={end}>
      {shape.dash && <DashPathEffect intervals={[on, off]} phase={phase} />}
    </Path>
  );
};
