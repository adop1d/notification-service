# Implementation Plan: Durable Delivery via Temporal

**Branch**: `002-add-temporal-durable-delivery` | **Date**: 2026-11-28 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-add-temporal-durable-delivery/spec.md`

**Note**: This template is filled in by the `/speckit.plan` command; its definition describes the execution workflow.

## Summary

Add Temporal as the durable orchestration layer for scheduled notifications, replacing best-effort delivery with durable workflow execution so schedules survive restarts and crashes. A user schedules a notification for a future time; Temporal runs the delivery lifecycle (wait until scheduled → check connection → push → persist → retry), with a cancel signal that wins until the push is written to the socket.

Clarified 2026-11-28: delivery counts as on time within 5 seconds of `scheduledAt`; cancellation is final at the push write; schedule requests accept an optional `Idempotency-Key`; a reconnect signals the workflow for an immediate attempt; the deployment is a single backend instance and Redis cross-instance delivery is out of scope.

## Technical Context

**Language/Version**: Java 21

**Primary Dependencies**: Vert.x 4.5.11 (Web, WebSocket, event bus), Temporal Java SDK 1.37.0, PostgreSQL JDBC driver, JUnit 5, Jackson (JSON). Redis client is present in the build but unused by this feature.

**Storage**: PostgreSQL 16+ (notification metadata, status, attempts, idempotency key, delivery records); Temporal server (durable workflow execution state).

**Testing**: JUnit 5 (unit tests per activity and per workflow branch); manual end-to-end validation via `quickstart.md`.

**Target Platform**: Linux server (Docker Compose for local dev; Kubernetes for production).

**Project Type**: Web service — one Vert.x deployable unit hosting the REST API, the WebSocket server, and the Temporal worker, plus a React 19 + JavaScript frontend (Vite/Vitest).

**Performance Goals**: A connected user receives the notification within 5 seconds of `scheduledAt` (SC-001). No throughput target is set for the single-instance MVP.

**Constraints**: Single backend instance; WebSocket-only channel (no email/SMS/mobile push); no OAuth2 (userId from header or query param); Temporal must be operational — schedule requests fail fast when it is not; cancellation is honored only until the push write; no Redis cross-instance delivery.

**Scale/Scope**: Single deployable unit; lifecycle `scheduled → sending → delivered | failed | cancelled`; retry up to `max_attempts` (default 5) with backoff and immediate retry on reconnect; zero data loss for acknowledged schedules.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

The constitution at `.specify/memory/constitution.md` is an unratified template with placeholder principles (`[PRINCIPLE_1_NAME]`, `[GOVERNANCE_RULES]`, etc.). No concrete governance rules are defined, so there are no gates to violate. The constitution should be ratified before or alongside implementation to establish project principles.

**Gate Status**: PASS (no constitution-defined gates exist yet; document is a placeholder)

## Project Structure

### Documentation (this feature)

```text
specs/002-add-temporal-durable-delivery/
├── plan.md              # This file (/speckit.plan command output)
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/           # Phase 1 output
│   └── openapi.yaml
└── tasks.md             # Phase 2 output (/speckit.tasks — regenerated for the 2026-11-28 clarifications)
```

### Source Code (repository root)

```text
backend/
├── src/main/java/com/notifications/
│   ├── api/
│   │   ├── NotificationVerticle.java        # REST API + WebSocket server
│   │   └── OpenAPIHandler.java              # OpenAPI 3 schema serving
│   ├── temporal/
│   │   ├── NotificationDeliveryWorkflow.java # Workflow interface (run + cancel + reconnect signals)
│   │   ├── NotificationDeliveryWorkflowImpl.java
│   │   ├── NotificationDeliveryInput.java   # Deterministic workflow input
│   │   └── activities/                      # Activity interfaces and implementations
│   │       ├── CheckConnectionActivityIntf.java
│   │       ├── PushWebSocketActivityIntf.java
│   │       ├── PersistDeliveryActivityIntf.java
│   │       └── RetryWithBackoffActivityIntf.java
│   ├── concurrency/
│   │   └── NotificationLockRegistry.java    # Per-notification lock for cancel vs push
│   ├── persistence/
│   │   └── NotificationRepository.java      # PostgreSQL access, idempotency lookup
│   ├── websocket/
│   │   └── WebSocketSessionManager.java     # userId -> WebSocket session map (single instance)
│   ├── observability/
│   │   ├── StructuredLogger.java            # One-line JSON logs
│   │   ├── MetricsRegistry.java             # Prometheus counters/latency
│   │   └── Telemetry.java                   # OpenTelemetry instrumentation
│   └── MainVerticle.java                    # Vert.x entry point (wires Temporal client + worker)
├── src/test/java/com/notifications/
│   ├── api/
│   ├── temporal/
│   ├── persistence/
│   └── websocket/
├── pom.xml                         # Maven build (Java 21, Vert.x 4.5.x, Temporal 1.37.0, PostgreSQL, OpenTelemetry, Jackson)
└── Dockerfile

frontend/
├── src/
├── tests/
├── vite.config.ts
└── Dockerfile

docker-compose.yml                           # Local dev stack (Temporal via temporalio/auto-setup)
k8s/
├── deployment.yaml
├── service.yaml
├── ingress.yaml
├── configmap.yaml
└── secret.yaml
```

**Structure Decision**: Split backend/frontend under the repository root. The backend is a single Vert.x deployable unit (API + WebSocket + Temporal worker). The feature contract lives at `specs/002-add-temporal-durable-delivery/contracts/openapi.yaml` and extends the 001 contract.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

No constitution violations exist (constitution is an unratified template). No complexity tracking needed.

---

## Phase 0: Outline & Research

All NEEDS CLARIFICATION items are resolved. Decisions and rationale are in [research.md](research.md):

1. Delivery tolerance: 5 seconds.
2. Cancel cutoff: per-notification lock, re-read before the push write; `delivered` is final.
3. Idempotency: optional `Idempotency-Key`, unique partial index on `(user_id, idempotency_key)`.
4. Reconnect: `reconnect` signal + `Workflow.await(backoff, condition)`.
5. Connection tracking: in-memory only, single instance.
6. Temporal image: `temporalio/auto-setup` (schema initialized on startup).
7. Temporal Java SDK: 1.37.0.
8. Vert.x wiring: worker on a dedicated thread pool, fail fast when Temporal is down.

## Phase 1: Design & Contracts

- [data-model.md](data-model.md) — Notification entity, indexes (including the idempotency unique partial index), state transitions, concurrency rules, validation.
- [contracts/openapi.yaml](contracts/openapi.yaml) — REST contract with `Idempotency-Key`, `temporalWorkflowId`, cancellation cutoff, and the WebSocket `DeliveryMessage` payload.
- [quickstart.md](quickstart.md) — seven runnable validation scenarios covering SC-001 through SC-004 and the edge cases.

## Post-Design Constitution Check

No constitution-defined gates exist (the document is an unratified template with placeholders). **Gate Status: PASS.** No changes needed.
