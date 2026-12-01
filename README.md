# Notification Scheduler

Schedule notifications for a user and deliver them at the chosen time through a durable
Temporal workflow and a WebSocket connection.

## Run it

```sh
docker compose up -d --build
```

- UI: <http://localhost:3000>
- API / health: <http://localhost:8080/health>
- Temporal UI: <http://localhost:8082>

Open the UI, enter a user id, click **Apply**, then schedule a notification a few seconds
ahead. The row moves from `scheduled` to `delivered` when the WebSocket message arrives.

## Tests

```sh
cd backend && mvn test
cd frontend && npm test
```

The backend suite covers the delivery activities, workflow behavior, and metrics; the
frontend suite covers filtering, API error mapping, the scheduling form (including
idempotency keys), the notification list, and WebSocket reconnect handling.

## End-to-end

With the stack running from the repository root:

```sh
node e2e/run.mjs
```

The runner exercises the happy path, idempotent duplicates, cancel before and after
delivery, offline-then-reconnect, and Temporal-unavailable behavior. It prints
`E2E PASS` or `E2E FAIL: <reason>` and exits non-zero on failure. `--break-delivery`
schedules a notification, stops the backend, and expects delivery to fail (exit 1).

## Observability

```sh
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

- Prometheus: <http://localhost:9090> (scrapes the backend `/metrics` endpoint)
- Grafana: <http://localhost:3001> — dashboard **Scheduled Notifications**

Metrics: `notifications_total{status}`, `notification_delivery_latency_seconds`
(histogram), `websocket_connections_active`, and `event_loop_lag_seconds`.

## Kubernetes

```sh
kubectl apply --dry-run=server -f k8s/
```

Manifests cover PostgreSQL, Temporal, Temporal UI, the backend, the frontend, and the
Ingress. They require images `notifications/backend:1.0.0` and
`notifications/frontend:1.0.0`. A local cluster is not included; see
[specs/003-release-readiness/evidence/kubernetes.md](specs/003-release-readiness/evidence/kubernetes.md)
for the validation status.

## Documentation

- [Quickstart](specs/003-release-readiness/quickstart.md) — detailed flows and expected
  output
- [Spec](specs/003-release-readiness/spec.md) · [Plan](specs/003-release-readiness/plan.md)
  · [Tasks](specs/003-release-readiness/tasks.md)
- [Evidence](specs/003-release-readiness/evidence/) — E2E, observability, constitution,
  and Kubernetes results
