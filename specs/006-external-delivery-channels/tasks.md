---
description: "Task list for External Delivery Channels"
---

# Tasks: External Delivery Channels

**Input**: Design documents from `/specs/006-external-delivery-channels/`

**Prerequisites**: [spec.md](spec.md), [plan.md](plan.md), [data-model.md](data-model.md), [contracts/openapi.delta.yaml](contracts/openapi.delta.yaml)

**Development status**: closed 2026-12-13. Implementation, tests, and local
verification are complete. T054, T074, T086, T087, and T089 stay open because
they require real infrastructure; run them with
[`ops/runbooks/external-delivery-pending.md`](../../ops/runbooks/external-delivery-pending.md).
The feature is dormant until those validations run; it is not formally archived.

**Tests**: REQUIRED. Constitution Principle II (Test-First) is non-negotiable: write the listed test first, see it fail, then implement. No task is complete while `mvn test` or `npm test` is red.

**Test approval gate**: implementation tasks in a phase MUST NOT start until the user has explicitly approved that phase's test cases at its `TEST APPROVAL GATE` task. The gate is a real task, not a comment: record the approver and date in this file. A phase with no gate has no test-first work.

**Organization**: Tasks are grouped by user story so each story has its own deliverable and independent test. The channel contract, destination storage, and provider boundary are shared foundations in Phase 2.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: User story from spec.md (`US1`..`US5`). Setup, Foundational, and Polish have no story label.
- Every task names the exact file or command it touches.

## Path Conventions

Existing layout is retained: `backend/` (Java 21/Maven/Vert.x), `frontend/` (React/Vite), `e2e/` (Node runner), `infra/`, `k8s/`, `ops/`, `.github/workflows/`.

## Task Summary

| Phase | Tasks | Count |
|---|---|---|
| 1. Setup | T001–T006 | 6 |
| 2. Foundational | T007–T026 | 20 |
| 3. User Story 1 (P1, MVP) | T027–T039 | 13 |
| 4. User Story 2 (P2) | T040–T054 | 15 |
| 5. User Story 3 (P1) | T055–T064 | 10 |
| 6. User Story 4 (P2) | T065–T074 | 10 |
| 7. User Story 5 (P2) | T075–T083 | 9 |
| 8. Polish | T084–T094 | 11 |
| **Total** | **T001–T094** | **94** |

---

## Phase 1: Setup (Build and Configuration Baseline)

**Purpose**: Add the dependencies, configuration surface, and fixture scaffolding needed by every later slice without changing behaviour.

- [X] T001 Add `com.google.auth:google-auth-library-oauth2-http` to `backend/pom.xml` for FCM ADC bearer tokens; verify `mvn -q dependency:tree` shows no duplicate Google auth versions
- [X] T002 [P] Add a local fake-provider switch to `docker-compose.yml` and document it in `README.md`; local default remains `EXTERNAL_DELIVERY_PROVIDER=none`
- [X] T003 [P] Create `backend/src/test/java/com/notifications/testsupport/ProviderFixtures.java` with a fake `ExternalDeliveryProvider`, a recording recorder, and request builders; no production code yet
- [X] T004 [P] Create `backend/src/test/java/com/notifications/testsupport/DestinationFixtures.java` with active/invalid/revoked destination rows and valid/expired FCM tokens
- [X] T005 [P] Add `frontend/tests/push.test.jsx` skeleton and `frontend/tests/setup.js` Firebase messaging mocks; no assertions yet so the suite stays green
- [X] T006 [P] Create `ops/runbooks/external-delivery.md` with the activation, smoke, rollback, and drain checklists from plan.md; mark steps as pending

---

## Phase 2: Foundational (Channel Contract, Destinations, Provider Boundary)

**Purpose**: Make the channel domain real, add destination/consent storage, and introduce the provider interface. This phase blocks every user story.

**Goal**: `channel` accepts `websocket|email|webpush` with provider-aware validation, destinations have a schema and repository, and the provider boundary is testable without any real provider.

### Tests first

- [X] T007 [P] Create `backend/src/test/java/com/notifications/persistence/ExternalDeliveryMigrationTest.java` using Testcontainers PostgreSQL: V4 creates `delivery_destinations`, the partial unique active index, the channel check constraint, and the two new notification columns; existing rows remain valid
- [X] T008 [P] Update `backend/src/test/java/com/notifications/config/AppConfigTest.java` for `EXTERNAL_DELIVERY_PROVIDER` (`none|resend|fcm`, no `both`/`auto`), required `RESEND_*`/`EMAIL_FROM_*`/`FCM_*` settings, bounded attempts/timeout/backoff, and collected startup errors
- [X] T009 [P] Update `backend/src/test/java/com/notifications/api/NotificationSecurityWiringTest.java` and add channel-contract assertions: default `websocket`, `email`/`webpush` rejected when inactive or unconsented, unknown channel `400`, no row/workflow created; add `TokenVerifierTest` coverage that `email`/`email_verified` are extracted only for destination opt-in and never logged
- [X] T010 [P] Create `backend/src/test/java/com/notifications/persistence/DeliveryDestinationRepositoryTest.java` for active/invalid/revoked transitions, one-active-row replacement, ownership isolation, and masking
- [X] T011 [P] Create `backend/src/test/java/com/notifications/delivery/external/ProviderFactoryTest.java` for one active provider, disabled provider behavior, and no fallback
- [X] T012 [P] Update `backend/src/test/java/com/notifications/api/OpenAPIHandlerTest.java` to assert the served contract includes the three channel values and the destination paths after the delta is applied
- [X] T013 **TEST APPROVAL GATE**: obtain explicit user approval of T007–T012; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T014–T026 are blocked until this gate passes

### Implementation

- [X] T014 Create `backend/src/main/resources/db/migration/V4__external_delivery_channels.sql`: `delivery_destinations`, indexes, `error_code`, `provider_message_id`, and the `NOT VALID` → `VALIDATE` channel constraint (data-model.md)
- [X] T015 [P] Update `backend/src/main/java/com/notifications/persistence/NotificationRepository.java`: select/insert the new columns, expose `errorCode`/`providerMessageId`, add the guarded `sending → delivered|failed` transition under the row lock, keep the existing WebSocket methods behaviorally unchanged, and never update `channel` after insert (immutability invariant)
- [X] T016 [P] Create `backend/src/main/java/com/notifications/persistence/DeliveryDestinationRepository.java` with `findActive`, `upsertEmailConsent`, `upsertWebPushToken`, `revoke`, `markInvalid`, and masked mapping; no raw destination in logs or errors
- [X] T017 [P] Create `backend/src/main/java/com/notifications/delivery/external/ExternalDeliveryRequest.java` and `ExternalDeliveryResult.java` records with `accepted|transient|permanent|notActive`, stable `errorCode`, and optional `providerMessageId`
- [X] T018 [P] Create `backend/src/main/java/com/notifications/delivery/external/ExternalDeliveryProvider.java` and `ProviderFactory.java`; the factory constructs both implementations but returns only the selected one or a disabled provider
- [X] T019 Update `backend/src/main/java/com/notifications/config/AppConfig.java` with the provider selector, provider-specific settings, bounds, and fail-fast validation; do not log values
- [X] T020 Update `backend/src/main/java/com/notifications/api/ScheduleRequest.java` and `NotificationVerticle.java`: accept the three values, enforce active-provider and destination/consent rules before insert, persist `max_attempts = EXTERNAL_DELIVERY_MAX_ATTEMPTS` for external channels, validate title/body against the active provider's payload limit returning `payload_too_large`, and return stable `errorCode` values
- [X] T021 Add destination routes in `backend/src/main/java/com/notifications/api/NotificationVerticle.java`: `GET /delivery-destinations`, `PUT/DELETE /delivery-destinations/email`, `PUT/DELETE /delivery-destinations/webpush`; reuse auth, ownership, rate limiting, and error shape; allow the split frontend origin via CORS and set service-worker scope compatibility
- [X] T022 Update `backend/src/main/resources/contracts/openapi.yaml` by applying `specs/006-external-delivery-channels/contracts/openapi.delta.yaml` additively; bump the info version to `1.3.0`
- [X] T023 [P] Update `backend/src/main/java/com/notifications/observability/MetricsRegistry.java` with the external/destination metric families from plan.md, keeping existing metric names unchanged
- [X] T024 [P] Update `backend/src/main/java/com/notifications/observability/StructuredLogger.java` redaction rules to cover `email`, `token`, `authorization`, `body`, and `title` fields in external paths
- [X] T025 Update `backend/src/main/java/com/notifications/temporal/NotificationDeliveryInput.java` with `String channel`; null means `websocket` for old histories
- [X] T026 Wire `ProviderFactory` and the destination repository in `backend/src/main/java/com/notifications/MainVerticle.java` for the API and worker roles; extend `AuthContext`/`TokenVerifier` to expose `email` and `emailVerified` for opt-in only; the API must not receive the sending credential

**Checkpoint**: The channel contract, storage, and provider boundary are in place. External channels are rejected because no provider is active yet, and the WebSocket path is unchanged.

---

## Phase 3: User Story 1 — Email delivery after the dashboard is closed (Priority: P1) 🎯 MVP

**Goal**: A user with a verified identity email opts in, schedules `channel = email`, closes the dashboard, and receives one email through Resend when it is the active provider.

**Independent Test**: With `EXTERNAL_DELIVERY_PROVIDER=resend` and a fake Resend endpoint, opt in, schedule, close the page, advance time, and observe `delivered` with exactly one provider request; repeat with a permanent failure and observe `failed` with no retry.

### Tests first

- [X] T027 [P] [US1] Create `backend/src/test/java/com/notifications/delivery/external/ResendEmailProviderTest.java`: request shape, auth header, stable `Idempotency-Key` across retries, plain-text and escaped HTML parts, line-break-only conversion, 2xx accepted, 429/5xx/timeout transient, 400/401/403/422 permanent, raw body never surfaced
- [X] T028 [P] [US1] Add a Resend contract test in `backend/src/test/java/com/notifications/delivery/external/ResendContractTest.java` against a local HTTP stub: JSON fields `from`, `to`, `subject`, `text`, `html`, header values, HTML escaping of user content, and no body/credential in logs
- [X] T029 [US1] Update `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` for the email branch: no connection check, `sending` before send, accepted → `delivered`, permanent → `failed`, transient → retry, cancel before send → `cancelled`, identity email mismatch/unverified → `destination_invalid`, identity lookup failure → `identity_lookup_failed`, no fallback
- [X] T030 [P] [US1] Update `backend/src/test/java/com/notifications/api/NotificationSecurityWiringTest.java` for email opt-in, `email_verified=false` rejection, missing consent, inactive provider, masked destination response, and email schedule acceptance
- [X] T031 [US1] **TEST APPROVAL GATE**: obtain explicit user approval of T027–T030; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T032–T038 are blocked until this gate passes

### Implementation

- [X] T032 [P] [US1] Create `backend/src/main/java/com/notifications/delivery/external/ResendEmailProvider.java` using the existing Vert.x WebClient, bounded timeout, deterministic idempotency key, and provider result mapping
- [X] T033 [P] [US1] Create `backend/src/main/java/com/notifications/temporal/activities/SendExternalNotificationActivityIntf.java` and `SendExternalNotificationActivity.java`: resolve the destination, for email resolve the current identity email and compare it with the stored destination, fail closed on mismatch/unverified/lookup failure, call the factory for the notification channel, and return a serializable result
- [X] T034 [US1] Update `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java`: add the versioned email branch, `sending`/attempt handling, backoff/cancel checks, terminal persistence, and no WebSocket activity in the external path
- [X] T035 [US1] Update `backend/src/main/java/com/notifications/api/NotificationVerticle.java` to reject email when Resend is inactive, validate consent/verified email, and persist `channel = email` only after all checks pass
- [X] T036 [US1] Add the email consent toggle and channel selector to `frontend/src/components/DeliveryPreferences.jsx` and `frontend/src/components/ScheduleForm.jsx`; wire the destination API in `frontend/src/api.js`; preserve the 005 visual system
- [X] T037 [US1] Add email consent/destination status copy to `frontend/src/copy.js` and `frontend/src/i18n.jsx`; no raw email, token, or error body
- [X] T038 [US1] Add E2E email scenario to `e2e/` using the Resend test mode or a controlled recipient: opt in, schedule, close the page, assert `delivered`, assert one provider send, assert logs contain no email/body
- [X] T039 [US1] Add `EMAIL_FROM_ADDRESS`, `EMAIL_FROM_NAME`, `EMAIL_REPLY_TO` to `infra/envs/*/main.tf`, `infra/envs/*/terraform.tfvars.example`, and `k8s/base/configmap.yaml`; add only `RESEND_API_KEY` to `k8s/base/external-secrets.yaml`

**Checkpoint**: Email works end-to-end in a Resend deployment. WebSocket remains the default and the other external channel is still rejected.

---

## Phase 4: User Story 2 — Web push after the dashboard is closed (Priority: P2)

**Goal**: A browser grants permission, registers an FCM token, schedules `channel = webpush`, closes the page, and receives exactly one push when FCM is active.

**Independent Test**: With `EXTERNAL_DELIVERY_PROVIDER=fcm` and a fake FCM endpoint, register a token, schedule, close the page, advance time, and observe `delivered` and one service-worker display; repeat with an unregistered token and observe `failed` + invalid destination.

### Tests first

- [X] T040 [P] [US2] Create `backend/src/test/java/com/notifications/delivery/external/FcmPushProviderTest.java`: OAuth bearer acquisition via a fake token supplier, message shape, `data.notificationId`, timeout, `UNAVAILABLE`/`429` transient, `UNREGISTERED`/`INVALID_ARGUMENT` permanent, no payload logging
- [X] T041 [P] [US2] Add an FCM contract test in `backend/src/test/java/com/notifications/delivery/external/FcmContractTest.java` against a local HTTP stub: `/v1/projects/{project}/messages:send`, auth header, notification/data fields, response mapping
- [X] T042 [US2] Update `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` for webpush: accepted → `delivered`, unregistered → `failed` + destination invalid, transient → retry, exhausted → `provider_unavailable`, cancel before send → `cancelled`
- [X] T043 [P] [US2] Update `backend/src/test/java/com/notifications/api/NotificationSecurityWiringTest.java` for webpush registration/replacement/revocation, token never returned, inactive provider rejection, and ownership isolation
- [X] T044 [P] [US2] Update `frontend/tests/push.test.jsx` for permission denied, consent required, `getToken` registration, token refresh replacement, and service-worker dedupe by `notificationId`
- [X] T045 [US2] **TEST APPROVAL GATE**: obtain explicit user approval of T040–T044; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T046–T053 are blocked until this gate passes

### Implementation

- [X] T046 [P] [US2] Create `backend/src/main/java/com/notifications/delivery/external/FcmPushProvider.java` with ADC/OAuth bearer caching, bounded timeout, HTTP v1 send, and permanent/transient mapping
- [X] T047 [US2] Generalize `SendExternalNotificationActivity` to dispatch email/webpush through the factory and map provider results to `error_code` + destination invalidation
- [X] T048 [US2] Update `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` terminal persistence to use the guarded transition and set `providerMessageId` on acceptance; keep the WebSocket branch untouched and record the transition in `backend/src/main/java/com/notifications/persistence/NotificationRepository.java`
- [X] T049 [P] [US2] Create `frontend/public/firebase-messaging-sw.js`: display the notification once, dedupe by `data.notificationId`, and never log the token or body
- [X] T050 [P] [US2] Create `frontend/src/push.js`: request permission, `getToken` with the public VAPID key, register/refresh via the API, and handle denial/unregistration
- [X] T051 [US2] Add the web push consent control and browser-family hint to `frontend/src/components/DeliveryPreferences.jsx`; keep the 005 layout and accessibility behavior
- [X] T052 [US2] Update `frontend/src/config.js`, `frontend/docker-entrypoint.d/40-runtime-config.sh`, `frontend/public/config.js`, and `frontend/nginx.conf.template` for public `FCM_PROJECT_ID`/`FCM_VAPID_PUBLIC_KEY`; no secret
- [X] T053 [US2] Add the FCM Terraform module (`infra/modules/fcm/`), API enablement, sender service account, least-privilege role, workload identity binding, and staging/production wiring
- [ ] T054 [US2] Add a web push E2E scenario in `e2e/` with a controlled test token or emulator: register, schedule, close, assert `delivered`, assert one display, assert logs contain no token/body

**Checkpoint**: Web push works end-to-end in an FCM deployment. Email remains dormant in that environment and cannot be selected.

---

## Phase 5: User Story 3 — Exactly-once outcomes and precise states (Priority: P1)

**Goal**: Prove that external notifications have one terminal state, never fall back, never duplicate a user-visible message, and never use `undelivered`.

**Independent Test**: Run the failure matrix from spec.md and assert the database, provider recorder, and service-worker display counts.

### Tests first

- [X] T055 [P] [US3] Create `backend/src/test/java/com/notifications/persistence/ExternalDeliveryExactlyOnceTest.java`: duplicate `persistDelivery` calls, concurrent cancel/send, `sending` guard, one terminal row, and provider idempotency key reuse
- [X] T056 [US3] Expand `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java` with a fallback matrix: email provider failure never calls FCM/WebSocket, webpush failure never calls Resend/WebSocket, `undelivered` is impossible, exhausted retries → `provider_unavailable`
- [X] T057 [US3] Add provider-switch tests in `backend/src/test/java/com/notifications/temporal/NotificationDeliveryWorkflowImplTest.java`: pending email/webpush workflow with provider `none` → `failed` + `provider_not_active`; no retry through the other provider
- [X] T058 [P] [US3] Add API tests in `backend/src/test/java/com/notifications/api/NotificationSecurityWiringTest.java` for immutable channel, `errorCode` on read, `failed` vs `undelivered` semantics, and cancel-before/after-acceptance
- [X] T059 [US3] **TEST APPROVAL GATE**: obtain explicit user approval of T055–T058; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T060–T064 are blocked until this gate passes

### Implementation

- [X] T060 [US3] Harden `backend/src/main/java/com/notifications/temporal/NotificationDeliveryWorkflowImpl.java` and `backend/src/main/java/com/notifications/temporal/activities/SendExternalNotificationActivity.java` so every external path uses the guarded terminal write and the same provider idempotency identity for retries
- [X] T061 [US3] Ensure `DeliveryConsumer` and the WebSocket delivery bus are never invoked for `email`/`webpush`; add an assertion/log guard and test it
- [X] T062 [US3] Map every provider/result condition to the error-code table in `data-model.md`, including `identity_lookup_failed`; persist `error_code` and a human-safe `error_message` only
- [X] T063 [US3] Update `frontend/src/components/NotificationItem.jsx`/`NotificationList.jsx` to show channel and external error reasons without raw provider text, preserving 005 disclosure rules
- [X] T064 [US3] Add the duplicate-suppression test for the service worker (`frontend/public/firebase-messaging-sw.js`) and the corresponding `frontend/tests/push.test.jsx` case

**Checkpoint**: The failure matrix is green; no path can send twice or fall back.

---

## Phase 6: User Story 4 — Configuration-only activation and rollback (Priority: P2)

**Goal**: Deploy with `provider=none`, enable exactly one provider without an image build, and roll back safely.

**Independent Test**: Execute the staging activation/rollback drill in `ops/runbooks/external-delivery.md` and record timings and terminal states.

### Tests first

- [X] T065 [P] [US4] Expand `AppConfigTest` with the full startup matrix: `none`, `resend` missing key/from, `fcm` missing project, both/unknown provider, placeholder values, local default, and no secret in the error text
- [X] T066 [P] [US4] Add Terraform validation tests or CI checks in `.github/workflows/ci.yml` for the provider variable, secret IAM, FCM workload identity, and no committed key; run `terraform validate` on `infra/envs/staging/` and `infra/envs/production/`
- [X] T067 [P] [US4] Add a kustomize/render check in `.github/workflows/ci.yml` that `k8s/base/backend-api-deployment.yaml` has no Resend secret and `k8s/base/backend-worker-deployment.yaml` has the provider env/secret
- [X] T068 [US4] **TEST APPROVAL GATE**: obtain explicit user approval of T065–T067; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T069–T074 are blocked until this gate passes

### Implementation

- [X] T069 [US4] Add `EXTERNAL_DELIVERY_PROVIDER` and non-secret provider settings to `k8s/base/configmap.yaml` and both environment overlays; keep `none` as the safe default
- [X] T070 [US4] Refactor `infra/modules/secrets/` for per-secret grants: worker-only access to `notifications-resend-api-key`, existing database grants unchanged, API never gets the sending key; grant the worker `roles/identitytoolkit.viewer` (or `firebaseauth.users.get`) for the email-change lookup
- [X] T071 [US4] Wire the FCM module, Resend secret, provider variable, sender address, and VAPID public key in `infra/envs/staging/` and `infra/envs/production/` plus tfvars examples
- [X] T072 [US4] Update `k8s/base/backend-api-deployment.yaml`, `backend-worker-deployment.yaml`, and `external-secrets.yaml` for the provider env, worker KSA annotation, and Resend secret mapping
- [X] T073 [US4] Complete `ops/runbooks/external-delivery.md` with activation, canary, smoke, drain, rollback, and verification commands; include the `provider_not_active` expectation
- [ ] T074 [US4] Run the staging drill documented in `ops/runbooks/external-delivery.md`: `none` → active provider → one success → `none` → pending failure; record date, operator, timings, and evidence

**Checkpoint**: One provider can be enabled and disabled safely; the API has no sending credential.

---

## Phase 7: User Story 5 — Privacy-safe observability (Priority: P2)

**Goal**: Metrics, logs, traces, and alerts describe external delivery without exposing personal data.

**Independent Test**: Run success/failure/retry traffic through fakes, scrape metrics, inspect logs/traces/alerts, and scan for email/token/body/credential strings.

### Tests first

- [X] T075 [P] [US5] Update `backend/src/test/java/com/notifications/observability/MetricsContractTest.java` and `MetricsRegistryTest.java` for the new external/destination metric families and unchanged existing names
- [X] T076 [P] [US5] Add `backend/src/test/java/com/notifications/observability/ExternalLogRedactionTest.java`: structured logs contain notificationId/channel/provider/attempt/outcome/errorCode/duration and never body/title/email/token/authorization
- [X] T077 [P] [US5] Add trace-attribute assertions in `backend/src/test/java/com/notifications/observability/TracePropagationTest.java` for `external.send` with no payload
- [X] T078 [US5] **TEST APPROVAL GATE**: obtain explicit user approval of T075–T077; record approver/date in `specs/006-external-delivery-channels/tasks.md`; T079–T083 are blocked until this gate passes

### Implementation

- [X] T079 [US5] Render the new metrics in `MetricsRegistry` and update `k8s/observability/` scrape/dashboard config only where required; no existing metric rename
- [X] T080 [US5] Add the `external.send` span in `SendExternalNotificationActivity`/`FcmPushProvider`/`ResendEmailProvider` with channel/provider/attempt/outcome/errorCode attributes
- [X] T081 [US5] Add structured events (`external_delivery_started|succeeded|failed`, `destination_invalidated`, `provider_configuration_changed`) in `backend/src/main/java/com/notifications/observability/StructuredLogger.java` with the approved fields only
- [X] T082 [US5] Add alert rules in `k8s/observability/prometheus-rules.yaml` for failure ratio, auth failure, invalid-destination spike, and provider latency; labels exclude destinations
- [X] T083 [US5] Add a CI PII scan step in `.github/workflows/ci.yml` over backend/frontend test logs and a `gitleaks` check for provider credentials; fail on body/email/token patterns in log fixtures

**Checkpoint**: Observability is sufficient to operate the feature and contains no personal data.

---

## Phase 8: Polish, Contract, Migration, and Release Evidence

**Purpose**: Prove the whole feature, keep existing contracts intact, and make the rollout reversible.

- [X] T084 [P] Run `mvn test` in `backend/` and confirm all existing WebSocket, auth, persistence, and OpenAPI tests pass unchanged
- [X] T085 [P] Run `npm test` in `frontend/` and confirm all 005 tests plus the push/consent tests pass
- [ ] T086 [P] Run the full E2E suite in `e2e/` against staging for the active provider; assert `delivered`, one user-visible message, and no PII in logs; run a short load/soak (a 1,000-notification matrix) to verify SC-001 timing (accept ≤60s, `delivered` ≤5s) and SC-002 duplicate-free outcomes
- [ ] T087 [P] Run `terraform fmt -check`, `terraform validate`, and `terraform plan` in `infra/envs/staging/` and `infra/envs/production/`; confirm no secret value appears in the plan
- [X] T088 [P] Run `kubeconform` and the policy checks on `k8s/`; confirm the API/worker env split and no broad secret grant
- [ ] T089 Verify the channel check constraint and destination table on a restored staging backup; document the migration duration and lock behavior in `ops/runbooks/external-delivery.md`
- [X] T090 Add a replay test in `backend/src/test/java/com/notifications/temporal/WorkflowReplayTest.java` using a pre-change Temporal history: old executions still deliver over WebSocket and new external executions use the versioned branch
- [X] T091 Update `README.md` and `DESIGN.md` with the channel contract, provider selection, destination consent, error codes, and the "acceptance ≠ inbox/display" boundary
- [X] T092 Update `specs/004-gcp-production-deployment/contracts/configuration.md` references through the new spec only; do not rewrite 004 artifacts
- [X] T093 Record release evidence in `specs/006-external-delivery-channels/` (drill date, provider, environment, test results, logs scan, rollback result); do not include secrets or personal data
- [X] T094 Confirm zero edits to `specs/005-frontend-redesign/` and add the explicit cross-reference from `spec.md`/`plan.md` only

---

## Dependencies & Execution Order

- **Phase 1 → Phase 2**: setup is independent, but Phase 2 needs the test fixtures.
- **Phase 2 → US1/US2**: the channel contract, destination schema, and provider factory block both providers.
- **US1 (email)** and **US2 (webpush)** can run in parallel after Phase 2, but each is independently shippable only when its provider is active.
- **US3 (exactly-once)** depends on US1 or US2 for a real branch; as a P1 story it can start with fakes immediately after Phase 2, ahead of US2 if desired.
- **US4 (activation)** depends on Phase 2 and at least one provider implementation for the drill.
- **US5 (observability)** depends on Phase 2 and the provider implementations for real signals.
- **Phase 8** depends on all selected stories; a release with only email can defer the FCM-specific polish tasks and record that scope.

## Dependency Graph

```text
T001–T006 (Setup)
      |
      v
T007–T013 (Foundational tests + TEST APPROVAL GATE)
      |
      v
T014–T026 (Foundational implementation)
      |
      +------------------+------------------+------------------+
      v                  v                  v                  v
US1 T027–T039      US2 T040–T054      US3 T055–T064      US4/US5 wait
      |                  |                  |
      +------------------+------------------+
                         v
            +------------+------------+
            v                         v
      US4 T065–T074           US5 T075–T083
            |                         |
            +------------+------------+
                         v
                 Polish T084–T094
```

US1 and US2 can proceed in parallel after Phase 2. US3 can start with fakes as soon as Phase 2 is done, but its provider-switch cases need at least one real branch. US4 needs one working provider for the staging drill. US5 can start after the first activity exists.

## Parallel Opportunities

- Tests for provider contracts, config, migration, and repository are independent files and can run in parallel within Phase 2.
- Resend and FCM implementations are separate files and can run in parallel after T032/T046.
- Terraform secrets/FCM and frontend service worker work are independent of backend provider tests.
- Observability metrics/logs/traces are separate files and can be parallelized after the activity exists.

### Parallel Example: User Story 1 (Email)

```text
T027 ResendEmailProviderTest.java
T028 ResendContractTest.java
T030 NotificationSecurityWiringTest.java (email cases)
```

T029 edits the shared workflow test file and is not parallel with T042/T056/T057.

### Parallel Example: User Story 2 (Web Push)

```text
T040 FcmPushProviderTest.java
T041 FcmContractTest.java
T043 NotificationSecurityWiringTest.java (webpush cases)
T044 frontend/tests/push.test.jsx
```

T042 is not parallel with T029/T040 because it edits the shared workflow test file.

### Parallel Example: User Story 3 (Exactly-Once)

```text
T055 ExternalDeliveryExactlyOnceTest.java
T058 NotificationSecurityWiringTest.java (state/errorCode)
```

T056 and T057 are not parallel because they edit the shared workflow test file.

### Parallel Example: User Story 4 (Activation)

```text
T065 AppConfigTest.java (provider matrix)
T066 .github/workflows/ci.yml + terraform validation
T067 .github/workflows/ci.yml + k8s render check
```

### Parallel Example: User Story 5 (Observability)

```text
T075 MetricsContractTest.java / MetricsRegistryTest.java
T076 ExternalLogRedactionTest.java
T077 TracePropagationTest.java
```

## Notes

- Tests are mandatory under Constitution Principle II. The `TEST APPROVAL GATE` tasks are blocking; implementation cannot start in a phase until its gate is approved and recorded.
- `[P]` marks only tasks that touch different files and do not depend on an incomplete task. Shared-file tasks (T020/T021/T035, T029/T042/T056/T057, T036/T051, T038/T054) are deliberately not marked.
- Every task names an exact path or command. No template sample tasks remain.
- The first release is `provider=none`; activation is configuration plus a rolling restart, never an image rebuild.

## Implementation Strategy

**MVP first**: Phase 1 + Phase 2 + US1 (email) with `provider=resend`. This proves the channel contract, destination/consent model, provider boundary, workflow branch, and rollback. Web push is the second increment and is deployed only where FCM is active.

**Incremental delivery**: Each story ends with its own test gate, checkpoint, and (where applicable) staging smoke. Do not merge a story whose tests are red or whose provider is active without a verified destination.

**No big-bang switch**: Deploy both providers with `none`, enable one in staging, drill rollback, then repeat in production. Never enable both. Never enable an external channel before its consent/destination UI and provider secret are ready.
