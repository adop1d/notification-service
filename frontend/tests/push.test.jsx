import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { beforeEach, describe, expect, it, vi } from 'vitest';

const isSupported = vi.fn();
const getToken = vi.fn();
const initializeApp = vi.fn(() => ({ name: 'app' }));
const getApps = vi.fn(() => []);
const getMessaging = vi.fn(() => ({ name: 'messaging' }));

vi.mock('firebase/app', () => ({ initializeApp, getApps }));
vi.mock('firebase/messaging', () => ({
  getMessaging,
  getToken,
  isSupported,
  onMessage: vi.fn(),
}));

const { enablePush } = await import('../src/push.js');

const config = {
  auth: { apiKey: 'key', appId: 'app', authDomain: 'example.firebaseapp.com' },
  fcm: { projectId: 'proj', vapidPublicKey: 'vapid', messagingSenderId: 'sender' },
};

describe('push', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    getApps.mockReturnValue([]);
    isSupported.mockResolvedValue(true);
    getToken.mockResolvedValue('device-token');
    vi.stubGlobal('Notification', {
      requestPermission: vi.fn().mockResolvedValue('granted'),
    });
    Object.defineProperty(navigator, 'serviceWorker', {
      configurable: true,
      value: { register: vi.fn().mockResolvedValue({ scope: '/' }) },
    });
  });

  it('rejects when push is not configured', async () => {
    await expect(enablePush({})).rejects.toMatchObject({ code: 'unsupported' });
  });

  it('rejects when the browser does not support messaging', async () => {
    isSupported.mockResolvedValue(false);
    await expect(enablePush(config)).rejects.toMatchObject({ code: 'unsupported' });
    expect(navigator.serviceWorker.register).not.toHaveBeenCalled();
  });

  it('rejects when the user denies permission', async () => {
    Notification.requestPermission.mockResolvedValue('denied');
    await expect(enablePush(config)).rejects.toMatchObject({ code: 'denied' });
    expect(getToken).not.toHaveBeenCalled();
  });

  it('registers the worker with public config and returns the token', async () => {
    await expect(enablePush(config)).resolves.toBe('device-token');

    const url = navigator.serviceWorker.register.mock.calls[0][0];
    expect(url).toContain('/firebase-messaging-sw.js?');
    expect(url).toContain('projectId=proj');
    expect(url).toContain('messagingSenderId=sender');
    expect(getToken).toHaveBeenCalledWith(
      { name: 'messaging' },
      { vapidKey: 'vapid', serviceWorkerRegistration: { scope: '/' } },
    );
  });
});

function loadServiceWorker() {
  const showNotification = vi.fn();
  const listeners = {};
  let onBackgroundMessage;
  const sandbox = {
    URL,
    console,
    self: {
      location: 'https://app.example.com/firebase-messaging-sw.js?projectId=proj',
      registration: { showNotification },
      addEventListener: (name, handler) => { listeners[name] = handler; },
    },
    clients: { matchAll: vi.fn(), openWindow: vi.fn() },
    importScripts: vi.fn(),
    firebase: {
      initializeApp: vi.fn(),
      messaging: () => ({
        onBackgroundMessage: (handler) => { onBackgroundMessage = handler; },
      }),
    },
  };
  vm.runInNewContext(
    readFileSync('public/firebase-messaging-sw.js', 'utf8'),
    sandbox,
  );
  return { showNotification, onBackgroundMessage };
}

describe('firebase messaging service worker', () => {
  it('displays one notification per notificationId and distinct ids separately', () => {
    const { showNotification, onBackgroundMessage } = loadServiceWorker();
    const message = (id) => ({
      data: { notificationId: id },
      notification: { title: 'Reminder', body: 'Body' },
    });

    onBackgroundMessage(message('n-1'));
    onBackgroundMessage(message('n-1'));
    onBackgroundMessage(message('n-2'));

    expect(showNotification).toHaveBeenCalledTimes(2);
    expect(showNotification.mock.calls[0][0]).toBe('Reminder');
  });
});
