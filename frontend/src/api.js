const NETWORK_ERROR = 'Network error: unable to reach the server';

async function request(path, options) {
  let response;
  try {
    response = await fetch(path, options);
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
    };
  }
  return { ok: true, status: response.status, data: body };
}

export function scheduleNotification(payload, idempotencyKey) {
  return request('/api/v1/notifications', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': idempotencyKey,
    },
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
