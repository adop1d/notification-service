const NETWORK_ERROR = 'Network error: unable to reach the server';

let baseUrl = '';
let getToken = null;

export function configureApi({ baseUrl: nextBaseUrl = '', getToken: nextGetToken = null }) {
  baseUrl = nextBaseUrl.replace(/\/$/, '');
  getToken = nextGetToken;
}

async function request(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  const token = getToken ? await getToken() : null;
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  let response;
  try {
    response = await fetch(`${baseUrl}${path}`, { ...options, headers });
  } catch {
    return { ok: false, status: 0, error: NETWORK_ERROR };
  }

  if (response.status === 204) {
    return { ok: true, status: 204, data: null };
  }

  let body = null;
  try {
    body = await response.json();
  } catch {
    body = null;
  }

  if (!response.ok) {
    return {
      ok: false,
      status: response.status,
      error: body?.error || `Request failed with status ${response.status}`,
      errorCode: body?.errorCode || null,
    };
  }
  return { ok: true, status: response.status, data: body };
}

export function scheduleNotification(payload, idempotencyKey) {
  const headers = { 'Content-Type': 'application/json' };
  if (idempotencyKey) {
    headers['Idempotency-Key'] = idempotencyKey;
  }
  return request('/api/v1/notifications', {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
  });
}

export function listNotifications(userId) {
  return request(`/api/v1/notifications?userId=${encodeURIComponent(userId)}`);
}

export function getNotification(id) {
  return request(`/api/v1/notifications/${encodeURIComponent(id)}`);
}

export function cancelNotification(id) {
  return request(`/api/v1/notifications/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export function getDeliveryDestinations(userId) {
  return request(`/api/v1/delivery-destinations?userId=${encodeURIComponent(userId)}`);
}

export function putEmailConsent(userId, email) {
  return request('/api/v1/delivery-destinations/email', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userId, email, consent: true }),
  });
}

export function deleteEmailConsent(userId) {
  return request(
    `/api/v1/delivery-destinations/email?userId=${encodeURIComponent(userId)}`,
    { method: 'DELETE' },
  );
}

export function putWebPushToken(userId, token) {
  return request('/api/v1/delivery-destinations/webpush', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userId, token, consent: true }),
  });
}

export function deleteWebPushToken(userId) {
  return request(
    `/api/v1/delivery-destinations/webpush?userId=${encodeURIComponent(userId)}`,
    { method: 'DELETE' },
  );
}
