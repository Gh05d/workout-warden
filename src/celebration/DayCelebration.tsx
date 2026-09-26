// src/celebration/DayCelebration.tsx
//
// Day / activity celebration: one crew member on a square sticker panel,
// ~3.2 s, auto-closes; tap anywhere skips. Lives inside the
// CelebrationProvider's Modal. Reduced motion shows the DAY.HOLD pose, still.

import React from 'react';
import {Pressable, StyleSheet, useWindowDimensions, View} from 'react-native';
import Animated, {
  Easing,
  cancelAnimation,
  runOnJS,
  useAnimatedStyle,
  useReducedMotion,
  useSharedValue,
  withTiming,
} from 'react-native-reanimated';
import {Canvas, Group, Path, Rect, useFont} from '@shopify/react-native-skia';

import AppText from '../components/AppText';
import {colors} from '../common/theme';
import {CUES, REDUCED_CUES, scheduleCues} from './cues';
import {CUE_RUNNER, stopAllSounds} from './sound';
import {CHARACTERS} from './characters';
import {SFX_FONT, SFX_SIZE} from './fonts';
import {CharacterView} from './render/CharacterView';
import {SfxText} from './render/SfxText';
import type {DayScene} from './scenes';
import {dots} from './shapes';
import {DAY, OVERSHOOT, dayFade, effectiveT, track, type Seg} from './timeline';

const DOTS_240 = dots(0, 0, 240, 240, 10, 2.2);
const PANEL_POP: Seg[] = [{t0: 0, t1: 300, from: 0.6, to: 1, ease: OVERSHOOT}];
const BORDER = 4;

interface Props {
  scene: DayScene;
  onClose: () => void;
}

const DayCelebration: React.FC<Props> = ({scene, onClose}) => {
  const {width} = useWindowDimensions();
  const size = Math.min(width - 32, 380);
  const def = CHARACTERS[scene.characterId];
  const bg = scene.bg ?? def.bg;
  const reduced = useReducedMotion();
  const t = useSharedValue<number>(effectiveT('day', reduced, 0));
  const font = useFont(SFX_FONT, SFX_SIZE, err =>
    console.log('celebration font', err),
  );

  React.useEffect(() => {
    const cancelCues = scheduleCues(
      reduced ? REDUCED_CUES : CUES[scene.characterId],
      0,
      CUE_RUNNER,
    );
    let closeTimer: ReturnType<typeof setTimeout> | null = null;
    if (reduced) {
      closeTimer = setTimeout(onClose, DAY.DURATION);
    } else {
      t.value = withTiming(
        DAY.DURATION,
        {duration: DAY.DURATION, easing: Easing.linear},
        finished => {
          if (finished) runOnJS(onClose)();
        },
      );
    }
    return () => {
      // Auto-close and tap-skip both unmount us: nothing may keep sounding.
      cancelCues();
      stopAllSounds();
      if (closeTimer) clearTimeout(closeTimer);
      cancelAnimation(t);
    };
  }, [onClose, reduced, scene.characterId, t]);

  const fade = useAnimatedStyle(() => ({opacity: dayFade(t.value)}));
  const pop = useAnimatedStyle(() => ({
    transform: [{scale: track(PANEL_POP, t.value)}],
  }));

  return (
    <Pressable
      style={styles.root}
      onPress={onClose}
      accessibilityRole="button"
      accessibilityLabel="Close celebration">
      <Animated.View style={[styles.center, fade]}>
        <View style={styles.backdrop} />
        <Animated.View
          style={[
            styles.panel,
            {width: size + 2 * BORDER, height: size + 2 * BORDER},
            pop,
          ]}>
          <Canvas style={{width: size, height: size}}>
            <Rect x={0} y={0} width={size} height={size} color={bg.color} />
            <Group transform={[{scale: size / 240}]}>
              <Path path={DOTS_240} color={bg.dot} />
              <CharacterView def={def} t={t} clock={t} />
              <SfxText word={scene.word} spec={def.sfx} t={t} font={font} />
            </Group>
          </Canvas>
        </Animated.View>
        <View style={[styles.caption, {width: size + 2 * BORDER}]}>
          <AppText bold style={styles.captionText}>
            {scene.caption}
          </AppText>
        </View>
      </Animated.View>
    </Pressable>
  );
};

const styles = StyleSheet.create({
  root: {flex: 1},
  center: {flex: 1, alignItems: 'center', justifyContent: 'center'},
  backdrop: {
    ...StyleSheet.absoluteFill,
    backgroundColor: colors.ink,
    opacity: 0.6,
  },
  panel: {borderWidth: BORDER, borderColor: colors.ink},
  caption: {
    marginTop: 12,
    backgroundColor: colors.ink,
    borderTopWidth: 3,
    borderTopColor: colors.primary,
    paddingVertical: 10,
    paddingHorizontal: 14,
  },
  captionText: {color: colors.cream, letterSpacing: 1.6, fontSize: 13},
});

export default DayCelebration;
