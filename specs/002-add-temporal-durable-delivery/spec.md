# Feature Specification: Durable Delivery via Temporal

**Feature Branch**: `002-temporal-durable-delivery`

**Created**: 2026-11-27

**Status**: In Progress

**Input**: User description: integrate Temporal as durable orchestration layer for scheduled notifications, replacing best-effort delivery with durable workflow execution so schedules survive restarts, retries, and cancellation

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
3. **Given** a cancel request and a delivery attempt race for the same notification, **When** both occur, **Then** cancellation takes precedence and the notification is never delivered.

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

1. **Given** the user is not connected at delivery time, **When** the user reconnects before max attempts are exhausted, **Then** the user receives the delayed notification.
2. **Given** maximum delivery attempts are exhausted without the user connecting, **Then** the notification is marked as failed and no further delivery attempts are made.

## Edge Cases *(mandatory)*

- **Concurrent cancel vs delivery**: If a cancel request and a delivery attempt race for the same notification, cancellation takes precedence. A cancelled notification must never be delivered, even if a delivery attempt is already in flight.
- **Restart with pending durable schedules**: On system restart, pending durable schedules must resume from durable storage and continue their delivery/retry lifecycle without data loss.
- **Temporal server unavailable at schedule time**: Schedule requests must fail fast with a clear error rather than silently creating a non-durable notification.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST durably orchestrate scheduled notifications so delivery is not lost when the system restarts or crashes before delivery time, with zero data loss for schedules confirmed as accepted.
- **FR-002**: System MUST deliver a durably scheduled notification to the user at the scheduled time when the user is connected.
- **FR-003**: System MUST allow users to cancel a durably scheduled notification that has not yet been delivered, and cancelled notifications must never be delivered or retried.
- **FR-004**: System MUST retry delivery of a durably scheduled notification if the user is not connected at delivery time, up to a maximum of 5 attempts (`max_attempts`, default 5) with backoff between attempts.
- **FR-005**: System MUST mark a notification as failed when maximum delivery attempts are exhausted without successful delivery, and make no further delivery attempts.
- **FR-006**: System MUST reject schedule requests with a delivery time in the past and must not create a durable schedule.
- **FR-007**: System MUST reject cancellation of a notification that has already been delivered or failed.

### Key Entities *(include if feature involves data)*

- **Notification**: A message scheduled for delivery to a user at a specific time, with attributes including user, title, body, scheduled delivery time, channel, current status, delivery attempt count, maximum attempts, delivery timestamp, and temporal workflow id.
- **Workflow Execution**: The Temporal-durable orchestration state that ties a notification to its delivery lifecycle (identified by `temporal_workflow_id`), ensuring it resumes after restarts without data loss.
- **Delivery Status**: The lifecycle state of a notification, including scheduled, sending, delivered, failed, and cancelled.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A scheduled notification is delivered at the exact scheduled time when the user is connected.
- **SC-002**: A scheduled notification survives a system restart before delivery and is still delivered at the scheduled time without data loss.
- **SC-003**: Cancelled notifications are never delivered or retried, even when a delivery attempt is in flight.
- **SC-004**: Offline users receive their notification upon reconnection before max attempts are exhausted; otherwise the notification is marked failed after max attempts.

## Assumptions

- Users are identified by a user ID provided at schedule time; no authentication or user management is in scope for this feature.
- Delivery is through a single real-time channel; other channels such as email or SMS are out of scope.
- The maximum delivery attempt count and backoff strategy follow industry-standard defaults and are configurable.
- Temporal server is available and healthy for durable orchestration; schedule requests fail fast when it is not.

## Implementation Status *(current state)*

### Implemented ✅

- `temporalio/server:latest` + `temporalio/ui:latest` in `docker-compose.yml` (port 7233 / 8082)
- `temporal/config.yaml` with PostgreSQL persistence (`defaultStore`, `visibilityStore`, `numHistoryShards`, `datastores` with `pluginName: postgres12`, `services` with `frontend`/`history`/`matching`/`worker`)
- `MainVerticle`: Temporal `WorkflowClient` + `WorkerFactory` wired on dedicated task-queue, fail-fast if Temporal unavailable
- `NotificationDeliveryWorkflow` interface + `NotificationDeliveryWorkflowImpl` with `@WorkflowMethod run()` + `@SignalMethod cancel()`
- 5 activities with `@ActivityInterface`: `WaitUntilScheduledActivityIntf`, `CheckConnectionActivityIntf`, `PushWebSocketActivityIntf`, `PersistDeliveryActivityIntf`, `RetryWithBackoffActivityIntf`
- Unit tests for all 5 activities + workflow impl (cancel, retry exhaustion, connected delivery)
- `pom.xml`: Temporal Java SDK 1.37.0 dependency, `maven-shade-plugin` with `ServicesResourceTransformer` (fixes gRPC NameResolverProvider shading)

### Pending ⏳

- **Temporal server healthy in Docker**: `temporalio/server:latest` ignores env vars; requires `config.yaml` mounted via volume with `entrypoint: ["temporal-server", "--config-file", "/config/config.yaml"]`. Schema initialization (`schema_version` table) not yet automated — server fails with `relation "schema_version" does not exist`.
- **End-to-end validation**: `docker compose up -d` + `mvn test` not yet verified end-to-end
- **Redis pub/sub fallback**: deployed but not yet used by any activity/workflow

## Agent Skills *(reference for continued work)*

The following skills in `~/.agents/skills/` should be loaded and applied when continuing backend/Temporal fixes and architecture:

- **`vertx-expert`** — Vert.x event loop, verticle deployment, non-blocking I/O patterns
- **`temporal-developer`** — Temporal workflows, activities, workers, CLI, signals, queries, retries, non-determinism
- **`temporal-workflow-design-critic`** — Temporal architecture review, production readiness, anti-patterns, risks

These skills guide fixes to `MainVerticle.java`, `NotificationVerticle.java`, the activity implementations, and the `docker-compose.yml` Temporal service configuration.

## Needs / Future *(not yet in specs, to be added)*

- **Temporal schema initialization**: automate `schema_version` table creation in PostgreSQL before Temporal server starts
- **End-to-end test**: verify full flow schedule → Temporal → delivery → WebSocket → persist
- **Redis integration**: connect activities to Redis for connection tracking/pub-sub fallback
