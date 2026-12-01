# Feature Specification: Release Readiness — Usable UI, Automated E2E, and Operational Evidence

**Feature Branch**: `003-release-readiness`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: close the delivery gaps that keep the notification system from being release-ready — a browser UI for scheduling, live delivery, listing/filtering, and cancelling; a one-command automated end-to-end proof; observability validated with real traffic; a ratified constitution; and a secondary deployable Kubernetes stack. The backend is feature-complete and must not be reimplemented.

## Baseline Findings (verified 2026-11-30)

These facts bound the feature. They are observations, not implementation tasks.

- **The browser UI scaffold exists.** `frontend/` contains `package.json`, its lockfile, installed dependencies, and empty `src/` and `tests/` directories; there is no UI code, no frontend service in `docker-compose.yml`, and no frontend workload in `k8s/`.
- **End-to-end proof is manual.** `specs/002-add-temporal-durable-delivery/quickstart.md` documents seven curl/WebSocket scenarios and records observed results, but no automated test performs schedule → orchestration → WebSocket → delivered.
- **Observability exists in code but is not wired.** `MetricsRegistry` can render Prometheus-style text, but no HTTP route exposes it and no schedule, delivery, or WebSocket path increments it. `Telemetry` exists but is never initialized. The Grafana dashboard queries `notification_delivery_latency_seconds_bucket`, while the registry currently renders a summary (`_count`/`_sum`), so the p95 panel cannot render as written.
- **The load test is unvalidated.** `k6/load-test.js` declares thresholds but has no recorded run against the stack.
- **The constitution is ratified and committed.** `HEAD` (c821b03, v1.0.0, ratified 2026-11-27, amended 2026-11-30) matches the working tree; no placeholders or scratch notes remain. US4 reduces to independent verification and evidence recording, not a rewrite.
- **Kubernetes manifests are placeholders.** `k8s/` contains a backend Deployment/Service/Ingress, a ConfigMap, a Secret, and the Grafana dashboard JSON. There is no Postgres, Temporal, Temporal UI, or frontend workload, no readiness/liveness probes, and the Deployment does not consume the ConfigMap or Secret.
**Honest scope statement**: US1 is the release-critical user-facing slice. US2–US3 are the next priorities and are expected for release readiness; any item that cannot be honestly completed must be reported as not delivered rather than marked done. US3 requires minimal observability wiring — exposing the existing registry, recording events at schedule/delivery/connection boundaries, and reconciling the dashboard query with the emitted metric type. That is a delivery gap, not a backend redesign. If the backend is treated as strictly frozen, US3 cannot be completed. US4 is a documentation and governance task. US5 is secondary and must not block P1/P2.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Use the system from a browser (Priority: P1)

An end user opens the UI, enters a user identifier, schedules a notification, sees it arrive live, reviews and filters their notifications, and cancels a pending one — without curl or a manual WebSocket client.

**Why this priority**: This is the only user-facing path to the product. Without it, the system can only be demonstrated by engineers, and the release cannot be evaluated by a normal user.

**Independent Test**: Start the reference backend stack and the UI, then complete schedule → receive → list → cancel in a browser using only the UI. Separately, run the frontend unit suite with no backend running and verify it passes.

**Acceptance Scenarios**:

1. **Given** the schedule form is open, **When** the user provides a userId, title, body, scheduled time, and channel and submits a future time, **Then** the UI shows the returned notification id, status `scheduled`, and the temporal workflow id.
2. **Given** the user selects a scheduled time that is in the past or exactly now, **When** the user attempts to submit, **Then** the form rejects the input before sending a request and explains that the time must be in the future.
3. **Given** the backend rejects a schedule request with `400` or `503`, **When** the response arrives, **Then** the UI displays the backend's error message and does not show a success state or a fabricated notification id.
4. **Given** a userId with notifications, **When** the list loads, **Then** the UI shows each notification's status, attempts/maxAttempts, scheduled time, and delivered time, and it shows a loading state while the request is in flight.
5. **Given** the list is empty, **When** loading completes, **Then** the UI shows an explicit empty state rather than a blank area or an error.
6. **Given** the user applies a status filter and a date range, **When** the filters change, **Then** only matching notifications are shown; an invalid status cannot be selected, and clearing the filters restores the unfiltered list.
7. **Given** a notification is `scheduled` or `sending`, **When** it is rendered, **Then** a cancel action is offered. **Given** it is `delivered`, `failed`, or `cancelled`, **Then** no cancel action is offered.
8. **Given** a cancellable notification, **When** the user cancels it and the backend returns `204`, **Then** the notification is removed from the active list or shown as `cancelled` without a stale cancel action.
9. **Given** the user cancels a notification that is no longer cancellable and the backend returns `400`, **Then** the UI explains that it can no longer be cancelled and refreshes the notification's current state.
10. **Given** the UI is connected to the user's WebSocket stream, **When** a delivery arrives, **Then** the message is rendered live and the connection state is shown as connected.
11. **Given** the WebSocket connection drops, **When** the UI notices the disconnect, **Then** it shows a reconnecting or disconnected state and reconnects automatically; after reconnecting, it refreshes the list so deliveries missed while offline are still visible.
12. **Given** the user changes the userId while connected, **When** the new userId is applied, **Then** the old stream is closed, a new stream is opened for the new userId, and the list is reloaded without showing the previous user's messages.
13. **Given** the same schedule submission is sent twice with the same Idempotency-Key, **When** the second response arrives, **Then** the UI shows the same notification id and does not create a duplicate entry.
14. **Given** the backend is unreachable or a request fails at the network level, **When** the user schedules, lists, or cancels, **Then** the UI shows a clear error with a retry path and does not silently show an empty list or a success state.
15. **Given** the frontend unit suite, **When** `npm test` runs with no backend, **Then** it covers form validation, list filtering, the cancel flow, and the API/WebSocket clients using simulated fetch and WebSocket behavior, and it passes.

---

### User Story 2 - One-command automated end-to-end proof (Priority: P2)

An operator runs a single documented command against a clean Docker Compose stack. The suite schedules a notification, confirms the durable workflow exists, waits for the WebSocket delivery, and asserts the notification is `delivered` with a delivered timestamp. It also exercises the failure modes that matter for release.

**Why this priority**: The manual quickstart proves the system once, by hand. A repeatable automated proof is required to prevent regressions and to make "delivery works" a verifiable release gate rather than a claim.

**Independent Test**: Run `docker compose up -d --build`, then run the single documented E2E command. It passes without manual steps. Then deliberately break delivery and confirm the same suite fails.

**Acceptance Scenarios**:

1. **Given** a clean stack, **When** the E2E suite schedules a notification for a near-future time, **Then** it observes the durable workflow for that notification, receives the WebSocket message, and asserts status `delivered` with `deliveredAt` set within 5 seconds of the scheduled time.
2. **Given** a schedule request is repeated with the same Idempotency-Key, **When** both requests complete, **Then** the second response is `200` with the same notification id, only one notification exists, and only one delivery is observed.
3. **Given** a notification is scheduled, **When** the suite cancels it before delivery and then waits past the scheduled time, **Then** the cancel returns `204`, the notification status is `cancelled`, and no WebSocket message is received.
4. **Given** a notification has already been delivered, **When** the suite attempts to cancel it, **Then** the backend returns `400` and the notification remains `delivered`.
5. **Given** the user is offline at delivery time, **When** the user reconnects before attempts are exhausted, **Then** the notification is delivered immediately on reconnect and the final status is `delivered`.
6. **Given** Temporal is stopped, **When** the suite submits a schedule request, **Then** the backend returns `503` and no notification row is created. The suite restores Temporal and confirms the stack is healthy before continuing or exiting.
7. **Given** the suite is run twice in a row, **When** the second run starts, **Then** it uses its own test identifiers, does not depend on data from the first run, and leaves no test notifications behind.
8. **Given** delivery is intentionally broken, **When** the happy-path test runs, **Then** the suite fails with a delivery timeout or assertion failure and exits non-zero.
9. **Given** the E2E command is documented, **When** an operator follows the documentation, **Then** the command runs the suite without requiring a separate manual setup sequence beyond starting the stack.
10. **Given** the unit suites exist, **When** the E2E suite runs, **Then** `mvn test` and `npm test` are not invoked as part of it and remain green, fast, and independent.

---

### User Story 3 - Operational evidence from real traffic (Priority: P2)

An operator runs real traffic through the system and can see notification counts by status, delivery latency, and active WebSocket connections on the metrics endpoint. The Grafana dashboard renders those metrics with real data, and the load test meets its declared thresholds.

**Why this priority**: Metrics and dashboards that have never seen traffic are not evidence. Release readiness requires proof that the system can be observed in operation.

**Independent Test**: With the stack running, schedule and deliver notifications, connect and disconnect a WebSocket client, read the metrics endpoint, open the dashboard, and run the load test. Compare the observed values with the recorded evidence.

**Acceptance Scenarios**:

1. **Given** a running stack and real schedule/deliver/cancel traffic, **When** the metrics endpoint is read, **Then** it exposes notification counters by status, a delivery-latency measure with a sample count, and an active-WebSocket-connections gauge whose values change with real traffic.
2. **Given** a WebSocket client connects, **When** the metrics endpoint is read, **Then** the active-connection gauge increases; when the client disconnects, the gauge decreases.
3. **Given** the metrics endpoint is scraped, **When** the Grafana dashboard is opened, **Then** its notification, latency, and connection panels render real data rather than "No data".
4. **Given** the load test runs, **When** it completes, **Then** it meets its declared thresholds and the results are recorded with the exact command, date, and observed values.
5. **Given** the dashboard queries a metric type that the endpoint does not emit, **When** the evidence is collected, **Then** the mismatch is corrected in the dashboard or the exposition and the correction is documented.
6. **Given** the validation is complete, **When** a reader opens the quickstart or validation document, **Then** they can find the exact commands, the observed values, and any limitations of the run.

---

### User Story 4 - Ratify the constitution (Priority: P3)

A maintainer reviews the populated constitution against the actual code, resolves disagreements in favor of the code, removes all template placeholders and temporary notes, and commits the ratified version so `HEAD` matches it.

**Why this priority**: The constitution is the project's stated quality bar. A populated file that is not committed, or that describes behavior the code does not have, is misleading governance.

**Independent Test**: Review each principle against the code, run a placeholder search, and verify that the committed file at `HEAD` is identical to the reviewed file.

**Acceptance Scenarios**:

1. **Given** the populated constitution, **When** each principle is checked against the actual code, **Then** every disagreement is either corrected in the document or recorded as an amendment with the code's behavior as the source of truth.
2. **Given** the constitution is ready, **When** it is searched for template markers, **Then** no placeholders or temporary scratch notes remain.
3. **Given** the ratified file is committed, **When** the file is read from `HEAD`, **Then** it matches the reviewed version and contains the correct version, ratification date, and amendment date.
4. **Given** the code cannot be changed to match a principle, **When** the amendment is recorded, **Then** it states the deviation and the reason instead of silently weakening the principle.
5. **Given** the ratification commit is made, **Then** the working tree has no uncommitted changes to the constitution.

---

### User Story 5 - Deployable Kubernetes stack (Priority: P3, secondary, non-blocking)

An operator can apply a complete local Kubernetes stack that runs Postgres, Temporal, the Temporal UI, the backend, and the frontend, with health probes and coherent configuration.

**Why this priority**: It makes the system deployable beyond Docker Compose, but it is explicitly secondary and must not delay or block the P1/P2 release work.

**Independent Test**: Apply the manifests to a local cluster (kind or minikube) or run a server-side dry run, and verify all resources are accepted and the workloads become ready.

**Acceptance Scenarios**:

1. **Given** the manifests, **When** they are inspected, **Then** they define Postgres, Temporal (auto-setup), the Temporal UI, the backend, and the frontend, with Services and coherent ConfigMap/Secret wiring.
2. **Given** the workloads, **When** they start, **Then** each has readiness and liveness probes appropriate to its role.
3. **Given** the ingress or routing configuration, **When** a user opens the UI, **Then** the UI, API, and WebSocket paths are reachable through the documented entry point.
4. **Given** a local cluster or a server-side dry-run endpoint, **When** the documented apply-and-verify command runs, **Then** all manifests are accepted and the verification result is recorded.
5. **Given** the P1/P2 work is incomplete, **When** the Kubernetes story is unfinished, **Then** it does not block release of the browser UI, E2E proof, or operational evidence.

---

### Edge Cases

- **Backend unreachable**: scheduling, listing, cancelling, and WebSocket connection attempts show a clear error and a retry path; the UI never presents a stale success state.
- **WebSocket closed mid-delivery**: the UI reflects the disconnected state, reconnects, and reconciles the list so a delivery that completed while offline is not lost from view.
- **userId changed while connected**: the old stream is closed before the new one opens; messages for the previous user are not rendered for the new user.
- **Local time input**: a datetime entered in local time is converted to ISO-8601 UTC before submission, including around daylight-saving transitions.
- **Scheduled time exactly now or in the past**: rejected in the UI before submit; the backend remains the final authority and also rejects it.
- **Empty list**: distinguished from a failed request and from an empty filtered result.
- **Invalid status filter**: cannot be selected in the UI; if the API returns a validation error, it is shown.
- **Cancelling twice**: the second attempt receives `400` and the UI explains that the notification is no longer cancellable.
- **Idempotency-Key longer than 255 characters**: rejected with a clear validation error; the key is never silently truncated.
- **Duplicate submission**: the same Idempotency-Key returns the original notification and does not create a second delivery or list entry.
- **E2E residue and repeatability**: test data is uniquely identified, cleaned up, and does not affect later runs; pre-existing data or port conflicts are reported, not hidden.
- **Temporal stopped during E2E**: the suite asserts `503` with no row, restores Temporal, and confirms health before finishing.
- **Delivery broken**: the E2E happy path fails rather than passing on a stale or fabricated status.
- **Metrics/dashboard mismatch**: a query that cannot be satisfied by the emitted metric type is treated as a defect, not worked around in the evidence.
- **Kubernetes validation unavailable**: if no cluster or server-side dry-run endpoint is available, US5 is reported as unverified instead of claimed complete.
- **Constitution and code disagree**: the code wins and the disagreement is recorded as an amendment.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The UI MUST let a user schedule a notification and display the returned id, status, and `temporalWorkflowId`.
- **FR-002**: The UI MUST list a user's notifications and filter them by status and date range.
- **FR-003**: The UI MUST offer cancellation only for cancellable notifications and surface a rejection clearly when cancellation is no longer possible.
- **FR-004**: The UI MUST receive and display WebSocket deliveries live and reflect the connection state, including reconnection.
- **FR-005**: The UI MUST surface backend and network failures without silent fallback, empty-state substitution, or fabricated success.
- **FR-006**: An automated E2E test MUST verify schedule → durable orchestration → WebSocket → delivered end to end.
- **FR-007**: The E2E test MUST cover duplicate idempotency, cancel-before-delivery, cancel-after-delivery, offline-reconnect, and Temporal-unavailable behavior.
- **FR-008**: Metrics, the dashboard, and the load test MUST be validated against a real running stack, and the results MUST be recorded.
- **FR-009**: [RETIRED — merged into FR-019] The constitution MUST contain no placeholders or temporary scratch notes and MUST be committed as the ratified version.
- **FR-010**: [RETIRED — merged into FR-020] Kubernetes manifests MUST be internally consistent and deployable or server-side dry-run valid; this requirement is secondary.
- **FR-011**: The UI MUST convert a locally entered scheduled time to ISO-8601 UTC before submission and MUST reject a time that is not in the future before sending the request.
- **FR-012**: The UI MUST generate an Idempotency-Key for a schedule attempt and reuse it when the same attempt is retried; it MUST NOT truncate a key longer than 255 characters and MUST surface the resulting validation error.
- **FR-013**: The UI MUST show a connection state and, after reconnecting, refresh the notification list so deliveries completed while disconnected remain visible.
- **FR-014**: The E2E suite MUST use uniquely identifiable test data, clean up after itself, and pass on repeated runs without relying on data from a previous run.
- **FR-015**: The E2E suite MUST be runnable by a single documented command, MUST exit non-zero on failure, and MUST remain separate from `mvn test` and `npm test`.
- **FR-016**: A real run MUST expose notification counters by status, a delivery-latency measure, and an active-WebSocket-connections gauge on the metrics endpoint, with values that change in response to real traffic.
- **FR-017**: The Grafana dashboard MUST render the exposed metrics with real data; if the dashboard query and the emitted metric type disagree, one of them MUST be corrected and the correction documented.
- **FR-018**: The load test MUST meet its declared thresholds, and its results MUST be recorded with the command, date, and observed values.
- **FR-019**: The constitution MUST be reviewed against the code, MUST contain no template placeholders or temporary notes, and MUST be committed so `HEAD` matches the ratified file; where the document and code disagree, the code wins and an amendment is recorded.
- **FR-020**: Kubernetes manifests MUST define Postgres, Temporal auto-setup, the Temporal UI, the backend, and the frontend with readiness/liveness probes and coherent ConfigMap/Secret wiring, and MUST be validated by a local deploy or server-side dry run.
- **FR-021**: The backend MUST NOT be reimplemented. Minimal backend changes are permitted only for observability wiring required by FR-016/FR-017 or for a bug that blocks the P1 flow, and any such change MUST be documented.
- **FR-022**: The reference environment MUST serve the UI so a user can open it in a browser; the documented startup path MUST NOT require curl for the user-facing flows.
- **FR-023**: The E2E suite MUST fail when delivery is deliberately broken, proving that the happy-path assertion is not vacuous.

### Key Entities

- **Notification**: An existing scheduled message with a user identifier, title, body, scheduled time, channel, status, attempts/maxAttempts, delivered time, error message, temporal workflow id, and optional idempotency key.
- **Delivery Event**: A message pushed over the user's WebSocket connection when a notification is delivered; it carries the notification identity and delivery timestamp and is the live proof consumed by the UI and E2E suite.
- **Test Run and Fixture**: A uniquely identified E2E execution with its own user identifiers, notifications, and cleanup scope, so repeated runs do not collide or leave residue.
- **Operational Evidence Record**: The command, date, environment, observed metric values, dashboard result, and load-test thresholds/results that prove observability was exercised.
- **Constitution**: The project's governing principles, version, ratification date, amendments, and the committed state that must match the reviewed document.
- **Deployment Manifest**: The Kubernetes resources for data stores, orchestration, backend, frontend, routing, configuration, secrets, and health probes.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A new user completes schedule → receive → list → cancel in a browser in under 2 minutes with no curl.
- **SC-002**: The automated E2E suite passes on a clean `docker compose up -d --build` and fails when delivery is broken.
- **SC-003**: `npm test`, `mvn test`, and the E2E command all pass; no flaky retries are needed to go green.
- **SC-004**: The dashboard shows real notification, latency, and connection data after a load-test run.
- **SC-005**: A placeholder search of the constitution returns nothing, and `HEAD` contains the ratified file.
- **SC-006**: `kubectl apply --dry-run=server` (or a local cluster deploy) succeeds for all manifests.
- **SC-007**: After the E2E suite finishes, no test notifications remain, and an immediate second run passes without manual cleanup.
- **SC-008**: `mvn test` and `npm test` pass without Docker Compose or a live backend, and neither suite depends on the E2E command.

## Assumptions

- No authentication, authorization, or multi-user accounts; `userId` is a free-text identifier supplied by the user.
- The supported deployment is a single backend instance. Redis remains unused, and cross-instance delivery is out of scope.
- The frontend is React 19 with JavaScript (no TypeScript), Vite, Vitest, and plain CSS. No UI framework or state-management library beyond React is required. Test-only dependencies such as jsdom and React Testing Library are acceptable.
- The reference environment is Docker Compose with the existing backend, Postgres, Temporal, Temporal UI, and Redis services. Host ports `8080`, `8081`, `8082`, `5432`, and `6379` are available.
- The UI may be served by the Vite development server for local use; a frontend container is required only for the Kubernetes story. The documented startup path must still let a user open the UI in a browser.
- A Grafana instance and a metrics scraper can be run for US3 validation. If they are not part of the reference Compose stack, the setup commands are documented with the evidence.
- Kubernetes validation requires a local cluster (kind or minikube) or a reachable server-side dry-run endpoint. If neither is available, US5 is recorded as unverified.
- The populated constitution in the working tree is the review source; the ratification commit is part of this feature.
- The existing quickstart observations are a manual baseline, not a substitute for the automated E2E proof.
- The OpenAPI contract and backend behavior remain unchanged unless a bug blocks the P1 flow. Observability wiring required by US3 is an explicitly documented exception to the freeze.
- The E2E suite may use test-only dependencies and control Docker Compose; it is not part of `mvn test` or `npm test`.
- Production hardening — TLS, authentication, high availability, and horizontal scaling — is out of scope.

## Out of Scope

- Authentication, accounts, permissions, and multi-tenancy.
- Multi-instance delivery, Redis pub/sub fallback, and cross-instance connection tracking.
- Channels other than WebSocket.
- Reimplementing or redesigning the backend, changing the OpenAPI contract, or changing delivery semantics.
- A broad UI redesign beyond the flows required by US1; mobile applications and native clients.
- Production-grade Kubernetes hardening (TLS, external secrets, autoscaling, multi-cluster).
- Load testing beyond the existing k6 thresholds.
- Rewriting the constitution's principles beyond reconciling them with the code and ratifying the file.
