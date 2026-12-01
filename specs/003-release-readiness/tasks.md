---

description: "Task list for Release Readiness — Usable UI, Automated E2E, and Operational Evidence"
---

# Tasks: Release Readiness — Usable UI, Automated E2E, and Operational Evidence

**Input**: Design documents from `/specs/003-release-readiness/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: Included. Spec acceptance scenario 15 requires `npm test` coverage, and Constitution Principle II (Test-First, NON-NEGOTIABLE) mandates tests before implementation. Backend test scope covers the permitted metrics change: registry rendering plus counter wiring in the existing activity tests.

**Organization**: Tasks are grouped by user story. US1 is the MVP. US2–US3 are release-critical P2. US4–US5 are P3; US5 is explicitly non-blocking.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: User story label (US1–US5) for story-phase tasks only
- Exact file paths are included in every task

## Path Conventions

Repository root: `/Users/kelvinpuche/Documents/docs/self-coding/notification-system/spec-impl`

- Backend (Java 21, Vert.x): `backend/src/main/java/com/notifications/`, tests in `backend/src/test/java/com/notifications/`
- Frontend (React 19, JavaScript, Vite): `frontend/`, tests in `frontend/tests/`
- E2E runner (Node 22+ built-ins): `e2e/`
- Operational assets: `ops/`, `docker-compose.observability.yml`, `k8s/`
- Evidence: `specs/003-release-readiness/evidence/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Frontend toolchain and directory scaffolding required before any story work.

- [ ] T001 Install test-only frontend dependencies `jsdom`, `@testing-library/react`, `@testing-library/user-event`, and `@testing-library/jest-dom` in `frontend/package.json`; regenerate `frontend/package-lock.json` with `npm install`
- [ ] T002 [P] Create `frontend/vite.config.js` with the React plugin, dev proxy for `/api` and `/ws` to `http://localhost:8080`, and Vitest config (`environment: 'jsdom'`, `setupFiles: './tests/setup.js'`)
- [ ] T003 [P] Create `frontend/tests/setup.js` importing `@testing-library/jest-dom`, and scaffold directories `e2e/lib/`, `ops/grafana/provisioning/datasources/`, `ops/grafana/provisioning/dashboards/`, `specs/003-release-readiness/evidence/`

---

## Phase 2: Foundational (Shared Backend Observability Contract)

**Purpose**: The single permitted backend change — the metrics registry histogram — is shared by US3 and the existing Grafana dashboard query. US1 and US2 do not depend on this phase and may start immediately after Setup.

**⚠️ US3 cannot begin until T004 and T005 are complete.**

- [ ] T004 [P] Create `backend/src/test/java/com/notifications/observability/MetricsRegistryTest.java` asserting `notification_delivery_latency_seconds` renders as a histogram: cumulative buckets `0.1, 0.25, 0.5, 1, 2, 5, 10, 30`, a `+Inf` bucket equal to `_count`, `_count`/`_sum` series, negative observations clamped to zero, and no summary-style rendering
- [ ] T005 Replace the summary rendering in `backend/src/main/java/com/notifications/observability/MetricsRegistry.java` with the histogram defined in [contracts/metrics.md](contracts/metrics.md); run `cd backend && mvn test` and confirm T004 fails before the change and passes after it

**Checkpoint**: Registry emits a Prometheus histogram; the existing dashboard p95 query becomes computable.

---

## Phase 3: User Story 1 — Use the system from a browser (Priority: P1) 🎯 MVP

**Goal**: A React SPA on port 3000 that schedules, lists/filters, cancels, and receives live WebSocket deliveries, with explicit loading/empty/error states.

**Independent Test**: Run `cd frontend && npm test` with no backend (all pass). Then start the Compose stack and complete schedule → receive → list → cancel in a browser using only the UI (quickstart §2).

### Tests for User Story 1 ⚠️ (write first, confirm they FAIL)

- [ ] T006 [P] [US1] Create `frontend/tests/filters.test.js` covering status filtering, inclusive `from`/`to` date range, `from > to` validation without filtering, clearing filters restoring the full list, and distinguishing empty list vs empty filtered result
- [ ] T007 [P] [US1] Create `frontend/tests/api.test.js` covering schedule/list/cancel request shapes against [contracts/frontend-api.md](contracts/frontend-api.md), `Idempotency-Key` header reuse, and error mapping for `400`, `404`, `500`, `503`, and network failure (no fabricated success, no empty-list substitution)
- [ ] T008 [P] [US1] Create `frontend/tests/schedule-form.test.jsx` covering required non-blank title/body, title length 1–200, rejection of a scheduled time equal to now or in the past before any request, local-time-to-UTC conversion including a DST-boundary case, verbatim backend error display, no success state on `400`/`503`, one `crypto.randomUUID()` key reused across retries and cleared on success or form edit, no truncation of keys longer than 255 characters, and a duplicate `200` response rendering the same `id` without adding a second list entry
- [ ] T009 [P] [US1] Create `frontend/tests/notification-list.test.jsx` covering rendering of status, `attempts/maxAttempts`, `scheduledAt`, `deliveredAt` (with `—` when null), `temporalWorkflowId` (with `—` when null), cancel action only for `scheduled`/`sending`, loading state, unfiltered empty state, filtered-empty state, successful `204` cancel updating the row to `cancelled` with no remaining cancel action, and `400` cancel explaining the notification can no longer be cancelled and refreshing the row
- [ ] T010 [P] [US1] Create `frontend/tests/socket.test.jsx` covering `connecting`/`connected`/`reconnecting` states, fixed 2-second retry after close, list reload on every successful open, old socket closed before a new one opens on `userId` change, and no previous user's messages rendered after the change

### Implementation for User Story 1

- [ ] T011 [P] [US1] Create `frontend/src/filters.js` with the pure status/date-range filtering rules from [data-model.md](data-model.md) (`NotificationFilters`: `all|scheduled|sending|delivered|failed|cancelled`, inclusive bounds)
- [ ] T012 [P] [US1] Create `frontend/src/api.js` implementing schedule (POST with `Content-Type: application/json` and `Idempotency-Key`), list (GET by `userId`), get-by-id, and cancel (DELETE), mapping `{ "error": "<message>" }` and network failures into the `RequestState` shape from [data-model.md](data-model.md)
- [ ] T013 [P] [US1] Create `frontend/src/useNotificationSocket.js` opening `ws(s)://<host>/ws/notifications?userId=...`, exposing `ConnectionState`, retrying after 2 seconds, invoking `onOpen` to reload the list, and closing the old socket before opening a new one on `userId` change
- [ ] T014 [P] [US1] Create `frontend/src/components/ConnectionBadge.jsx` rendering `idle` (no badge), `connecting` ("Connecting…"), `connected` ("Connected"), `reconnecting` ("Reconnecting…"), and `disconnected` ("Disconnected")
- [ ] T015 [US1] Create `frontend/src/components/ScheduleForm.jsx` with `datetime-local` input converted via `new Date(value).toISOString()`, future-time validation (`new Date(value).getTime() > Date.now()`), disabled submit while in flight, inline validation/backend errors shown verbatim (including an `Idempotency-Key` rejection), and the schedule result showing `id`, `status`, and `temporalWorkflowId` (depends on T012)
- [ ] T016 [US1] Create `frontend/src/components/NotificationList.jsx` rendering rows per [data-model.md](data-model.md) display rules, local-time formatting, status badges, an `onCancel` prop used only for `scheduled`/`sending` rows, a per-row in-flight/error/notice state, and the three distinct states: loading, empty, error-with-retry (depends on T011, T012)
- [ ] T017 [US1] Create `frontend/src/App.jsx` holding `userId`, the notification list, filters, request state, and socket wiring; trim `userId` before applying; clear the old list and reload on `userId` change; upsert WebSocket deliveries and schedule results by `id` so a duplicate `200` never adds a second row; implement `handleCancel` — `204` updates the row to `cancelled`, `400` shows the backend message and refreshes that row via `GET /api/v1/notifications/{id}`, `404`/`500`/network failures show an error with retry (depends on T012, T013, T014, T015, T016)
- [ ] T018 [US1] Create `frontend/index.html`, `frontend/src/main.jsx`, and `frontend/src/styles.css` with the single-screen layout (user bar, schedule form, filter bar, list, connection badge)
- [ ] T019 [P] [US1] Create `frontend/Dockerfile` (multi-stage `node:22-alpine` build → `nginx:alpine`) and `frontend/nginx.conf` with SPA fallback to `index.html` and `/api`/`/ws` proxying to `backend:8080`
- [ ] T020 [US1] Add the `frontend` service to `docker-compose.yml` publishing `3000:80`, depending on `backend`, with the same relative API/WebSocket paths used by the Vite dev proxy
- [ ] T021 [US1] Run `cd frontend && npm test` with no backend and fix until T006–T010 pass; confirm `npm run build` succeeds
- [ ] T022 [US1] Start `docker compose up -d --build`, execute quickstart §2 browser flow (schedule → live delivery → list → filters → cancel → cancel-after-delivery rejection → userId change → backend-stopped error), time steps 1–4 and confirm under 2 minutes (SC-001), and record the browser, timestamp, duration, and results in `specs/003-release-readiness/evidence/e2e.md`

**Checkpoint**: US1 is fully functional in a browser and unit-tested without a backend. This is the MVP.

---

## Phase 4: User Story 2 — One-command automated end-to-end proof (Priority: P2)

**Goal**: `node e2e/run.mjs` proves schedule → durable workflow → WebSocket → delivered, plus the release failure modes, with cleanup and a non-vacuous broken-delivery check.

**Independent Test**: On a clean stack, `node e2e/run.mjs` prints `E2E PASS`; a second immediate run passes; `node e2e/run.mjs --break-delivery` exits non-zero.

- [ ] T023 [P] [US2] Create `e2e/lib/assert.mjs` with assertion helpers that record `ScenarioResult` fields (`name`, `status`, `startedAt`, `finishedAt`, `observations`, `failure`) per [data-model.md](data-model.md) and format expected-vs-observed failure output
- [ ] T024 [P] [US2] Create `e2e/lib/api.mjs` with `fetch` wrappers for schedule (returns status, body, and `Idempotency-Key` header), list, get-by-id, and cancel, reading `BASE_URL` (default `http://localhost:8080`)
- [ ] T025 [P] [US2] Create `e2e/lib/ws.mjs` with a global-`WebSocket` client exposing a message queue, open/close waiters, and a delivery timeout (`E2E_TIMEOUT_MS`, default `20000`), deriving `WS_URL` from `BASE_URL` unless overridden
- [ ] T026 [P] [US2] Create `e2e/lib/docker.mjs` wrapping `child_process.execFile` for `docker compose` in `COMPOSE_PROJECT_DIR`: exec into `temporal` for `temporal workflow describe --workflow-id "notification-<id>" --namespace default`, exec `psql` in `postgres` for cleanup, and stop/start `temporal` or `backend` with a `/health` wait
- [ ] T027 [US2] Create `e2e/run.mjs` runner skeleton and happy path, run from the repository root: generate `runId`/`userPrefix` (`e2e-<runId>`), schedule 8–10 seconds ahead, assert `201`, assert the workflow exists, wait for the WebSocket message, assert `delivered` with `deliveredAt` set and delivery within 5 seconds of `scheduledAt`; implement exit codes `0` (pass), `1` (assertion/timeout/HTTP/WS failure), `2` (prerequisite/Compose failure), and `130` (SIGINT with cleanup still attempted); on failure print expected vs observed plus the last 50 lines of `backend` and `temporal` logs; always clean up `DELETE FROM notifications WHERE user_id LIKE 'e2e-<runId>%'` in a `finally` block and restart any stopped service
- [ ] T028 [US2] Extend `e2e/run.mjs` with the duplicate and cancellation scenarios from [contracts/e2e-runner.md](contracts/e2e-runner.md): idempotent duplicate (`200`, same id, one row, one message), cancel before delivery (`204`, `cancelled`, no message past scheduled time), and cancel after delivery using the happy-path notification (`400`, remains `delivered`)
- [ ] T029 [US2] Extend `e2e/run.mjs` with the offline-then-reconnect scenario: schedule 5 seconds ahead with no client, wait past the scheduled time, connect, and assert delivery within 5 seconds of connecting with final status `delivered`
- [ ] T030 [US2] Extend `e2e/run.mjs` with the Temporal-unavailable scenario: stop `temporal`, submit a schedule request, assert `503` and no row for that user, restart `temporal`, and wait for `/health` before continuing
- [ ] T031 [US2] Add the `--break-delivery` flag to `e2e/run.mjs`: schedule, stop `backend` immediately after `201`, wait for a delivery that cannot arrive, exit `1` with a delivery-timeout message, and restart the backend plus clean up in `finally`
- [ ] T032 [US2] Run `node e2e/run.mjs` twice consecutively and `node e2e/run.mjs --break-delivery`; verify the cleanup query returns `0` test rows; record commands, `E2E PASS` lines, the deliberate-break exit code, and the cleanup count in `specs/003-release-readiness/evidence/e2e.md`

**Checkpoint**: US2 passes on a clean stack, on a repeat run, and fails when delivery is broken.

---

## Phase 5: User Story 3 — Operational evidence from real traffic (Priority: P2)

**Goal**: `/metrics` exposes counters, a latency histogram, and the active-connection gauge; Grafana renders real data; k6 meets thresholds; evidence is recorded.

**Independent Test**: Generate traffic, read `http://localhost:8080/metrics`, confirm counter/gauge/histogram series change, open the Grafana dashboard, and run k6.

**⚠️ Requires Phase 2 (T004–T005).**

### Tests for User Story 3 ⚠️ (write first, confirm they FAIL)

- [ ] T033 [P] [US3] Extend `backend/src/test/java/com/notifications/temporal/activities/PushWebSocketActivityTest.java` and `PersistDeliveryActivityTest.java` to assert, via before/after registry values, that a successful push increments `notifications_total{status="delivered"}` and records a latency observation, and that `sending`, `failed`, and `cancelled` persist paths increment their counters

### Implementation for User Story 3

- [ ] T034 [P] [US3] Add `GET /metrics` to `backend/src/main/java/com/notifications/api/NotificationVerticle.java` returning `200` with `Content-Type: text/plain; version=0.0.4; charset=utf-8` and the registry's rendered text, and increment `notifications_total{status="scheduled"}` once per `201` schedule response; a repeated idempotent `200` MUST NOT increment (both changes touch this file, so keep them in one task)
- [ ] T035 [P] [US3] Increment `notifications_total{status="sending"}`, `{status="failed"}` on attempts exhausted, and `{status="cancelled"}` in `backend/src/main/java/com/notifications/temporal/activities/PersistDeliveryActivity.java`; cancellation is counted only here, not in the HTTP cancel handler
- [ ] T036 [P] [US3] Increment `notifications_total{status="delivered"}` and record `deliveredAt - scheduledAt` in milliseconds (clamped to zero) after the WebSocket write and delivered persistence succeed in `backend/src/main/java/com/notifications/temporal/activities/PushWebSocketActivity.java`, using `scheduledAt` from the workflow input
- [ ] T037 [P] [US3] Set `websocket_connections_active` to `WebSocketSessionManager.size()` after register and unregister in `backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java` so a replaced session does not change the count
- [ ] T038 [US3] Run `cd backend && mvn test` and fix until T004 and T033 pass and all existing tests remain green; confirm no API contract, schema, or delivery-semantics change
- [ ] T039 [P] [US3] Create `docker-compose.observability.yml` (Prometheus on `9090` scraping `backend:8080/metrics` every 5 seconds; Grafana on `3001` with anonymous access, provisioned Prometheus datasource, and the existing `k8s/grafana-dashboard.json` mounted as a dashboard) plus `ops/prometheus.yml` and the provisioning files under `ops/grafana/provisioning/`
- [ ] T040 [US3] Generate real traffic (`node e2e/run.mjs`), verify `GET /metrics` returns `200` with the Prometheus content type and samples `scheduled`/`delivered`/`cancelled` counters plus histogram `_count`/`+Inf`, verify the gauge is `1` with a connected client and `0` after it closes, confirm the Grafana notification/latency/connection panels render real data, and run `docker run --rm -v "$PWD/k6:/scripts" -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run /scripts/load-test.js`; record commands, dates, observed values, threshold results, the histogram correction, and limitations in `specs/003-release-readiness/evidence/observability.md`

**Checkpoint**: Metrics, dashboard, and k6 are validated with real traffic and recorded.

---

## Phase 6: User Story 4 — Ratify the constitution (Priority: P3)

**Goal**: Verify the already-committed constitution against the code, remove no placeholders (none expected), record any amendment, and prove `HEAD` matches the working tree.

**Independent Test**: Run the quickstart §5 commands; `git diff` and placeholder grep are empty, and `HEAD` contains v1.0.0 with the correct dates.

- [ ] T041 [US4] Run `git show HEAD:.specify/memory/constitution.md | diff - .specify/memory/constitution.md`, `grep -nE '\[[A-Z_]+\]|TODO|TBD|scratch' .specify/memory/constitution.md`, and `git status --short .specify/memory/constitution.md`; review each principle against the code (notably the uninitialized `Telemetry` tracing claim); record commands, commit hash, and review notes in `specs/003-release-readiness/evidence/constitution.md`
- [ ] T042 [US4] If the review finds a disagreement, record it as a one-line amendment with the code as source of truth, bump the version to 1.0.1 in `.specify/memory/constitution.md`, commit it, and re-verify the `HEAD` diff and placeholder search; otherwise record "no amendment required" in the evidence file

**Checkpoint**: `HEAD` contains the ratified constitution and the working tree is clean.

---

## Phase 7: User Story 5 — Deployable Kubernetes stack (Priority: P3, secondary, non-blocking)

**Goal**: A complete local Kubernetes stack: Postgres, Temporal auto-setup, Temporal UI, backend, frontend, coherent ConfigMap/Secret wiring, and role-appropriate probes.

**Independent Test**: `kubectl apply --dry-run=server -f k8s/` accepts every resource, or a local kind/minikube deploy reaches Ready. If no cluster/endpoint exists, US5 is recorded as unverified.

**⚠️ Must not block US1–US4.**

- [ ] T043 [P] [US5] Create `k8s/postgres.yaml` with a `postgres:16` Deployment, 1 Gi PVC, Service, the init SQL mounted from the ConfigMap at `/docker-entrypoint-initdb.d/01-init.sql`, and `pg_isready` readiness/liveness probes
- [ ] T044 [P] [US5] Create `k8s/temporal.yaml` with a `temporalio/auto-setup` Deployment (`DB=postgres12`, `POSTGRES_SEEDS=postgres`, credentials from the Secret), Service on 7233, and a TCP 7233 probe
- [ ] T045 [P] [US5] Create `k8s/temporal-ui.yaml` with a `temporalio/ui` Deployment (`TEMPORAL_ADDRESS=temporal:7233`), Service on 8082, and an HTTP `/` probe
- [ ] T046 [P] [US5] Create `k8s/frontend.yaml` with an nginx Deployment serving the frontend image on port 80, Service on 80, and an HTTP `/` probe
- [ ] T047 [US5] Update `k8s/configmap.yaml` with an `init.sql` key containing the exact contents of `backend/src/main/resources/db/migration/DatabaseMigration.sql` (single source of schema truth; do not duplicate DDL by hand) and the non-secret settings (`TEMPORAL_ADDRESS`, `POSTGRES_URL`, `HTTP_PORT`); update `k8s/secret.yaml` with `POSTGRES_USER`/`POSTGRES_PASSWORD`; Redis is not deployed
- [ ] T048 [US5] Update `k8s/deployment.yaml` (name `backend`, `envFrom` the ConfigMap and Secret, `/health` readiness/liveness probes, port 8080), `k8s/service.yaml`, and `k8s/ingress.yaml` (`/api`, `/ws`, `/health` → backend:8080; `/` → frontend:80)
- [ ] T049 [US5] Validate with `kubectl apply --dry-run=server -f k8s/` (fallback: `--dry-run=client` only as a schema check); if a local cluster is available, apply and wait for pod readiness and `kubectl rollout status deployment/backend`; record the command, accepted resources, readiness, and any unverified item in `specs/003-release-readiness/evidence/kubernetes.md`

**Checkpoint**: US5 is either validated or honestly recorded as unverified; it does not block release.

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Documentation, cleanup, and final release-gate verification across stories.

- [ ] T050 [P] Create `README.md` at the repository root (it does not currently exist) with the UI URL (`http://localhost:3000`), `npm test`, `node e2e/run.mjs`, the observability overlay, and the `kubectl` validation command; keep [quickstart.md](quickstart.md) as the detailed source; supports SC-003/`mvn test`+`npm test`+E2E all passing and SC-006 kubectl validation
- [ ] T051 [P] Verify release hygiene: `docker compose exec -T postgres psql -U notifications -d notifications -c "SELECT count(*) FROM notifications WHERE user_id LIKE 'e2e-%';"` returns `0`, no stopped services remain, and `git status` shows no generated build artifacts or lockfile drift
- [ ] T052 Run the full release gate in order — `cd backend && mvn test`, `cd frontend && npm test`, `node e2e/run.mjs` — and confirm all three pass without relying on the E2E runner from either unit suite; record the final results in `specs/003-release-readiness/evidence/e2e.md`
- [ ] T053 Audit the final diff: backend production changes are limited to `MetricsRegistry.java`, `NotificationVerticle.java`, `PushWebSocketActivity.java`, `PersistDeliveryActivity.java`, and `WebSocketSessionManager.java`; backend test changes are limited to new `MetricsRegistryTest.java` and extended `PushWebSocketActivityTest.java`/`PersistDeliveryActivityTest.java`; confirm no OpenAPI, schema, workflow, or delivery-semantics change and note the FR-021 exception in `specs/003-release-readiness/evidence/observability.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies — start immediately.
- **Foundational (Phase 2)**: No dependency on Setup; blocks US3 only. US1 and US2 may start after Setup in parallel with it.
- **US1 (Phase 3)**: Depends on T001–T003. No dependency on US2–US5.
- **US2 (Phase 4)**: Depends on T003 (scaffolding) and a running Compose stack; it does not require US1's UI code.
- **US3 (Phase 5)**: Depends on T004–T005 (histogram) and, for T040, a running stack and the E2E runner from US2 (or equivalent traffic).
- **US4 (Phase 6)**: Independent; can run any time.
- **US5 (Phase 7)**: Independent of US1–US4; may be deferred without blocking release.
- **Polish (Phase 8)**: Depends on the stories being delivered.

### User Story Dependencies

- **US1 (P1)**: Independent after Setup — MVP.
- **US2 (P2)**: Independent of US1; needs only the stack. T040's traffic generation benefits from US3 but does not require it.
- **US3 (P2)**: Independent of US1; depends on the Phase 2 registry change. Its end-to-end evidence run reuses US2's runner.
- **US4 (P3)**: Independent.
- **US5 (P3)**: Independent and non-blocking.

### Within Each User Story

- Tests are written and must fail before implementation.
- Pure helpers and clients before components; components before `App.jsx`.
- E2E libs before `run.mjs`; happy path before duplicate/cancel scenarios before offline/Temporal cases before `--break-delivery`.
- Metrics tests (T033) before counter instrumentation (T035–T037); the `/metrics` route and scheduled counter are verified end-to-end in T040.

### Parallel Opportunities

- Setup: T002 and T003 in parallel after T001.
- US1 tests: T006–T010 all in parallel (different files).
- US1 implementation: T011–T014 in parallel (different files); T019 in parallel with components.
- US2 libs: T023–T026 all in parallel.
- US3 instrumentation: T034–T037 all touch different files and can run in parallel after T033.
- US5 manifests: T043–T046 all in parallel.

---

## Parallel Example: User Story 1

```bash
# Tests first (must fail):
Task: "filters test in frontend/tests/filters.test.js"
Task: "api client test in frontend/tests/api.test.js"
Task: "schedule form test in frontend/tests/schedule-form.test.jsx"
Task: "notification list test in frontend/tests/notification-list.test.jsx"
Task: "socket hook test in frontend/tests/socket.test.jsx"

# Then independent helpers:
Task: "filters in frontend/src/filters.js"
Task: "api client in frontend/src/api.js"
Task: "socket hook in frontend/src/useNotificationSocket.js"
Task: "connection badge in frontend/src/components/ConnectionBadge.jsx"
```

## Parallel Example: User Story 2

```bash
Task: "assertions in e2e/lib/assert.mjs"
Task: "API wrappers in e2e/lib/api.mjs"
Task: "WebSocket client in e2e/lib/ws.mjs"
Task: "Compose/psql helpers in e2e/lib/docker.mjs"
```

## Parallel Example: User Story 3

```bash
Task: "counter wiring tests in PushWebSocketActivityTest.java and PersistDeliveryActivityTest.java"
Task: "metrics route and scheduled counter in NotificationVerticle.java"
Task: "persist counters in PersistDeliveryActivity.java"
Task: "delivered counter and latency in PushWebSocketActivity.java"
Task: "connection gauge in WebSocketSessionManager.java"
```

## Parallel Example: User Story 5

```bash
Task: "Postgres manifests in k8s/postgres.yaml"
Task: "Temporal manifests in k8s/temporal.yaml"
Task: "Temporal UI manifests in k8s/temporal-ui.yaml"
Task: "Frontend manifests in k8s/frontend.yaml"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001–T003).
2. Complete Phase 3: US1 (T006–T022).
3. **STOP and VALIDATE**: `npm test` with no backend, then the quickstart §2 browser flow.
4. Deploy/demo: `docker compose up -d --build` → `http://localhost:3000`.

### Incremental Delivery

1. Setup → US1 → validate (MVP).
2. US2 → `E2E PASS` twice plus broken-delivery failure.
3. Phase 2 → US3 → metrics/Grafana/k6 evidence.
4. US4 → constitution verification/amendment.
5. US5 → Kubernetes validation or honest "unverified" record.
6. Polish → full gate and diff audit.

### Parallel Team Strategy

- After Setup: Developer A takes US1 (UI), Developer B takes US2 (E2E runner), Developer C takes Phase 2 + US3 (metrics/observability).
- US4 and US5 are independent and can be picked up by anyone once P1/P2 are on track.
- US3's evidence run depends on US2's runner; coordinate the final observability run after US2 lands.

---

## Notes

- [P] tasks touch different files and have no dependency on incomplete tasks.
- US1 and US2 do not require the Phase 2 metrics change; US3 does.
- Tests must fail before implementation (Constitution Principle II).
- The backend stays frozen except the FR-021 observability files listed in T053.
- Schema ownership: `backend/src/main/resources/db/migration/DatabaseMigration.sql` is the single source; Compose already mounts it, and the Kubernetes ConfigMap must embed its exact contents.
- US5 must never delay or block US1–US4.
- Commit after each task or logical group; keep evidence files with the work they prove.
