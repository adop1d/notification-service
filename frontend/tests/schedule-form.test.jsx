import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import ScheduleForm from '../src/components/ScheduleForm.jsx';
import App from '../src/App.jsx';
import { scheduleNotification, listNotifications } from '../src/api.js';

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

function localInput(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function fillForm({ title = 'Title', body = 'Body', when } = {}) {
  fireEvent.change(screen.getByLabelText(/title/i), { target: { value: title } });
  fireEvent.change(screen.getByLabelText(/body/i), { target: { value: body } });
  fireEvent.change(screen.getByLabelText(/scheduled at/i), {
    target: { value: when ?? localInput(new Date(Date.now() + 3600000)) },
  });
}

describe('ScheduleForm', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listNotifications.mockResolvedValue({ ok: true, status: 200, data: [] });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('rejects blank title and body without calling the API', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent(/title/i);
  });

  it('rejects a title longer than 200 characters', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ title: 'a'.repeat(201) });
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent(/1-200/);
  });

  it('rejects a scheduled time in the past or equal to now before any request', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ when: localInput(new Date(Date.now() - 60000)) });
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent(/future/i);
  });

  it('converts local time to UTC in the request', async () => {
    scheduleNotification.mockResolvedValue({
      ok: true,
      status: 201,
      data: { id: 'n1', status: 'scheduled', temporalWorkflowId: 'notification-n1' },
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ when: '2027-12-01T10:00' });
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    const payload = scheduleNotification.mock.calls[0][0];
    expect(payload.scheduledAt).toBe(new Date('2027-12-01T10:00').toISOString());
    expect(payload.userId).toBe('alice');
    expect(payload.channel).toBe('websocket');
  });

  it('handles a DST boundary conversion', async () => {
    scheduleNotification.mockResolvedValue({ ok: true, status: 201, data: { id: 'n1' } });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    // 2027-03-14 02:30 does not exist in America/New_York; V8 normalizes to 03:30 EDT (UTC-4).
    fillForm({ when: '2027-03-14T02:30' });
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    expect(scheduleNotification.mock.calls[0][0].scheduledAt).toBe('2027-03-14T07:30:00.000Z');
  });

  it.each([400, 503])('shows the backend %i error verbatim and no success state', async (status) => {
    scheduleNotification.mockResolvedValue({
      ok: false,
      status,
      error: 'backend says no',
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm();
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('backend says no'));
    expect(screen.queryByText(/Scheduled n/)).toBeNull();
  });

  it('reuses one idempotency key across retries and clears it on success', async () => {
    const uuid = vi.spyOn(crypto, 'randomUUID')
      .mockReturnValueOnce('key-1')
      .mockReturnValueOnce('key-2');
    scheduleNotification
      .mockResolvedValueOnce({ ok: false, status: 500, error: 'boom' })
      .mockResolvedValueOnce({ ok: true, status: 201, data: { id: 'n1', status: 'scheduled' } })
      .mockResolvedValueOnce({ ok: true, status: 201, data: { id: 'n2', status: 'scheduled' } });

    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm();

    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(2));

    expect(scheduleNotification.mock.calls[0][1]).toBe('key-1');
    expect(scheduleNotification.mock.calls[1][1]).toBe('key-1');

    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(3));
    expect(scheduleNotification.mock.calls[2][1]).toBe('key-2');
    uuid.mockRestore();
  });

  it('clears the idempotency key when the form is edited', async () => {
    const uuid = vi.spyOn(crypto, 'randomUUID')
      .mockReturnValueOnce('key-1')
      .mockReturnValueOnce('key-2');
    scheduleNotification.mockResolvedValue({ ok: false, status: 500, error: 'boom' });

    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm();
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(1));

    fireEvent.change(screen.getByLabelText(/title/i), { target: { value: 'Changed' } });
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(2));

    expect(scheduleNotification.mock.calls[0][1]).toBe('key-1');
    expect(scheduleNotification.mock.calls[1][1]).toBe('key-2');
    uuid.mockRestore();
  });

  it('does not truncate an idempotency key longer than 255 characters', async () => {
    const longKey = 'k'.repeat(300);
    vi.spyOn(crypto, 'randomUUID').mockReturnValue(longKey);
    scheduleNotification.mockResolvedValue({ ok: false, status: 400, error: 'bad key' });

    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm();
    fireEvent.click(screen.getByRole('button', { name: /schedule/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    expect(scheduleNotification.mock.calls[0][1]).toBe(longKey);
  });

  it('renders a duplicate 200 response with the same id without adding a second row', async () => {
    const duplicate = {
      id: 'dup-1',
      userId: 'alice',
      title: 'Dup',
      body: 'Body',
      status: 'scheduled',
      scheduledAt: '2027-12-01T10:00:00Z',
      attempts: 0,
      maxAttempts: 5,
      deliveredAt: null,
      temporalWorkflowId: 'notification-dup-1',
    };
    listNotifications.mockResolvedValue({ ok: true, status: 200, data: [] });
    scheduleNotification
      .mockResolvedValueOnce({ ok: true, status: 201, data: duplicate })
      .mockResolvedValueOnce({ ok: true, status: 200, data: duplicate });

    render(<App />);
    await waitFor(() => expect(listNotifications).toHaveBeenCalled());

    fillForm({ title: 'Dup' });
    fireEvent.click(screen.getByRole('button', { name: /^schedule$/i }));
    await waitFor(() => expect(screen.getAllByText('Dup')).toHaveLength(1));
    fireEvent.click(screen.getByRole('button', { name: /^schedule$/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(2));

    expect(screen.getAllByText('Dup')).toHaveLength(1);
  });
});
