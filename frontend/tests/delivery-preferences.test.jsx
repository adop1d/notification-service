import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import DeliveryPreferences from '../src/components/DeliveryPreferences.jsx';
import {
  deleteEmailConsent,
  deleteWebPushToken,
  getDeliveryDestinations,
  putEmailConsent,
  putWebPushToken,
} from '../src/api.js';
import { enablePush } from '../src/push.js';

vi.mock('../src/api.js', () => ({
  getDeliveryDestinations: vi.fn(),
  putEmailConsent: vi.fn(),
  deleteEmailConsent: vi.fn(),
  putWebPushToken: vi.fn(),
  deleteWebPushToken: vi.fn(),
}));
vi.mock('../src/push.js', () => ({ enablePush: vi.fn() }));

const fcm = { projectId: 'proj', vapidPublicKey: 'vapid' };

function ok(data) {
  return Promise.resolve({ ok: true, status: 200, data });
}

describe('DeliveryPreferences', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    getDeliveryDestinations.mockImplementation(() => ok({ destinations: [] }));
    putEmailConsent.mockImplementation(() => ok({}));
    deleteEmailConsent.mockImplementation(() => Promise.resolve({ ok: true, status: 204 }));
    putWebPushToken.mockImplementation(() => ok({}));
    deleteWebPushToken.mockImplementation(() => Promise.resolve({ ok: true, status: 204 }));
  });

  it('enables email consent only for a verified identity', async () => {
    const { rerender } = render(
      <DeliveryPreferences userId="alice" email="alice@example.com" emailVerified={false} />,
    );
    const button = screen.getByRole('button', { name: /activar correo/i });
    expect(button).toBeDisabled();

    rerender(
      <DeliveryPreferences userId="alice" email="alice@example.com" emailVerified />,
    );
    await waitFor(() => expect(button).toBeEnabled());
    fireEvent.click(button);
    await waitFor(() => expect(putEmailConsent).toHaveBeenCalledWith('alice', 'alice@example.com'));
  });

  it('shows the masked active destination and disables it', async () => {
    getDeliveryDestinations.mockImplementation(() =>
      ok({
        destinations: [
          { channel: 'email', displayHint: 'a***@example.com', status: 'active' },
        ],
      }),
    );
    render(
      <DeliveryPreferences userId="alice" email="alice@example.com" emailVerified fcm={fcm} />,
    );

    expect(await screen.findByText(/a\*\*\*@example\.com/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /desactivar correo/i }));
    await waitFor(() => expect(deleteEmailConsent).toHaveBeenCalledWith('alice'));
  });

  it('registers the push token returned by the browser', async () => {
    enablePush.mockResolvedValue('device-token');
    render(<DeliveryPreferences userId="alice" fcm={fcm} />);

    fireEvent.click(screen.getByRole('button', { name: /activar push/i }));
    await waitFor(() => expect(putWebPushToken).toHaveBeenCalledWith('alice', 'device-token'));
  });

  it('disables push when the deployment has no FCM config', async () => {
    render(<DeliveryPreferences userId="alice" />);
    expect(screen.getByRole('button', { name: /activar push/i })).toBeDisabled();
    expect(enablePush).not.toHaveBeenCalled();
  });

  it('explains a channel that is not active on this deployment', async () => {
    putEmailConsent.mockImplementation(() =>
      Promise.resolve({ ok: false, status: 409, errorCode: 'channel_not_active' }),
    );
    render(<DeliveryPreferences userId="alice" email="a@example.com" emailVerified />);

    fireEvent.click(screen.getByRole('button', { name: /activar correo/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/canal|channel/i);
  });
});
