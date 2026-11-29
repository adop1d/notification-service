# Feature Specification: Durable Delivery via Temporal

**Feature Branch**: `002-temporal-durable-delivery`

**Created**: 2026-11-27

**Status**: In Progress

**Input**: User description: integrate Temporal as durable orchestration layer for scheduled notifications, replacing best-effort delivery with durable workflow execution so schedules survive restarts, retries, and cancellation

## Clarifications

### Session 2026-11-28

- Q: How close to the requested delivery time must a connected user actually receive the notification for the delivery to count as on time? (SC-001) → A: Within 5 seconds of the scheduled time.
- Q: When a cancel request arrives while the notification is already being pushed to the user's open connection, what should the system guarantee? (US2 / SC-003) → A: Cancel wins only until the push is written to the socket; after that the notification is delivered and the cancel is rejected as already delivered.
- Q: If a client submits the same schedule request twice — for example retrying after a network timeout — should that create two notifications or one? (FR-001) → A: Optional client-supplied idempotency key; same key returns the existing schedule, requests without a key always create a new notification.
- Q: Must a notification be delivered when the user's WebSocket is connected to a different backend instance than the one running the workflow? (FR-002) → A: Single backend instance is the supported deployment; in-memory connection tracking is sufficient and cross-instance delivery via Redis pub/sub is out of scope.
- Q: When an offline user reconnects before the retry limit is reached, should delivery happen right away or only at the next scheduled retry? (US4 / FR-004) → A: Reconnect triggers an immediate delivery attempt; backoff only governs retries while the user stays offline.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Schedule a notification that survives restarts (Priority: P1)

A user can request that a notification be delivered at a specific future time, and the system guarantees the delivery will not be lost if the system restarts or crashes before delivery. The schedule is durably orchestrated so it resumes after any interruption.

**Why this priority**: This is the core capability being added by this feature — durable, guaranteed delivery that outlives system restarts.

**Independent Test**: Can be fully tested by submitting a schedule request for a future time, restarting the system before delivery time, and verifying the notification is still delivered at the scheduled time.

**Acceptance Scenarios**:

1. **Given** the user provides a user, title, body, scheduled delivery time, and channel, **When** the user submits a schedule request, **Then** the system accepts the request and confirms the notification is scheduled with durable orchestration.
2. **Given** a notification is durably scheduled and the system restarts before delivery time, **When** delivery time arrives after restart, **Then** the notification is delivered without data loss.
3. **Given** a notification is durably scheduled with a delivery time in the past, **When** the user submits a schedule request, **Then** the system rejects the request with an error and does not create a durable schedule.

### User Story 2 - Cancel a scheduled notification before delivery (Priority: P1)

A user can revoke a notification that has been durably scheduled but not yet delivered, preventing it from being sent even if the workflow is mid-execution.

**Why this priority**: Users need to retract notifications they no longer want delivered, and cancellation must be durable and take precedence over any in-flight delivery.

**Independent Test**: Can be fully tested by durably scheduling a notification, cancelling it before delivery time (possibly after restart), and verifying it is never delivered.

**Acceptance Scenarios**:

1. **Given** a notification is durably scheduled but not yet delivered, **When** the user requests cancellation, **Then** the system cancels the durable orchestration and the notification is never delivered.
2. **Given** a notification has already been delivered or failed, **When** the user requests cancellation, **Then** the system rejects the cancellation because the notification is no longer in a cancellable state.
3. **Given** a cancel request and a delivery attempt race for the same notification, **When** both occur, **Then** cancellation takes precedence as long as the push has not yet been written to the user's connection, and the notification is never delivered; if the push was already written, the notification is delivered and the cancel is rejected as already delivered.

### User Story 3 - Receive a notification at the scheduled time when connected (Priority: P1)

When a user is connected and a durably scheduled notification's delivery time arrives, the user receives the notification immediately through the real-time channel.

**Why this priority**: Real-time delivery is the primary user-facing value of durable scheduling.

**Independent Test**: Can be fully tested by durably scheduling a notification for a near-future time while the user is connected and verifying the notification arrives at the scheduled time.

**Acceptance Scenarios**:

1. **Given** the user is connected and a durable notification's delivery time has arrived, **When** the system processes the delivery, **Then** the user receives the notification in real time.

### User Story 4 - Receive a notification after being offline (Priority: P2)

If a user is not connected when a durable notification's delivery time arrives, the system retries delivery with backoff up to a maximum number of attempts, then marks the notification failed if delivery never succeeds.

**Why this priority**: Guarantees delivery even when the user is temporarily unavailable, which is a core reliability requirement of durable orchestration.

**Independent Test**: Can be fully tested by durably scheduling a delivery while the user is offline, then reconnecting before max attempts are exhausted and verifying the notification arrives.

**Acceptance Scenarios**:

1. **Given** the user is not connected at delivery time, **When** the user reconnects before max attempts are exhausted, **Then** the user receives the delayed notification immediately on reconnect, without waiting for the next backoff interval.
2. **Given** maximum delivery attempts are exhausted without the user connecting, **Then** the notification is marked as failed and no further delivery attempts are made.

## Edge Cases *(mandatory)*

- **Concurrent cancel vs delivery**: If a cancel request and a delivery attempt race for the same notification, cancellation takes precedence up to the moment the push is written to the user's connection. A cancelled notification must never be delivered, even if a delivery attempt is already in flight; once the push has been written, delivery is final and the cancel is rejected as already delivered.
- **Restart with pending durable schedules**: On system restart, pending durable schedules must resume from durable storage and continue their delivery/retry lifecycle without data loss.
- **Duplicate schedule submission**: If a schedule request is retried with the same idempotency key, the system must return the original notification and must not create a second durable schedule or a second delivery.
- **Temporal server unavailable at schedule time**: Schedule requests must fail fast with a clear error rather than silently creating a non-durable notification.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST durably orchestrate scheduled notifications so delivery is not lost when the system restarts or crashes before delivery time, with zero data loss for schedules confirmed as accepted.
- **FR-002**: System MUST deliver a durably scheduled notification to the user at the scheduled time when the user is connected.
- **FR-003**: System MUST allow users to cancel a durably scheduled notification that has not yet been delivered, and cancelled notifications must never be delivered or retried; cancellation is guaranteed up to the point the push is written to the user's connection.
- **FR-004**: System MUST retry delivery of a durably scheduled notification if the user is not connected at delivery time, up to a maximum of 5 attempts (`max_attempts`, default 5) with backoff between attempts; a user reconnect MUST trigger an immediate delivery attempt instead of waiting for the next backoff interval.
- **FR-005**: System MUST mark a notification as failed when maximum delivery attempts are exhausted without successful delivery, and make no further delivery attempts.
- **FR-006**: System MUST reject schedule requests with a delivery time in the past and must not create a durable schedule.
- **FR-007**: System MUST reject cancellation of a notification that has already been delivered or failed.
- **FR-008**: System MUST accept an optional client-supplied idempotency key on schedule requests; a repeated request with the same key MUST return the existing notification instead of creating a duplicate, while requests without a key MUST always create a new notification.

### Key Entities *(include if feature involves data)*

- **Notification**: A message scheduled for delivery to a user at a specific time, with attributes including user, title, body, scheduled delivery time, channel, current status, delivery attempt count, maximum attempts, delivery timestamp, temporal workflow id, and an optional client-supplied idempotency key.
- **Workflow Execution**: The Temporal-durable orchestration state that ties a notification to its delivery lifecycle (identified by `temporal_workflow_id`), ensuring it resumes after restarts without data loss.
- **Delivery Status**: The lifecycle state of a notification, including scheduled, sending, delivered, failed, and cancelled.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A scheduled notification is delivered to a connected user within 5 seconds of the scheduled time.
- **SC-002**: A scheduled notification survives a system restart before delivery and is still delivered at the scheduled time without data loss.
- **SC-003**: Cancelled notifications are never delivered or retried when cancellation is accepted before the push is written to the user's connection.
- **SC-004**: An offline user who reconnects before max attempts are exhausted receives the notification immediately on reconnect; otherwise the notification is marked failed after max attempts.

## Assumptions

- Users are identified by a user ID provided at schedule time; no authentication or user management is in scope for this feature.
- Delivery is through a single real-time channel; other channels such as email or SMS are out of scope.
- The system runs as a single backend instance for this feature, and users connect to that instance. Cross-instance delivery (a user connected to one instance while another instance runs the workflow) via Redis pub/sub is out of scope.
- The maximum delivery attempt count and backoff strategy follow industry-standard defaults and are configurable.
- Temporal server is available and healthy for durable orchestration; schedule requests fail fast when it is not.

## Implementation Status *(current state)*

### Implemented ✅

- `temporalio/auto-setup:latest` + `temporalio/ui:latest` in `docker-compose.yml` (port 7233 / 8082); auto-setup initializes the Temporal schema against PostgreSQL 16
- `MainVerticle`: Temporal `WorkflowClient` + `WorkerFactory` on a dedicated task queue, startup health check, and process exit when Temporal is unreachable
- `NotificationDeliveryWorkflow` interface + `NotificationDeliveryWorkflowImpl` with `@WorkflowMethod run()`, `@SignalMethod cancel()`, and `@SignalMethod reconnect()`; durable `Workflow.newTimer` wait and deterministic replay
- 4 activities with `@ActivityInterface`: `CheckConnectionActivityIntf`, `PushWebSocketActivityIntf`, `PersistDeliveryActivityIntf`, `RetryWithBackoffActivityIntf` (`WaitUntilScheduledActivity` was removed; the workflow timer replaces it)
- `Idempotency-Key` handling with a unique partial index, full schedule response, async workflow start, and `503` rollback when Temporal is unavailable
- Cancel-vs-push serialization with `NotificationLockRegistry`, cancel limited to `scheduled`/`sending`, and `delivered` persisted under the same lock
- Reconnect signal wakes backoff immediately; retries use the persisted `max_attempts` and mark `failed` after exhaustion
- `/health` on 8080 and the OpenAPI contract served from 8081
- Unit tests for activities and workflow branches; `mvn test` passes
- `pom.xml`: Temporal Java SDK 1.37.0 dependency, `maven-shade-plugin` with `ServicesResourceTransformer` (fixes gRPC NameResolverProvider shading)

### Verified ✅

- End-to-end via Docker Compose: schedule, duplicate key, cancel before/after delivery, offline reconnect, retry exhaustion, backend restart survival, and Temporal-unavailable `503`
- SC-001 observed latency: about 0.9 s after the scheduled time during the restart scenario

### Out of Scope / Follow-up

- **Redis pub/sub fallback**: unused; deferred until horizontal scaling (single-instance deployment is the supported mode)
- **Workflow versioning**: changes to workflow logic require Temporal versioning or draining old executions before deployment

## Agent Skills *(reference for continued work)*

The following skills in `~/.agents/skills/` should be loaded and applied when continuing backend/Temporal fixes and architecture:

- **`vertx-expert`** — Vert.x event loop, verticle deployment, non-blocking I/O patterns
- **`temporal-developer`** — Temporal workflows, activities, workers, CLI, signals, queries, retries, non-determinism
- **`temporal-workflow-design-critic`** — Temporal architecture review, production readiness, anti-patterns, risks

These skills guide fixes to `MainVerticle.java`, `NotificationVerticle.java`, the activity implementations, and the `docker-compose.yml` Temporal service configuration.

## Needs / Future *(not yet in specs, to be added)*

- **Temporal schema initialization**: automate `schema_version` table creation in PostgreSQL before Temporal server starts
- **End-to-end test**: verify full flow schedule → Temporal → delivery → WebSocket → persist
- **Redis integration**: connect activities to Redis for connection tracking/pub-sub fallback — out of scope for this feature (single-instance deployment), revisit before horizontal scaling
