import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);
const COMPOSE_DIR = process.env.COMPOSE_PROJECT_DIR || process.cwd();
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function compose(args) {
  return execFileAsync('docker', ['compose', ...args], {
    cwd: COMPOSE_DIR,
    maxBuffer: 20 * 1024 * 1024,
  });
}

export async function workflowExists(id) {
  try {
    await compose([
      'exec', '-T', 'temporal', 'temporal', 'workflow', 'describe',
      '--workflow-id', `notification-${id}`, '--namespace', 'default',
      // Inside the container localhost resolves to ::1, where the frontend does not listen.
      '--address', 'temporal:7233',
    ]);
    return true;
  } catch {
    return false;
  }
}

export async function cleanup(userPrefix) {
  return compose([
    'exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notifications',
    '-c', `DELETE FROM notifications WHERE user_id LIKE '${userPrefix}%'`,
  ]);
}

export async function stopService(name) {
  await compose(['stop', name]);
}

export async function startService(name) {
  await compose(['start', name]);
}

export async function waitForHealth(baseUrl, timeoutMs = 90000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${baseUrl}/health`);
      if (response.ok) return;
    } catch {
      // keep polling
    }
    await sleep(2000);
  }
  throw new Error(`/health did not become ready within ${timeoutMs}ms`);
}

export async function waitForTemporal(timeoutMs = 90000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      await compose(['exec', '-T', 'temporal', 'temporal', 'operator', 'cluster', 'health', '--address', 'temporal:7233']);
      return;
    } catch {
      // keep polling
    }
    await sleep(2000);
  }
  throw new Error(`temporal did not become healthy within ${timeoutMs}ms`);
}

export async function ensureStack(baseUrl) {
  const { stdout } = await compose(['ps', '--status', 'running', '--services']);
  const running = stdout.split('\n').map((line) => line.trim()).filter(Boolean);
  for (const required of ['postgres', 'temporal', 'backend']) {
    if (!running.includes(required)) {
      throw new Error(`service ${required} is not running (running: ${running.join(', ') || 'none'})`);
    }
  }
  const health = await fetch(`${baseUrl}/health`);
  if (!health.ok) throw new Error(`backend /health returned ${health.status}`);
}

export async function logs(service, lines = 50) {
  try {
    const { stdout, stderr } = await compose(['logs', '--tail', String(lines), service]);
    return `${stdout}${stderr}`;
  } catch (error) {
    return `(could not read ${service} logs: ${error.message})`;
  }
}
