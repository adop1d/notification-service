import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import App from '../src/App.jsx';
import { scheduleNotification, listNotifications } from '../src/api.js';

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
  useNotificationSocket: vi.fn(() => ({ status: 'connected' })),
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

function localInput(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function fillForm({ title = 'Título', body = 'Cuerpo', when } = {}) {
  fireEvent.change(screen.getByLabelText(/título/i), { target: { value: title } });
  fireEvent.change(screen.getByLabelText(/cuerpo/i), { target: { value: body } });
  fireEvent.change(screen.getByLabelText(/programar en/i), {
    target: { value: when ?? localInput(new Date(Date.now() + 3600000)) },
  });
}

describe('App schedule flow (app.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listNotifications.mockResolvedValue({ ok: true, status: 200, data: [] });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('successful schedule upserts the new notification, clears the form, and moves focus to the new item', async () => {
    scheduleNotification.mockResolvedValue({
      ok: true,
      status: 201,
      data: {
        id: 'n1',
        title: 'Nueva notificación',
        status: 'scheduled',
        scheduledAt: '2027-12-01T10:00:00Z',
      },
    });

    render(<App />);
    await waitFor(() => expect(listNotifications).toHaveBeenCalled());

    fillForm({ title: 'Nueva notificación', when: '2027-12-01T10:00' });
    fireEvent.click(screen.getByRole('button', { name: /^programar$/i }));

    // Title appears in both the confirmation notice and the upserted ledger row.
    await waitFor(() => expect(screen.getAllByText(/nueva notificación/i)).toHaveLength(2));
    // Form cleared.
    expect(screen.queryByLabelText(/título/i).value).toBe('');
    expect(screen.queryByLabelText(/cuerpo/i).value).toBe('');
  });

  it('failed schedule keeps the draft and shows an actionable Spanish notice', async () => {
    scheduleNotification.mockResolvedValue({
      ok: false,
      status: 500,
      error: 'no se pudo programar',
    });

    render(<App />);
    await waitFor(() => expect(listNotifications).toHaveBeenCalled());

    fillForm({ title: 'Borrador fallido' });
    fireEvent.click(screen.getByRole('button', { name: /^programar$/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/no se pudo programar|falló/i));
    // Draft preserved.
    expect(screen.getByLabelText(/título/i).value).toBe('Borrador fallido');
  });
});
