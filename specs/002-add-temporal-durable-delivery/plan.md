# Implementation Plan: Durable Delivery via Temporal

**Branch**: `002-add-temporal-durable-delivery` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-add-temporal-durable-delivery/spec.md`

**Note**: This template is filled in by the `/speckit.plan` command; its definition describes the execution workflow.

## Summary

Add Temporal as the durable orchestration layer for scheduled notifications, replacing best-effort delivery with durable workflow execution so schedules survive system restarts and crashes. A user schedules a notification for a future time; Temporal durably orchestrates the delivery lifecycle (wait until scheduled → check connection → push → persist → retry with backoff), with cancel signals that take precedence over in-flight delivery. Zero data loss for acknowledged schedules across restarts.

## Technical Context

**Language/Version**: Java 21

**Primary Dependencies**: Vert.x 4.5.11 (Web, WebSocket, event bus), Temporal Java SDK, PostgreSQL JDBC driver, Redis client, JUnit 5, Jackson (JSON)

**Storage**: PostgreSQL 16+ (notification metadata, states, delivery records), Redis 7+ (WebSocket connection tracking), Temporal server (durable workflow execution state)

**Testing**: JUnit 5

**Target Platform**: Linux server (Docker Compose local dev; Kubernetes for production)

**Project Type**: Web service (backend API + WebSocket server + Temporal Worker) with React/TypeScript frontend

**Performance Goals**: Notifications delivered at scheduled time with minimal latency; p95 delivery latency under 5 seconds from scheduledAt to deliveredAt

**Constraints**: No Spring Boot; single Vert.x service hosting REST API, WebSocket server, and Temporal Worker; WebSocket-only channel (no email/SMS/mobile push); no OAuth2 in MVP (userId via header or query param); Temporal server must be operational for durable orchestration — schedule requests fail fast when Temporal is unavailable

**Scale/Scope**: Single deployable unit; MVP supports scheduled, sending, delivered, failed, cancelled lifecycle with retry up to max_attempts (default 5); durable orchestration via Temporal for zero data loss across restarts

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

The constitution at `.specify/memory/constitution.md` is an unratified template with placeholder principles (`[PRINCIPLE_1_NAME]`, `[GOVERNANCE_RULES]`, etc.). No concrete governance rules are defined, so there are no gates to violate. The constitution should be ratified before or alongside implementation to establish project principles.

**Gate Status**: PASS (no constitution-defined gates exist yet; document is a placeholder)

## Project Structure

### Documentation (this feature)

```text
specs/002-add-temporal-durable-delivery/
├── plan.md              # This file (/speckit.plan command output)
├── research.md          # Phase 0 output (/speckit.plan command)
├── data-model.md        # Phase 1 output (/speckit.plan command)
├── quickstart.md        # Phase 1 output (/speckit.plan command)
├── contracts/           # Phase 1 output (/speckit.plan command)
└── tasks.md             # Phase 2 output (/speckit.tasks command - NOT created by /speckit.plan)
```

### Source Code (repository root)

```text
backend/
├── src/main/java/com/notifications/
│   ├── api/
│   │   ├── NotificationVerticle.java        # REST API + WebSocket server
│   │   └── OpenAPIHandler.java              # OpenAPI 3 schema serving
│   ├── temporal/
│   │   ├── NotificationDeliveryWorkflow.java # Temporal workflow interface
│   │   ├── NotificationDeliveryWorkflowImpl.java # Temporal workflow implementation
│   │   └── activities/                      # Temporal activities
│   │       ├── WaitUntilScheduledActivity.java
│   │       ├── CheckConnectionActivity.java
│   │       ├── PushWebSocketActivity.java
│   │       ├── PersistDeliveryActivity.java
│   │       └── RetryWithBackoffActivity.java
│   ├── persistence/
│   │   └── NotificationRepository.java      # PostgreSQL access
│   ├── websocket/
│   │   └── WebSocketSessionManager.java     # userId -> WebSocket session map
│   ├── observability/
│   │   └── Telemetry.java                   # OpenTelemetry instrumentation
│   └── MainVerticle.java                    # Vert.x entry point (wires Temporal client + worker)
├── src/test/java/com/notifications/
│   ├── api/
│   ├── temporal/
│   ├── persistence/
│   └── websocket/
├── pom.xml                         # Maven build file (Java 21, Vert.x 4.5.x, Temporal, PostgreSQL, Redis, OpenTelemetry, Jackson)
└── Dockerfile
```

frontend/
├── src/
├── tests/
├── vite.config.ts
└── Dockerfile

docker-compose.yml                           # Local dev stack (adds Temporal server service)
k8s/
├── deployment.yaml
├── service.yaml
├── ingress.yaml
├── configmap.yaml
└── secret.yaml
```

**Structure Decision**: Split backend/frontend under repository root. Backend is a single Vert.x deployable unit (API + WebSocket + Temporal Worker) as specified. Contracts (OpenAPI) live under `specs/002-add-temporal-durable-delivery/contracts/`.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

No constitution violations exist (constitution is an unratified template). No complexity tracking needed.

---

## Phase 0: Outline & Research

No NEEDS CLARIFICATION markers remain in the spec (all resolved during `/speckit.specify`). Research tasks:

1. **Temporal server image selection**: Confirm which Temporal server image works with PostgreSQL (avoid `temporalio/server:1.23.0` which requires Cassandra). Evaluate `temporalio/server-auto-setup`, `temporalio/server` with docker.yaml, or official Temporal docker-compose. Document decision in `research.md`.
2. **Temporal Java SDK version**: Select compatible Temporal Java SDK version for Java 21 + Vert.x 4.5.11.
3. **Temporal client + worker wiring best practices**: Patterns for embedding Temporal client and worker in a Vert.x verticle without blocking the event loop.

**research.md**: Generated below with decisions for each unknown.

---

## Phase 1: Design & Contracts

### Data Model

See `data-model.md` (generated below).

### Contracts

See `contracts/` (generated below). The OpenAPI 3 contract already exists at `specs/001-scheduled-notifications/contracts/openapi.yaml` and is extended for Temporal-specific concerns (schedule response includes workflow execution reference).

### Quickstart

See `quickstart.md` (generated below).

---

### data-model.md

```markdown
# Data Model: Durable Delivery via Temporal

## Entity: Notification

| Field | Type | Constraints | Description |
|---|---|---|---|
| id | UUID | PK, not null | Unique notification identifier |
| user_id | VARCHAR(255) | not null, indexed | Recipient user identifier |
| title | VARCHAR(200) | not null | Notification title |
| body | TEXT | not null | Notification body content |
| scheduled_at | TIMESTAMPTZ | not null, indexed | Scheduled delivery time |
| status | VARCHAR(20) | not null, default 'scheduled' | Lifecycle state: scheduled, sending, delivered, failed, cancelled |
| channel | VARCHAR(50) | not null, default 'websocket' | Delivery channel |
| attempts | INT | not null, default 0 | Current delivery attempt count |
| max_attempts | INT | not null, default 5 | Maximum delivery attempts before failure |
| created_at | TIMESTAMP | not null, default now() | Record creation timestamp |
| delivered_at | TIMESTAMP | nullable | Actual delivery timestamp |
| error_message | TEXT | nullable | Error message on failure |
| temporal_workflow_id | VARCHAR(255) | nullable | Links to Temporal workflow execution |

## Indexes

- (user_id, status) — supports list-by-user queries with status filter
- (scheduled_at, status) — supports delivery scheduler queries

## State Transitions

- scheduled → sending (delivery attempt begins)
- sending → delivered (WebSocket push confirmed)
- sending → failed (delivery error, retry or exhaustion)
- sending → cancelled (user cancelled before delivery)
- failed → sending (retry with backoff, if attempts remain)
- cancelled → terminal (no further transitions)

## Validation Rules

- scheduled_at must be in the future (rejected if past)
- title must be 1-200 characters
- body must not be empty
- user_id must not be empty
- channel must be 'websocket' (MVP)
- max_attempts must be >= 1
```

### contracts/

OpenAPI 3 contract already exists at `specs/001-scheduled-notifications/contracts/openapi.yaml`. This feature extends it minimally:

- POST `/api/v1/notifications` response now includes `temporal_workflow_id` when durable orchestration is active.
- DELETE `/api/v1/notifications/{id}` sends a Temporal cancel signal before marking the notification cancelled.

No new endpoints are introduced.

### quickstart.md

```markdown
# Quickstart: Durable Delivery via Temporal

## Prerequisites

- Docker and Docker Compose
- Java 21, Maven
- Backend running on port 8080

## Setup

1. Start the stack:
   ```
   docker compose up -d
   ```
   This launches PostgreSQL, Redis, Temporal server, and the backend.

2. Verify Temporal server is healthy:
   ```
   curl http://localhost:8081/health
   ```

## Validation Scenarios

### Scenario 1: Schedule → durable workflow → delivery at scheduled time

1. Schedule a notification for a near-future time:
   ```
   curl -X POST http://localhost:8080/api/v1/notifications \
     -H "Content-Type: application/json" \
     -d '{"userId":"usuario-1","title":"Test","body":"Hola","scheduledAt":"2026-12-01T10:00:00Z","channel":"websocket"}'
   ```
   Expect `201` with `temporal_workflow_id` present.

2. Connect a WebSocket client: `/ws/notifications?userId=usuario-1`

3. At `scheduledAt`, verify the notification arrives on the WebSocket.

4. Verify in PostgreSQL: status = `delivered`, `delivered_at` set.

### Scenario 2: Cancel before delivery → never delivered

1. Schedule a notification for a future time.
2. Connect a WebSocket client for the user.
3. Cancel before delivery:
   ```
   curl -X DELETE http://localhost:8080/api/v1/notifications/{id}
   ```
   Expect `204`.

4. Verify the notification is never delivered (status = `cancelled` in PostgreSQL).

### Scenario 3: Offline → retry with backoff → failed after max attempts

1. Schedule a notification while the user is offline.
2. Verify delivery is retried with backoff up to `max_attempts`.
3. After exhaustion, verify status = `failed` and no further attempts.

## Run Tests

```
cd backend && mvn test
```

## Teardown

```
docker compose down
```

---

## Re-evaluate Constitution Check post-design

No constitution-defined gates exist (document is an unratified template with placeholders). Gate Status: PASS. No changes needed.
