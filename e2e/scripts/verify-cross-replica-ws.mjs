#!/usr/bin/env node
/**
 * Cross-replica WebSocket check: each bearer token opens a socket, schedules a
 * notification for its own subject, and must receive the frame. With two or
 * more distinct users the connections can land on different API replicas; a
 * single token still exercises reconnect/rebalance but is not multi-replica
 * evidence, so it is reported as such.
 *
 * Usage:
 *   node e2e/scripts/verify-cross-replica-ws.mjs --base-url URL --token T1,T2
 */
import { randomUUID } from 'node:crypto';
import * as api from '../lib/api.mjs';
import { WsClient, configure as configureWs } from '../lib/ws.mjs';

function arg(name) {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : null;
}

const baseUrl = (arg('--base-url') || process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const tokens = (arg('--tokens') || arg('--token') || process.env.E2E_TOKEN || '')
  .split(',').map((token) => token.trim()).filter(Boolean);

if (tokens.length === 0) {
  console.error('Pass --token <jwt> (comma-separated for multiple users) or E2E_TOKEN');
  process.exit(2);
}

function subject(token) {
  try {
    return JSON.parse(Buffer.from(token.split('.')[1], 'base64url')).sub;
  } catch {
    return null;
  }
}

configureWs({ baseUrl });

let failures = 0;
for (const token of tokens) {
  const user = subject(token);
  if (!user) {
    console.error('token has no subject, skipping');
    failures += 1;
    continue;
  }

  api.configure({ baseUrl, token });
  const socket = new WsClient(user, token);
  try {
    await socket.open();
    const notification = await api.schedule({
      userId: user,
      title: `cross-replica ${randomUUID().slice(0, 8)}`,
      body: 'cross-replica WebSocket check',
      scheduledAt: new Date(Date.now() + 500).toISOString(),
      idempotencyKey: randomUUID(),
    });
    if (notification.status !== 202 && notification.status !== 200) {
      throw new Error(`schedule returned ${notification.status}`);
    }
    await socket.waitForMessage((message) => message.id === notification.body.id);
    console.log(`delivered for ${user}`);
  } catch (error) {
    failures += 1;
    console.error(`failed for ${user}: ${error.message}`);
  } finally {
    socket.close();
  }
}

if (tokens.length < 2) {
  console.warn('single token: rerun with two or more test-user tokens to span replicas');
}

process.exit(failures === 0 ? 0 : 1);
