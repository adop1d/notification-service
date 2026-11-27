# Tasks: Scheduled Notifications

**Input**: Design documents from `/specs/001-scheduled-notifications/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/

**Tests**: Test tasks included because the feature specification's Definition of Done explicitly requires "Unit tests for Temporal activities and Vert.x verticles."

## Phase 1: Setup (project initialization)

- [ ] T001 Create repository root directory structure: backend/src/main/java, backend/src/test/java, frontend/src, k8s/
- [ ] T002 Create backend build file (build.gradle.kts or pom.xml) with Java 21, Vert.x 4.5.x, Temporal Java SDK 1.x, PostgreSQL JDBC, Redis client, OpenTelemetry, Jackson
- [ ] T003 Create frontend package.json with React 18+, TypeScript 5.x, Vite 5+
- [ ] T004 Create docker-compose.yml with PostgreSQL, Redis, Temporal server, and Vert.x backend service
- [ ] T005 Create k8s/ directory with deployment.yaml, service.yaml, ingress.yaml, configmap.yaml, secret.yaml placeholders

## Phase 2: Foundational (blocking prerequisites - MUST complete before user stories)

- [ ] T006 Create MainVerticle.java in backend/src/main/java/com/notifications/ as Vert.x entry point deploying all verticles
- [ ] T007 Create NotificationRepository.java in backend/src/main/java/com/notifications/persistence/ with PostgreSQL JDBC access for notifications table per data-model.md schema (id UUID PK, user_id VARCHAR(255) indexed, title VARCHAR(200) not null, body TEXT not null, scheduled_at TIMESTAMPTZ indexed, status VARCHAR(20) default 'scheduled', channel VARCHAR(50) default 'websocket', attempts INT default 0, max_attempts INT default 5, created_at TIMESTAMP default now(), delivered_at TIMESTAMP nullable, error_message TEXT nullable, temporal_workflow_id VARCHAR(255) nullable)
- [ ] T008 Create DatabaseMigration.sql with CREATE TABLE notifications and indexes (user_id, status), (scheduled_at, status) per data-model.md
- [ ] T009 Create WebSocketSessionManager.java in backend/src/main/java/com/notifications/websocket/ with in-memory map userId → WebSocket session
- [ ] T010 Create Temporal client setup and worker registration in MainVerticle.java connecting to Temporal server
- [ ] T011 Create OpenAPIHandler.java serving the openapi.yaml contract from contracts/openapi.yaml

## Phase 3: User Story 1 - Schedule a notification for future delivery (P1)

- [ ] T012 [US1] Create ScheduleRequest DTO with userId (required), title (max 200 chars), body (required), scheduledAt (date-time), channel (default websocket) per contracts/openapi.yaml
- [ ] T013 [US1] Implement POST /api/v1/notifications endpoint in NotificationVerticle.java validating scheduled_at is in the future (reject past dates per FR-009)
- [ ] T014 [US1] Write unit test for schedule endpoint validation (past scheduled_at returns 400)
- [ ] T015 [US1] Implement NotificationRepository.insert() persisting notification with status 'scheduled' and temporal_workflow_id
- [ ] T016 [US1] Create NotificationDeliveryWorkflow.java in backend/src/main/java/com/notifications/temporal/ with input notificationId, userId, scheduledAt, title, body
- [ ] T017 [US1] Implement WaitUntilScheduledActivity using Temporal timer (no real thread block)
- [ ] T018 [US1] Wire schedule endpoint to create Temporal workflow execution with workflowId from temporal_workflow_id

## Phase 4: User Story 2 - List notifications by recipient (P1)

- [ ] T019 [US2] Implement GET /api/v1/notifications endpoint with query params userId (required), status (enum: scheduled/sending/delivered/failed/cancelled), from, to
- [ ] T020 [US2] Implement NotificationRepository.findByUserIdAndStatus() using (user_id, status) index
- [ ] T021 [US2] Implement NotificationRepository.findByUserIdAndDateRange() using (scheduled_at, status) index
- [ ] T022 [US2] Write unit test for list endpoint with status and date filters

## Phase 5: User Story 3 - Cancel a scheduled notification (P1)

- [ ] T023 [US3] Implement DELETE /api/v1/notifications/{id} endpoint rejecting cancellation if status is not 'scheduled' (FR-007)
- [ ] T024 [US3] Implement NotificationRepository.cancel() updating status to 'cancelled'
- [ ] T025 [US3] Add cancel signal handling in NotificationDeliveryWorkflow.java
- [ ] T026 [US3] Write unit test for cancel endpoint (cancel delivered notification returns 400)

## Phase 6: User Story 4 - Receive a notification in real time (P1)

- [ ] T027 [US4] Create WebSocket endpoint /ws/notifications?userId=.... in NotificationVerticle.java
- [ ] T028 [US4] Implement WebSocketSessionManager.register(userId, session) and unregister on close
- [ ] T029 [US4] Create PushWebSocketActivity.java invoking Vert.x WebSocket server to push notification to client session
- [ ] T030 [US4] Implement CheckConnectionActivity.java verifying active WebSocket via WebSocketSessionManager (or Redis pub/sub fallback)
- [ ] T031 [US4] Wire workflow timer fire → CheckConnectionActivity → PushWebSocketActivity → PersistDeliveryActivity
- [ ] T032 [US4] Write unit test for WebSocket push delivery to connected user

## Phase 7: User Story 5 - Receive a notification after being offline (P2)

- [ ] T033 [US5] Implement PersistDeliveryActivity.java updating PostgreSQL status to 'delivered' or 'failed' with delivered_at timestamp
- [ ] T034 [US5] Create RetryWithBackoffActivity.java with exponential backoff up to max_attempts (default 5)
- [ ] T035 [US5] Implement delivery retry loop: on failure with remaining attempts, retry → on exhaustion, mark failed
- [ ] T036 [US5] On reconnect, deliver pending notifications from PostgreSQL where status = 'sending' or 'scheduled' and delivered_at is null
- [ ] T037 [US5] Write unit test for retry exhaustion marking notification as failed

## Final Phase: Polish & Cross-Cutting Concerns

- [ ] T038 Add OpenTelemetry instrumentation to Vert.x HTTP requests and WebSocket frames
- [ ] T039 Add structured JSON logging to Cloud Logging / Loki format
- [ ] T040 Add Prometheus metrics: notifications by status, delivery latency, active WebSocket connections, event loop lag
- [ ] T041 Create Grafana dashboard with notifications per hour, success/failure rate, active WebSocket connections, p95 latency
- [ ] T042 Write k6 load test for schedule endpoint throughput
- [ ] T043 Review all tasks against acceptance criteria: schedule 2-min ahead, offline delivery, cancel never delivered, OpenAPI schema, Docker Compose one-command, Grafana dashboard, unit tests

## Dependencies (story completion order)

US1 (Schedule) → US4 (Real-time delivery) → US5 (Offline delivery with retry) → US2 (List) → US3 (Cancel)

US1 depends on Phase 2 foundational tasks (T006-T011). US4 depends on US1 (workflow must exist before delivery). US5 depends on US4 (retry logic builds on delivery). US2 and US3 can proceed in parallel with US4/US5 once Phase 2 is complete.

## Parallel execution examples

- T012, T013, T015, T016 can run in parallel within US1 (different files: DTO, endpoint, repository, workflow)
- T019, T020, T021 can run in parallel within US2 (endpoint + two repository queries)
- T027, T028, T029 can run in parallel within US4 (WebSocket endpoint, session manager, push activity)

## Suggested MVP scope

User Story 1 (Schedule a notification for future delivery) is the MVP. Implement T001-T018 first to deliver a working scheduling system, then incrementally add US2-US5.

## Implementation strategy

MVP first: backend only with Vert.x REST API + Temporal Worker + PostgreSQL. Frontend and observability added in later phases. Each user story phase is an independently testable increment.
