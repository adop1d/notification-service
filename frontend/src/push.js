import { initializeApp, getApps } from 'firebase/app';
import { getMessaging, getToken, isSupported, onMessage } from 'firebase/messaging';

const SW_PATH = '/firebase-messaging-sw.js';

function firebaseConfig(config) {
  const auth = config.auth || {};
  return {
    apiKey: auth.apiKey,
    appId: auth.appId,
    authDomain: auth.authDomain,
    projectId: config.fcm.projectId,
    messagingSenderId: config.fcm.messagingSenderId,
  };
}

async function registerWorker(config) {
  const params = new URLSearchParams(firebaseConfig(config));
  return navigator.serviceWorker.register(`${SW_PATH}?${params}`);
}

/**
 * Requests permission, registers the messaging worker, and returns the FCM
 * token. Throws with a stable `code` so the UI can explain the failure.
 */
export async function enablePush(config) {
  if (!config?.fcm) {
    const error = new Error('push is not configured');
    error.code = 'unsupported';
    throw error;
  }
  if (!(await isSupported())) {
    const error = new Error('push is not supported');
    error.code = 'unsupported';
    throw error;
  }
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') {
    const error = new Error('notification permission denied');
    error.code = 'denied';
    throw error;
  }
  const registration = await registerWorker(config);
  const app = getApps().length ? getApps()[0] : initializeApp(firebaseConfig(config));
  return getToken(getMessaging(app), {
    vapidKey: config.fcm.vapidPublicKey,
    serviceWorkerRegistration: registration,
  });
}

export function listenForForegroundMessages(callback) {
  if (!getApps().length) return () => {};
  const messaging = getMessaging(getApps()[0]);
  return onMessage(messaging, callback);
}
