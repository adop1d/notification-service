/* Firebase messaging worker. Reads the public Firebase config from the query
   string because service workers cannot access window.__APP_CONFIG__. */
importScripts('https://www.gstatic.com/firebasejs/10.14.1/firebase-app-compat.js');
importScripts('https://www.gstatic.com/firebasejs/10.14.1/firebase-messaging-compat.js');

const params = new URL(self.location).searchParams;
firebase.initializeApp({
  apiKey: params.get('apiKey'),
  appId: params.get('appId'),
  authDomain: params.get('authDomain'),
  projectId: params.get('projectId'),
  messagingSenderId: params.get('messagingSenderId'),
});

const messaging = firebase.messaging();
// shortcut: dedupe is per-worker-lifetime; the backend row guard is the real
// exactly-once boundary, this only suppresses duplicate background displays.
const seen = new Set();

messaging.onBackgroundMessage((payload) => {
  const id = payload?.data?.notificationId;
  if (id && seen.has(id)) return;
  if (id) {
    seen.add(id);
    if (seen.size > 100) seen.delete(seen.values().next().value);
  }
  const title = payload?.notification?.title || 'Notification';
  const body = payload?.notification?.body || '';
  self.registration.showNotification(title, { body, data: { notificationId: id } });
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  event.waitUntil(clients.matchAll({ type: 'window' }).then((windows) => {
    const existing = windows.find((client) => 'focus' in client);
    return existing ? existing.focus() : clients.openWindow('/');
  }));
});
