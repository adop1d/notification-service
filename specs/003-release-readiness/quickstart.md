# Quickstart: Release Readiness Validation

This guide proves US1–US5 end to end. It records commands and expected outcomes; implementation details live in `tasks.md`. Evidence is written under `specs/003-release-readiness/evidence/` as each section is run.

## Prerequisites

- Docker 29+ with the Compose plugin.
- Node 22+ (Node 26 on the reference host) and npm.
- Java 21 and Maven (for the backend unit suite).
- `kubectl` for US5. A local cluster (kind/minikube) or a reachable server-side dry-run endpoint is required for full validation; without one, US5 is recorded as unverified.
- Free host ports: `3000` (UI), `8080` (API/WS/metrics), `8081` (OpenAPI), `8082` (Temporal UI), `9090` (Prometheus), `3001` (Grafana), `5432`, `6379`.

## 1. Start the reference stack

```bash
docker compose up -d --build
docker compose ps
curl -s http://localhost:8080/health
```

Expected: `postgres`, `redis`, `temporal`, `temporal_ui`, `backend`, and `frontend` are up; `/health` returns `{"status":"UP"}`. Open the UI at <http://localhost:3000>.

## 2. US1 — Browser flow (P1)

Run with the stack up and the browser open.

1. Enter `demo-user` and apply it. The connection badge shows **Connected**.
2. Schedule a notification 1 minute ahead with a title and body.
   - Expected: the result shows the returned `id`, `status: scheduled`, and `temporalWorkflowId`.
3. Wait for the scheduled time.
   - Expected: the delivery appears live in the list without a refresh; the row shows `delivered`, `deliveredAt`, and `attempts/maxAttempts`.
4. Schedule a second notification, then cancel it before delivery.
   - Expected: `204` path, the row becomes `cancelled`, and no cancel action remains.
5. Schedule a notification, let it deliver, then attempt to cancel it.
   - Expected: the UI explains it can no longer be cancelled and refreshes the row to `delivered`.
6. Exercise filters:
   - Status `delivered` shows only delivered rows.
   - A date range that excludes everything shows the filtered-empty message.
   - Clearing filters restores the full list.
   - A user with no notifications shows the unfiltered empty state, not an error.
7. Change the userId to `demo-user-2`.
   - Expected: the old stream closes, the new one opens, and the previous user's messages are gone.
8. Stop the backend (`docker compose stop backend`) and try to schedule.
   - Expected: a clear network error with a retry action, no success state. Restart with `docker compose start backend`.
9. Run the unit suite with no backend running:

```bash
cd frontend && npm test
```

Expected: all tests pass; form validation, filtering, cancel behavior, API error mapping, and WebSocket reconnect are covered.

**SC-001 check**: complete steps 1–4 in under 2 minutes without curl.

Record the result in `evidence/e2e.md` (or a UI section) with the browser and timestamp.

## 3. US2 — Automated E2E (P2)

With a clean stack running:

```bash
node e2e/run.mjs
```

Expected final line: `E2E PASS`. The runner schedules, confirms the Temporal workflow, receives the WebSocket message, asserts delivery within 5 seconds, and exercises duplicate idempotency, cancel-before-delivery, cancel-after-delivery, offline-reconnect, and Temporal-unavailable recovery.

Run it a second time immediately:

```bash
node e2e/run.mjs
```

Expected: `E2E PASS` again, with no manual cleanup and no dependency on the first run's data. Verify no test rows remain:

```bash
docker compose exec -T postgres psql -U notifications -d notifications \
  -c "SELECT count(*) FROM notifications WHERE user_id LIKE 'e2e-%';"
```

Expected: `0`.

Prove the happy path is not vacuous:

```bash
node e2e/run.mjs --break-delivery
echo "exit=$?"
```

Expected: the command fails with a delivery timeout and `exit=1` (non-zero). The runner restarts the backend and cleans up. Confirm `curl -s http://localhost:8080/health` returns UP afterward.

Record both runs and the deliberate-failure exit code in `evidence/e2e.md`.

## 4. US3 — Operational evidence (P2)

### 4.1 Metrics from real traffic

Generate traffic (the E2E run already does):

```bash
node e2e/run.mjs
curl -s http://localhost:8080/metrics
```

Expected lines include:

```text
notifications_total{status="scheduled"} <n>
notifications_total{status="delivered"} <n>
notifications_total{status="cancelled"} <n>
notification_delivery_latency_seconds_bucket{le="+Inf"} <n>
notification_delivery_latency_seconds_count <n>
notification_delivery_latency_seconds_sum <seconds>
websocket_connections_active <n>
```

Check the connection gauge: connect a client, read the gauge, disconnect, read again.

```bash
node -e 'const ws=new WebSocket("ws://localhost:8080/ws/notifications?userId=gauge-check"); ws.onopen=()=>setTimeout(()=>ws.close(),10000)'
curl -s http://localhost:8080/metrics | grep websocket_connections_active
```

Expected: `1` while connected, `0` after the client closes.

### 4.2 Grafana dashboard

Start Prometheus and Grafana alongside the stack:

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d prometheus grafana
```

- Prometheus: <http://localhost:9090> → Status → Targets; the `notifications` target is UP.
- Grafana: <http://localhost:3001> → dashboard **Scheduled Notifications**.

Expected after a scrape interval (5s) and some traffic:
- Notifications per hour and success/failure rate show values.
- Active WebSocket connections shows the current gauge.
- p95 delivery latency shows a value, not "No data" (the registry emits a histogram).

If a panel is empty, record the query, the metric response, and whether the mismatch is in the dashboard or the exposition.

### 4.3 k6 load test

Run the existing script from the official container:

```bash
docker run --rm -v "$PWD/k6:/scripts" \
  -e BASE_URL=http://host.docker.internal:8080 \
  grafana/k6 run /scripts/load-test.js
```

On Linux, replace the mount path and use `--network host` with `BASE_URL=http://localhost:8080`.

Expected: thresholds pass (`http_requests_failed rate < 0.01`, `notification_schedule_latency p95 < 5000 ms`). The run schedules notifications 2 minutes ahead; allow time for delivery before checking metrics/dashboard.

Record the exact command, date, k6 summary (checks, thresholds, p95), `/metrics` sample, Grafana panel observations, and limitations in `evidence/observability.md`. Document the registry correction: the p95 panel uses `notification_delivery_latency_seconds_bucket`, and the registry now emits a histogram instead of a summary.

## 5. US4 — Constitution verification (P3)

```bash
git show HEAD:.specify/memory/constitution.md | diff - .specify/memory/constitution.md
grep -nE '\[[A-Z_]+\]|TODO|TBD|scratch' .specify/memory/constitution.md
git status --short .specify/memory/constitution.md
git log -1 --format='%H %s' -- .specify/memory/constitution.md
```

Expected:
- `diff` and `grep` produce no output.
- `git status` produces no output (working tree matches `HEAD`).
- The last commit is the ratification commit and contains version 1.0.0, ratification date, and amendment date.

Review each principle against the code. If a disagreement is found (for example, the OpenTelemetry scaffold is never initialized), record it as an amendment with the code's behavior as the source of truth and bump the version. Record the commands, commit hash, and review notes in `evidence/constitution.md`.

## 6. US5 — Kubernetes stack (P3, non-blocking)

Validate manifests:

```bash
kubectl apply --dry-run=server -f k8s/
```

Expected: every resource is accepted (`created (server dry run)` or equivalent). If no cluster/context is available, record US5 as unverified; a schema-only render check is not a substitute for server-side validation.

With a local cluster:

```bash
kind create cluster --name notifications
kubectl apply -f k8s/
kubectl get pods -w
kubectl rollout status deployment/backend
kubectl rollout status deployment/frontend
kubectl get ingress
```

Expected: Postgres, Temporal, Temporal UI, backend, and frontend pods become Ready; the ingress routes `/` to the UI, `/api` to the API, and `/ws` to the WebSocket endpoint.

Record the command, accepted resources, pod readiness, and any unverified item in `evidence/kubernetes.md`. US5 must not block US1–US4.

## 7. Unit suites (independent of the stack)

```bash
cd backend && mvn test
cd ../frontend && npm test
```

Expected: both pass with no Docker Compose stack and no live backend. Neither suite invokes the E2E runner.

## 8. Teardown

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml down
docker compose down -v
```

## Evidence Checklist

| File | Required content |
|---|---|
| `evidence/e2e.md` | Two consecutive `E2E PASS` runs, deliberate-break non-zero exit, cleanup count `0` |
| `evidence/observability.md` | `/metrics` samples, gauge before/after, Grafana panel results, k6 command + summary + thresholds, registry correction |
| `evidence/constitution.md` | `HEAD` diff, placeholder search, commit hash, review notes/amendments |
| `evidence/kubernetes.md` | Apply/dry-run command, accepted resources, readiness, unverified items |
