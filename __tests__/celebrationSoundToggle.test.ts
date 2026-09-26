const mockPlay = jest.fn();
jest.mock('react-native', () => ({
  NativeModules: {
    CelebrationSound: {
      preload: jest.fn(),
      play: (name: string) => mockPlay(name),
      stopAll: jest.fn(),
      fadeOutAll: jest.fn(),
    },
  },
  Platform: {OS: 'android'},
  Vibration: {vibrate: jest.fn()},
}));

import {
  playSound,
  setSoundEnabled,
  soundEnabledFromSetting,
} from '../src/celebration/sound';

describe('in-app sound switch', () => {
  beforeEach(() => mockPlay.mockClear());

  it('plays clips while enabled', () => {
    setSoundEnabled(true);
    playSound('cel_kira1');
    expect(mockPlay).toHaveBeenCalledWith('cel_kira1');
  });

  it('never reaches the native module while disabled', () => {
    setSoundEnabled(false);
    playSound('cel_kira1');
    expect(mockPlay).not.toHaveBeenCalled();
    setSoundEnabled(true);
  });
});

describe('soundEnabledFromSetting', () => {
  it('defaults to on when nothing is stored yet', () => {
    expect(soundEnabledFromSetting(null)).toBe(true);
  });

  it('reads the stored flag', () => {
    expect(soundEnabledFromSetting('0')).toBe(false);
    expect(soundEnabledFromSetting('1')).toBe(true);
  });
});
