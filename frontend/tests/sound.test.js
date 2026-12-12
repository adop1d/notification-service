import { describe, it, expect, vi } from 'vitest';
import { playDeliveryChime } from '../src/sound.js';

function fakeAudioContext() {
  return {
    state: 'running',
    currentTime: 0,
    destination: {},
    resume: vi.fn(),
    createOscillator: vi.fn(() => ({
      type: '',
      frequency: { value: 0 },
      connect: vi.fn((target) => target),
      start: vi.fn(),
      stop: vi.fn(),
    })),
    createGain: vi.fn(() => ({
      gain: { setValueAtTime: vi.fn(), exponentialRampToValueAtTime: vi.fn() },
      connect: vi.fn((target) => target),
    })),
  };
}

describe('playDeliveryChime', () => {
  it('does nothing when the browser has no AudioContext', () => {
    const original = window.AudioContext;
    delete window.AudioContext;
    try {
      expect(() => playDeliveryChime()).not.toThrow();
    } finally {
      window.AudioContext = original;
    }
  });

  it('schedules two notes on the audio context', () => {
    const ctx = fakeAudioContext();
    window.AudioContext = vi.fn(() => ctx);
    try {
      playDeliveryChime();
      expect(ctx.createOscillator).toHaveBeenCalledTimes(2);
      expect(ctx.createGain).toHaveBeenCalledTimes(2);
    } finally {
      delete window.AudioContext;
    }
  });
});
