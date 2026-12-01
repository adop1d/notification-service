const BASE_URL = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');

async function request(path, options = {}) {
  const response = await fetch(`${BASE_URL}${path}`, {
    ...options,
    signal: AbortSignal.timeout(30000),
  });
  const text = await response.text();
  let body = null;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    body = text;
  }
  return { status: response.status, headers: response.headers, body };
}

export function schedule({ userId, title, body, scheduledAt, channel = 'websocket', idempotencyKey }) {
  const headers = { 'Content-Type': 'application/json' };
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  return request('/api/v1/notifications', {
    method: 'POST',
    headers,
    body: JSON.stringify({ userId, title, body, scheduledAt, channel }),
  });
}

export function list(userId) {
  return request(`/api/v1/notifications?userId=${encodeURIComponent(userId)}`);
}

export function getById(id) {
  return request(`/api/v1/notifications/${encodeURIComponent(id)}`);
}

export function cancel(id) {
  return request(`/api/v1/notifications/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export async function health() {
  const response = await fetch(`${BASE_URL}/health`, { signal: AbortSignal.timeout(5000) });
  return response.status;
}

export { BASE_URL };
