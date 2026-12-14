import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import App from '../src/App.jsx';
import { CATALOGUES } from '../src/copy.js';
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

const baseRow = {
  id: 'n1',
  userId: 'alice',
  title: 'Standup',
  body: 'En 10 minutos',
  status: 'scheduled',
  scheduledAt: '2026-12-01T10:00:00Z',
  attempts: 2,
  maxAttempts: 5,
  deliveredAt: null,
  errorMessage: null,
  temporalWorkflowId: 'notification-n1',
};

function seed(rows) {
  listNotifications.mockResolvedValue({ ok: true, status: 200, data: rows });
}

describe('US6 i18n — Spanish/English switch (i18n.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    storage.clear();
    document.documentElement.lang = 'es';
    document.title = '';
    seed([baseRow]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('defaults to Spanish, shows both languages, and switches without reload', async () => {
    const user = userEvent.setup();
    render(<App />);

    expect(
      await screen.findByRole('heading', { name: 'Registro de envíos' }),
    ).toBeInTheDocument();
    expect(document.documentElement.lang).toBe('es');
    expect(
      screen.getByRole('button', { name: 'Español' }),
    ).toHaveTextContent('ES');
    expect(
      screen.getByRole('button', { name: 'Español' }),
    ).toHaveAttribute('aria-pressed', 'true');
    expect(
      screen.getByRole('button', { name: 'English' }),
    ).toHaveAttribute('aria-pressed', 'false');

    await user.click(screen.getByRole('button', { name: 'English' }));

    expect(
      await screen.findByRole('heading', { name: 'Submission log' }),
    ).toBeInTheDocument();
    expect(document.documentElement.lang).toBe('en');
    expect(document.title).toBe('Notifications — Submission log');
    expect(
      screen.getByRole('button', { name: 'English' }),
    ).toHaveAttribute('aria-pressed', 'true');
    expect(window.localStorage.getItem('locale')).toBe('en');
    expect(screen.getByRole('button', { name: 'Schedule' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Español' }));
    expect(
      await screen.findByRole('heading', { name: 'Registro de envíos' }),
    ).toBeInTheDocument();
    expect(document.documentElement.lang).toBe('es');
  });

  it('remembers the saved language on the next visit', async () => {
    window.localStorage.setItem('locale', 'en');
    render(<App />);

    expect(
      await screen.findByRole('heading', { name: 'Submission log' }),
    ).toBeInTheDocument();
    expect(document.documentElement.lang).toBe('en');
    expect(
      screen.getByRole('button', { name: 'English' }),
    ).toHaveAttribute('aria-pressed', 'true');
  });

  it('preserves the draft, filters, open dialog, and connection state while switching', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('Standup');

    const title = screen.getByLabelText('Título');
    fireEvent.change(title, { target: { value: 'Borrador sin enviar' } });
    fireEvent.change(screen.getByLabelText('Estado'), {
      target: { value: 'scheduled' },
    });

    await user.click(screen.getByRole('button', { name: /cancelar standup/i }));
    expect(
      screen.getByRole('heading', { name: '¿Cancelar esta notificación?' }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'English' }));

    expect(
      await screen.findByRole('heading', { name: 'Cancel this notification?' }),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Borrador sin enviar');
    expect(screen.getByLabelText('Status')).toHaveValue('scheduled');
    expect(screen.getByText('Live')).toBeInTheDocument();
    expect(screen.getAllByText('Scheduled').length).toBeGreaterThan(0);
    expect(screen.getByText(/Dec/)).toBeInTheDocument();
  });

  it('translates the announcement catalogue', () => {
    expect(CATALOGUES.es.ANNOUNCE_DELIVERED('Demo')).toBe('“Demo” entregada.');
    expect(CATALOGUES.en.ANNOUNCE_DELIVERED('Demo')).toBe('“Demo” delivered.');
  });

  it('does not leave application-owned Spanish strings in the English UI', async () => {
    window.localStorage.setItem('locale', 'en');
    render(<App />);
    await screen.findByRole('heading', { name: 'Submission log' });

    const text = document.body.textContent;
    for (const marker of [
      'Notificaciones',
      'Registro de envíos',
      'Programa un envío',
      'Todas',
      'En vivo',
      'Programada',
      'Cancelar',
      'Cerrar sesión',
      'Detalles técnicos',
      'Sin entregar',
    ]) {
      expect(text, `Spanish string leaked into English UI: ${marker}`).not.toContain(
        marker,
      );
    }
    expect(document.title).not.toMatch(/Notificaciones|Registro de envíos/);
  });
});
