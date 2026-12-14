let baseUrl = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
let token = process.env.E2E_TOKEN || '';

/** Point the client at another environment; used by staging/production E2E. */
export function configure({ baseUrl: url, token: value } = {}) {
  if (url) baseUrl = url.replace(/\/$/, '');
  if (value !== undefined) token = value;
}

async function request(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await fetch(`${baseUrl}${path}`, {
    ...options,
    headers,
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

export function putWebPush(userId, token) {
  return request('/api/v1/delivery-destinations/webpush', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userId, token, consent: true }),
  });
}

export function deleteWebPush(userId) {
  return request(`/api/v1/delivery-destinations/webpush?userId=${encodeURIComponent(userId)}`, {
    method: 'DELETE',
  });
}

export async function health() {
  const response = await fetch(`${baseUrl}/health`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    signal: AbortSignal.timeout(5000),
  });
  return response.status;
}

export { baseUrl as BASE_URL };
