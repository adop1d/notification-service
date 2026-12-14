import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import App from '../src/App.jsx';
import { listNotifications } from '../src/api.js';

vi.mock('../src/api.js', () => ({
  configureApi: vi.fn(),
  scheduleNotification: vi.fn(),
  listNotifications: vi.fn(),
  getNotification: vi.fn(),
  cancelNotification: vi.fn(),
  getDeliveryDestinations: vi.fn().mockResolvedValue({ ok: true, data: { destinations: [] } }),
  putEmailConsent: vi.fn(),
  deleteEmailConsent: vi.fn(),
  putWebPushToken: vi.fn(),
  deleteWebPushToken: vi.fn(),
}));

vi.mock('../src/useNotificationSocket.js', () => ({
  configureSocket: vi.fn(),
  useNotificationSocket: vi.fn(() => ({
    status: 'connected',
    lastConnectedAt: null,
    retryCount: 0,
    retryNow: vi.fn(),
  })),
}));

vi.mock('../src/auth/AuthProvider.jsx', () => ({
  useAuth: () => ({
    enabled: false,
    sub: 'alice',
    user: null,
    getToken: null,
    signOut: vi.fn(),
  }),
}));

const storage = new Map();
const localStorageMock = {
  getItem: (key) => (storage.has(key) ? storage.get(key) : null),
  setItem: (key, value) => storage.set(key, String(value)),
  removeItem: (key) => storage.delete(key),
  clear: () => storage.clear(),
};
Object.defineProperty(window, 'localStorage', {
  value: localStorageMock,
  configurable: true,
});

describe('Theme toggle', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
    listNotifications.mockResolvedValue({ ok: true, status: 200, data: [] });
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  it('switches between light and dark, updates the label, and persists the choice', async () => {
    const user = userEvent.setup();
    render(<App />);

    const toDark = await screen.findByRole('button', {
      name: 'Cambiar a modo oscuro',
    });
    await user.click(toDark);

    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(window.localStorage.getItem('theme')).toBe('dark');
    expect(
      screen.getByRole('button', { name: 'Cambiar a modo claro' }),
    ).toBeInTheDocument();

    await user.click(
      screen.getByRole('button', { name: 'Cambiar a modo claro' }),
    );

    expect(document.documentElement.dataset.theme).toBe('light');
    expect(window.localStorage.getItem('theme')).toBe('light');
    expect(
      screen.getByRole('button', { name: 'Cambiar a modo oscuro' }),
    ).toBeInTheDocument();
  });

  it('starts in the persisted theme', async () => {
    window.localStorage.setItem('theme', 'dark');
    document.documentElement.dataset.theme = 'dark';
    render(<App />);

    expect(
      await screen.findByRole('button', { name: 'Cambiar a modo claro' }),
    ).toBeInTheDocument();
  });
});
