# US3 evidence — metrics and observability

Date: 2026-11-30

## Instrumentation

- `GET /metrics` on the API port returns `text/plain; version=0.0.4; charset=utf-8`.
- `notifications_total{status}` increments on schedule (201 only), sending, delivered,
  failed, and cancelled.
- `notification_delivery_latency_seconds` is a histogram with buckets
  `0.1, 0.25, 0.5, 1, 2, 5, 10, 30`, observing `deliveredAt - scheduledAt` clamped at
  zero.
- `websocket_connections_active` is set from `WebSocketSessionManager.size()` on
  register/unregister.
- `event_loop_lag_seconds` is retained.

## Verification traffic

Script: `/private/var/.../T/opencode/metrics-check.mjs` (temporary, not committed).
It schedules a notification, duplicates it with the same Idempotency-Key, opens a
WebSocket, waits for delivery, cancels a second notification, and diffs the rendered
metrics. Output:

```text
content-type: text/plain; version=0.0.4; charset=utf-8
schedule: 201 scheduledDelta=+1
duplicate: 200 sameId=true scheduledAfterDuplicate=0
gauge while connected: 1
gauge after close: 0
deliveredDelta=+1 latencyCountDelta=+1
cancel: 204 cancelledDelta=+1
```

Metrics tail after the run:

```text
notifications_total{status="scheduled"} 2
notifications_total{status="sending"} 1
notifications_total{status="cancelled"} 1
notifications_total{status="delivered"} 1
notification_delivery_latency_seconds_count 1
notification_delivery_latency_seconds_sum 1.381
websocket_connections_active 0
```

Cancelling before the scheduled time now sends the cancel signal through
`newUntypedWorkflowStub(workflowId).signal("cancel")`; the workflow keeps the row
`cancelled` past `scheduledAt` and the `cancelled` counter increments exactly once.

## Prometheus and Grafana

Started with:

```sh
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

- Prometheus target `notifications http://backend:8080/metrics` is `up`.
- Grafana datasource and dashboard are provisioned from
  `ops/grafana/provisioning/` and `ops/grafana/dashboards/notifications.json`.
- Dashboard **Scheduled Notifications** loads at
  <http://localhost:3001/d/notifications/scheduled-notifications>.
  Screenshot: [grafana-dashboard.png](grafana-dashboard.png).

## k6 load test

Command:

```sh
docker run --rm -v "$PWD/k6:/scripts" -e BASE_URL=http://host.docker.internal:8080 \
  grafana/k6 run /scripts/load-test.js
```

The first run exposed a test-script bug: `http_requests_failed` was a `Counter`
thresholded with `rate<0.01`, which k6 evaluates per second rather than as a failure
ratio. The script now uses a `Rate` for `http_requests_failed`. That run also showed
6 Temporal start timeouts (`DEADLINE_EXCEEDED` after 5 s) out of 4273 schedules
(0.14%) at 50 VUs; each returned 503 and deleted its row. The latency threshold passed
(`p(95)=1762.4 ms`).

<!-- k6 rerun results appended below -->

Rerun with the corrected failure-rate metric:

```text
checks_total.......: 12624   52.464076/s
checks_succeeded...: 100.00% 12624 out of 12624
http_requests........: 4208   17.488025/s
http_requests_failed.: 0.00%  0 out of 4208
notification_schedule_latency: avg=469ms p(90)=1198.9 p(95)=1567 max=8055
http_req_failed.....: 0.00%  0 out of 8416
vus_max.............: 50
running (4m00.6s)
default ✓ [ 100% ] 00/50 VUs  4m0s
```

All thresholds passed. The earlier Temporal start timeouts did not recur at 50 VUs in
this run; the API still fails fast with 503 and no row when Temporal exceeds its 5 s
start deadline.

## FR-021 exception (T053 audit)

`git diff --name-only HEAD -- backend/src/main` lists exactly:

```text
backend/src/main/java/com/notifications/api/NotificationVerticle.java
backend/src/main/java/com/notifications/observability/MetricsRegistry.java
backend/src/main/java/com/notifications/temporal/activities/PersistDeliveryActivity.java
backend/src/main/java/com/notifications/temporal/activities/PushWebSocketActivity.java
backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java
```

Test changes: new `MetricsRegistryTest.java`, extended `PushWebSocketActivityTest.java`
and `PersistDeliveryActivityTest.java`. No OpenAPI, schema, workflow, or
delivery-semantics files changed. The one behavioral fix inside the allowed files is
the cancel signal dispatch (previously a no-op, so a cancelled notification could be
overwritten as `failed`); it is required for the P1 cancel flow and is the FR-021
"bug that blocks the P1 flow" exception. The remaining changes are metrics wiring,
the `/metrics` route, the connection gauge, and the duplicate close-handler cleanup.
