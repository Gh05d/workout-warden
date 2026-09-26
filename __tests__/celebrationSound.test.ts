const mockVibrate = jest.fn();
jest.mock('react-native', () => ({
  NativeModules: {},
  Platform: {OS: 'ios'},
  Vibration: {vibrate: (p: number[]) => mockVibrate(p)},
}));

import {
  CUE_RUNNER,
  playSound,
  preloadCelebrationSounds,
  stopAllSounds,
} from '../src/celebration/sound';

describe('celebration sound bridge without a native module (iOS / Jest)', () => {
  it('is a silent no-op', () => {
    expect(() => {
      preloadCelebrationSounds(['cel_kira1']);
      playSound('cel_kira1');
      stopAllSounds();
    }).not.toThrow();
  });

  it('still vibrates through the cue runner', () => {
    CUE_RUNNER.vibrate([0, 80]);
    expect(mockVibrate).toHaveBeenCalledWith([0, 80]);
  });
});
