import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';

// Testing Library's waitFor only advances fake timers when a Jest-compatible
// global exists. Vitest provides the same timer API under `vi`.
if (typeof globalThis.jest === 'undefined') {
  globalThis.jest = vi;
}

afterEach(() => cleanup());
