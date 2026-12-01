# Implementation Plan: Release Readiness — Usable UI, Automated E2E, and Operational Evidence

**Branch**: `003-release-readiness` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/003-release-readiness/spec.md`

## Summary

Close the release gaps around the already feature-complete backend: build the React UI (P1), add a one-command Node E2E suite (P2), wire the existing metrics registry into the API and validate it with real traffic, Grafana, and k6 (P2), verify the already-committed constitution (P3), and complete the Kubernetes stack (P3, non-blocking). The backend is frozen except for the observability wiring explicitly allowed by FR-021.

Plan-time baseline corrections (verified 2026-11-30):

- `frontend/src` and `frontend/tests` exist but are empty; there is no UI code, and `docker-compose.yml` has no frontend service.
- The constitution **is already committed** at `HEAD` (`c821b03`, v1.0.0, ratified 2026-11-27, amended 2026-11-30) and the working tree matches it; no placeholders or scratch notes remain. US4 reduces to independent verification and recording, not a rewrite.
- Docker 29.8 and Docker Compose v5.5 are available. `kubectl` is installed but has **no current context**; no kind/minikube cluster is present. US5 server-side validation may have to be recorded as unverified per spec.
- Node 26.13 is available (global `fetch` and `WebSocket`), so the E2E suite needs no runtime dependencies.
- The `temporalio/auto-setup` image includes the `temporal` CLI, so workflow existence can be checked with `docker compose exec` rather than a host CLI.

## Technical Context

**Language/Version**: Java 21 (backend, unchanged except metrics); JavaScript ES2022 + React 19.1 (frontend); Node 26 for the E2E runner (Node 22+ required for global `WebSocket`); YAML for Compose/Kubernetes.

**Primary Dependencies**: Existing Vert.x 4.5.11, Temporal Java SDK 1.37.0, PostgreSQL 16; frontend React 19.1, Vite 6, Vitest 2.1; test-only `jsdom`, `@testing-library/react`, `@testing-library/user-event`; E2E uses Node built-ins only; k6 via the `grafana/k6` container; Prometheus and Grafana containers for evidence.

**Storage**: Existing PostgreSQL `notifications` table; **no schema change**. Metrics are in-process counters/gauges/histogram. E2E cleanup uses `psql` through Compose.

**Testing**: JUnit 5 (`mvn test`) for backend metrics rendering/wiring; Vitest + jsdom + React Testing Library (`npm test`) for UI units; `node e2e/run.mjs` for API/WebSocket/Temporal end-to-end proof; k6 for load thresholds.

**Target Platform**: Docker Compose reference stack (macOS/Linux), a desktop/mobile browser for the UI, and Kubernetes manifests validated by a local cluster or server-side dry run.

**Project Type**: Web application — existing Vert.x backend plus a new React SPA, an E2E runner, and operational assets.

**Performance Goals**: Delivery within 5 seconds of `scheduledAt` for a connected user (existing behavior); k6 thresholds `http_requests_failed rate < 0.01` and `notification_schedule_latency p95 < 5000 ms`.

**Constraints**: Single backend instance; WebSocket-only channel; no authentication; backend API/OpenAPI contract unchanged; no new UI framework, router, or state library; UI served on port 3000 through Compose; backend on 8080, OpenAPI on 8081, Temporal UI on 8082; Prometheus 9090 and Grafana 3001 for evidence; Kubernetes validation is best-effort because no cluster is currently configured.

**Scale/Scope**: Single-instance release validation; 5 user stories, 23 functional requirements; one new SPA, one E2E runner, one metrics route, a Compose observability overlay, and a completed local Kubernetes stack. No HA, multi-tenancy, TLS, or additional channels.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Status |
|---|---|---|
| I. Durable Orchestration | No schedule path bypasses Temporal; UI and E2E only consume the existing workflow. E2E asserts the workflow exists. | PASS |
| II. Test-First (TDD) | UI tests are written before UI implementation; the metrics registry test precedes the histogram change; E2E is the release gate. | PASS |
| III. Fail-Fast on Infrastructure Unavailability | E2E stops Temporal and asserts `503` with no row. No backend change to this path. | PASS |
| IV. Idempotent Scheduling | E2E repeats an `Idempotency-Key`; UI generates one key per attempt and reuses it on retry. | PASS |
| V. Cancel-Precedence Semantics | E2E covers cancel before and after delivery; UI only offers cancel for `scheduled`/`sending`. | PASS |
| Technology Stack | React 19 + JavaScript + Vite + Vitest and plain CSS, as the spec assumes. No new backend dependency. | PASS |
| Quality Gates | `mvn test`, `npm test`, and the E2E command remain separate; E2E is not part of either unit suite. | PASS |
| Governance | Constitution already ratified and committed; verification and evidence only. No placeholder may be reintroduced. | PASS |

**Post-design re-check**: PASS. The only backend edits are the `/metrics` route, counter/gauge/latency recording, and the histogram rendering explicitly permitted by FR-016/FR-017 and FR-021. No API contract, schema, workflow, or delivery-semantics change.

## Project Structure

### Documentation (this feature)

```text
specs/003-release-readiness/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/
│   ├── metrics.md       # /metrics exposition contract
│   ├── frontend-api.md  # REST/WebSocket surface consumed by the UI
│   └── e2e-runner.md    # E2E command, flags, exit codes
├── evidence/            # Filled during implementation
│   ├── e2e.md
│   ├── observability.md
│   ├── constitution.md
│   └── kubernetes.md
└── tasks.md             # Phase 2 output (/speckit.tasks — NOT created here)
```

### Source Code (repository root)

```text
backend/
├── src/main/java/com/notifications/
│   ├── api/NotificationVerticle.java                 # + GET /metrics, counters, WS gauge
│   ├── observability/MetricsRegistry.java            # summary → histogram; render fix
│   └── temporal/activities/
│       ├── PushWebSocketActivity.java                # delivered counter + latency
│       └── PersistDeliveryActivity.java              # sending/failed/cancelled counters
└── src/test/java/com/notifications/observability/
    └── MetricsRegistryTest.java                      # new

frontend/
├── index.html
├── vite.config.js                                    # React plugin, /api + /ws dev proxy, Vitest jsdom
├── src/
│   ├── main.jsx
│   ├── App.jsx                                       # userId, list, filters, errors, layout
│   ├── api.js                                        # schedule/list/cancel + error mapping
│   ├── useNotificationSocket.js                      # connect, reconnect, close on userId change
│   ├── filters.js                                    # pure status/date filtering
│   ├── components/
│   │   ├── ScheduleForm.jsx
│   │   ├── NotificationList.jsx
│   │   └── ConnectionBadge.jsx
│   └── styles.css
├── tests/
│   ├── setup.js
│   ├── api.test.js
│   ├── filters.test.js
│   ├── schedule-form.test.jsx
│   ├── notification-list.test.jsx
│   └── socket.test.jsx
├── Dockerfile                                        # node build → nginx
└── nginx.conf                                        # SPA fallback + /api,/ws proxy to backend

e2e/
├── run.mjs                                           # scenario orchestration + --break-delivery
└── lib/
    ├── api.mjs                                       # fetch wrappers
    ├── ws.mjs                                        # WebSocket client + message queue
    ├── docker.mjs                                    # compose exec/stop/start, psql cleanup
    └── assert.mjs                                    # assertions and failure formatting

ops/
├── prometheus.yml
└── grafana/provisioning/
    ├── datasources/prometheus.yml
    └── dashboards/dashboards.yml

- docker-compose.yml                                    # + frontend service (3000:80)
- docker-compose.observability.yml                      # Prometheus 9090 + Grafana 3001
- k6/
│   └── load-test.js   # load thresholds and scenarios (already present)
- k8s/
├── configmap.yaml                                    # + Postgres init SQL
├── secret.yaml
├── postgres.yaml                                     # new: Deployment + PVC + Service
├── temporal.yaml                                     # new: auto-setup + Service
├── temporal-ui.yaml                                  # new: UI + Service
├── deployment.yaml                                   # backend: envFrom, probes, service name `backend`
├── service.yaml                                      # backend Service
├── frontend.yaml                                     # new: nginx Deployment + Service
├── ingress.yaml                                      # /api,/ws,/health → backend; / → frontend
└── grafana-dashboard.json                            # unchanged query; registry now emits histogram

**Structure Decision**: Keep the existing two-project layout (`backend/`, `frontend/`) and add top-level `e2e/` and `ops/` for release assets. The frontend remains a plain Vite SPA with relative API URLs so the same build works behind the Compose nginx proxy and the Kubernetes ingress. No backend package or module is added.

## Phase 0: Research Summary

All technical unknowns are resolved in [research.md](research.md). Key decisions:

1. React 19 + JavaScript + Vite + Vitest, plain CSS, no router/state library; components and pure helpers are unit-tested with jsdom and React Testing Library.
2. The UI fetches a user's notifications once and filters status/date range client-side, because the backend's list endpoint treats status and date range as mutually exclusive (date range wins). This avoids a frozen-contract change and still satisfies FR-002.
3. WebSocket reconnection uses a fixed 2-second retry; every successful open reloads the list, so deliveries missed while offline are reconciled.
4. One `crypto.randomUUID()` Idempotency-Key per schedule attempt, held in a ref across retries and cleared on success or form edit; never truncated.
5. The E2E runner is dependency-free Node (global `fetch`/`WebSocket`), drives Compose with `docker compose`, checks workflows with the `temporal` CLI inside the auto-setup container, and cleans up with `psql`.
6. `/metrics` is served on the existing API port; counters are incremented at schedule/sending/delivered/failed/cancelled boundaries; the active-connection gauge is set from `WebSocketSessionManager.size()`; latency is recorded at successful push using `scheduledAt` from the workflow input.
7. The dashboard's p95 query is kept and the registry is corrected from a summary to a Prometheus histogram with buckets `0.1, 0.25, 0.5, 1, 2, 5, 10, 30` seconds. The correction is documented in the evidence.
8. Observability evidence uses a Compose overlay with Prometheus scraping `backend:8080/metrics` and Grafana provisioned with the existing dashboard; k6 runs from the official container because k6 is not installed on the host.
9. Kubernetes uses Deployments + a Postgres PVC, the `temporalio/auto-setup` image, an nginx-served frontend, backend `envFrom` ConfigMap/Secret, and TCP/HTTP probes. Redis is omitted because it is unused.
10. The constitution is already ratified at `HEAD`; US4 verifies it and records evidence. The uninitialized `Telemetry` scaffold is noted as a limitation; if the review judges it a disagreement, a one-line amendment (v1.0.1) is recorded rather than changing the backend outside FR-021.

## Phase 1: Design Summary

- [data-model.md](data-model.md) defines the UI view model, filters, E2E run/fixture, evidence record, metric series, and deployment inventory. The persisted `Notification` entity is unchanged.
- [contracts/metrics.md](contracts/metrics.md) fixes the metric names, types, labels, buckets, and endpoint behavior.
- [contracts/frontend-api.md](contracts/frontend-api.md) documents the existing REST/WebSocket surface the UI consumes, including error shapes and the idempotency rule.
- [contracts/e2e-runner.md](contracts/e2e-runner.md) fixes the command, flags, prerequisites, and exit-code behavior.
- [quickstart.md](quickstart.md) provides runnable validation for US1–US5, including the exact evidence commands.

## Complexity Tracking

No constitution violations. The backend metrics wiring is an explicitly permitted observability exception (FR-021), not a redesign. No new project, abstraction, or dependency is introduced beyond test-only frontend packages and container images used for evidence.
