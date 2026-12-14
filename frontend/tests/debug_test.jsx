import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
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
  status: 'scheduled',
  scheduledAt: '2026-12-01T10:00:00Z',
  attempts: 2,
  maxAttempts: 5,
  deliveredAt: null,
  errorMessage: null,
  temporalWorkflowId: 'notification-n1',
};

describe('Debug cancel flow', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listNotifications.mockResolvedValue({
      ok: true,
      status: 200,
      data: [baseRow],
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('clicking cancelar opens the dialog', async () => {
    cancelNotification.mockResolvedValue({ ok: true, status: 204, data: null });
    render(<App />);
    await screen.findByText('Standup');
    
    const cancelBtn = screen.getByRole('button', { name: /cancelar/i });
    console.log('Cancel button found:', cancelBtn.textContent, cancelBtn.tagName);
    
    fireEvent.click(cancelBtn);
    
    await waitFor(() => {
      const confirmBtn = screen.getByRole('button', { name: /confirmar/i });
      console.log('Confirm button found:', confirmBtn.textContent);
    });
    
    expect(true).toBe(true);
  });
});
