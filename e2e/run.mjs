#!/usr/bin/env node
import { randomUUID } from 'node:crypto';
import { assert, assertEqual, log, runScenario } from './lib/assert.mjs';
import * as api from './lib/api.mjs';
import { WsClient } from './lib/ws.mjs';
import * as docker from './lib/docker.mjs';

const BASE_URL = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const TIMEOUT_MS = Number(process.env.E2E_TIMEOUT_MS || 20000);
const BREAK_DELIVERY = process.argv.includes('--break-delivery');

const runId = `${Date.now()}-${randomUUID().slice(0, 8)}`;
const userPrefix = `e2e-${runId}`;
const results = [];
let stoppedService = null;
let cleaningUp = false;

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const userId = (scenario) => `${userPrefix}-${scenario}`;
const openSockets = new Set();

function trackSocket(socket) {
  openSockets.add(socket);
  return socket;
}

function closeSockets() {
  for (const socket of openSockets) socket.close();
  openSockets.clear();
}

function scheduleFor(user, title, delayMs, idempotencyKey = randomUUID()) {
  const scheduledAt = new Date(Date.now() + delayMs);
  return api.schedule({
    userId: user,
    title,
    body: `E2E ${title}`,
    scheduledAt: scheduledAt.toISOString(),
    idempotencyKey,
  }).then((response) => ({ response, scheduledAt }));
}

async function restoreAndCleanup() {
  if (cleaningUp) return;
  cleaningUp = true;

  if (stoppedService) {
    try {
      log(`cleanup: restarting ${stoppedService}`);
      await docker.startService(stoppedService);
      if (stoppedService === 'temporal') await docker.waitForTemporal();
      await docker.waitForHealth(BASE_URL);
    } catch (error) {
      console.error(`cleanup: could not restart ${stoppedService}: ${error.message}`);
    }
    stoppedService = null;
  }

  try {
    await docker.cleanup(userPrefix);
    log(`cleanup: deleted rows for ${userPrefix}%`);
  } catch (error) {
    console.error(`cleanup: failed: ${error.message}`);
  }
}

async function printFailureLogs() {
  for (const service of ['backend', 'temporal']) {
    console.error(`\n--- last 50 lines: ${service} ---`);
    console.error(await docker.logs(service, 50));
  }
}

async function runScenarios() {
  let happy;

  await runScenario('happy-path', results, async (observations) => {
    const user = userId('happy');
    const socket = trackSocket(new WsClient(user));
    await socket.open(TIMEOUT_MS);

    const { response, scheduledAt } = await scheduleFor(user, 'happy', 9000);
    observations.scheduleStatus = response.status;
    assertEqual(response.status, 201, 'schedule status');
    observations.id = response.body.id;

    assert(await docker.workflowExists(response.body.id), 'durable workflow exists');

    const message = await socket.waitForMessage((m) => m.id === response.body.id, TIMEOUT_MS);
    observations.messageAt = new Date().toISOString();
    observations.messageStatus = message.status;

    const fetched = await api.getById(response.body.id);
    assertEqual(fetched.body.status, 'delivered', 'final status');
    assert(fetched.body.deliveredAt, 'deliveredAt is set');

    const latencyMs = new Date(fetched.body.deliveredAt).getTime() - scheduledAt.getTime();
    observations.latencyMs = latencyMs;
    assert(latencyMs <= 5000, `delivery within 5s of scheduledAt (observed ${latencyMs}ms)`);

    socket.close();
    happy = response.body;
  });

  await runScenario('idempotent-duplicate', results, async (observations) => {
    const user = userId('duplicate');
    const socket = trackSocket(new WsClient(user));
    await socket.open(TIMEOUT_MS);

    const scheduledAt = new Date(Date.now() + 10000).toISOString();
    const idempotencyKey = randomUUID();
    const request = {
      userId: user,
      title: 'duplicate',
      body: 'E2E duplicate',
      scheduledAt,
      idempotencyKey,
    };

    const first = await api.schedule(request);
    assertEqual(first.status, 201, 'first schedule status');
    const second = await api.schedule(request);
    observations.secondStatus = second.status;
    assertEqual(second.status, 200, 'duplicate schedule status');
    assertEqual(second.body.id, first.body.id, 'duplicate id');

    const listed = await api.list(user);
    observations.rowCount = listed.body.length;
    assertEqual(listed.body.length, 1, 'row count after duplicate');

    await socket.waitForMessage((m) => m.id === first.body.id, TIMEOUT_MS);
    await sleep(1000);
    assert(socket.take((m) => m.id === first.body.id) === null, 'exactly one WebSocket message');

    socket.close();
  });

  await runScenario('cancel-before-delivery', results, async (observations) => {
    const user = userId('cancel');
    const { response, scheduledAt } = await scheduleFor(user, 'cancel', 15000);
    assertEqual(response.status, 201, 'schedule status');

    const cancelled = await api.cancel(response.body.id);
    observations.cancelStatus = cancelled.status;
    assertEqual(cancelled.status, 204, 'cancel status');

    const fetched = await api.getById(response.body.id);
    assertEqual(fetched.body.status, 'cancelled', 'status after cancel');

    const socket = trackSocket(new WsClient(user));
    await socket.open(TIMEOUT_MS);
    await sleep(Math.max(0, scheduledAt.getTime() - Date.now()) + 1500);
    assert(socket.take((m) => m.id === response.body.id) === null, 'no message after cancellation');

    const afterWindow = await api.getById(response.body.id);
    assertEqual(afterWindow.body.status, 'cancelled', 'status remains cancelled after the scheduled time');
    socket.close();
  });

  await runScenario('cancel-after-delivery', results, async (observations) => {
    assert(happy, 'happy-path notification is available');
    const cancelled = await api.cancel(happy.id);
    observations.cancelStatus = cancelled.status;
    assertEqual(cancelled.status, 400, 'cancel-after-delivery status');

    const fetched = await api.getById(happy.id);
    assertEqual(fetched.body.status, 'delivered', 'status remains delivered');
  });

  await runScenario('offline-then-reconnect', results, async (observations) => {
    const user = userId('offline');
    const { response, scheduledAt } = await scheduleFor(user, 'offline', 5000);
    assertEqual(response.status, 201, 'schedule status');

    await sleep(Math.max(0, scheduledAt.getTime() - Date.now()) + 1000);

    const socket = trackSocket(new WsClient(user));
    const connectedAt = Date.now();
    await socket.open(TIMEOUT_MS);
    const message = await socket.waitForMessage((m) => m.id === response.body.id, TIMEOUT_MS);
    const latencyMs = Date.now() - connectedAt;
    observations.reconnectLatencyMs = latencyMs;
    observations.messageStatus = message.status;
    assert(latencyMs <= 5000, `delivery within 5s of connecting (observed ${latencyMs}ms)`);

    const fetched = await api.getById(response.body.id);
    assertEqual(fetched.body.status, 'delivered', 'final status after reconnect');
    socket.close();
  });

  await runScenario('temporal-unavailable', results, async (observations) => {
    const user = userId('temporal');
    await docker.stopService('temporal');
    stoppedService = 'temporal';

    const { response } = await scheduleFor(user, 'temporal', 10000);
    observations.scheduleStatus = response.status;
    assertEqual(response.status, 503, 'schedule status with temporal down');

    const listed = await api.list(user);
    observations.rowCount = listed.body.length;
    assertEqual(listed.body.length, 0, 'no row persisted when temporal is unavailable');

    await docker.startService('temporal');
    stoppedService = null;
    await docker.waitForTemporal();
    await docker.waitForHealth(BASE_URL);
  });

  log('repeatability: all users are scoped to ' + userPrefix);
}

async function runBreakDelivery() {
  const user = userId('break');
  const socket = trackSocket(new WsClient(user));
  await socket.open(TIMEOUT_MS);

  const { response } = await scheduleFor(user, 'break', 8000);
  assertEqual(response.status, 201, 'schedule status');

  await docker.stopService('backend');
  stoppedService = 'backend';

  try {
    await socket.waitForMessage((m) => m.id === response.body.id, Math.min(TIMEOUT_MS, 12000));
  } catch (error) {
    log(`broken-delivery observed as expected: ${error.message}`);
    socket.close();
    return 1;
  }

  socket.close();
  throw new Error('delivery arrived after the backend was stopped; the check is not valid');
}

async function main() {
  log(`runId=${runId} baseUrl=${BASE_URL} breakDelivery=${BREAK_DELIVERY}`);

  try {
    await docker.ensureStack(BASE_URL);
  } catch (error) {
    console.error(`E2E FAIL: prerequisite: ${error.message}`);
    return 2;
  }

  let exitCode = 0;
  let finalMessage = 'E2E PASS';

  try {
    if (BREAK_DELIVERY) {
      exitCode = await runBreakDelivery();
      if (exitCode !== 0) {
        finalMessage = 'E2E FAIL: delivery did not arrive after backend stop (expected for --break-delivery)';
      }
    } else {
      await runScenarios();
    }
  } catch (error) {
    exitCode = 1;
    finalMessage = `E2E FAIL: ${error.message}`;
    console.error(`\n${finalMessage}`);
    if (error.scenario) console.error(`scenario: ${error.scenario}`);
    if (error.expected !== undefined) {
      console.error(`expected: ${JSON.stringify(error.expected)}`);
      console.error(`observed: ${JSON.stringify(error.observed)}`);
    }
    await printFailureLogs();
  } finally {
    closeSockets();
    await restoreAndCleanup();
  }

  console.log(`\n${finalMessage}`);
  console.log(`scenarios: ${results.map((r) => `${r.name}=${r.status}`).join(', ') || 'none'}`);
  return exitCode;
}

process.on('SIGINT', async () => {
  console.error('\nE2E FAIL: interrupted');
  await restoreAndCleanup();
  process.exit(130);
});

main()
  .then((code) => {
    process.exitCode = code;
  })
  .catch((error) => {
    console.error(`E2E FAIL: ${error.stack || error.message}`);
    process.exitCode = 1;
  });
