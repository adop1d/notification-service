import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, act, within } from '@testing-library/react';
import axe from 'axe-core';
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

/* jsdom has no layout engine, so color contrast cannot be measured reliably.
   Every other axe rule (landmarks, ARIA, names, roles, labels) still runs. */
async function axeViolations(container) {
  const { violations } = await axe.run(container, {
    rules: { 'color-contrast': { enabled: false } },
  });
  return violations.map((violation) => ({
    id: violation.id,
    help: violation.help,
    targets: violation.nodes.map((node) => node.target.join(' ')),
  }));
}

function expectClean(violations) {
  expect(violations, JSON.stringify(violations, null, 2)).toEqual([]);
}

function headingLevels() {
  return screen
    .getAllByRole('heading')
    .map((heading) => Number(heading.tagName.slice(1)));
}

describe('US5 Accessibility — axe y estructura (a11y.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    document.documentElement.lang = 'es';
    document.title = 'Notificaciones — Registro de envíos';
    seed([]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('ready state with notifications has no axe violations', async () => {
    seed([baseRow]);
    const { container } = render(<App />);
    await screen.findByText('Standup');
    expectClean(await axeViolations(container));
  });

  it('loading skeleton has no axe violations', async () => {
    listNotifications.mockReturnValue(new Promise(() => {}));
    const { container } = render(<App />);
    expect(screen.getByText(/cargando notificaciones/i)).toBeInTheDocument();
    expectClean(await axeViolations(container));
  });

  it('empty state has no axe violations', async () => {
    const { container } = render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);
    expectClean(await axeViolations(container));
  });

  it('filtered-empty state has no axe violations', async () => {
    seed([baseRow]);
    const { container } = render(<App />);
    await screen.findByText('Standup');
    fireEvent.change(screen.getByLabelText(/estado/i), { target: { value: 'failed' } });
    await screen.findByText(/no hay notificaciones que coincidan/i);
    expectClean(await axeViolations(container));
  });

  it('list error state has no axe violations', async () => {
    listNotifications.mockResolvedValueOnce({ ok: false, status: 500, error: 'Server error' });
    const { container } = render(<App />);
    await screen.findByText(/no pudimos cargar las notificaciones/i);
    expectClean(await axeViolations(container));
  });

  it('offline state has no axe violations', async () => {
    seed([baseRow]);
    const { container } = render(<App />);
    await screen.findByText('Standup');
    act(() => {
      window.dispatchEvent(new Event('offline'));
    });
    await screen.findByText(/estás sin conexión/i);
    expectClean(await axeViolations(container));
  });

  it('exposes one main landmark, one h1, and a logical heading order', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    expect(screen.getAllByRole('main')).toHaveLength(1);
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);

    const levels = headingLevels();
    expect(levels[0]).toBe(1);
    levels.slice(1).forEach((level, index) => {
      expect(level - levels[index]).toBeLessThanOrEqual(1);
    });
  });

  it('labels every form control', async () => {
    seed([baseRow]);
    const { container } = render(<App />);
    await screen.findByText('Standup');

    const controls = container.querySelectorAll('input, select, textarea');
    expect(controls.length).toBeGreaterThan(0);
    controls.forEach((control) => {
      expect(
        control.labels?.length > 0 ||
          control.getAttribute('aria-label') ||
          control.getAttribute('aria-labelledby'),
      ).toBeTruthy();
    });
  });

  it('does not point form fields at error descriptions that are not rendered', async () => {
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    document.body.querySelectorAll('[aria-describedby]').forEach((control) => {
      control
        .getAttribute('aria-describedby')
        .split(/\s+/)
        .forEach((id) => {
          expect(document.getElementById(id)).toBeInTheDocument();
        });
    });
  });

  it('conveys status with text and an icon, not color alone', async () => {
    seed([baseRow]);
    render(<App />);
    const title = await screen.findByText('Standup');
    const row = title.closest('article');

    expect(within(row).getByText('Programada')).toBeInTheDocument();
    expect(row.querySelector('svg[aria-hidden="true"]')).toBeTruthy();
  });

  it('cancellation dialog has an accessible name and description', async () => {
    seed([baseRow]);
    render(<App />);
    await screen.findByText('Standup');

    fireEvent.click(screen.getByRole('button', { name: /cancelar standup/i }));
    const dialog = await screen.findByRole('dialog');

    expect(dialog).toHaveAccessibleName(/¿cancelar esta notificación\?/i);
    expect(dialog).toHaveAccessibleDescription(/se cancelará “standup”/i);
  });

  it('uses polite and assertive live regions for announcements', async () => {
    render(<App />);
    await screen.findByText(/aún no hay notificaciones/i);

    expect(document.getElementById('polite-announcements')).toHaveAttribute('aria-live', 'polite');
    expect(document.getElementById('assertive-announcements')).toHaveAttribute('aria-live', 'assertive');
  });
});
