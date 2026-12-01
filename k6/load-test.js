import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

export const requests = new Counter('http_requests');
export const failureRate = new Rate('http_requests_failed');
export const latency = new Trend('notification_schedule_latency');

export const options = {
  stages: [
    { duration: '1m', target: 20 },
    { duration: '2m', target: 50 },
    { duration: '1m', target: 0 },
  ],
  thresholds: {
    http_requests_failed: ['rate<0.01'],
    notification_schedule_latency: ['p(95)<5000'],
  },
};

const BASE = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
  const now = new Date();
  const scheduledAt = new Date(now.getTime() + 120000).toISOString(); // 2 min ahead

  const payload = JSON.stringify({
    userId: 'perf-user-' + __VU,
    title: 'Load test notification',
    body: 'Scheduled via k6',
    scheduledAt: scheduledAt,
    channel: 'websocket'
  });

  const params = {
    headers: { 'Content-Type': 'application/json' },
  };

  const start = Date.now();
  const res = http.post(`${BASE}/api/v1/notifications`, payload, params);
  latency.add(Date.now() - start);
  requests.add(1);

  const ok = check(res, {
    'schedule returned 201': (r) => r.status === 201,
    'has id': (r) => {
      try { return JSON.parse(r.body).id !== undefined; } catch { return false; }
    },
  });

  if (!ok) failureRate.add(1);
  else failureRate.add(0);

  // List notifications for the user
  const listRes = http.get(`${BASE}/api/v1/notifications?userId=perf-user-${__VU}&status=scheduled`);
  check(listRes, { 'list returned 200': (r) => r.status === 200 });

  sleep(1);
}
