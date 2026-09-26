// src/celebration/CelebrationProvider.tsx
//
// Hosts the celebrations in a transparent RN <Modal>. It must be a Modal, not
// an absolute overlay: a native Modal layers above the whole host view, so an
// overlay would be invisible when a day is finished from the Weeks
// session-detail modal. One show at a time — a second event is dropped.

import React from 'react';
import {Modal} from 'react-native';

import {ALL_SOUNDS} from './cues';
import {preloadCelebrationSounds} from './sound';
import DayCelebration from './DayCelebration';
import WeekFinale from './WeekFinale';
import {
  createGate,
  createScenePicker,
  type CelebrationEvent,
  type DayScene,
} from './scenes';

/** The activity sheet is itself a Modal; opening ours while it is still
 * animating out stacks two Modal transitions, which Android handles badly.
 * Tune on device. */
const ACTIVITY_OPEN_DELAY_MS = 350;

type Active = {kind: 'day'; scene: DayScene} | {kind: 'week'; weekId: number};

const CelebrationContext = React.createContext<(e: CelebrationEvent) => void>(
  () => {},
);

export function useCelebrate(): (e: CelebrationEvent) => void {
  return React.useContext(CelebrationContext);
}

export const CelebrationProvider: React.FC<{children: React.ReactNode}> = ({
  children,
}) => {
  const [active, setActive] = React.useState<Active | null>(null);
  const gate = React.useRef(createGate()).current;
  const picker = React.useRef(createScenePicker()).current;
  // Decode the clips at app start, long before the first celebration.
  React.useEffect(() => preloadCelebrationSounds(ALL_SOUNDS), []);

  const celebrate = React.useCallback(
    (e: CelebrationEvent) => {
      if (!gate.tryOpen()) return;
      const show = () =>
        setActive(
          e.kind === 'week'
            ? {kind: 'week', weekId: e.weekId}
            : {kind: 'day', scene: picker.pick(e)},
        );
      if (e.kind === 'activity') setTimeout(show, ACTIVITY_OPEN_DELAY_MS);
      else show();
    },
    [gate, picker],
  );

  const close = React.useCallback(() => {
    setActive(null);
    gate.release();
  }, [gate]);

  return (
    <CelebrationContext.Provider value={celebrate}>
      {children}
      <Modal
        visible={active != null}
        transparent
        statusBarTranslucent
        animationType="none"
        onRequestClose={close}>
        {active?.kind === 'day' && (
          <DayCelebration scene={active.scene} onClose={close} />
        )}
        {active?.kind === 'week' && (
          <WeekFinale weekId={active.weekId} onClose={close} />
        )}
      </Modal>
    </CelebrationContext.Provider>
  );
};
