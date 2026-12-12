<!--
Sync Impact Report
==================
Version change: 2.0.0 → 2.1.0
Bump rationale: MINOR — the observability contract now requires initialized OpenTelemetry tracing; Core Principles I–V are unchanged.
Modified principles: none (Core Principles I–V unchanged)
Modified sections:
- Development Workflow & Quality Gates: replaced the “tracing is not part of the current contract” clause with initialized OpenTelemetry tracing exported through a Collector, while preserving the existing Prometheus contract and the OpenAPI/WebSocket contracts.
Added sections: none
Removed sections: none
Follow-up TODOs: none
-->

# Notification System Constitution
<!-- Spec Constitution, Notification System -->

## Core Principles

### I. Durable Orchestration (NON-NEGOTIABLE)
Every scheduled notification MUST be durably orchestrated via Temporal so delivery is not lost when the system restarts or crashes before delivery time, with zero data loss for schedules confirmed as accepted. Schedule requests MUST fail fast with a clear error when Temporal is unavailable rather than silently creating a non-durable notification. PostgreSQL is the durable storage backend.

**Rationale**: Guaranteed delivery that outlives restarts is the core reliability requirement of the system; best-effort in-memory scheduling is unacceptable.

### II. Test-First (TDD) (NON-NEGOTIABLE)
Tests MUST be written and user-approved before implementation; the Red-Green-Refactor cycle is strictly enforced. `mvn test` MUST pass on every change.

**Rationale**: Verified behavior up front prevents regressions in delivery semantics, cancel races, and idempotency.

### III. Fail-Fast on Infrastructure Unavailability
When Temporal or PostgreSQL is unreachable, schedule requests MUST fail fast with a clear error (e.g. HTTP 503) and no notification row MUST be left behind. Silent degradation to non-durable delivery is prohibited.

**Rationale**: A non-durable schedule that appears accepted but is lost on restart violates the durability guarantee.

### IV. Idempotent Scheduling
Schedule requests accept an optional client-supplied idempotency key. A repeated request with the same key MUST return the existing notification instead of creating a duplicate durable schedule; requests without a key MUST always create a new notification.

**Rationale**: Client retries after network timeouts must not produce duplicate notifications or deliveries.

### V. Cancel-Precedence Semantics
Cancellation of a scheduled notification takes precedence over an in-flight delivery attempt up to the moment the push is written to the user's connection; a cancelled notification MUST never be delivered or retried. Once the push has been written, delivery is final and cancellation is rejected as already delivered.

**Rationale**: Defines the exact race boundary between cancel and delivery so behavior is deterministic and testable.

## Technology Stack & Deployment Constraints
Backend: Java 21, Maven, Vert.x 4.5.11. Durable orchestration: Temporal Java SDK 1.37.0. Storage: PostgreSQL 16 (notifications table, indexes on `(user_id, status)` and `(scheduled_at, status)`). Redis 7 is not used by the current application and is removed from the production topology. Deployment: local development MAY run a single backend process; production runs two roles from the same image — an API role (HTTP/WebSocket) and a worker role (Temporal workers) — independently scaled, with Docker Compose and Kubernetes manifests provided. Cross-instance WebSocket delivery uses Cloud Pub/Sub fan-out: every API replica receives each delivery and only the replica holding the user's session writes, with cancel/delivery coordination through a shared database primitive. Cross-instance delivery via Redis pub/sub remains out of scope.

**Rationale**: Pins the concrete stack and the supported deployment topology so the architecture is not silently broadened; the API/worker split and Pub/Sub fan-out are the only approved cross-instance delivery path.

## Development Workflow & Quality Gates
Every change MUST go through code review and comply with this constitution. `mvn test` MUST pass; unit tests cover activities and workflow branches. The OpenAPI 3 contract is served at `/api/v1/openapi.yaml` and governs the REST API (`POST/GET/DELETE /api/v1/notifications`, `GET /api/v1/notifications/stats`) and WebSocket (`/ws/notifications?userId=`). Observability: structured JSON logging, Prometheus metrics, and OpenTelemetry traces. The application MUST initialize one OpenTelemetry SDK at startup in staging and production, export OTLP/gRPC through the Collector, and follow `specs/004-gcp-production-deployment/contracts/telemetry.md`; local mode MAY run without an exporter. The existing Prometheus metric names, types, labels, and semantics MUST remain unchanged. Grafana dashboards and the k6 load test remain supporting tools. Workflow versioning: changes to workflow logic require Temporal versioning or draining old executions before deployment.

**Rationale**: Establishes the verification gates and the contract that every PR is measured against.

## Governance
This constitution supersedes all other practices in the project. Amendments MUST be documented, approved, and include a migration plan for any affected implementation; the migration plan MUST name the affected files/modules, the steps to migrate, and a rollback path if the amendment changes runtime behavior. All PRs and reviews MUST verify compliance with the Core Principles; complexity MUST be justified. No shims, placeholders, mocks, no-ops, or silent fallbacks are permitted in production code.

**Version**: 2.1.0 | **Ratified**: 2026-11-27 | **Last Amended**: 2026-12-02

**Amendment 1.0.1 (2026-11-30)**: The observability clause no longer claims active OpenTelemetry tracing. Affected module: `backend/src/main/java/com/notifications/observability/Telemetry.java` (helper remains, never initialized). No runtime behavior changes; rollback is reverting this paragraph, the observability sentence, and the version bump.

**Amendment 2.0.0 (2026-12-02)**: The deployment constraint now supports the approved API/worker split and Cloud Pub/Sub delivery fan-out; local single-process mode remains supported, and Redis is removed from production. Affected modules: `backend/src/main/java/com/notifications/api/NotificationVerticle.java` (API role and configuration), `backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java` (local session ownership), `backend/src/main/java/com/notifications/temporal/activities/PushWebSocketActivity.java` (Pub/Sub delivery callback), `backend/src/main/java/com/notifications/concurrency/NotificationLockRegistry.java` (shared database coordination), `docker-compose.yml`, `docker-compose.observability.yml`, and `k8s/`. Migration: add an API/worker role flag; publish delivery events to Pub/Sub from the worker; subscribe in each API replica and write only to local sessions; replace the in-memory cancel/delivery lock with a shared database primitive; update manifests and IAM; run cross-replica cancel/delivery and pod-restart tests. Rollback: redeploy the prior single-process image and manifests, stop the worker deployment, unsubscribe from Pub/Sub, and restore the in-memory lock; any added coordination schema must be backward-compatible and may remain unused.

**Amendment 2.1.0 (2026-12-02)**: The observability contract now includes initialized OpenTelemetry tracing, superseding the 1.0.1 statement that the helper is not initialized. Affected modules: `backend/src/main/java/com/notifications/observability/Telemetry.java` (one SDK, OTLP export, local no-export mode), `backend/src/main/java/com/notifications/MainVerticle.java` (initialize before listeners), `backend/src/main/java/com/notifications/observability/StructuredLogger.java` (trace/span fields and redaction), `backend/src/main/java/com/notifications/api/NotificationVerticle.java` and `backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java` (HTTP/WebSocket spans), `backend/src/main/java/com/notifications/persistence/DataSourceFactory.java` (JDBC instrumentation), and `k8s/observability/otel-collector.yaml` (Collector). Migration: add the SDK/exporter configuration; initialize the SDK before dependency connections and listeners; register JDBC instrumentation and the Temporal OpenTelemetry plugin against that SDK; export to the Collector; add spans and trace-correlated logs per `contracts/telemetry.md`; preserve the existing Prometheus registry unchanged; verify one trace across HTTP, Temporal, Pub/Sub, and WebSocket and verify requests still succeed with the Collector unavailable. Rollback: remove the Temporal plugin and JDBC instrumentation, stop initializing the SDK, remove the Collector and its manifests, and revert this paragraph, the observability sentence, and the version bump; no schema or data migration is involved.
