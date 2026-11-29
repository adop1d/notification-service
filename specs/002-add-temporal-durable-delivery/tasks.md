# Tasks: Durable Delivery via Temporal

**Input**: Design documents from `/specs/002-add-temporal-durable-delivery/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/openapi.yaml, quickstart.md

**Tests**: The plan specifies JUnit 5 unit tests per activity and per workflow branch, and the previous task list committed to a TDD approach. Test tasks are included and MUST be written first (they must fail before the implementation task runs).

**Organization**: Tasks are grouped by user story so each story can be implemented and validated independently.

**Current state**: The branch already contains a partial implementation (workflow, five activity classes, repository, REST/WebSocket verticle, unit tests). The tasks below close the gaps between that code and the 2026-11-28 clarifications. They are written against the existing file paths, not a greenfield layout.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Which user story this task belongs to (US1, US2, US3, US4)
- Every task names the exact file or command it touches

## Path Conventions

- Backend: `backend/src/main/java/com/notifications/`, tests in `backend/src/test/java/com/notifications/`
- Infra: `docker-compose.yml`, `k8s/`, `backend/src/main/resources/db/migration/`
- Docs/contracts: `specs/002-add-temporal-durable-delivery/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Make the local stack and schema match the researched design before touching delivery logic.

- [x] T001 Replace the custom `temporal`/`temporal-setup` services in `docker-compose.yml` with `temporalio/auto-setup:latest` using `DB=postgres12`, `DB_PORT=5432`, `POSTGRES_USER`, `POSTGRES_PWD`, `POSTGRES_SEEDS=postgres`; remove `temporal/Dockerfile*`, `temporal/config.yaml`, and `temporal/setup*.sh` if no longer referenced (research decision 6: auto-setup runs the schema migration before starting the server)
- [x] T002 Add `idempotency_key VARCHAR(255) NULL` and the index `CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_user_idempotency ON notifications (user_id, idempotency_key) WHERE idempotency_key IS NOT NULL` to `backend/src/main/resources/db/migration/DatabaseMigration.sql`; use `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` so an existing `pgdata` volume is upgraded, per data-model.md constraint "UNIQUE (user_id, idempotency_key) WHERE idempotency_key IS NOT NULL"
- [x] T003 [P] Copy `specs/002-add-temporal-durable-delivery/contracts/openapi.yaml` to `backend/src/main/resources/contracts/openapi.yaml` and change the default `DEFAULT_CONTRACT_PATH` in `backend/src/main/java/com/notifications/api/OpenAPIHandler.java` from the 001 contract to the 002 contract

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared wiring and interfaces every user story depends on.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

- [x] T004 Share one `WebSocketSessionManager` between the API and the Temporal worker: add a `WebSocketSessionManager` constructor parameter to `backend/src/main/java/com/notifications/api/NotificationVerticle.java`, pass the instance created in `backend/src/main/java/com/notifications/MainVerticle.java`, and remove the duplicate `new WebSocketSessionManager()` currently created inside `NotificationVerticle`
- [x] T005 Create `backend/src/main/java/com/notifications/concurrency/NotificationLockRegistry.java` with a `ConcurrentHashMap<UUID, ReentrantLock>` and `lock(UUID)`/`unlock(UUID)` (or `withLock`) methods; this is the single-instance serialization point for cancel vs push from research decision 2
- [x] T006 Make the activity interfaces Temporal-serializable in `backend/src/main/java/com/notifications/temporal/activities/`: change `WaitUntilScheduledActivityIntf.waitUntil` and `PersistDeliveryActivityIntf.persistDelivery` to return `void` (Temporal cannot serialize `io.vertx.core.Future`) and have `WaitUntilScheduledActivity`/`PersistDeliveryActivity` block on the Vert.x `Future` inside the activity method; do the same for any other `Future`-returning activity signature
- [x] T007 Change `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` to create activity stubs from the `*ActivityIntf` interfaces (not the concrete `*Activity` classes) and update the test constructor plus `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` to inject interface implementations
- [x] T008 Extend `backend/src/main/java/com/notifications/persistence/NotificationRepository.java` with `findById(UUID)` returning any status; restrict `cancel(UUID)` to `status IN ('scheduled','sending')` per FR-007 (delivered and failed are rejected); make `persistDelivery` set `delivered_at` only when `status = 'delivered'`, never for `sending`/`failed`/`cancelled`; keep `error_message` for failure reasons only, not attempt counters
- [x] T009 Extend `backend/src/main/java/com/notifications/persistence/NotificationRepository.java` with idempotency and reconnect queries: `insert(..., idempotencyKey)`, `findByUserIdAndIdempotencyKey(String userId, String key)`, `findNonTerminalByUserId(String userId)` for `status IN ('scheduled','sending','failed')`, and a `markSending(UUID)` that increments `attempts`; map PostgreSQL SQLState `23505` on the partial unique index to a "return existing row" path
- [x] T010 Fix response and routing gaps in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`: include `attempts`, `maxAttempts`, and `temporalWorkflowId` in `toResponse` per contracts/openapi.yaml; make `getNotification` use `repository.findById(id)` so delivered/failed/cancelled rows return 200; register `/api/v1/notifications/stats` before `/api/v1/notifications/:id` so `stats` is not parsed as a UUID
- [x] T011 Make startup fail fast in `backend/src/main/java/com/notifications/MainVerticle.java`: `WorkflowServiceStubs.newServiceStubs` is lazy, so call a real health/namespace check with a short timeout before `startPromise.complete()` and fail with a clear error when Temporal is unreachable (research decision 8)

**Checkpoint**: Shared session manager, lock registry, Temporal-compatible activities, repository, and fail-fast startup are ready.

---

## Phase 3: User Story 1 - Schedule a notification that survives restarts (Priority: P1) 🎯 MVP

**Goal**: Accept a schedule request, persist it, and start a durable Temporal workflow without blocking the request thread; repeated requests with the same `Idempotency-Key` return the original notification.

**Independent Test**: `POST /api/v1/notifications` for a future time returns `201` with `temporalWorkflowId`; the same request with the same `Idempotency-Key` returns `200` and the same `id`; restarting the backend before the scheduled time still delivers at `scheduledAt`.

### Tests for User Story 1 (write FIRST, ensure they FAIL)

- [x] T012 [P] [US1] Add `backend/src/test/java/com/notifications/api/NotificationVerticleTest.java` covering: `201` on first schedule, `200` + same `id` on repeated `Idempotency-Key`, `201` + new `id` without the header, `400` for past `scheduledAt`, and `400` for an `Idempotency-Key` longer than 255 characters
- [x] T013 [P] [US1] Add `backend/src/test/java/com/notifications/persistence/NotificationRepositoryTest.java` covering the partial unique index path: two inserts with the same `(user_id, idempotency_key)` produce one row and the second lookup returns the first row
- [x] T014 [P] [US1] Add a contract assertion in `backend/src/test/java/com/notifications/api/NotificationVerticleTest.java` that the `201` body contains `id`, `userId`, `title`, `body`, `scheduledAt`, `status`, `channel`, `attempts`, `maxAttempts`, and `temporalWorkflowId` per `contracts/openapi.yaml`

### Implementation for User Story 1

- [x] T015 [US1] Implement `Idempotency-Key` handling in `scheduleNotification` in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`: read the header, reject values longer than 255 chars with 400, look up `(userId, key)` before inserting, return `200` with the existing row when found, and pass the key to `repository.insert`
- [x] T016 [US1] Start the workflow asynchronously in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`: replace the blocking typed-stub `run(...)` call with `WorkflowClient.start(workflow::run, input)` (or `WorkflowStub.start`) so the HTTP request returns immediately instead of blocking until delivery; keep the deterministic `notification-<id>` workflow ID
- [x] T017 [US1] Map Temporal start failures to `503` in `backend/src/main/java/com/notifications/api/NotificationVerticle.java` while keeping the T043 rollback `repository.delete(id)`; only database failures return `500` (edge case: "Temporal server unavailable at schedule time")
- [x] T018 [US1] Verify the schedule path in `backend/src/main/java/com/notifications/api/NotificationVerticle.java` persists the row before starting the workflow, defaults `max_attempts` to 5, and returns the full response body from T014 for both `201` and `200`

**Checkpoint**: US1 is independently testable: schedule, duplicate suppression, fail-fast, and durable timer survive a backend restart.

---

## Phase 4: User Story 2 - Cancel a scheduled notification before delivery (Priority: P1)

**Goal**: Cancel a scheduled or in-flight notification up to the moment the push bytes are written; once written, delivery is final and cancel returns 400.

**Independent Test**: Schedule a notification, cancel before delivery time (also after a restart), wait past `scheduledAt`, and verify no WebSocket message and `status: cancelled`; cancel a delivered notification and get `400`.

### Tests for User Story 2 (write FIRST, ensure they FAIL)

- [x] T019 [P] [US2] Add cancel transition tests in `backend/src/test/java/com/notifications/persistence/NotificationRepositoryTest.java`: `scheduled → cancelled` and `sending → cancelled` return true; `delivered`, `failed`, and `cancelled` return false per FR-007
- [x] T020 [P] [US2] Add a race test in `backend/src/test/java/com/notifications/temporal/activities/PushWebSocketActivityTest.java`: cancel acquired before the push lock aborts the write and persists `cancelled`; cancel attempted after the write is rejected and the row stays `delivered`
- [x] T021 [P] [US2] Extend `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` to assert a cancel signal during the scheduled wait persists `cancelled`, never calls push, and never retries

### Implementation for User Story 2

- [x] T022 [US2] Implement the cancel endpoint in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`: `findById` first (404 when missing), acquire `NotificationLockRegistry` for the id, set `cancelled` only from `scheduled`/`sending`, signal the workflow using the stored `temporal_workflow_id` (not a reconstructed string), return `204`; return `400` for delivered/failed/cancelled
- [x] T023 [US2] Move the cancel-vs-push serialization into `backend/src/main/java/com/notifications/temporal/activities/PushWebSocketActivity.java`: acquire the per-notification lock, re-read status, abort without writing when `cancelled`, otherwise write and mark `delivered` while still holding the lock (research decision 2)
- [x] T024 [US2] Update `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` to check `cancelled` after the scheduled wait, between retries, and immediately before the push; on cancel persist `cancelled` and return without writing or retrying
- [x] T025 [US2] Ensure `PersistDeliveryActivity` in `backend/src/main/java/com/notifications/temporal/activities/PersistDeliveryActivity.java` writes `cancelled` with `delivered_at = NULL` and no misleading error text

**Checkpoint**: US2 works independently on top of a US1 schedule fixture; cancellation is final before the socket write and rejected after it.

---

## Phase 5: User Story 3 - Receive a notification at the scheduled time when connected (Priority: P1)

**Goal**: A connected user receives the `DeliveryMessage` payload within 5 seconds of `scheduledAt`, and the row becomes `delivered` only after the write succeeds.

**Independent Test**: Connect a WebSocket client, schedule a notification one minute ahead, and verify the message arrives within 5 seconds of the scheduled time with `status: delivered` and `deliveredAt` set.

### Tests for User Story 3 (write FIRST, ensure they FAIL)

- [x] T026 [P] [US3] Update `backend/src/test/java/com/notifications/temporal/activities/PushWebSocketActivityTest.java` to assert the serialized payload matches `DeliveryMessage` in `contracts/openapi.yaml`: `id`, `userId`, `title`, `body`, `scheduledAt`, `deliveredAt`
- [x] T027 [P] [US3] Extend `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` with the connected path: status moves `sending → delivered`, push is called once, and `deliveredAt` is set
- [x] T028 [P] [US3] Add a failure test in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java`: when the push write reports failure, the workflow does not mark `delivered` and proceeds to retry/failed

### Implementation for User Story 3

- [x] T029 [US3] Extend `PushWebSocketActivityIntf`/`PushWebSocketActivity` in `backend/src/main/java/com/notifications/temporal/activities/` to accept `notificationId` and `scheduledAt` and return `boolean` (true only when the socket write succeeded); build the JSON payload with all `DeliveryMessage` fields
- [x] T030 [US3] Update the push callback wired in `backend/src/main/java/com/notifications/MainVerticle.java` to report `writeTextMessage` completion back to the activity instead of only logging; a failed write must return false so the workflow can retry
- [x] T031 [US3] Update `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` to mark `sending` before each attempt, call push with the notification id and `scheduledAt`, mark `delivered` only on a true result, and route a false result into the retry path

**Checkpoint**: US3 delivers in real time to a connected user and never records `delivered` for a failed socket write.

---

## Phase 6: User Story 4 - Receive a notification after being offline (Priority: P2)

**Goal**: Retry with backoff up to `max_attempts`, deliver immediately when the user reconnects, and mark `failed` after exhaustion.

**Independent Test**: Schedule with no client connected, reconnect before attempts are exhausted, and receive the notification immediately; leave the user offline through all attempts and verify `status: failed` with no further pushes.

### Tests for User Story 4 (write FIRST, ensure they FAIL)

- [x] T032 [P] [US4] Add a reconnect test in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java`: a `reconnect` signal during backoff wakes the workflow and delivers immediately without waiting for the timer
- [x] T033 [P] [US4] Add an exhaustion test in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java`: after `max_attempts` failed checks, status is `failed`, `attempts == max_attempts`, and push is never called again
- [x] T034 [P] [US4] Add a cancel-during-backoff test in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java`: cancel wakes the wait, persists `cancelled`, and performs no push

### Implementation for User Story 4

- [x] T035 [US4] Add `@SignalMethod void reconnect()` to `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflow.java` and implement a `reconnected` flag in `NotificationDeliveryWorkflowImpl` that is consumed (reset) by the next attempt
- [x] T036 [US4] Replace `Workflow.sleep(backoff)` in `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` with `Workflow.await(backoffTimer, () -> cancelled || reconnected)` so reconnect or cancel wakes the workflow immediately (research decision 4)
- [x] T037 [US4] On WebSocket connect in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`, call `repository.findNonTerminalByUserId(userId)` and send `reconnect()` to every workflow whose stored `temporal_workflow_id` is non-null; ignore terminal rows
- [x] T038 [US4] Update the retry loop in `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` to increment `attempts` via `markSending`, read `max_attempts` from the notification row (default 5) instead of the hardcoded input, and persist `failed` with an error message only after exhaustion
- [x] T039 [US4] Make the initial backoff configurable in `backend/src/main/java/com/notifications/MainVerticle.java` (for example `RETRY_INITIAL_BACKOFF_MS`, default 1000) and pass it to the workflow input or activity; cap the exponent so a large `max_attempts` cannot overflow `long`

**Checkpoint**: US4 delivers on reconnect, stops after exhaustion, and honors cancel while waiting.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Operational readiness and end-to-end validation across all stories.

- [x] T040 [P] Add a `/health` endpoint and deploy `OpenAPIHandler` from `backend/src/main/java/com/notifications/MainVerticle.java`; the current quickstart calls `http://localhost:8081/health` but port 8081 only serves the OpenAPI file and the verticle is never deployed
- [x] T041 [P] Delete dead code: remove `WaitUntilScheduledActivity`/`WaitUntilScheduledActivityIntf` and their test (the workflow uses `Workflow.newTimer`), and remove `RetryWithBackoffActivity.retryWithBackoff`/its interface method (the workflow computes backoff itself)
- [x] T042 [P] Update `specs/002-add-temporal-durable-delivery/quickstart.md` to match the final ports, Temporal auto-setup service name, and health endpoint
- [x] T043 Run `cd backend && mvn test` and fix every failure, including tests broken by the activity-interface and constructor changes
- [x] T044 Run `docker compose up -d` from the repository root and execute quickstart scenarios 1–7 end-to-end; record results in `specs/002-add-temporal-durable-delivery/quickstart.md`
- [x] T045 [P] Add structured log lines for `scheduled`, `sending`, `delivered`, `cancelled`, and `failed` in the API and activities using `backend/src/main/java/com/notifications/observability/StructuredLogger.java` (the activities emit the state changes; the workflow stays free of logging side effects)
- [x] T046 [P] Measure SC-001 end-to-end: assert the WebSocket message arrives within 5 seconds of `scheduledAt` during T044 and note the observed latency in `specs/002-add-temporal-durable-delivery/quickstart.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies; T001 and T002 are independent, T003 depends on T002 only for contract consistency
- **Foundational (Phase 2)**: Depends on Setup; T004–T011 block every user story
- **User Stories (Phase 3–6)**: All depend on Foundational
  - US1 can start immediately after Foundational
  - US2 and US3 depend on the US1 schedule fixture but can be developed in parallel once T015–T018 exist
  - US4 depends on US3's push path and US2's cancel checks
- **Polish (Phase 7)**: Depends on all desired stories

### User Story Dependencies

- **US1 (P1)**: No story dependencies; MVP
- **US2 (P1)**: Needs a durable schedule from US1 to cancel; independently testable with a US1 fixture
- **US3 (P1)**: Needs US1's workflow start and the shared session manager from T004
- **US4 (P2)**: Needs US3's push result handling and US2's cancellation checks

### Within Each User Story

- Write the test task first and confirm it fails
- Interface/signature changes before implementations
- Repository changes before API/workflow wiring
- Core path before race/edge cases

### Parallel Opportunities

- Setup: T001 and T002 in parallel; T003 after T002
- Foundational: T005 (new file), T008/T009 (repository) can run in parallel; T006 → T007 are sequential
- US1: T012, T013, T014 in parallel; T015–T018 sequential on the same file
- US2: T019, T020, T021 in parallel; T022–T025 sequential where they share files
- US3: T026, T027, T028 in parallel; T029–T031 sequential
- US4: T032, T033, T034 in parallel; T035–T039 sequential
- Polish: T040, T041, T042, T045, T046 in parallel

---

## Parallel Example: User Story 1

```bash
# Launch all US1 tests together (different files):
Task: "Add NotificationVerticleTest in backend/src/test/java/com/notifications/api/NotificationVerticleTest.java"
Task: "Add NotificationRepositoryTest in backend/src/test/java/com/notifications/persistence/NotificationRepositoryTest.java"
Task: "Add contract response assertion in backend/src/test/java/com/notifications/api/NotificationVerticleTest.java"
```

## Parallel Example: User Story 2

```bash
Task: "Add cancel transition tests in backend/src/test/java/com/notifications/persistence/NotificationRepositoryTest.java"
Task: "Add cancel-vs-push race test in backend/src/test/java/com/notifications/temporal/activities/PushWebSocketActivityTest.java"
Task: "Add cancel-signal workflow test in backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001–T003)
2. Complete Phase 2: Foundational (T004–T011) — this fixes the shared session manager, activity interfaces, and async workflow start that every story needs
3. Complete Phase 3: US1 (T012–T018)
4. **STOP and VALIDATE**: schedule, duplicate suppression, restart survival
5. Deploy/demo

### Incremental Delivery

1. Setup + Foundational → stack and interfaces ready
2. US1 → durable schedule (MVP)
3. US2 → cancellation
4. US3 → connected real-time delivery
5. US4 → offline retry and reconnect
6. Polish → health, dead-code removal, end-to-end validation

### Parallel Team Strategy

After Foundational, one developer can take US1, a second US2, a third US3; US4 starts once US3's push result handling lands. US2 and US3 both touch `PushWebSocketActivity`, so coordinate T023 and T029 before parallel edits.

---

## Notes

- [P] tasks touch different files and have no dependency on an incomplete task
- `[Story]` labels map tasks to spec.md user stories; Setup, Foundational, and Polish carry no story label
- Cancellable states are `scheduled` and `sending` per FR-007; `data-model.md` now matches this and `failed` is not cancellable
- `delivered_at` is set only when the push write succeeds; never for `sending`, `failed`, or `cancelled`
- `Idempotency-Key` is optional; without it every request creates a new notification
- Single-instance deployment: the process lock and in-memory session map are sufficient; Redis cross-instance delivery is out of scope
- Commit after each task or logical group; stop at each checkpoint to validate the story independently
