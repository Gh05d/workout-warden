// src/components/SoundToggleButton.tsx
//
// Home switch for the celebration sound — the only mute: the phone lives on
// vibrate, so the ringer mode deliberately doesn't silence celebrations.
// Persisted in `settings` (SOUND_SETTING_KEY); CelebrationProvider restores
// it at app start, this button flips it live.

import React from 'react';

import TacticalButton from './TacticalButton';
import {
  getDBConnection,
  getSetting,
  setSetting,
} from '../common/databaseService';
import {
  SOUND_SETTING_KEY,
  setSoundEnabled,
  soundEnabledFromSetting,
} from '../celebration/sound';

interface Props {
  onError: (message: string) => void;
}

const SoundToggleButton: React.FC<Props> = ({onError}) => {
  const [soundOn, setSoundOn] = React.useState(true);

  React.useEffect(() => {
    (async () => {
      try {
        const db = await getDBConnection();
        setSoundOn(
          soundEnabledFromSetting(await getSetting(db, SOUND_SETTING_KEY)),
        );
      } catch (err) {
        console.log('sound setting', err);
      }
    })();
  }, []);

  async function toggle() {
    const next = !soundOn;
    setSoundOn(next);
    setSoundEnabled(next);
    try {
      const db = await getDBConnection();
      await setSetting(db, SOUND_SETTING_KEY, next ? '1' : '0');
    } catch (err) {
      onError((err as Error).message);
    }
  }

  return (
    <TacticalButton
      title={soundOn ? 'Sound: On' : 'Sound: Off'}
      icon={soundOn ? 'volume-up' : 'volume-off'}
      variant={soundOn ? 'dark' : 'outline'}
      fullWidth
      onPress={toggle}
    />
  );
};

export default SoundToggleButton;
