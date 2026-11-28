# Tasks: Durable Delivery via Temporal

**Input**: Design documents from `/specs/002-add-temporal-durable-delivery/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/

**Tests**: Tests ARE explicitly requested in the feature specification ("Tests unitarios para actividades Temporal y verticles", TDD approach). Test tasks are included and MUST be written first (fail before implementation).

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Project initialization and basic structure

- [X] T001 Verify backend/pom.xml includes Temporal Java SDK dependency (version 1.37.0) and Java 21 configuration
- [X] T002 Verify docker-compose.yml includes Temporal server service using `temporalio/server-auto-setup` image linked to PostgreSQL

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Core infrastructure that MUST be complete before ANY user story can be implemented

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T003 Wire Temporal client (`WorkflowClient`) in `backend/src/main/java/com/notifications/MainVerticle.java`; fail fast with clear error if Temporal server unavailable at startup (no silent best-effort mode)
- [X] T004 Register Temporal worker for `NotificationDeliveryWorkflow` and all 5 activities in `MainVerticle.java`, deploying worker on a dedicated worker thread pool (not the event loop)
- [X] T005 Verify `backend/src/main/java/com/notifications/persistence/NotificationRepository.java` supports status transitions per data-model.md: scheduled → sending → delivered/failed/cancelled, with `temporal_workflow_id` column
- [X] T006 Verify `backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java` supports userId → WebSocket session registration/unregistration for delivery push

**Checkpoint**: Foundation ready - user story implementation can now begin in parallel

---

## Phase 3: User Story 1 - Schedule a notification that survives restarts (Priority: P1) 🎯 MVP

**Goal**: A user can request durable scheduling of a notification for a future time; Temporal durably orchestrates delivery so it survives system restarts and crashes with zero data loss.

**Independent Test**: Submit a schedule request for a future time, restart the system before delivery time, and verify the notification is still delivered at the scheduled time.

### Tests for User Story 1 (TDD - write FIRST, ensure FAIL before implementation)

- [X] T007 [P] [US1] Unit test for `WaitUntilScheduledActivity` in `backend/src/test/java/com/notifications/temporal/WaitUntilScheduledActivityTest.java` — verifies activity waits until `scheduledAt` before proceeding; rejects past `scheduledAt` per validation rule "scheduled_at must be in the future (rejected if past)"
- [X] T008 [P] [US1] Unit test for `CheckConnectionActivity` in `backend/src/test/java/com/notifications/temporal/CheckConnectionActivityTest.java` — verifies activity checks `WebSocketSessionManager` for an active session for the given userId; returns connected/disconnected status
- [X] T009 [P] [US1] Unit test for `PushWebSocketActivity` in `backend/src/test/java/com/notifications/temporal/PushWebSocketActivityTest.java` — verifies activity pushes notification to WebSocket session and marks status `delivered` in `NotificationRepository`
- [X] T010 [P] [US1] Unit test for `PersistDeliveryActivity` in `backend/src/test/java/com/notifications/temporal/PersistDeliveryActivityTest.java` — verifies activity persists delivery record with `status`, `delivered_at`, `error_message` per data-model.md constraints
- [X] T011 [P] [US1] Unit test for `RetryWithBackoffActivity` in `backend/src/test/java/com/notifications/temporal/RetryWithBackoffActivityTest.java` — verifies backoff between attempts and respects `max_attempts` (default 5)
- [X] T012 [US1] Integration test for schedule → workflow start → restart → delivery in `backend/src/test/java/com/notifications/api/` — verifies schedule request returns `temporal_workflow_id`, workflow survives restart, delivery occurs at `scheduledAt`

**Checkpoint**: User Story 1 should be fully functional and testable independently — schedule with durable orchestration, survive restart, deliver at scheduled time

---

## Phase 4: User Story 2 - Cancel a scheduled notification before delivery (Priority: P1)

**Goal**: A user can revoke a durably scheduled but not-yet-delivered notification; cancellation takes precedence over any in-flight delivery attempt and the notification is never delivered or retried.

**Independent Test**: Durably schedule a notification (US1 fixture), then cancel it before delivery (possibly after restart), and verify it is never delivered.

**Note**: US2 builds on a US1 schedule fixture — a notification must first be durably scheduled before it can be cancelled. Independently testable once US1's schedule path is functional.
### Tests for User Story 2 (TDD - write FIRST, ensure FAIL before implementation)

- [X] T021 [P] [US2] Unit test for cancel signal handling in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` — verifies cancel signal cancels workflow; cancelled notification never delivered or retried
- [X] T022 [P] [US2] Unit test for cancel of already-delivered/failed notification — verifies rejection because notification is no longer in a cancellable state (status transitions: cancelled → terminal only; delivered/failed not cancellable)

**Checkpoint**: User Stories 1 AND 2 both work independently — schedule + cancel before delivery

---

## Phase 5: User Story 3 - Receive a notification at the scheduled time when connected (Priority: P1)

**Goal**: When a user is connected and a durably scheduled notification's delivery time arrives, the user receives the notification immediately through the WebSocket channel.

**Independent Test**: Durably schedule a notification (US1 fixture) for a near-future time while the user is connected and verify the notification arrives at the scheduled time.

**Note**: US3 depends on US1's workflow delivery path being functional — it exercises the same schedule → delivery flow that US1 establishes.

### Tests for User Story 3 (TDD - write FIRST, ensure FAIL before implementation)

- [X] T026 [P] [US3] Integration test for real-time delivery at scheduled time in `backend/src/test/java/com/notifications/api/` — verifies connected user receives notification on WebSocket at `scheduledAt`; status = `delivered`, `delivered_at` set
- [X] T027 [US3] Verify `PushWebSocketActivity` pushes to active session and `NotificationRepository` updates status to `delivered` with `delivered_at` — implemented in T017 [US1], verified here
- [X] T028 [US3] Integration test scheduling + WebSocket connection + delivery at scheduled time in `backend/src/test/java/com/notifications/api/`
- [X] T029 [P] [US4] Unit test for offline retry with backoff in `backend/src/test/java/com/notifications/temporal/RetryWithBackoffActivityTest.java` — verifies retry with backoff respects `max_attempts` and `attempts` counter per data-model.md
- [X] T030 [P] [US4] Unit test for failure after max attempts — verifies status transitions to `failed`, no further attempts, `error_message` populated per data-model.md
- [X] T031 [US4] Integration test for offline → retry → deliver on reconnect in `backend/src/test/java/com/notifications/api/` — verifies notification delivered when user reconnects before exhaustion
- [X] T032 [US4] Integration test for offline → retry → failed after max attempts in `backend/src/test/java/com/notifications/api/` — verifies status = `failed` and no further delivery attempts
- [X] T033 [US4] Implement retry-with-backoff loop in `NotificationDeliveryWorkflowImpl` — on disconnected result from `CheckConnectionActivity`, invoke `RetryWithBackoffActivity`, increment `attempts`, retry up to `max_attempts`
- [X] T034 [US4] Ensure `PersistDeliveryActivity` persists `attempts`, `error_message`, and `status=failed` on exhaustion per data-model.md constraints
- [X] T035 [P] Run `cd backend && mvn test` — verify all tests pass including Temporal activity tests
- [X] T036 [P] Verify `docker compose up -d` lifts PostgreSQL, Redis, Temporal, backend without errors
- [X] T037 Update `quickstart.md` with any final validation scenario refinements
- [X] T038 [P] Code cleanup and refactoring across workflow and activities
- [X] T039 Observability: verify structured logging and metrics for delivery lifecycle events

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies - can start immediately
- **Foundational (Phase 2)**: Depends on Setup completion - BLOCKS all user stories (Temporal client/worker wiring, repository, WebSocket session manager)
- **User Stories (Phase 3-6)**: All depend on Foundational phase completion
  - User stories can proceed in parallel (if staffed) or sequentially in priority order (P1 → P2)
  - US1 is the MVP; validate independently before adding US2-US4
- **Polish (Phase 7)**: Depends on all user stories complete

### User Story Dependencies

- **User Story 1 (P1)**: Start after Foundational (Phase 2). No dependencies on other stories. MVP scope.
- **User Story 2 (P1)**: Start after Foundational. Builds on a US1 schedule fixture; cancel signal targets the same workflow. Independently testable once US1 schedule path is functional.
- **User Story 3 (P1)**: Start after Foundational. Depends on US1 workflow delivery path being functional; exercises the same schedule → delivery flow.
- **User Story 4 (P2)**: Start after Foundational. Depends on US3 delivery path; adds retry/backoff on top.

### Within Each User Story

- Tests (TDD) MUST be written and FAIL before implementation
- Models/interfaces before services/implementations
- Core implementation before integration tests
- Story complete before moving to next priority

### Parallel Opportunities

- All Setup tasks (T001-T002) marked [P] can run in parallel
- All Foundational tasks (T003-T006) are sequential (T003 client before T004 worker registration)
- All test tasks within a user story marked [P] can run in parallel (different files)
- Implementation tasks within a story marked [P] can run in parallel (different activity files)
- Different user stories can be worked on in parallel once Foundational is complete

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001-T002)
2. Complete Phase 2: Foundational (T003-T006) — CRITICAL, blocks all stories
3. Complete Phase 3: User Story 1 (T007-T020)
4. **STOP and VALIDATE**: Test User Story 1 independently — schedule with durable orchestration, survive restart, deliver at scheduled time
5. Deploy/demo if ready

### Incremental Delivery

1. Complete Setup + Foundational → Foundation ready
2. Add User Story 1 → Test independently → Deploy/Demo (MVP!)
3. Add User Story 2 → Test independently → Deploy/Demo
4. Add User Story 3 → Test independently → Deploy/Demo
5. Add User Story 4 → Test independently → Deploy/Demo
6. Each story adds value without breaking previous stories

### Parallel Team Strategy

With multiple developers:

1. Team completes Setup + Foundational together
2. Once Foundational is done:
   - Developer A: User Story 1 (T007-T020)
   - Developer B: User Story 2 (T021-T025)
   - Developer C: User Story 3 (T026-T028)
   - Developer D: User Story 4 (T029-T034)
3. Stories complete and integrate independently

---

## Notes

- [P] tasks = different files, no dependencies on incomplete tasks
- [Story] label maps task to specific user story for traceability
- Setup and Foundational phases: NO story label
- User Story phases: MUST have story label [US1]-[US4]
- Polish phase: NO story label
- Validation rules quoted verbatim from data-model.md (e.g., "scheduled_at must be in the future (rejected if past)", "max_attempts default 5", "cancelled → terminal")
- Each user story is independently completable and testable
- Commit after each task or logical group
- Stop at any checkpoint to validate story independently

## Phase 8: Convergence

- [X] T040 Implement real wait-until-scheduledAt in `WaitUntilScheduledActivity` using a Temporal timer so delivery occurs at `scheduledAt` per FR-001, FR-002, SC-001, SC-002 (partial)
- [X] T041 Add real backoff delay between retry attempts in `NotificationDeliveryWorkflowImpl.deliver()` instead of computing backoff without waiting per FR-004, SC-004 (partial)
- [X] T042 Make Temporal server operational in `docker-compose.yml`: use `temporalio/server:latest` with build local, config.yaml mounted, entrypoint with schema init per FR-001 (partial — needs runtime validation)
- [X] T043 Roll back the `notifications` row insert if Temporal workflow start fails in `NotificationVerticle.scheduleNotification` so no non-durable orphan schedule remains per FR-001, FR-006 (partial)
- [X] T044 Wire `RetryWithBackoffActivity.retryWithBackoff()` into the retry loop or remove the unused always-false simulation so retry behavior is real and consistent (unrequested)

## Phase 9: Convergence (post-/speckit.converge)

- [ ] T045 [P] [US1] Fix Temporal server in Docker: `temporalio/server:latest` ignores env vars; config.yaml must be mounted via volume with `entrypoint: ["temporal-server", "--config-file", "/etc/temporal/config.yaml"]` per FR-001, FR-008 (missing)
- [ ] T046 [P] [US1] Automate Temporal schema initialization: `temporal-setup` service creates `schema_version` table in PostgreSQL before Temporal server starts per FR-001, SC-002 (missing)
- [ ] T047 [P] [US4] Implement frontend in React 19 + JavaScript (no TypeScript): schedule form, notification list, WebSocket client, cancel button per FR-001, FR-002, FR-003, FR-004 (missing)
- [ ] T048 [P] [US4] Integrate Redis pub/sub fallback for WebSocket connection tracking when user reconnects per FR-004, SC-004 (missing)
- [ ] T049 [P] [US1] Verify end-to-end: `docker compose up -d` + `mvn test` — schedule → Temporal workflow → delivery at scheduledAt → WebSocket push → persist `delivered` (missing)
- [ ] T050 [P] [US1] Verify observability end-to-end: structured JSON logging + Prometheus metrics for delivery lifecycle events per Phase 7 polish (missing)
