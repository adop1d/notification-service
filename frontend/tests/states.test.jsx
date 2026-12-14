import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, act, within } from '@testing-library/react';
import App from '../src/App.jsx';
import { scheduleNotification, cancelNotification, listNotifications } from '../src/api.js';

const auth = vi.hoisted(() => ({ signOut: vi.fn(), getToken: vi.fn() }));
const socket = vi.hoisted(() => ({
  status: 'connected',
  onOpen: null,
  onMessage: null,
  lastConnectedAt: null,
  retryCount: 0,
  retryNow: vi.fn(),
}));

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
  useNotificationSocket: vi.fn((userId, onMessage, onOpen) => {
    socket.onMessage = onMessage;
    socket.onOpen = onOpen;
    return {
      status: socket.status,
      lastConnectedAt: socket.lastConnectedAt,
      retryCount: socket.retryCount,
      retryNow: socket.retryNow,
    };
  }),
}));

vi.mock('../src/auth/AuthProvider.jsx', () => ({
  useAuth: () => ({
    enabled: true,
    sub: 'alice',
    user: { email: 'alice@example.com' },
    getToken: auth.getToken,
    signOut: auth.signOut,
  }),
}));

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

function localInput(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function fillForm({ title = 'Título', body = 'Cuerpo' } = {}) {
  fireEvent.change(screen.getByLabelText(/título/i), { target: { value: title } });
  fireEvent.change(screen.getByLabelText(/cuerpo/i), { target: { value: body } });
  fireEvent.change(screen.getByLabelText(/programar en/i), {
    target: { value: localInput(new Date(Date.now() + 3600000)) },
  });
}

function seed(rows) {
  listNotifications.mockResolvedValue({ ok: true, status: 200, data: rows });
}

describe('US3 States — loading, empty, filtered-empty, error, offline (states.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    socket.status = 'connected';
    socket.onOpen = null;
    socket.onMessage = null;
    socket.lastConnectedAt = null;
    socket.retryCount = 0;
    seed([]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders skeleton list (not premature empty state) during initial loading', () => {
    listNotifications.mockReturnValue(new Promise(() => {}));
    render(<App />);

    expect(screen.getByText(/cargando notificaciones/i)).toBeInTheDocument();
    expect(document.querySelector('[aria-busy="true"]')).toBeInTheDocument();
    expect(screen.queryByText(/aún no hay notificaciones/i)).not.toBeInTheDocument();
  });

  it('renders empty state with CTA focusing form title when account has no notifications', async () => {
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    fireEvent.click(screen.getByRole('button', { name: /programar una notificación/i }));
    expect(document.activeElement).toBe(screen.getByLabelText(/título/i));
  });

  it('renders filtered-empty state, and clear-all restores the list', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    const status = screen.getByLabelText(/estado/i);
    fireEvent.change(status, { target: { value: 'failed' } });
    const emptyState = (await screen.findByText(/no hay notificaciones que coincidan/i)).closest('div');

    fireEvent.click(within(emptyState).getByRole('button', { name: /limpiar filtros/i }));
    await screen.findByText('Standup');
    expect(status).toHaveValue('all');
  });

  it('shows list error state with Spanish message and retry preserving filters', async () => {
    listNotifications.mockResolvedValueOnce({ ok: false, status: 500, error: 'Server error' });
    render(<App />);

    await screen.findByText(/no pudimos cargar las notificaciones/i);
    expect(screen.getByRole('alert')).not.toHaveTextContent(/server error/i);
    expect(screen.getByRole('button', { name: /reintentar/i })).toBeInTheDocument();

    const status = screen.getByLabelText(/estado/i);
    fireEvent.change(status, { target: { value: 'delivered' } });
    listNotifications.mockResolvedValueOnce({ ok: false, status: 500, error: 'Server error' });
    fireEvent.click(screen.getByRole('button', { name: /reintentar/i }));

    await waitFor(() => expect(listNotifications).toHaveBeenCalledTimes(2));
    expect(status).toHaveValue('delivered');
  });

  it('keeps loaded rows visible when a background refresh fails', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    listNotifications.mockResolvedValueOnce({ ok: false, status: 0, error: 'Network error' });
    await act(async () => {
      await socket.onOpen?.();
    });

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/no pudimos cargar/i));
    expect(screen.getByText('Standup')).toBeInTheDocument();
  });

  it('shows schedule error and preserves draft', async () => {
    scheduleNotification.mockResolvedValueOnce({ ok: false, status: 500, error: 'No se pudo programar' });
    render(<App />);
    await waitFor(() => expect(listNotifications).toHaveBeenCalled());

    fillForm({ title: 'Borrador fallido' });
    fireEvent.click(screen.getByRole('button', { name: /^programar$/i }));

    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(/no pudimos programar|no se pudo programar/i),
    );
    expect(screen.getByLabelText(/título/i)).toHaveValue('Borrador fallido');
  });

  it('shows cancel error and preserves the row in place', async () => {
    seed([baseRow]);
    cancelNotification.mockResolvedValueOnce({ ok: false, status: 500, error: 'No se pudo cancelar' });
    render(<App />);
    await screen.findByText('Standup');

    fireEvent.click(screen.getByRole('button', { name: /cancelar/i }));
    await screen.findByRole('button', { name: /confirmar/i });
    fireEvent.click(screen.getByRole('button', { name: /confirmar/i }));

    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(/no se pudo cancelar|no pudimos cancelar/i),
    );
    expect(screen.getByText('Standup')).toBeInTheDocument();
    expect(
      within(screen.getByText('Standup').closest('article')).getByText('Programada'),
    ).toBeInTheDocument();
  });

  it('shows offline banner with retry action and keeps the list readable', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    act(() => {
      window.dispatchEvent(new Event('offline'));
    });

    await screen.findByText(/estás sin conexión/i);
    expect(screen.getByRole('button', { name: /reintentar ahora/i })).toBeInTheDocument();
    expect(screen.getByText('Standup')).toBeInTheDocument();
  });

  it('handles session expiry (401) during schedule — clears draft, Spanish re-auth notice', async () => {
    scheduleNotification.mockResolvedValueOnce({ ok: false, status: 401, error: 'Unauthorized' });
    render(<App />);
    await waitFor(() => expect(listNotifications).toHaveBeenCalled());

    fillForm({ title: 'Draft session expiry' });
    fireEvent.click(screen.getByRole('button', { name: /^programar$/i }));

    await waitFor(() => expect(screen.getByText(/sesión expiró/i)).toBeInTheDocument());
    expect(screen.getByLabelText(/título/i)).toHaveValue('');
    expect(document.body).not.toHaveTextContent('Draft session expiry');
    expect(auth.signOut).toHaveBeenCalled();
  });

  it('updates one row, highlights it, and announces a live delivery once', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    const delivered = {
      ...baseRow,
      status: 'delivered',
      deliveredAt: '2026-12-01T10:00:05Z',
    };
    act(() => socket.onMessage?.(delivered));

    const row = document.querySelector('.notification-item');
    await waitFor(() => expect(within(row).getByText('Entregada')).toBeInTheDocument());
    expect(row.className).toMatch(/notification-item--highlight/);
    // One ledger row; the toast repeats the title elsewhere on screen.
    expect(document.querySelectorAll('.notification-item')).toHaveLength(1);

    const polite = document.getElementById('polite-announcements');
    expect(polite).toHaveTextContent('“Standup” entregada.');
    expect(await screen.findByText('Notificación entregada')).toBeInTheDocument();
  });

  it('does not announce the initial list load as a live delivery', async () => {
    seed([{ ...baseRow, status: 'delivered', deliveredAt: '2026-12-01T10:00:05Z' }]);
    render(<App />);
    const title = await screen.findByText('Standup');
    expect(within(title.closest('article')).getByText('Entregada')).toBeInTheDocument();

    expect(document.getElementById('polite-announcements')).toHaveTextContent('');
  });

  it('ignores duplicate live messages without duplicating the row or announcement', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    const delivered = { ...baseRow, status: 'delivered' };
    act(() => socket.onMessage?.(delivered));
    act(() => socket.onMessage?.(delivered));

    await waitFor(() =>
      expect(within(document.querySelector('.notification-item')).getByText('Entregada')).toBeInTheDocument(),
    );
    expect(document.querySelectorAll('.notification-item')).toHaveLength(1);
    const text = document.getElementById('polite-announcements').textContent;
    expect(text.match(/entregada/gi)).toHaveLength(1);
  });

  it('reconciles on socket open without clearing filters or the draft', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    fireEvent.change(screen.getByLabelText(/desde/i), {
      target: { value: '2026-11-01T00:00' },
    });
    fireEvent.change(screen.getByLabelText(/título/i), { target: { value: 'Borrador vivo' } });

    listNotifications.mockResolvedValueOnce({
      ok: true,
      status: 200,
      data: [{ ...baseRow, status: 'delivered', deliveredAt: '2026-12-01T10:00:05Z' }],
    });
    await act(async () => {
      await socket.onOpen?.();
    });

    await waitFor(() =>
      expect(within(screen.getByText('Standup').closest('article')).getByText('Entregada')).toBeInTheDocument(),
    );
    expect(screen.getByLabelText(/desde/i)).toHaveValue('2026-11-01T00:00');
    expect(screen.getByLabelText(/título/i)).toHaveValue('Borrador vivo');
    expect(listNotifications).toHaveBeenCalledTimes(2);
  });

  it('handles session expiry (401) during cancellation — clears row state, keeps filters', async () => {
    seed([baseRow]);
    cancelNotification.mockResolvedValueOnce({ ok: false, status: 401, error: 'Unauthorized' });
    render(<App />);
    await screen.findByText('Standup');

    const status = screen.getByLabelText(/estado/i);
    fireEvent.change(status, { target: { value: 'scheduled' } });

    fireEvent.click(screen.getByRole('button', { name: /cancelar/i }));
    await screen.findByRole('button', { name: /confirmar/i });
    fireEvent.click(screen.getByRole('button', { name: /confirmar/i }));

    await waitFor(() => expect(screen.getByText(/sesión expiró/i)).toBeInTheDocument());
    expect(screen.getByText('Standup')).toBeInTheDocument();
    expect(status).toHaveValue('scheduled');
    expect(auth.signOut).toHaveBeenCalled();
  });

  it('paginates the activity and returns to page one when filters change', async () => {
    const rows = Array.from({ length: 9 }, (_, index) => ({
      ...baseRow,
      id: `n${index + 1}`,
      title: `Aviso ${index + 1}`,
      temporalWorkflowId: `workflow-${index + 1}`,
    }));
    seed(rows);
    render(<App />);

    await screen.findByText('Aviso 1');
    expect(screen.queryByText('Aviso 9')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent(
      'Página 1 de 2 · 1–8 de 9',
    );

    fireEvent.click(screen.getByRole('button', { name: 'Página siguiente' }));

    expect(await screen.findByText('Aviso 9')).toBeInTheDocument();
    expect(screen.queryByText('Aviso 1')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent(
      'Página 2 de 2 · 9–9 de 9',
    );

    fireEvent.change(screen.getByLabelText(/estado/i), {
      target: { value: 'scheduled' },
    });

    expect(await screen.findByText('Aviso 1')).toBeInTheDocument();
    expect(screen.queryByText('Aviso 9')).not.toBeInTheDocument();
  });
});
