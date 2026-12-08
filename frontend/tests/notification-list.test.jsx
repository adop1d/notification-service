import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import NotificationList from '../src/components/NotificationList.jsx';
import App from '../src/App.jsx';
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
}));

vi.mock('../src/useNotificationSocket.js', () => ({
  configureSocket: vi.fn(),
  useNotificationSocket: vi.fn(() => 'connected'),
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

const baseRow = {
  id: 'n1',
  userId: 'alice',
  title: 'Standup',
  body: 'In 10 minutes',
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

describe('NotificationList', () => {
  it('renders the row fields and local times', () => {
    render(<NotificationList {...props} notifications={[baseRow]} />);
    const row = screen.getByText('Standup').closest('tr');
    expect(within(row).getByText('delivered')).toBeInTheDocument();
    expect(within(row).getByText('2/5')).toBeInTheDocument();
    expect(within(row).getByText(new Date(baseRow.scheduledAt).toLocaleString())).toBeInTheDocument();
    expect(within(row).getByText(new Date(baseRow.deliveredAt).toLocaleString())).toBeInTheDocument();
    expect(within(row).getByText('notification-n1')).toBeInTheDocument();
  });

  it('renders an em dash for null deliveredAt and temporalWorkflowId', () => {
    render(
      <NotificationList
        {...props}
        notifications={[{ ...baseRow, status: 'scheduled', deliveredAt: null, temporalWorkflowId: null }]}
      />,
    );
    const row = screen.getByText('Standup').closest('tr');
    expect(within(row).getAllByText('—')).toHaveLength(2);
  });

  it('offers cancel only for scheduled and sending rows', () => {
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
    expect(within(screen.getByText('A').closest('tr')).getByRole('button', { name: /cancel/i })).toBeInTheDocument();
    expect(within(screen.getByText('B').closest('tr')).getByRole('button', { name: /cancel/i })).toBeInTheDocument();
    expect(within(screen.getByText('C').closest('tr')).queryByRole('button', { name: /cancel/i })).toBeNull();
    expect(within(screen.getByText('D').closest('tr')).queryByRole('button', { name: /cancel/i })).toBeNull();
    expect(within(screen.getByText('E').closest('tr')).queryByRole('button', { name: /cancel/i })).toBeNull();
  });

  it('shows a loading state', () => {
    render(<NotificationList {...props} loading />);
    expect(screen.getByText(/loading notifications/i)).toBeInTheDocument();
  });

  it('shows the unfiltered empty state', () => {
    render(<NotificationList {...props} />);
    expect(screen.getByText(/no notifications yet/i)).toBeInTheDocument();
  });

  it('shows a distinct filtered-empty state', () => {
    render(<NotificationList {...props} filtersActive />);
    expect(screen.getByText(/no notifications match/i)).toBeInTheDocument();
  });

  it('shows an error with a retry action', () => {
    const onRetry = vi.fn();
    render(<NotificationList {...props} error="Query failed" onRetry={onRetry} />);
    expect(screen.getByText('Query failed')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /retry/i }));
    expect(onRetry).toHaveBeenCalled();
  });
});

describe('App cancel flow', () => {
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

  it('updates the row to cancelled after a 204 and removes the cancel action', async () => {
    cancelNotification.mockResolvedValue({ ok: true, status: 204, data: null });
    await openApp();

    fireEvent.click(screen.getByRole('button', { name: /cancel/i }));

    await waitFor(() => {
      const row = screen.getByText('Standup').closest('tr');
      expect(within(row).getByText('cancelled')).toBeInTheDocument();
      expect(within(row).queryByRole('button', { name: /cancel/i })).toBeNull();
    });
  });

  it('explains a 400 cancel and refreshes the row', async () => {
    cancelNotification.mockResolvedValue({
      ok: false,
      status: 400,
      error: 'Notification not in cancellable state',
    });
    getNotification.mockResolvedValue({
      ok: true,
      status: 200,
      data: { ...baseRow, status: 'delivered' },
    });
    await openApp();

    fireEvent.click(screen.getByRole('button', { name: /cancel/i }));

    await waitFor(() => expect(screen.getByText(/can no longer be cancelled/i)).toBeInTheDocument());
    const row = screen.getByText('Standup').closest('tr');
    expect(within(row).getByText('delivered')).toBeInTheDocument();
    expect(getNotification).toHaveBeenCalledWith('n1');
  });
});
