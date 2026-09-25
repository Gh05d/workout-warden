// src/celebration/WeekFinale.tsx
//
// Week finale "manga page": flash → header → four panels slam in (Taro,
// Mochi, Nami close-up, Capi — each frozen at DAY.HOLD while its loops keep
// running on the week clock) → dim + banner 週クリア!! + page thud + confetti
// → stats bar. First tap during the show jumps to the end; a tap after the
// end closes. No auto-close. Reduced motion renders the finished page, still.

import React from 'react';
import {
  Pressable,
  StyleSheet,
  useWindowDimensions,
  Vibration,
  View,
} from 'react-native';
import Animated, {
  Easing,
  cancelAnimation,
  useAnimatedStyle,
  useDerivedValue,
  useReducedMotion,
  useSharedValue,
  withTiming,
} from 'react-native-reanimated';
import {Canvas, Group, useFont} from '@shopify/react-native-skia';
import {useSafeAreaInsets} from 'react-native-safe-area-context';

import AppText from '../components/AppText';
import {colors} from '../common/theme';
import {
  fetchWeekRecap,
  getDBConnection,
  type WeekRecap,
} from '../common/databaseService';
import {isoDate, startOfWeek} from '../components/heatmapMath';
import {BannerView, PANELS, PanelView} from './FinalePanels';
import {
  CONFETTI,
  DIM,
  FLASH,
  FLASH2,
  PAGE_BG,
  PAGE_H,
  PAGE_W,
} from './finaleArt';
import {BANNER_SIZE, BANNER_SUB_SIZE, SFX_FONT, SFX_SIZE} from './fonts';
import {LayerView} from './render/LayerView';
import {recapColumns, weekHeader} from './scenes';
import {DAY, WEEK, effectiveT, thud, track, type Seg} from './timeline';

const HEADER_IN: Seg[] = [
  {t0: 0, t1: 450, from: -140, to: 0, ease: [0.3, 1.3, 0.6, 1]},
];
const STATS_IN: Seg[] = [
  {
    t0: WEEK.STATS_T0,
    t1: WEEK.STATS_T0 + 500,
    from: 180,
    to: 0,
    ease: [0.3, 1.2, 0.6, 1],
  },
];
interface Props {
  weekId: number;
  onClose: () => void;
}

const WeekFinale: React.FC<Props> = ({weekId, onClose}) => {
  const {width, height} = useWindowDimensions();
  const insets = useSafeAreaInsets();
  const scale = Math.min(width / PAGE_W, height / PAGE_H);
  const reduced = useReducedMotion();
  const t = useSharedValue<number>(effectiveT('week', reduced, 0));
  const charT = useSharedValue<number>(DAY.HOLD);
  const timers = React.useRef<ReturnType<typeof setTimeout>[]>([]);
  const [recap, setRecap] = React.useState<WeekRecap | null>(null);

  const font = useFont(SFX_FONT, SFX_SIZE);
  const bannerFont = useFont(SFX_FONT, BANNER_SIZE);
  const subFont = useFont(SFX_FONT, BANNER_SUB_SIZE);

  React.useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const db = await getDBConnection();
        const monday = startOfWeek(new Date());
        const sunday = new Date(monday);
        sunday.setDate(monday.getDate() + 6);
        const r = await fetchWeekRecap(
          db,
          weekId,
          isoDate(monday),
          isoDate(sunday),
        );
        if (alive) setRecap(r);
      } catch (err) {
        // The finale still plays — just without the stats bar.
        console.log('week recap', err);
      }
    })();
    return () => {
      alive = false;
    };
  }, [weekId]);

  const run = React.useCallback(
    (from: number) => {
      t.value = from;
      t.value = withTiming(from + WEEK.RUN, {
        duration: WEEK.RUN,
        easing: Easing.linear,
      });
    },
    [t],
  );

  React.useEffect(() => {
    if (reduced) return;
    run(0);
    const hits = [0, 1, 2, 3].map(i =>
      setTimeout(
        () => Vibration.vibrate([0, 30]),
        WEEK.PANEL_T0 + i * WEEK.PANEL_STEP,
      ),
    );
    hits.push(
      setTimeout(() => Vibration.vibrate([0, 60, 60, 90]), WEEK.BANNER_T0),
    );
    timers.current = hits;
    return () => {
      hits.forEach(clearTimeout);
      cancelAnimation(t);
    };
  }, [reduced, run, t]);

  function onTap() {
    if (t.value < WEEK.END) {
      timers.current.forEach(clearTimeout);
      cancelAnimation(t);
      run(WEEK.END);
    } else {
      onClose();
    }
  }

  const pageTransform = useDerivedValue(() => {
    const o = thud(t.value);
    return [{translateX: o.x}, {translateY: o.y}];
  });
  const headerStyle = useAnimatedStyle(() => ({
    transform: [{translateY: track(HEADER_IN, t.value)}],
  }));
  const statsStyle = useAnimatedStyle(() => ({
    transform: [{translateY: track(STATS_IN, t.value)}],
  }));
  const blinkStyle = useAnimatedStyle(() => {
    const since = t.value - WEEK.STATS_T0 - 400;
    return {opacity: since < 0 ? 0 : Math.floor(since / 500) % 2 ? 0.25 : 1};
  });

  return (
    <Pressable
      style={styles.root}
      onPress={onTap}
      accessibilityRole="button"
      accessibilityLabel="Week clear — tap to continue">
      <Canvas style={{width: PAGE_W * scale, height: PAGE_H * scale}}>
        <Group transform={[{scale}]}>
          <Group transform={pageTransform}>
            <LayerView layer={PAGE_BG} t={t} clock={t} mode="normal" />
            {PANELS.map((p, i) => (
              <PanelView
                key={i}
                p={p}
                index={i}
                t={t}
                charT={charT}
                font={font}
              />
            ))}
            <LayerView layer={DIM} t={t} clock={t} mode="normal" />
          </Group>
          <BannerView t={t} font={bannerFont} subFont={subFont} />
          {CONFETTI.map((c, i) => (
            <LayerView key={i} layer={c} t={t} clock={t} mode="normal" />
          ))}
          <LayerView layer={FLASH} t={t} clock={t} mode="normal" />
          <LayerView layer={FLASH2} t={t} clock={t} mode="normal" />
        </Group>
      </Canvas>

      <Animated.View
        style={[styles.header, {paddingTop: insets.top + 10}, headerStyle]}>
        <AppText bold style={styles.kicker}>
          MISSION ACCOMPLISHED
        </AppText>
        <AppText bold style={styles.headline}>
          {recap ? weekHeader(recap) : 'WEEK CLEAR'}
        </AppText>
      </Animated.View>

      {recap && (
        <Animated.View
          style={[
            styles.stats,
            {paddingBottom: insets.bottom + 10},
            statsStyle,
          ]}>
          <View style={styles.statsRow}>
            {recapColumns(recap).map(c => (
              <View key={c.label} style={styles.statCol}>
                <AppText bold style={styles.statValue}>
                  {c.value}
                </AppText>
                <AppText bold style={styles.statLabel}>
                  {c.label}
                </AppText>
              </View>
            ))}
          </View>
          <Animated.View style={blinkStyle}>
            <AppText bold style={styles.tap}>
              TAP TO CLOSE
            </AppText>
          </Animated.View>
        </Animated.View>
      )}
    </Pressable>
  );
};

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: colors.ink,
    alignItems: 'center',
    justifyContent: 'center',
  },
  header: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    backgroundColor: colors.ink,
    paddingHorizontal: 16,
    paddingBottom: 10,
  },
  kicker: {color: colors.primary, fontSize: 11, letterSpacing: 2},
  headline: {color: colors.cream, fontSize: 18, letterSpacing: 2},
  stats: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: colors.ink,
    borderTopWidth: 3,
    borderTopColor: colors.primary,
    paddingHorizontal: 16,
    paddingTop: 10,
  },
  statsRow: {flexDirection: 'row'},
  statCol: {flex: 1},
  statValue: {color: colors.cream, fontSize: 22},
  statLabel: {color: colors.faint, fontSize: 9, letterSpacing: 1.8},
  tap: {
    color: colors.primary,
    fontSize: 9,
    letterSpacing: 2.4,
    textAlign: 'center',
    marginTop: 6,
  },
});

export default WeekFinale;
