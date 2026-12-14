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

describe('ScheduleForm — Spanish validation (schedule-form.test.jsx)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listNotifications.mockResolvedValue({ ok: true, status: 200, data: [] });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('rejects blank title and body with inline Spanish errors and focuses the first invalid field', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent(/obligatorio|requerido/i);
    const titleInput = screen.getByLabelText(/título/i);
    expect(document.activeElement).toBe(titleInput);
    expect(titleInput).toHaveAttribute('aria-invalid', 'true');
    expect(titleInput).toHaveAttribute('aria-describedby');
  });

  it('rejects a title longer than 200 characters with a Spanish limit message and shows the counter', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ title: 'a'.repeat(201) });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent(/200|cara|caracteres/i);
    expect(screen.getByText(/\d+\/200/)).toBeInTheDocument();
  });

  it('shows a live character count as the user types', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fireEvent.change(screen.getByLabelText(/título/i), { target: { value: 'Hola' } });
    expect(screen.getByText(/4\/200/)).toBeInTheDocument();
  });

  it('explains that delivery needs the dashboard open', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    expect(screen.getByText(/entrega es en vivo/i)).toBeInTheDocument();
  });

  it('rejects a scheduled time in the past or equal to now with a Spanish future-time message', () => {
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ when: localInput(new Date(Date.now() - 60000)) });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    expect(scheduleNotification).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent(/futur/i);
  });

  it('converts local time to UTC in the request', async () => {
    scheduleNotification.mockResolvedValue({
      ok: true,
      status: 201,
      data: { id: 'n1', status: 'scheduled' },
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ when: '2027-12-01T10:00' });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    const payload = scheduleNotification.mock.calls[0][0];
    expect(payload.scheduledAt).toBe(new Date('2027-12-01T10:00').toISOString());
    expect(payload.userId).toBe('alice');
    expect(payload.channel).toBe('websocket');
  });

  it('sets min to the current local minute so today remains selectable', () => {
    // 02:00 UTC is still the previous day in America/New_York.
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-11T02:00:00Z'));
    try {
      render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
      const input = screen.getByLabelText(/programar en/i);
      expect(input).toHaveAttribute('min', localInput(new Date()));
      expect(input.getAttribute('min').slice(0, 10)).toBe('2026-12-10');
      expect(screen.getByText(/tu hora local/i)).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it('disables the fieldset and shows a busy state while submitting', async () => {
    let resolveSubmit;
    const submitPromise = new Promise((resolve) => {
      resolveSubmit = resolve;
    });
    scheduleNotification.mockResolvedValueOnce(submitPromise);
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm();
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(screen.getByRole('button')).toBeDisabled());
    expect(screen.getByText(/programando|enviando/i)).toBeInTheDocument();

    resolveSubmit({ ok: true, status: 201, data: { id: 'n1', status: 'scheduled' } });
    await waitFor(() => expect(screen.getByRole('button')).not.toBeDisabled());
  });

  it('confirms with title and local time but no raw ID or workflow id', async () => {
    scheduleNotification.mockResolvedValue({
      ok: true,
      status: 201,
      data: { id: 'n1', title: 'Reunión de equipo', status: 'scheduled', temporalWorkflowId: 'wf-1' },
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ title: 'Reunión de equipo', when: '2027-12-01T10:00' });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(screen.getByText(/reunión de equipo/i)));
    expect(screen.queryByText(/n1/)).toBeNull();
    expect(screen.queryByText(/wf-1|workflow/i)).toBeNull();
  });

  it('clears the form on success and shows the confirmation', async () => {
    scheduleNotification.mockResolvedValue({
      ok: true,
      status: 201,
      data: { id: 'n1', title: 'Título', status: 'scheduled' },
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ title: 'Título', body: 'Cuerpo', when: '2027-12-01T10:00' });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(screen.getByText(/título/i)));
    expect(screen.queryByLabelText(/título/i).value).toBe('');
    expect(screen.queryByLabelText(/cuerpo/i).value).toBe('');
    expect(screen.queryByLabelText(/programar en/i).value).toBe('');
  });

  it('preserves the draft on failure and shows an actionable Spanish notice', async () => {
    scheduleNotification.mockResolvedValue({
      ok: false,
      status: 500,
      error: 'backend error',
    });
    render(<ScheduleForm userId="alice" onScheduled={vi.fn()} />);
    fillForm({ title: 'Borrador' });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/backend error|falló|programar/i));
    expect(screen.getByLabelText(/título/i).value).toBe('Borrador');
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

    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(2));

    expect(scheduleNotification.mock.calls[0][1]).toBe('key-1');
    expect(scheduleNotification.mock.calls[1][1]).toBe('key-1');

    fillForm();
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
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
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
    await waitFor(() => expect(scheduleNotification).toHaveBeenCalledTimes(1));

    fireEvent.change(screen.getByLabelText(/título/i), { target: { value: 'Changed' } });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));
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
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    expect(scheduleNotification.mock.calls[0][1]).toBe(longKey);
  });

  it('submits the selected external channel when its destination is active', async () => {
    scheduleNotification.mockResolvedValue({ ok: true, status: 201, data: {} });

    render(
      <ScheduleForm userId="alice" channels={['websocket', 'email']} onScheduled={vi.fn()} />,
    );
    fillForm();
    fireEvent.change(screen.getByLabelText(/canal de entrega/i), {
      target: { value: 'email' },
    });
    fireEvent.click(screen.getByRole('button', { name: /programar/i }));

    await waitFor(() => expect(scheduleNotification).toHaveBeenCalled());
    expect(scheduleNotification.mock.calls[0][0].channel).toBe('email');
  });

  it('falls back to websocket when the selected channel is no longer active', async () => {
    const { rerender } = render(
      <ScheduleForm userId="alice" channels={['websocket', 'email']} onScheduled={vi.fn()} />,
    );
    fireEvent.change(screen.getByLabelText(/canal de entrega/i), {
      target: { value: 'email' },
    });
    rerender(
      <ScheduleForm userId="alice" channels={['websocket']} onScheduled={vi.fn()} />,
    );
    expect(screen.getByLabelText(/canal de entrega/i)).toHaveValue('websocket');
  });
});
