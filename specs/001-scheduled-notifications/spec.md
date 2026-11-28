# Feature Specification: Scheduled Notifications

**Feature Branch**: `001-scheduled-notifications`

**Created**: 2026-11-27

**Status**: In Progress

**Input**: User description: scheduled notifications system with real-time delivery and durable orchestration

## Clarifications

### Session 2026-11-27

- Q: What should the system do when a user schedules a notification with a delivery time that is already in the past? → A: Reject the request with an error message
- Q: Frontend stack? → A: React 19 + JavaScript (no TypeScript), Vite + Vitest
- Q: Which agent skills guide the backend/Temporal architecture? → A: `vertx-expert`, `temporal-developer`, `temporal-workflow-design-critic` (in `~/.agents/skills/`)

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Schedule a notification for future delivery (Priority: P1)

A user can request that a notification be delivered at a specific future time. The system accepts the notification details and the desired delivery time, and commits to delivering it at that time.

**Why this priority**: This is the core capability of the system; without it, no notifications can be scheduled.

**Independent Test**: Can be fully tested by submitting a schedule request with a future time and verifying the system accepts and confirms the scheduling.

**Acceptance Scenarios**:

1. **Given** the user provides a user, title, body, scheduled delivery time, and channel, **When** the user submits a schedule request, **Then** the system accepts the request and confirms the notification is scheduled.
2. **Given** the user provides a scheduled delivery time in the past, **When** the user submits a schedule request, **Then** the system rejects the request with an error and does not create a notification.
3. **Given** a notification has been scheduled, **When** the delivery time arrives, **Then** the system delivers the notification to the user.

### User Story 2 - List notifications by user (Priority: P1)

A user can view their notifications, including scheduled, delivered, and failed ones, with optional filtering by status and date.

**Why this priority**: Recipients need visibility into their notification history and pending deliveries.

**Independent Test**: Can be fully tested by querying the notification list for a user and verifying the returned items match the applied filters.

**Acceptance Scenarios**:

1. **Given** the user has multiple notifications in different states, **When** the user queries their notifications, **Then** the system returns all notifications for that user.
2. **Given** the user applies a status filter (e.g., scheduled, delivered, failed), **When** the user queries their notifications, **Then** the system returns only notifications matching that status.
3. **Given** the user applies a date filter, **When** the user queries their notifications, **Then** the system returns only notifications within the specified date range.

### User Story 3 - Cancel a scheduled notification (Priority: P1)

A user can revoke a notification that has been scheduled but not yet delivered, preventing it from being sent.

**Why this priority**: Recipients need to retract notifications they no longer want delivered.

**Independent Test**: Can be fully tested by scheduling a notification, cancelling it before delivery, and verifying it is never delivered.

**Acceptance Scenarios**:

1. **Given** a notification is scheduled but not yet delivered, **When** the user requests cancellation, **Then** the system cancels the notification and it is never delivered.
2. **Given** a notification has already been delivered, **When** the user requests cancellation, **Then** the system rejects the cancellation because the notification is no longer in a cancellable state.

### User Story 4 - Receive a notification in real time (Priority: P1)

When a user is connected and a scheduled notification's delivery time arrives, the user receives the notification immediately through a real-time channel.

**Why this priority**: Real-time delivery is the primary user-facing value of the system.

**Independent Test**: Can be fully tested by scheduling a notification for a near-future time while the user is connected and verifying the notification arrives at the scheduled time.

**Acceptance Scenarios**:

1. **Given** the user is connected and a notification's delivery time has arrived, **When** the system processes the delivery, **Then** the user receives the notification in real time.

### User Story 5 - Receive a notification after being offline (Priority: P2)

If a user is not connected when a notification's delivery time arrives, the system persists the notification and delivers it when the user reconnects, or after a maximum number of delivery attempts.

**Why this priority**: Guarantees delivery even when the user is temporarily unavailable, which is a core reliability requirement.

**Independent Test**: Can be fully tested by scheduling a delivery while the user is offline, then reconnecting and verifying the notification arrives (or is marked appropriately if max attempts are exhausted).

**Acceptance Scenarios**:

1. **Given** the user is not connected at delivery time, **When** the user reconnects before max attempts are exhausted, **Then** the user receives the delayed notification.
2. **Given** maximum delivery attempts are exhausted without the user connecting, **Then** the notification is marked as failed and no further delivery attempts are made.

## Edge Cases *(mandatory)*

- **Concurrent cancel vs delivery**: If a cancel request and a delivery attempt race for the same notification, cancellation takes precedence. A cancelled notification must never be delivered, even if a delivery attempt is already in flight.
- **Restart with pending notifications**: On system restart, the scheduler must resume pending notifications from PostgreSQL (status `sending` or `scheduled` with `delivered_at` null) and continue their delivery/retry lifecycle without data loss.
- **Temporal server unavailable at schedule time**: Schedule requests must fail fast with a clear error rather than silently creating a non-durable notification.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST allow users to schedule a notification for delivery at a specific future time.
- **FR-002**: System MUST deliver a scheduled notification to the user at the scheduled time when the user is connected.
- **FR-003**: System MUST allow users to list their notifications with optional status and date filters.
- **FR-004**: System MUST allow users to cancel a notification that is scheduled but not yet delivered.
- **FR-005**: System MUST persist and retry delivery of a notification if the user is not connected at delivery time, up to a maximum of 5 attempts (configurable `max_attempts`, default 5).
- **FR-006**: System MUST mark a notification as failed when maximum delivery attempts are exhausted without successful delivery.
- **FR-007**: System MUST reject cancellation of a notification that has already been delivered or failed.
- **FR-008**: System MUST guarantee delivery of scheduled notifications even if the system restarts or crashes, using PostgreSQL as durable storage and Temporal as the durable orchestration layer (zero data loss for acknowledged schedules).
- **FR-009**: System MUST reject schedule requests with a delivery time in the past and must not create a notification.

### Key Entities *(include if feature involves data)*

- **Notification**: A message scheduled for delivery to a user at a specific time, with attributes including user, title, body, scheduled delivery time, channel, current status, delivery attempt count, maximum attempts, delivery timestamp, and temporal workflow id.
- **Workflow Execution**: The Temporal-durable orchestration state that ties a notification to its delivery lifecycle (identified by `temporal_workflow_id`), ensuring it resumes after restarts without data loss.
- **Delivery Status**: The lifecycle state of a notification, including scheduled, sending, delivered, failed, and cancelled.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Users can schedule a notification and receive it at the exact scheduled time when connected.
- **SC-002**: Users who are offline at delivery time receive their notification upon reconnection, or the notification is marked failed after maximum delivery attempts.
- **SC-003**: Cancelled notifications are never delivered or retried.
- **SC-004**: Users can query and filter their notifications by status and date.
- **SC-005**: Scheduled notifications survive system restarts and crashes without data loss, backed by PostgreSQL persistence and Temporal durable execution.

## Assumptions

- Users are identified by a user ID provided at schedule time; no authentication or user management is in scope for this feature.
- Users may be connected or disconnected at any time; the system handles both cases.
- Delivery is through a single real-time channel; other channels such as email or SMS are out of scope.

## Implementation Status *(current state)*

### Implemented ✅

- Project scaffolding: backend (Maven, Java 21, Vert.x 4.5.11), frontend package.json (React 19 + JS planned), docker-compose.yml, k8s/ placeholders
- PostgreSQL 16 with notifications table and indexes `(user_id, status)`, `(scheduled_at, status)` — auto-created via `/docker-entrypoint-initdb.d`
- Redis 7 for connection tracking/pub-sub fallback
- REST API: `POST /api/v1/notifications` (schedule), `GET /api/v1/notifications` (list with filters), `DELETE /api/v1/notifications/{id}` (cancel), `GET /api/v1/notifications/stats`
- WebSocket: `/ws/notifications?userId=` with session register/unregister on close
- OpenAPI 3 contract served at `/api/v1/openapi.yaml`
- `NotificationRepository` (JDBC), `WebSocketSessionManager`, `OpenAPIHandler`
- Structured JSON logging, Prometheus metrics, OpenTelemetry tracer setup
- Grafana dashboard, k6 load test
- `MainVerticle`: Vert.x entry point deploying `NotificationVerticle` + Temporal worker on dedicated task-queue (fail-fast if Temporal unavailable)
- `NotificationDeliveryWorkflow` interface + `NotificationDeliveryWorkflowImpl` with `@SignalMethod cancel()`
- Activities: `WaitUntilScheduledActivity`, `CheckConnectionActivity`, `PushWebSocketActivity`, `PersistDeliveryActivity`, `RetryWithBackoffActivity` — each implements an `@ActivityInterface`
- Unit tests: `NotificationDeliveryWorkflowImplTest`, `WaitUntilScheduledActivityTest`, `CheckConnectionActivityTest`, `PushWebSocketActivityTest`, `PersistDeliveryActivityTest`, `RetryWithBackoffActivityTest`
- Frontend: `package.json` configured (React 19 + JS), but `frontend/src/` is empty — no components yet

### Pending ⏳

- **Frontend**: `frontend/src/` is empty — no components, no API client, no WebSocket client, no Vitest tests
- **Temporal server in Docker**: `temporalio/server:latest` requires `config.yaml` mounted with correct `datastores`/`services` structure and `pluginName: postgres12`; the container was not yet brought up healthy. Schema initialization (`schema_version` table) not yet automated.
- **End-to-end validation**: `docker compose up -d` + `mvn test` not yet verified end-to-end (schedule → Temporal workflow → delivery at scheduledAt → WebSocket push → persist `delivered`)
- **Redis**: deployed but not yet used by any activity/workflow
- **Observability**: metrics/logging implemented but not verified end-to-end

## Agent Skills *(reference for continued work)*

The following skills in `~/.agents/skills/` should be loaded and applied when continuing backend/Temporal fixes and architecture:

- **`vertx-expert`** — Vert.x event loop, verticle deployment, non-blocking I/O patterns
- **`temporal-developer`** — Temporal workflows, activities, workers, CLI, signals, queries, retries, non-determinism
- **`temporal-workflow-design-critic`** — Temporal architecture review, production readiness, anti-patterns, risks

These skills guide fixes to `MainVerticle.java`, `NotificationVerticle.java`, the activity implementations, and the `docker-compose.yml` Temporal service configuration.

## Needs / Future *(not yet in specs, to be added)*

- **Frontend stack change**: React 19 + JavaScript (no TypeScript) — `frontend/package.json` must be updated from React 18/TS to React 19/JS
- **Frontend components**: schedule form, notification list, WebSocket client, cancel button — all to be built in React 19 + JS
- **Temporal schema initialization**: automate `schema_version` table creation in PostgreSQL before Temporal server starts
- **End-to-end test**: verify full flow schedule → Temporal → delivery → WebSocket → persist
