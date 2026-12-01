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
Backend: Java 21, Maven, Vert.x 4.5.11. Durable orchestration: Temporal Java SDK 1.37.0. Storage: PostgreSQL 16 (notifications table, indexes on `(user_id, status)` and `(scheduled_at, status)`), Redis 7 (connection tracking/pub-sub fallback, currently unused). Deployment: single backend instance (supported mode); Docker Compose and k8s manifests provided. Cross-instance delivery via Redis pub/sub is out of scope.

**Rationale**: Pins the concrete stack and the single-instance assumption so the architecture is not silently broadened.

## Development Workflow & Quality Gates
Every change MUST go through code review and comply with this constitution. `mvn test` MUST pass; unit tests cover activities and workflow branches. The OpenAPI 3 contract is served at `/api/v1/openapi.yaml` and governs the REST API (`POST/GET/DELETE /api/v1/notifications`, `GET /api/v1/notifications/stats`) and WebSocket (`/ws/notifications?userId=`). Observability: structured JSON logging and Prometheus metrics; Grafana dashboard and k6 load test provided. The OpenTelemetry helper exists but is not initialized in this release, so tracing is not part of the current contract. Workflow versioning: changes to workflow logic require Temporal versioning or draining old executions before deployment.

**Rationale**: Establishes the verification gates and the contract that every PR is measured against.

## Governance
This constitution supersedes all other practices in the project. Amendments MUST be documented, approved, and include a migration plan for any affected implementation; the migration plan MUST name the affected files/modules, the steps to migrate, and a rollback path if the amendment changes runtime behavior. All PRs and reviews MUST verify compliance with the Core Principles; complexity MUST be justified. No shims, placeholders, mocks, no-ops, or silent fallbacks are permitted in production code.

**Version**: 1.0.1 | **Ratified**: 2026-11-27 | **Last Amended**: 2026-11-30

**Amendment 1.0.1 (2026-11-30)**: The observability clause no longer claims active OpenTelemetry tracing. Affected module: `backend/src/main/java/com/notifications/observability/Telemetry.java` (helper remains, never initialized). No runtime behavior changes; rollback is reverting this paragraph, the observability sentence, and the version bump.
