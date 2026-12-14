import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import App from '../src/App.jsx';
import { listNotifications, cancelNotification } from '../src/api.js';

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

describe('US5 Keyboard — flujo completo sin ratón (keyboard.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    seed([]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('skip link is first in focus order, targets main, and moves focus without changing the URL', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    const skip = screen.getByRole('link', { name: /saltar al contenido principal/i });
    const main = screen.getByRole('main');

    expect(main).toHaveAttribute('id', 'main-content');
    expect(skip).toHaveAttribute('href', '#main-content');

    await user.tab();
    expect(skip).toHaveFocus();

    fireEvent.click(skip);
    expect(document.activeElement).toBe(main);
    expect(window.location.hash).toBe('');
  });

  it('invalid submit moves focus to the first field and associates its error', async () => {
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    const title = screen.getByLabelText(/título/i);
    fireEvent.click(screen.getByRole('button', { name: /^programar$/i }));

    expect(title).toHaveFocus();
    expect(title).toHaveAttribute('aria-invalid', 'true');

    const describedBy = title.getAttribute('aria-describedby');
    expect(describedBy).toBeTruthy();
    const message = document.getElementById(describedBy);
    expect(message).toBeInTheDocument();
    expect(message).toHaveTextContent(/título/i);
  });

  it('filter controls are reachable in visual order with the keyboard', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    const status = screen.getByLabelText(/estado/i);
    status.focus();
    await user.tab();
    expect(screen.getByLabelText(/desde/i)).toHaveFocus();
    await user.tab();
    expect(screen.getByLabelText(/hasta/i)).toHaveFocus();
  });

  it('cancel dialog contains Tab, closes with Escape, and returns focus to its trigger', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    const trigger = screen.getByRole('button', { name: /cancelar standup/i });
    trigger.focus();
    fireEvent.click(trigger);

    const dialog = await screen.findByRole('dialog');
    const keep = within(dialog).getByRole('button', { name: /conservar/i });
    const confirm = within(dialog).getByRole('button', { name: /confirmar/i });
    await waitFor(() => expect(keep).toHaveFocus());

    fireEvent.keyDown(keep, { key: 'Tab', shiftKey: true });
    expect(confirm).toHaveFocus();
    fireEvent.keyDown(confirm, { key: 'Tab' });
    expect(keep).toHaveFocus();

    fireEvent.keyDown(document.activeElement, { key: 'Escape' });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(trigger).toHaveFocus();
  });

  it('after a confirmed cancellation removes the trigger, focus stays inside the main content', async () => {
    cancelNotification.mockResolvedValue({ ok: true, status: 204 });
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    const trigger = screen.getByRole('button', { name: /cancelar standup/i });
    trigger.focus();
    fireEvent.click(trigger);

    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: /confirmar/i }));

    await waitFor(() =>
      expect(within(screen.getByText('Standup').closest('article')).getByText('Cancelada')).toBeInTheDocument(),
    );
    expect(screen.queryByRole('button', { name: /cancelar standup/i })).not.toBeInTheDocument();

    await waitFor(() => {
      expect(document.activeElement).not.toBe(document.body);
      expect(screen.getByRole('main')).toContainElement(document.activeElement);
    });
  });
});
