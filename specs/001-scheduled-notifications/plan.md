# Implementation Plan: Scheduled Notifications

**Branch**: `001-scheduled-notifications` | **Date**: 2026-11-27 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/001-scheduled-notifications/spec.md`

**Note**: This template is filled in by the `/speckit.plan` command; its definition describes the execution workflow.

## Summary

Build a scheduled notifications system that allows users to schedule notifications for future delivery with guaranteed durable delivery via Temporal orchestration, and real-time push to connected clients via WebSocket. The system exposes a REST API for scheduling, listing, and cancelling notifications, and persists all state in PostgreSQL with Temporal workflows managing the delivery lifecycle.

## Technical Context

**Language/Version**: Java 21+

**Primary Dependencies**: Vert.x 4.5.x (Web, WebSocket, event bus), Temporal Java SDK 1.x, PostgreSQL JDBC driver, Redis client, OpenTelemetry Java agent, Jackson (JSON), k6 (load testing)

**Storage**: PostgreSQL 16+ (notification metadata, states, delivery records), Redis 7+ (pub/sub for delivery events, WebSocket connection tracking)

**Testing**: JUnit 5, k6 0.45+

**Target Platform**: Linux server (Kubernetes GKE or Cloud Run)

**Project Type**: Web service (backend API + WebSocket + Temporal Worker) with React/TypeScript frontend

**Performance Goals**: Notifications delivered at scheduled time with minimal latency; p95 delivery latency under 5 seconds from scheduledAt to deliveredAt

**Constraints**: No Spring Boot; single Vert.x service hosting REST API, WebSocket server, and Temporal Worker; WebSocket-only channel (no email/SMS/mobile push); no OAuth2 in MVP (userId via header or query param)

**Scale/Scope**: Single deployable unit; MVP supports scheduled, delivered, failed, cancelled lifecycle with retry up to max_attempts (default 5)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

The constitution at `.specify/memory/constitution.md` is an unratified template with placeholder principles (`[PRINCIPLE_1_NAME]`, `[GOVERNANCE_RULES]`, etc.). No concrete governance rules are defined, so there are no gates to violate. The constitution should be ratified before or alongside implementation to establish project principles.

**Gate Status**: PASS (no constitution-defined gates exist yet; document is a placeholder)

## Project Structure

### Documentation (this feature)

```text
specs/001-scheduled-notifications/
├── plan.md              # This file (/speckit.plan command output)
├── research.md          # Phase 0 output (/speckit.plan command)
├── data-model.md        # Phase 1 output (/speckit.plan command)
├── quickstart.md        # Phase 1 output (/speckit.plan command)
├── contracts/
│   └── openapi.yaml     # Phase 1 output (OpenAPI 3 definition)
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
│   │   ├── NotificationDeliveryWorkflow.java # Temporal workflow definition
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
│   │   └── TelemetryVerticle.java           # OpenTelemetry instrumentation
│   └── MainVerticle.java                    # Vert.x entry point
├── src/test/java/com/notifications/
│   ├── api/
│   ├── temporal/
│   ├── persistence/
│   └── websocket/
├── pom.xml                         # Maven build file (Java 21, Vert.x 4.5.x, Temporal, PostgreSQL, Redis, OpenTelemetry, Jackson)
└── Dockerfile

frontend/
├── src/
│   ├── components/
│   ├── pages/
│   └── services/
├── tests/
├── vite.config.ts
└── Dockerfile

docker-compose.yml                           # Local dev stack
k8s/
├── deployment.yaml
├── service.yaml
├── ingress.yaml
├── configmap.yaml
└── secret.yaml
```

**Structure Decision**: Split backend/frontend under repository root. Backend is a single Vert.x deployable unit (API + WebSocket + Temporal Worker) as specified. Contracts (OpenAPI) live under `backend/contracts/` or `specs/.../contracts/`.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

No constitution violations exist (constitution is an unratified template). No complexity tracking needed.

---

## Phase 0: Outline & Research

No NEEDS CLARIFICATION markers remain in the spec (all resolved during `/speckit.clarify`). No research tasks required from unknowns.

**research.md**: Not needed — no unresolved technical decisions block design. All architecture decisions are already specified in the user prompt (tech stack, deployment, observability).

## Phase 1: Design & Contracts

### Data Model

See `data-model.md` (generated below).

### Contracts

See `contracts/openapi.yaml` (generated below).

### Quickstart

See `quickstart.md` (generated below).

---

### data-model.md

```markdown
# Data Model: Scheduled Notifications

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

### contracts/openapi.yaml

```yaml
openapi: 3.0.3
info:
  title: Notification API
  version: 1.0.0
  description: Scheduled notifications with WebSocket delivery
servers:
  - url: /api/v1
paths:
  /notifications:
    post:
      summary: Schedule a notification
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/ScheduleRequest'
      responses:
        '201':
          description: Notification scheduled
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/NotificationResponse'
        '400':
          description: Invalid request (e.g., past scheduled_at)
  /notifications:
    get:
      summary: List notifications for a user
      parameters:
        - name: userId
          in: query
          required: true
          schema:
            type: string
        - name: status
          in: query
          schema:
            type: string
            enum: [scheduled, sending, delivered, failed, cancelled]
        - name: from
          in: query
          schema:
            type: string
            format: date-time
        - name: to
          in: query
          schema:
            type: string
            format: date-time
      responses:
        '200':
          description: List of notifications
          content:
            application/json:
              schema:
                type: array
                items:
                  $ref: '#/components/schemas/NotificationResponse'
  /notifications/{id}:
    get:
      summary: Get notification detail
      parameters:
        - name: id
          in: path
          required: true
          schema:
            type: string
            format: uuid
      responses:
        '200':
          description: Notification detail
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/NotificationResponse'
        '404':
          description: Notification not found
    delete:
      summary: Cancel a scheduled notification
      parameters:
        - name: id
          in: path
          required: true
          schema:
            type: string
            format: uuid
      responses:
        '204':
          description: Notification cancelled
        '400':
          description: Notification not in cancellable state
        '404':
          description: Notification not found
  /notifications/stats:
    get:
      summary: Get notification stats for a user
      parameters:
        - name: userId
          in: query
          required: true
          schema:
            type: string
      responses:
        '200':
          description: Stats summary
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/StatsResponse'
components:
  schemas:
    ScheduleRequest:
      type: object
      required: [userId, title, body, scheduledAt, channel]
      properties:
        userId:
          type: string
        title:
          type: string
          maxLength: 200
        body:
          type: string
        scheduledAt:
          type: string
          format: date-time
        channel:
          type: string
          default: websocket
    NotificationResponse:
      type: object
      properties:
        id:
          type: string
          format: uuid
        userId:
          type: string
        title:
          type: string
        body:
          type: string
        scheduledAt:
          type: string
          format: date-time
        status:
          type: string
        channel:
          type: string
        createdAt:
          type: string
          format: date-time
        deliveredAt:
          type: string
          format: date-time
          nullable: true
        errorMessage:
          type: string
          nullable: true
    StatsResponse:
      type: object
      properties:
        total:
          type: integer
        delivered:
          type: integer
        failed:
          type: integer
```

### quickstart.md

```markdown
# Quickstart: Scheduled Notifications

## Prerequisites

- Docker and Docker Compose installed
- Java 21+ installed (for local backend run without Docker)
- Temporal server accessible (via Docker Compose)

## Setup

1. Clone the repository and navigate to the project root.
2. Start the local stack:

   ```bash
   docker compose up -d
   ```

   This launches PostgreSQL, Redis, Temporal server, and the Vert.x backend.

3. Verify the backend is healthy:

   ```bash
   curl http://localhost:8080/api/v1/notifications/stats?userId=test-user
   ```

## Validation Scenarios

### Scenario 1: Schedule and receive a notification in real time

1. Open a WebSocket connection to `ws://localhost:8080/ws/notifications?userId=test-user`.
2. Schedule a notification for 2 minutes ahead:

   ```bash
   curl -X POST http://localhost:8080/api/v1/notifications \
     -H 'Content-Type: application/json' \
     -d '{"userId":"test-user","title":"Test","body":"Hello","scheduledAt":"<ISO 8601 time 2 minutes from now>","channel":"websocket"}'
   ```
3. At the scheduled time, verify the WebSocket receives:
   ```json
   {"type":"notification","id":"<uuid>","title":"Test","body":"Hello","deliveredAt":"<ISO 8601>"}
   ```

### Scenario 2: Cancel a scheduled notification

1. Schedule a notification for 10 minutes ahead.
2. Cancel it before delivery:

   ```bash
   curl -X DELETE http://localhost:8080/api/v1/notifications/<id>
   ```
3. Verify the notification is never delivered (status = cancelled).

### Scenario 3: List notifications with filters

1. Schedule multiple notifications for a user.
2. Query:

   ```bash
   curl "http://localhost:8080/api/v1/notifications?userId=test-user&status=scheduled"
   ```
3. Verify only scheduled notifications are returned.

## Teardown

```bash
docker compose down
```
```

---

**Re-evaluated Constitution Check post-design**: PASS (no constitution-defined gates exist; constitution remains an unratified template).

**Artifacts generated:**
- `specs/001-scheduled-notifications/plan.md` (this file)
- `specs/001-scheduled-notifications/research.md` — not required (no unresolved unknowns)
- `specs/001-scheduled-notifications/data-model.md` (embedded above)
- `specs/001-scheduled-notifications/contracts/openapi.yaml` (embedded above)
- `specs/001-scheduled-notifications/quickstart.md` (embedded above)

**Next command:** `/speckit.tasks` to generate `tasks.md` from the plan and spec.
