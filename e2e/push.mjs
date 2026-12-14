#!/usr/bin/env node
/* Web push E2E (T054). Requires a real FCM web app and a browser with
   notification permission; it cannot run against a fake provider. Missing
   configuration skips instead of failing so normal E2E runs stay green. */
import { randomUUID } from 'node:crypto';
import * as api from './lib/api.mjs';
import * as docker from './lib/docker.mjs';
import { assert, assertEqual, log, runScenario } from './lib/assert.mjs';

function argValue(name) {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : null;
}

const BASE_URL = (argValue('--base-url') || process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const TOKEN = argValue('--token') || process.env.E2E_TOKEN || '';
const REMOTE = Boolean(argValue('--base-url')) || process.env.E2E_REMOTE === '1';
const TIMEOUT_MS = Number(process.env.E2E_TIMEOUT_MS || 90000);
const CHANNEL = process.env.E2E_BROWSER_CHANNEL || 'chrome';
const RUN_ID = `${Date.now()}-${randomUUID().slice(0, 8)}`;

const FCM = {
  projectId: process.env.E2E_FCM_PROJECT_ID,
  vapidPublicKey: process.env.E2E_FCM_VAPID_PUBLIC_KEY,
  apiKey: process.env.E2E_FIREBASE_API_KEY,
  appId: process.env.E2E_FIREBASE_APP_ID,
  authDomain: process.env.E2E_FIREBASE_AUTH_DOMAIN || '',
  messagingSenderId: process.env.E2E_FIREBASE_MESSAGING_SENDER_ID,
};
const missing = Object.entries(FCM).filter(([key, value]) => key !== 'authDomain' && !value).map(([key]) => key);
const userId = argValue('--user') || process.env.E2E_USER_ID || (() => {
  try {
    return JSON.parse(Buffer.from(TOKEN.split('.')[1], 'base64url')).sub;
  } catch {
    return 'local-user';
  }
})();

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitFor(predicate, timeoutMs, message) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const value = await predicate();
    if (value) return value;
    await sleep(1000);
  }
  throw new Error(message);
}

async function loadPlaywright() {
  try {
    return await import('playwright');
  } catch {
    return null;
  }
}

async function main() {
  if (missing.length || (REMOTE && !TOKEN)) {
    log(`skip web-push E2E: set ${missing.join(', ') || 'E2E_TOKEN'}`);
    return 0;
  }
  const playwright = await loadPlaywright();
  if (!playwright) {
    log('skip web-push E2E: install Playwright (`npm install --prefix e2e`)');
    return 0;
  }

  api.configure({ baseUrl: BASE_URL, token: TOKEN });
  const marker = `E2E push ${RUN_ID}`;
  const results = [];
  let browser;
  let context;
  let notificationId;
  let token;

  try {
    if (!REMOTE) await docker.ensureStack(BASE_URL);
    browser = await playwright.chromium.launch({ channel: CHANNEL });
    context = await browser.newContext();
    await context.grantPermissions(['notifications'], { origin: new URL(BASE_URL).origin });

    const page = await context.newPage();
    await page.goto(`${BASE_URL}/robots.txt`);
    await page.addScriptTag({ url: 'https://www.gstatic.com/firebasejs/10.14.1/firebase-app-compat.js' });
    await page.addScriptTag({ url: 'https://www.gstatic.com/firebasejs/10.14.1/firebase-messaging-compat.js' });

    await runScenario('web-push', results, async (observations) => {
      token = await page.evaluate(async ({ fcm, vapidKey }) => {
        const params = new URLSearchParams(fcm);
        const registration = await navigator.serviceWorker.register(`/firebase-messaging-sw.js?${params}`);
        await navigator.serviceWorker.ready;
        firebase.initializeApp(fcm);
        return firebase.messaging().getToken({ vapidKey, serviceWorkerRegistration: registration });
      }, { fcm: FCM, vapidKey: FCM.vapidPublicKey });
      assert(token, 'FCM returned a registration token');
      observations.tokenLength = token.length;

      const registered = await api.putWebPush(userId, token);
      assertEqual(registered.status, 200, 'register web push destination');

      const scheduledAt = new Date(Date.now() + 5000).toISOString();
      const scheduled = await api.schedule({
        userId,
        title: 'E2E push',
        body: marker,
        scheduledAt,
        channel: 'webpush',
        idempotencyKey: randomUUID(),
      });
      assertEqual(scheduled.status, 201, 'schedule web push');
      notificationId = scheduled.body.id;
      observations.id = notificationId;

      const delivered = await waitFor(async () => {
        const response = await api.getById(notificationId);
        return response.body?.status === 'delivered' ? response.body : null;
      }, TIMEOUT_MS, `notification was not delivered within ${TIMEOUT_MS}ms`);
      observations.status = delivered.status;
      observations.deliveredAt = delivered.deliveredAt;
      assert(delivered.deliveredAt, 'deliveredAt is set');

      // Close the page before checking the display: the service worker must
      // have shown the notification on its own.
      await page.close();
      const observer = await context.newPage();
      await observer.goto(`${BASE_URL}/robots.txt`);
      const shown = await waitFor(async () => {
        const notifications = await observer.evaluate(async () => {
          const registration = await navigator.serviceWorker.getRegistration();
          if (!registration) return [];
          return (await registration.getNotifications()).map((n) => ({
            title: n.title,
            body: n.body,
            id: n.data?.notificationId,
          }));
        });
        return notifications.find((n) => n.id === notificationId) ? notifications : null;
      }, TIMEOUT_MS, `service worker did not display ${notificationId}`);
      const matching = shown.filter((n) => n.id === notificationId);
      observations.displayCount = matching.length;
      assertEqual(matching.length, 1, 'exactly one display for the notification');
      assertEqual(matching[0].body, marker, 'displayed body matches');

      if (!REMOTE) {
        const logs = await docker.logs('backend', 500);
        assert(!logs.includes(token), 'backend logs do not contain the push token');
        assert(!logs.includes(marker), 'backend logs do not contain the notification body');
      }
    });
  } catch (error) {
    console.error(`\nweb-push E2E FAIL: ${error.message}`);
    if (error.scenario) console.error(`scenario: ${error.scenario}`);
    if (!REMOTE) console.error(await docker.logs('backend', 80));
    return 1;
  } finally {
    if (notificationId) await api.cancel(notificationId).catch(() => {});
    if (token) await api.deleteWebPush(userId).catch(() => {});
    await context?.close();
    await browser?.close();
  }

  console.log(`web-push scenarios: ${results.map((r) => `${r.name}=${r.status}`).join(', ')}`);
  return 0;
}

main()
  .then((code) => { process.exitCode = code; })
  .catch((error) => {
    console.error(`web-push E2E FAIL: ${error.stack || error.message}`);
    process.exitCode = 1;
  });
