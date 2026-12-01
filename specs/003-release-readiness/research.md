# Research: Release Readiness — Usable UI, Automated E2E, and Operational Evidence

## Summary

All unknowns in the plan's Technical Context are resolved. The backend is treated as frozen except for the metrics wiring permitted by FR-021. The frontend is a React 19 + JavaScript + Vite SPA tested with Vitest and React Testing Library. The E2E suite is a dependency-free Node runner that drives Docker Compose and the existing REST/WebSocket/Temporal surfaces. Metrics are exposed on the existing API port, the registry is corrected to a histogram so the existing dashboard p95 query works, and observability evidence is collected with a Compose Prometheus/Grafana overlay and a containerized k6 run.

## Decisions

### 1. Frontend stack: React 19 + JavaScript + Vite + Vitest, no framework beyond React

**Decision**: Build the UI as a single-page React 19 application in plain JavaScript with Vite 6, Vitest 2, jsdom, React Testing Library, and plain CSS. No router, state-management library, component library, or TypeScript. Add only test-only dev dependencies.

**Rationale**: This matches the spec's assumptions and the existing `frontend/package.json`. The app has one screen with a form, a filter bar, a list, and a connection badge; a router or store would add indirection without solving a real problem. Relative API URLs keep the same build working behind the Vite dev proxy, the Compose nginx proxy, and the Kubernetes ingress.

**Alternatives considered**:
- TypeScript — rejected by the spec assumption; adds build/config work without a release requirement.
- Redux/Zustand/React Query — the entire server state is one list plus one WebSocket; React state and a reload function are sufficient.
- Next.js — server rendering and routing are unnecessary for a local single-page tool.

### 2. UI data flow: fetch once per user, filter client-side

**Decision**: `GET /api/v1/notifications?userId=...` fetches the user's notifications. Status and date-range filters are applied in a pure client-side function over that list. The UI does not send `status`, `from`, or `to` to the API.

**Rationale**: The backend list handler chooses the date-range query whenever both `from` and `to` are present and ignores `status`; otherwise it filters by status only. Supporting status **and** date range would require a backend/query change, which the spec freezes. Client-side filtering satisfies FR-002 and the acceptance scenarios, keeps one source of truth in the UI, and makes empty-vs-filtered states explicit.

**Alternatives considered**:
- Two API calls and client-side intersection — more requests and more failure modes for no benefit at this scale.
- Extend the backend query — violates the backend freeze for a non-blocking requirement.
- Send only status — cannot combine with a date range, so it fails the acceptance scenario.

### 3. WebSocket lifecycle: fixed retry, reload on every open

**Decision**: A `useNotificationSocket(userId, onMessage, onOpen)` hook opens `ws(s)://<host>/ws/notifications?userId=...`. On close it sets `reconnecting`, retries after 2 seconds, and closes the old socket before opening a new one when `userId` changes. Every successful open invokes `onOpen`, which reloads the list.

**Rationale**: FR-013 requires that deliveries missed while offline remain visible after reconnect. Reloading on open is the simplest reconciliation and also covers a delivery that completed between the last render and the connection. A fixed 2-second retry is adequate for a local single-instance tool and avoids an untested backoff policy.

**Alternatives considered**:
- Exponential backoff — more code and timers; no requirement and no server protection need at this scale.
- Event replay/buffer — the backend has no replay endpoint; a list refresh is the supported reconciliation path.
- Keep the old socket until the new one opens — risks rendering the previous user's messages, which acceptance scenario 12 forbids.

### 4. Idempotency key: one UUID per schedule attempt, reused on retry

**Decision**: On the first submit of a form attempt, generate `crypto.randomUUID()` and store it in a ref. Reuse that key for retries of the same attempt. Clear it after a successful response or when the user edits a form field. Send it as `Idempotency-Key`; never truncate it. Surface a backend validation error verbatim if the key is rejected.

**Rationale**: FR-012 requires retry stability without duplicate notifications. A UUID is 36 characters, well under the backend's 255-character limit, so normal use cannot hit the length error; the API error path still displays it if a future custom key is introduced. Clearing on edit prevents an edited payload from being silently deduplicated against the previous attempt.

**Alternatives considered**:
- Generate a key per HTTP request — a network retry would create a duplicate.
- Persist keys in `localStorage` — unnecessary across page reloads; the spec scopes idempotency to an attempt.
- Let the user type a key — not required by the UI acceptance scenarios and adds a validation surface.

### 5. Local time handling

**Decision**: Use `<input type="datetime-local">`; convert with `new Date(value).toISOString()` before submission. Validate `new Date(value).getTime() > Date.now()` before sending and show an inline error otherwise. The backend remains the final authority.

**Rationale**: `datetime-local` gives a local wall-clock value with no timezone; the `Date` constructor interprets it in the browser's local zone, and `toISOString()` emits UTC ISO-8601. This handles daylight-saving transitions through the platform's timezone database and satisfies FR-011.

**Alternatives considered**:
- Manual UTC offset math — error-prone around DST.
- A date-picker library — a native input is sufficient and avoids a dependency.

### 6. Serving the UI: Vite in development, nginx in Compose/Kubernetes

**Decision**: `npm run dev` serves Vite on port 5173 with `/api` and `/ws` proxied to `http://localhost:8080`. The production image is a multi-stage build (`node:22-alpine` → `nginx:alpine`) serving static files on port 80, with `/api` and `/ws` proxied to `backend:8080` and an SPA fallback to `index.html`. Compose publishes `3000:80`; the Kubernetes backend Service is named `backend` so the same nginx config works.

**Rationale**: FR-022 requires a browser-openable UI in the reference environment. A single relative-URL build works in both environments, and nginx is the smallest production server for static assets. Naming the Kubernetes Service `backend` avoids a templating layer or a second nginx config.

**Alternatives considered**:
- Serve the SPA from Vert.x static handler — couples UI releases to the frozen backend and complicates the frontend container requirement.
- Vite dev server in Compose — not a production-like serving path and adds a Node runtime to the reference stack.
- Separate nginx configs per environment — duplicate files for a one-line host difference.

### 7. E2E runner: dependency-free Node script driving Compose

**Decision**: Implement `e2e/run.mjs` with Node's global `fetch` and `WebSocket` (Node 22+). Helpers use `child_process.execFile` to run `docker compose` commands. The suite:
- schedules with a unique `e2e-<runId>` user prefix;
- checks workflow existence with `docker compose exec -T temporal temporal workflow describe --workflow-id <id> --namespace default`;
- stops/starts `temporal` for the unavailable case and `backend` for the broken-delivery proof;
- cleans rows with `docker compose exec -T postgres psql -U notifications -d notifications -c "DELETE FROM notifications WHERE user_id LIKE 'e2e-<runId>%'"` in a `finally` block;
- exits non-zero on the first failed assertion or timeout.

**Rationale**: US2 is an API/WebSocket/Temporal proof, not a browser test, so a browser automation dependency is unnecessary. Node 26 is already installed and its global `WebSocket` removes the need for a `ws` package. The auto-setup image contains the `temporal` CLI (verified), so no host CLI is required. `psql` is available in the Postgres image, so cleanup needs no new endpoint. A single command with explicit exit codes matches FR-015 and the independent-test wording.

**Alternatives considered**:
- Playwright — adds a browser and a large dependency for flows already covered by US1 unit tests and the manual browser check.
- JUnit/Testcontainers — couples the E2E suite to Maven and `mvn test`, which FR-015 forbids.
- `temporal` CLI on the host — an extra prerequisite; running it in the existing container is portable.
- Temporal UI HTTP API — version-dependent and less explicit than the CLI's exit code.

### 8. E2E timing and failure modes

**Decision**: Schedule happy-path notifications 8–10 seconds ahead. Assert the WebSocket message arrives within 5 seconds of `scheduledAt` and that `deliveredAt` is set. For offline-reconnect, schedule 5 seconds ahead with no client, wait until the scheduled time has passed, connect, and assert delivery within 5 seconds of connecting (the workflow's reconnect signal short-circuits the current backoff; the default attempt budget lasts roughly 31 seconds). For cancel-before-delivery, schedule 15 seconds ahead, cancel immediately, then wait past the scheduled time plus 5 seconds. For the broken-delivery proof, `--break-delivery` stops the backend immediately after a `201`, waits 20 seconds for a message that cannot arrive, and exits non-zero; a `finally` block restarts the backend and cleans up.

**Rationale**: These margins are large enough for Temporal timer/activity dispatch and small enough to keep the suite under a few minutes. The offline window is inside the five-attempt exponential budget (1+2+4+8+16 seconds). Stopping the backend is a real delivery break, so the happy-path assertion is demonstrably non-vacuous (FR-023).

**Alternatives considered**:
- 1-second schedules — flaky around timer dispatch and HTTP round trips.
- Waiting for all retries to exhaust for the offline case — minutes long and unnecessary; reconnect is the behavior under test.
- A test-only backend flag to disable delivery — violates the production-code no-mocks rule and changes the frozen backend.

### 9. Metrics endpoint and instrumentation points

**Decision**: Add `GET /metrics` to the existing `NotificationVerticle` on port 8080, returning Prometheus text format (`text/plain; version=0.0.4`). Instrument:
- `notifications_total{status="scheduled"}` after a successful `201` schedule (not on idempotent `200`);
- `notifications_total{status="sending"}` in `PersistDeliveryActivity.markSending`;
- `notifications_total{status="delivered"}` and the latency observation in `PushWebSocketActivity` after the socket write and delivered persistence succeed;
- `notifications_total{status="failed"}` and `{status="cancelled"}` in `PersistDeliveryActivity.persistDelivery`;
- `websocket_connections_active` by setting the gauge to `WebSocketSessionManager.size()` after register/unregister;
- latency as `now - Instant.parse(scheduledAt)` in milliseconds at the successful push.

**Rationale**: These are the real boundaries where state changes occur; no synthetic traffic or background poller is introduced. Using `size()` avoids double-decrement bugs when a session closes or is replaced. Cancelled is counted once, in the workflow's persist path, rather than in both the cancel endpoint and the workflow.

**Alternatives considered**:
- A separate metrics verticle/port — more deployment surface; the API port is already scraped in Compose and Kubernetes.
- Counting in the HTTP handlers only — misses workflow-driven `failed`/`cancelled` transitions.
- Incrementing/decrementing the gauge in the handler — double-close and session-replacement races make `size()` more reliable.

### 10. Latency metric type: histogram, not summary

**Decision**: Replace the summary rendering in `MetricsRegistry` with a Prometheus histogram: cumulative buckets `0.1, 0.25, 0.5, 1, 2, 5, 10, 30` seconds, plus `_count` and `_sum`. Keep the dashboard's existing `histogram_quantile(0.95, rate(notification_delivery_latency_seconds_bucket[5m]))` query unchanged.

**Rationale**: The dashboard's p95 panel cannot be computed from a summary. The spec explicitly allows correcting either side (FR-017); correcting the exposition preserves the dashboard's intended p95 view and is a small, tested change. A summary would force replacing the p95 panel with an average, which is less useful evidence.

**Alternatives considered**:
- Change the dashboard to `_sum / _count` — loses the p95 acceptance signal and weakens SC-004.
- Emit both summary and histogram — duplicate series and ambiguity about which one the dashboard uses.

### 11. Observability validation stack

**Decision**: Add `docker-compose.observability.yml` with Prometheus scraping `backend:8080/metrics` every 5 seconds and Grafana on port 3001, anonymous access enabled, a provisioned Prometheus datasource, and the existing `k8s/grafana-dashboard.json` mounted as a dashboard. Run k6 with `docker run --rm -v "$PWD/k6:/scripts" -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run /scripts/load-test.js` on macOS (host networking on Linux).

**Rationale**: The reference Compose stack has no Prometheus or Grafana, and the spec allows documenting their setup with the evidence. An overlay keeps the base stack unchanged, is repeatable, and uses the dashboard file already in the repository. k6 is not installed on the host; the official container is the least setup.

**Alternatives considered**:
- Add Prometheus/Grafana to the base Compose file — expands the default stack for a validation-only concern.
- Screenshot-only Grafana check — not reproducible and not evidence of the query.
- Install k6 on the host — an extra machine-level prerequisite.

### 12. Kubernetes stack

**Decision**: Complete `k8s/` with:
- Postgres Deployment + 1 Gi PVC + Service + init SQL ConfigMap;
- Temporal `auto-setup` Deployment + Service (`DB=postgres12`, `POSTGRES_SEEDS=postgres`, credentials from the Secret);
- Temporal UI Deployment + Service on 8082;
- backend Deployment consuming the ConfigMap and Secret via `envFrom`, with `/health` readiness/liveness probes;
- frontend nginx Deployment + Service on 80;
- ingress paths `/api`, `/ws`, `/health` → `backend:8080`, `/` → `frontend:80`.

Redis is omitted because it is unused. Probes are role-appropriate: `pg_isready` for Postgres, TCP 7233 for Temporal, HTTP `/` for the UI and frontend, HTTP `/health` for the backend. Validation is attempted with `kubectl apply --dry-run=server`; because no cluster context exists, a client-side schema check is the fallback and US5 is recorded as unverified if server-side validation is unavailable, as the spec permits.

**Rationale**: This is the minimum set that makes the stack runnable beyond Compose and satisfies FR-020. Reusing the frontend nginx image and the `backend` Service name keeps configuration coherent. A StatefulSet is unnecessary for a single replica with a PVC.

**Alternatives considered**:
- Helm chart — out of scope and more machinery than a local stack needs.
- Include Redis — no code path uses it; it would be a misleading dependency.
- Separate namespace — adds a prerequisite without a release requirement.

### 13. Constitution status and tracing note

**Decision**: Treat US4 as verification, not a rewrite. At plan time `HEAD` already contains v1.0.0 (ratified 2026-11-27, amended 2026-11-30), the working tree matches `HEAD`, and a placeholder/scratch search is clean. The implementation records the verification commands and output. The OpenTelemetry `Telemetry` class exists but is never initialized; this is documented as a limitation of the reference stack. If the review judges the constitution's "OpenTelemetry tracing" statement to be a disagreement with the code, add a one-line amendment (v1.0.1) stating that tracing is scaffolded but not initialized in the reference stack, rather than changing the backend outside FR-021.

**Rationale**: The spec's baseline says the constitution is uncommitted, but the repository contradicts that finding; re-litigating an already-ratified file would create churn. US4's acceptance criteria are satisfied by an independent verification against the code, a clean placeholder search, and a `HEAD` comparison. Tracing is not required by FR-016/FR-017, so wiring it would exceed the permitted backend changes.

**Alternatives considered**:
- Rewrite the constitution from the spec baseline — would discard the ratified version and misstate the repository.
- Initialize `Telemetry` unconditionally — would attempt OTLP export to an absent collector and add backend scope outside FR-021.

### 14. Frontend testing strategy

**Decision**: Vitest with `environment: 'jsdom'`, a setup file importing `@testing-library/jest-dom`, and tests for: pure filters, API error mapping, schedule form validation/backend errors/idempotency reuse, list rendering/cancel states, and the socket hook with a fake `WebSocket` and fake timers. Mock `fetch` and `WebSocket` at the test boundary; no live backend is required.

**Rationale**: Acceptance scenario 15 requires `npm test` to pass with no backend and cover form validation, filtering, cancel, API, and WebSocket behavior. These are the seams where the UI logic lives; rendering the whole app against a fake API would add coupling without more coverage.

**Alternatives considered**:
- End-to-end browser tests in Vitest — US2 covers the integrated API/WS path; browser automation is not required.
- Testing only through `App` — harder to isolate validation and socket timing, and slower.

## Open Items

None. Implementation-time unknowns are operational only: whether a Kubernetes server-side dry-run endpoint becomes available, and the exact observed k6/Grafana values. Both have documented fallbacks in the plan and quickstart.
