import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { sileo } from 'sileo';

// Testing Library's waitFor only advances fake timers when a Jest-compatible
// global exists. Vitest provides the same timer API under `vi`.
if (typeof globalThis.jest === 'undefined') {
  globalThis.jest = vi;
}

// jsdom does not implement ResizeObserver; Sileo uses it when a toast mounts.
if (typeof globalThis.ResizeObserver !== 'function') {
  globalThis.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
}

// jsdom does not implement matchMedia; Sileo reads it during mount.
if (typeof window !== 'undefined' && typeof window.matchMedia !== 'function') {
  window.matchMedia = (query) => ({
    matches: false,
    media: query,
    onchange: null,
    addEventListener() {},
    removeEventListener() {},
    addListener() {},
    removeListener() {},
    dispatchEvent() {
      return false;
    },
  });
}

afterEach(() => {
  // Sileo keeps toasts in a module-level store; clear them so one test's
  // delivery toast does not leak into the next.
  sileo.clear();
  cleanup();
});
