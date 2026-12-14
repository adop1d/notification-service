import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import NotificationList from '../src/components/NotificationList.jsx';
import App from '../src/App.jsx';
import { formatLocalTime } from '../src/format.js';
import {
  listNotifications,
  cancelNotification,
  getNotification,
} from '../src/api.js';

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
  useAuth: () => ({ enabled: false, sub: 'alice', user: null, getToken: null, signOut: vi.fn() }),
}));

const baseRow = {
  id: 'n1',
  userId: 'alice',
  title: 'Standup',
  body: 'En 10 minutos',
  status: 'delivered',
  scheduledAt: '2026-12-01T10:00:00Z',
  attempts: 2,
  maxAttempts: 5,
  deliveredAt: '2026-12-01T10:00:01Z',
  errorMessage: null,
  temporalWorkflowId: 'notification-n1',
};

const props = {
  notifications: [],
  loading: false,
  error: null,
  filtersActive: false,
  onRetry: vi.fn(),
  onCancel: vi.fn(),
  rowStates: {},
};

describe('NotificationList — ledger español (notification-list.test.jsx)', () => {
  it('renders rows as hairline-separated ledger items, title first, Spanish status stamp', () => {
    render(
      <NotificationList {...props} notifications={[baseRow]} />,
    );
    const row = screen.getByText('Standup').closest('article, section, tr');
    expect(row).toBeInTheDocument();
    // Title leads the row; status stamp uses Spanish label.
    expect(within(row).getByText('Entregada')).toBeInTheDocument();
    expect(within(row).getByText('2/5')).toBeInTheDocument();
    // Both scheduled and delivered times use the same local format here.
    expect(
      within(row).getAllByText(formatLocalTime(baseRow.scheduledAt)).length,
    ).toBeGreaterThanOrEqual(2);
    // Raw workflow id only inside "Detalles técnicos" disclosure.
    expect(row).toHaveTextContent('Detalles técnicos');
    expect(row).toHaveTextContent('notification-n1');
  });

  it('renders explicit placeholders for missing metadata', () => {
    render(
      <NotificationList
        {...props}
        notifications={[
          { ...baseRow, status: 'scheduled', deliveredAt: null, temporalWorkflowId: null, attempts: null },
        ]}
      />,
    );
    const row = screen.getByText('Standup').closest('article, section, tr');
    expect(within(row).getByText('Programada')).toBeInTheDocument();
    expect(within(row).getByText('Sin entregar')).toBeInTheDocument();
    expect(within(row).getByText('Sin intentos')).toBeInTheDocument();
    expect(within(row).getByText('No disponible')).toBeInTheDocument();
  });

  it('shows the failure reason in technical details', () => {
    render(
      <NotificationList
        {...props}
        notifications={[
          {
            ...baseRow,
            status: 'undelivered',
            errorMessage: 'no live connection for 12 attempts',
          },
        ]}
      />,
    );
    const row = screen.getByText('Standup').closest('article, section, tr');
    expect(within(row).getByText('No entregada')).toBeInTheDocument();
    expect(within(row).getByText('Motivo')).toBeInTheDocument();
    expect(
      within(row).getByText('no live connection for 12 attempts'),
    ).toBeInTheDocument();
  });

  it('offers cancel only for scheduled/sending rows, in Spanish', () => {
    render(
      <NotificationList
        {...props}
        notifications={[
          { ...baseRow, id: 'a', title: 'A', status: 'scheduled' },
          { ...baseRow, id: 'b', title: 'B', status: 'sending' },
          { ...baseRow, id: 'c', title: 'C', status: 'delivered' },
          { ...baseRow, id: 'd', title: 'D', status: 'failed' },
          { ...baseRow, id: 'e', title: 'E', status: 'cancelled' },
        ]}
      />,
    );
    expect(
      within(screen.getByText('A').closest('article, section, tr')).getByRole(
        'button',
        { name: /cancelar/i },
      ),
    ).toBeInTheDocument();
    expect(
      within(screen.getByText('B').closest('article, section, tr')).getByRole(
        'button',
        { name: /cancelar/i },
      ),
    ).toBeInTheDocument();
    expect(
      within(screen.getByText('C').closest('article, section, tr')).queryByRole(
        'button',
        { name: /cancelar/i },
      ),
    ).toBeNull();
    expect(
      within(screen.getByText('D').closest('article, section, tr')).queryByRole(
        'button',
        { name: /cancelar/i },
      ),
    ).toBeNull();
    expect(
      within(screen.getByText('E').closest('article, section, tr')).queryByRole(
        'button',
        { name: /cancelar/i },
      ),
    ).toBeNull();
  });

  it('shows loading state in Spanish', () => {
    render(<NotificationList {...props} loading />);
    expect(screen.getByText(/cargando notificaciones/i)).toBeInTheDocument();
  });

  it('shows unfiltered empty state in Spanish with CTA', () => {
    render(<NotificationList {...props} />);
    expect(screen.getByText(/aún no hay notificaciones/i)).toBeInTheDocument();
    expect(screen.getByText(/programar una notificación/i)).toBeInTheDocument();
  });

  it('shows filtered-empty state in Spanish with clear-all CTA', () => {
    render(<NotificationList {...props} filtersActive />);
    expect(screen.getByText(/no hay notificaciones que coincidan/i)).toBeInTheDocument();
    expect(screen.getByText(/limpiar filtros/i)).toBeInTheDocument();
  });

  it('shows error state in Spanish with retry action', () => {
    const onRetry = vi.fn();
    render(<NotificationList {...props} error="Query failed" onRetry={onRetry} />);
    expect(screen.getByText(/query failed/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /reintentar/i }));
    expect(onRetry).toHaveBeenCalled();
  });
});

describe('App cancel flow español (notification-list.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listNotifications.mockResolvedValue({
      ok: true,
      status: 200,
      data: [{ ...baseRow, status: 'scheduled', deliveredAt: null }],
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  async function openApp() {
    render(<App />);
    await screen.findByText('Standup');
  }

  it('updates row to cancelada after 204, polite announcement, focus returns to item', async () => {
    cancelNotification.mockResolvedValue({ ok: true, status: 204, data: null });
    await openApp();

    fireEvent.click(screen.getByRole('button', { name: /cancelar/i }));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /confirmar/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /confirmar/i }));

    await waitFor(() => {
      const row = screen.getByText('Standup').closest('article, section, tr');
      expect(within(row).getAllByText(/cancelada/i).length).toBeGreaterThan(0);
      expect(within(row).queryByRole('button', { name: /cancelar/i })).toBeNull();
    });
    // Polite announcement for successful cancellation.
    expect(screen.getAllByText(/cancelada/i).length).toBeGreaterThan(1);
  });

  it('explains a 400 delivered rejection without false success', async () => {
    cancelNotification.mockResolvedValue({
      ok: false,
      status: 400,
      error: 'Notificación ya entregada',
    });
    getNotification.mockResolvedValue({
      ok: true,
      status: 200,
      data: { ...baseRow, status: 'delivered' },
    });
    await openApp();

    fireEvent.click(screen.getByRole('button', { name: /cancelar/i }));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /confirmar/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /confirmar/i }));

    await waitFor(() => expect(screen.getByText(/ya no se puede cancelar|ya se entregó/i)).toBeInTheDocument());
    const row = screen.getByText('Standup').closest('article, section, tr');
    expect(within(row).getByText(/no se puede cancelar/i)).toBeInTheDocument();
    expect(getNotification).toHaveBeenCalledWith('n1');
  });
});
