#!/usr/bin/env node
/**
 * Seed the dedicated staging Identity Platform test user.
 *
 * The password lives in Secret Manager; nothing is printed or committed.
 * Requires an authenticated gcloud session with Identity Platform admin
 * rights and Secret Manager access.
 */
import { execFileSync } from 'node:child_process';

function arg(name) {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : null;
}

function gcloud(args) {
  return execFileSync('gcloud', args, { encoding: 'utf8' }).trim();
}

const project = arg('--project') || process.env.GCP_PROJECT_ID;
const email = arg('--email') || process.env.E2E_EMAIL || 'e2e@example.com';
const passwordSecret = arg('--password-secret') || 'notifications-e2e-user-password';

if (!project) {
  console.error('Set GCP_PROJECT_ID or pass --project <id>');
  process.exit(2);
}

const accessToken = gcloud(['auth', 'print-access-token']);
const password = gcloud([
  'secrets', 'versions', 'access', 'latest',
  `--secret=${passwordSecret}`, `--project=${project}`,
]);

const base = `https://identitytoolkit.googleapis.com/v1/projects/${project}`;
const headers = {
  Authorization: `Bearer ${accessToken}`,
  'Content-Type': 'application/json',
};

async function post(path, body) {
  const response = await fetch(`${base}${path}`, {
    method: 'POST', headers, body: JSON.stringify(body),
  });
  const payload = await response.json().catch(() => ({}));
  return { response, payload };
}

const lookup = await post('/accounts:lookup', { email: [email] });
if (!lookup.response.ok) {
  console.error(`lookup failed: ${lookup.response.status} ${lookup.payload.error?.message ?? ''}`);
  process.exit(1);
}

if ((lookup.payload.users ?? []).length > 0) {
  console.log(`test user already exists: ${email}`);
  process.exit(0);
}

const created = await post('/accounts', { email, password });
if (!created.response.ok) {
  console.error(`create failed: ${created.response.status} ${created.payload.error?.message ?? ''}`);
  process.exit(1);
}

console.log(`test user created: ${email}`);
