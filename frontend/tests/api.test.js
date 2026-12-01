import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import {
  scheduleNotification,
  listNotifications,
  getNotification,
  cancelNotification,
} from '../src/api.js';

function jsonResponse(status, body) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
  };
}

describe('api client', () => {
  beforeEach(() => {
    global.fetch = vi.fn();
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('posts a schedule request with JSON content type and idempotency key', async () => {
    global.fetch.mockResolvedValue(jsonResponse(201, { id: 'n1', status: 'scheduled' }));

    const payload = {
      userId: 'alice',
      title: 'T',
      body: 'B',
      scheduledAt: '2026-12-01T10:00:00.000Z',
      channel: 'websocket',
    };
    const result = await scheduleNotification(payload, 'key-1');

    expect(global.fetch).toHaveBeenCalledTimes(1);
    const [url, options] = global.fetch.mock.calls[0];
    expect(url).toBe('/api/v1/notifications');
    expect(options.method).toBe('POST');
    expect(options.headers['Content-Type']).toBe('application/json');
    expect(options.headers['Idempotency-Key']).toBe('key-1');
    expect(JSON.parse(options.body)).toEqual(payload);
    expect(result).toEqual({ ok: true, status: 201, data: { id: 'n1', status: 'scheduled' } });
  });

  it('treats an idempotent 200 as success with the original object', async () => {
    global.fetch.mockResolvedValue(jsonResponse(200, { id: 'n1', status: 'scheduled' }));
    const result = await scheduleNotification({}, 'key-1');
    expect(result.ok).toBe(true);
    expect(result.status).toBe(200);
    expect(result.data.id).toBe('n1');
  });

  it('lists notifications by userId', async () => {
    global.fetch.mockResolvedValue(jsonResponse(200, []));
    await listNotifications('alice smith');
    expect(global.fetch.mock.calls[0][0]).toBe(
      '/api/v1/notifications?userId=alice%20smith',
    );
  });

  it('fetches a notification by id', async () => {
    global.fetch.mockResolvedValue(jsonResponse(200, { id: 'n1' }));
    const result = await getNotification('n1');
    expect(global.fetch.mock.calls[0][0]).toBe('/api/v1/notifications/n1');
    expect(result.data.id).toBe('n1');
  });

  it('cancels with DELETE and maps 204 to success', async () => {
    global.fetch.mockResolvedValue({ ok: true, status: 204, json: async () => { throw new Error('no body'); } });
    const result = await cancelNotification('n1');
    expect(global.fetch.mock.calls[0][1].method).toBe('DELETE');
    expect(result).toEqual({ ok: true, status: 204, data: null });
  });

  it.each([400, 404, 500, 503])('maps %i to an error with the backend message', async (status) => {
    global.fetch.mockResolvedValue(jsonResponse(status, { error: 'backend says no' }));
    const result = await scheduleNotification({}, 'k');
    expect(result.ok).toBe(false);
    expect(result.status).toBe(status);
    expect(result.error).toBe('backend says no');
    expect(result.data).toBeUndefined();
  });

  it('maps a network failure to an error without fabricating a list or success', async () => {
    global.fetch.mockRejectedValue(new TypeError('Failed to fetch'));

    const list = await listNotifications('alice');
    expect(list.ok).toBe(false);
    expect(list.status).toBe(0);
    expect(list.error).toMatch(/network/i);
    expect(list.data).toBeUndefined();

    const schedule = await scheduleNotification({}, 'k');
    expect(schedule.ok).toBe(false);
    expect(schedule.data).toBeUndefined();
  });
});
