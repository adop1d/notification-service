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
    getDeliveryDestinations.mockImplementation(() =>
      ok({ destinations: [], availableChannels: [] }),
    );
    putEmailConsent.mockImplementation(() => ok({}));
    deleteEmailConsent.mockImplementation(() => Promise.resolve({ ok: true, status: 204 }));
    putWebPushToken.mockImplementation(() => ok({}));
    deleteWebPushToken.mockImplementation(() => Promise.resolve({ ok: true, status: 204 }));
  });

  it('renders nothing when this deployment has no available channel', () => {
    const { container } = render(<DeliveryPreferences userId="alice" />);
    expect(container).toBeEmptyDOMElement();
  });

  it('enables email consent only after the identity is verified', async () => {
    const { rerender } = render(
      <DeliveryPreferences
        userId="alice"
        email="alice@example.com"
        emailVerified={false}
        availableChannels={['email']}
      />,
    );
    expect(screen.queryByRole('button', { name: /activar correo/i })).not.toBeInTheDocument();

    rerender(
      <DeliveryPreferences
        userId="alice"
        email="alice@example.com"
        emailVerified
        availableChannels={['email']}
      />,
    );
    const button = await screen.findByRole('button', { name: /activar correo/i });
    fireEvent.click(button);
    await waitFor(() => expect(putEmailConsent).toHaveBeenCalledWith('alice', 'alice@example.com'));
  });

  it('shows the masked active destination and disables it', async () => {
    getDeliveryDestinations.mockImplementation(() =>
      ok({
        destinations: [
          { channel: 'email', displayHint: 'a***@example.com', status: 'active' },
        ],
        availableChannels: ['email'],
      }),
    );
    render(
      <DeliveryPreferences
        userId="alice"
        email="alice@example.com"
        emailVerified
        fcm={fcm}
        availableChannels={['email']}
      />,
    );

    expect(await screen.findByText(/a\*\*\*@example\.com/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /desactivar correo/i }));
    await waitFor(() => expect(deleteEmailConsent).toHaveBeenCalledWith('alice'));
  });

  it('keeps an active destination removable when its provider is off', async () => {
    getDeliveryDestinations.mockImplementation(() =>
      ok({
        destinations: [
          { channel: 'webpush', displayHint: '***abcdef', status: 'active' },
        ],
        availableChannels: [],
      }),
    );
    render(<DeliveryPreferences userId="alice" />);

    expect(await screen.findByText(/\*{3}abcdef/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /desactivar push/i }));
    await waitFor(() => expect(deleteWebPushToken).toHaveBeenCalledWith('alice'));
  });

  it('registers the push token returned by the browser', async () => {
    enablePush.mockResolvedValue('device-token');
    render(
      <DeliveryPreferences userId="alice" fcm={fcm} availableChannels={['webpush']} />,
    );

    fireEvent.click(screen.getByRole('button', { name: /activar push/i }));
    await waitFor(() => expect(putWebPushToken).toHaveBeenCalledWith('alice', 'device-token'));
  });

  it('hides push when the deployment has no FCM config', () => {
    render(<DeliveryPreferences userId="alice" availableChannels={['webpush']} />);
    expect(screen.queryByRole('button', { name: /activar push/i })).not.toBeInTheDocument();
    expect(enablePush).not.toHaveBeenCalled();
  });

  it('explains a channel that is not active on this deployment', async () => {
    putEmailConsent.mockImplementation(() =>
      Promise.resolve({ ok: false, status: 409, errorCode: 'channel_not_active' }),
    );
    render(
      <DeliveryPreferences
        userId="alice"
        email="a@example.com"
        emailVerified
        availableChannels={['email']}
      />,
    );

    fireEvent.click(screen.getByRole('button', { name: /activar correo/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/canal|channel/i);
  });
});
