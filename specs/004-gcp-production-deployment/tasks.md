---

description: "Task list for Google Cloud Production Deployment"
---

# Tasks: Google Cloud Production Deployment

**Input**: Design documents from `/specs/004-gcp-production-deployment/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/ (configuration, openapi, delivery-events, telemetry), quickstart.md

**Tests**: REQUIRED. Constitution Principle II (Test-First) is non-negotiable: write the listed test first, see it fail, then implement. No task is complete while `mvn test` or `npm test` is red.

**Test approval gate**: implementation tasks in a phase MUST NOT start until the user has explicitly approved that phase's test cases at its `TEST APPROVAL GATE` task. The gate is a real task, not a comment: record the approver and date in this file. A phase with no gate has no test-first work.

**Organization**: Tasks are grouped by user story so each story has its own deliverable and independent test. The cloud feature shares a large backend foundation, so Phase 2 carries the cross-story core; user-story phases add only their own behavior.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependency on an incomplete task)
- **[Story]**: User story from spec.md (US1..US8). Setup, Foundational, and Polish have no story label.
- Every task names the exact file or command it touches.

## Path Conventions

Existing repository layout is retained: `backend/` (Java 21/Maven/Vert.x), `frontend/` (React/Vite), `e2e/` (Node runner), `k8s/`, `ops/`, plus new `infra/` and `.github/workflows/`.

---

## Phase 1: Setup (Repository Baseline)

**Purpose**: Make build inputs reproducible, add the evidence record used by every later validation, and remove the unused production dependency before any slice starts.

- [X] T001 Update `.gitignore` to stop ignoring `Dockerfile*` and `frontend/package-lock.json`, keep only real `.env` files ignored, and verify `git status` shows `backend/Dockerfile`, `frontend/Dockerfile`, and `frontend/package-lock.json` as tracked build inputs (FR-001, research decision 22)
- [X] T002 Remove the `redis` service, `REDIS_URL`, and all Redis references from `docker-compose.yml`, `docker-compose.observability.yml`, `README.md`, and existing `k8s/` manifests (FR-007)
- [X] T003 [P] Add backend dependencies to `backend/pom.xml`: HikariCP, Flyway 10 with `flyway-database-postgresql`, Google Cloud Pub/Sub client, Nimbus JOSE + JWT, `io.temporal:temporal-opentelemetry:1.37.0`, OpenTelemetry JDBC instrumentation, and Testcontainers PostgreSQL (test scope)
- [X] T004 [P] Add frontend runtime and test dependencies to `frontend/package.json` and `frontend/package-lock.json`: `firebase`, `firebaseui`, and any test-only helpers required by the auth/config tests; run `npm install` so the committed lockfile matches
- [X] T005 [P] Create `ops/drills/evidence-template.md` recording date, operator, environment, timestamps, digests, migration versions, RPO/RTO, trace-coverage results, load-test results, and evidence links, plus `ops/runbooks/drill-schedule.md` defining the pre-production and quarterly cadence for restore, failover, rollback, and Temporal-upgrade drills (FR-057)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared backend core every story depends on: validated configuration, a pooled data source with versioned migrations, the delivery transport abstraction, and telemetry/log primitives.

**⚠️ CRITICAL**: Complete this phase before starting any user story. No story phase may reintroduce `System.getenv` reads, `DriverManager` per-query connections, or a second metrics registry.

### Tests first

- [X] T006 [P] Create config fixtures under `backend/src/test/resources/config/`: a complete valid production env, a local env, and one file per failure class (missing, blank, placeholder, localhost in cloud, `AUTH_MODE=disabled` in cloud, plaintext Temporal, wildcard CORS) per `contracts/configuration.md`
- [X] T007 Write `backend/src/test/java/com/notifications/config/AppConfigTest.java` asserting aggregated errors name every failing variable and `APP_ENV`, local-only defaults apply only for `APP_ENV=local`, and no secret value appears in the error text
- [X] T008 [P] Write `backend/src/test/java/com/notifications/persistence/DataSourceFactoryTest.java` and `NotificationRepositoryTest.java` with Testcontainers PostgreSQL covering Hikari pool bounds, idempotent migration convergence, ownership queries, and row-lock `markSending`/`cancel`/`deliver` races
- [X] T009 [P] Write `backend/src/test/java/com/notifications/observability/TelemetryTest.java` and `StructuredLoggerTest.java` covering no-op local init, bounded async export, trace/span fields, and redaction of `Authorization`, `Cookie`, `Idempotency-Key`, `*_PASSWORD`, `*_SECRET`, title, body, and raw user identifiers

### Test approval gate

- [X] T010 **TEST APPROVAL GATE**: approved by user (session) on 2026-12-05 for T007, T008, T009 and the `contracts/configuration.md` matrix; implementation T011–T018 unblocked

### Implementation

- [X] T011 Implement `backend/src/main/java/com/notifications/config/AppConfig.java`: read the environment once, validate every variable in `contracts/configuration.md`, expose typed getters, and return all errors at once before any listener or dependency connection
- [X] T012 Implement `backend/src/main/java/com/notifications/persistence/DataSourceFactory.java`: HikariCP with `DB_POOL_MAX_SIZE`/`DB_POOL_MIN_IDLE`, `sslmode=verify-full` root certificate support, and a single shared `DataSource`
- [X] T013 Create `backend/src/main/resources/db/migration/V1__baseline.sql` with idempotent `CREATE TABLE IF NOT EXISTS`/`ADD COLUMN IF NOT EXISTS`/`CREATE INDEX IF NOT EXISTS`, and `V2__websocket_presence.sql` with the presence table and `(last_seen_at)` index; delete the old `DatabaseMigration.sql` and its Compose init mount (FR-059, data-model.md)
- [X] T014 Refactor `backend/src/main/java/com/notifications/persistence/NotificationRepository.java` onto the shared `DataSource`, add `SELECT ... FOR UPDATE` delivery/cancel methods per `contracts/delivery-events.md`, and update every caller and test that still uses the URL/user/password constructor
- [X] T015 [P] Implement `backend/src/main/java/com/notifications/persistence/WebSocketPresenceRepository.java`: upsert on connect, `last_seen_at` heartbeat conditional on `instance_id`, conditional delete, and 90-second stale cleanup
- [X] T016 [P] Create `backend/src/main/java/com/notifications/delivery/DeliveryEvent.java` (`notificationId`, `attempt` only — never `userId`) and `DeliveryBus.java` (`publish`/`subscribe`) matching `contracts/delivery-events.md`
- [X] T017 Implement `backend/src/main/java/com/notifications/delivery/LocalDeliveryBus.java` as the explicit in-process transport selected only by `APP_ENV=local` + `DELIVERY_TRANSPORT=inmemory`; include duplicate-event and no-local-socket behavior in its test
- [X] T018 Implement `backend/src/main/java/com/notifications/observability/Telemetry.java` (one SDK, OTLP/gRPC, 3s timeout, 2048-span queue, no-op when endpoint empty) and complete `StructuredLogger.java` with service/env/trace/span fields and the redaction rules from `contracts/telemetry.md`

**Checkpoint**: `mvn -B test` is green; configuration, migrations, repository locking, delivery interface, and telemetry primitives are ready for story work.

---

## Phase 3: User Story 1 - Create an isolated environment from code (Priority: P1) 🎯 MVP

**Goal**: One Terraform automation path provisions staging and production as separate GCP projects with network, GKE, Cloud SQL, registry, identities, secrets, DNS/TLS, the frontend Cloud Run module, observability retention, and budget alerts; applies are idempotent and teardown is scoped.

**Independent Test**: Provision fresh staging from an empty project with documented inputs, apply again with zero diff, then destroy only staging and confirm production resources and state are untouched. Deployed health is verified in T083 after the first manual deploy, not here.

### Infrastructure modules

- [X] T019 [P] [US1] Create `infra/bootstrap/main.tf`, `variables.tf`, and `outputs.tf` for project APIs, the versioned/locked GCS state bucket, Workload Identity Federation pool/provider, and bootstrap IAM (FR-010, FR-023)
- [X] T020 [P] [US1] Create `infra/modules/network/` for VPC, regional subnets, Private Service Access, Cloud NAT, firewall rules, and private DNS (FR-023, FR-027)
- [X] T021 [P] [US1] Create `infra/modules/gke/` for a private regional GKE Standard cluster, system/general node pools (`e2-standard-4`, 3–6 nodes), Workload Identity, and release channel (FR-023, FR-029)
- [X] T022 [P] [US1] Create `infra/modules/cloudsql/` for private-IP PostgreSQL 16 app and Temporal instances, HA flag for production, automated backups + PITR, maintenance window, TLS, and separate app/migrator users (FR-027, FR-051)
- [X] T023 [P] [US1] Create `infra/modules/artifact-registry/` for the Docker repository with immutable tags, vulnerability scanning, retention, and per-environment IAM (FR-025)
- [X] T024 [P] [US1] Create `infra/modules/secrets/` for Secret Manager secrets, versions, IAM bindings, and External Secrets Operator service-account access (FR-009, FR-011)
- [X] T025 [P] [US1] Create `infra/modules/identity-platform/` for Google, email/password, and GitHub providers, authorized domains, and public web config outputs; accept OAuth client IDs/secret names as inputs, never values (FR-046)
- [X] T026 [P] [US1] Create `infra/modules/load-balancer/` for the static IP, Google-managed certificate, Cloud Armor policy with OWASP rules, TLS 1.2 SSL policy, and DNS records for `api.<env>.<base_domain>` (FR-028, FR-045, FR-048)
- [X] T027 [P] [US1] Create `infra/modules/cloud-run/` for the frontend service, public invoker IAM, runtime env (`PORT`, `API_BASE_URL`, `WS_BASE_URL`, `AUTH_*`), health probe, Cloud Run domain mapping, managed certificate, 1–10 instance autoscaling, and revision traffic allocation; accept the image digest as a variable (FR-038, FR-039)
- [X] T028 [P] [US1] Create `infra/modules/observability/` for Cloud Logging/Trace retention (30 days), Cloud Monitoring metrics retention (24 months), and log sinks that exclude health/metrics access logs (FR-037)
- [X] T029 [P] [US1] Create `infra/modules/budget/` for the monthly budget with 80% actual and 120% forecast alerts to the owner (FR-029, SC-013)

### Environment roots and policy

- [X] T030 [US1] Create `infra/envs/staging/` (`backend.tf`, `main.tf`, `variables.tf`, `terraform.tfvars`) wiring all modules with staging sizing, `base_domain`, `project_id`, and a `frontend_image` placeholder of `gcr.io/cloudrun/hello` until the real digest exists (FR-024)
- [X] T031 [US1] Create `infra/envs/production/` with production HA Cloud SQL, production node/replica sizing, and the same module set — no environment-specific branches (FR-024)
- [X] T032 [US1] Add `infra/policies/` conftest/OPA rules asserting private Cloud SQL, no public DB endpoint, production HA, restricted node config, Cloud Run domain mapping, and required labels; wire them to `terraform validate`/`terraform plan` in T118
- [ ] T033 [US1] **TEST APPROVAL GATE**: obtain explicit user approval of the policy tests in T032 and the reviewed staging `terraform plan`; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T036/T037 are blocked until this gate passes

**T033 partial approval (2026-12-05):** user approved the OPA policy tests (5/5) and authorized continuing to Phase 4. The reviewed staging plan is still unavailable (no GCP credentials, registry blocked), so T033 remains unchecked and T036/T037 stay blocked until a real plan can be produced and reviewed.

### Bootstrap and documentation

- [X] T034 [P] [US1] Write `ops/runbooks/provider-bootstrap.md` and `infra/bootstrap/seed-provider-secrets.sh` for the one-time Google OAuth client and GitHub OAuth app: exact console steps, callback URLs, authorized domains, Identity Platform provider enablement, and stdin-based `gcloud secrets versions add`; values never enter Terraform state or git (FR-009, SC-001)
- [X] T035 [P] [US1] Write `infra/README.md` documenting bootstrap inputs, the one-time operator roles and provider-console exception, per-environment state prefixes, and a teardown procedure that refuses to target the other environment (FR-023, FR-026)

**Phase 3 local evidence (2026-12-05):** all modules and roots implemented; `docker run hashicorp/terraform:1.9.8 fmt -recursive infra` passes; `docker run openpolicyagent/opa test infra/policies` passes 5/5. `terraform validate` and plans are blocked in this environment: no Terraform binary, registry.terraform.io is unreachable, and no GCP credentials/project are available. T033 therefore remains unapproved pending a reviewed staging plan; T036/T037 stay blocked.

### Validation

- [ ] T036 [US1] Validate Terraform: `terraform -chdir=infra/bootstrap apply`, `terraform -chdir=infra/envs/staging apply`, `terraform -chdir=infra/envs/production apply`, second applies with zero diff for both environments, `terraform output`, and confirm no provider secret value is in state; record evidence in `ops/drills/evidence-template.md`
- [ ] T037 [US1] Review `terraform -chdir=infra/envs/staging destroy` with the state prefix and resource filter, confirm it cannot target the production project, then destroy and recreate staging with the same inputs (FR-026)

**Checkpoint**: Staging and production can each be created, converged, and torn down from code without manual cloud credential creation; the Cloud Run module exists and is wired before any frontend deploy.

---

## Phase 4: User Story 2 - Start the backend from documented configuration (Priority: P1) 🎯 MVP

**Goal**: The backend binds the platform port, uses the documented settings and secret references, fails fast before opening a listener when a production value is missing or invalid, and local Compose starts with one command.

**Independent Test**: `docker compose up --build` starts the full local stack with no cloud credentials; running the production image with a required value removed exits non-zero in under 10 seconds, names every problem, and opens no listener.

### Tests first

- [X] T038 [P] [US2] Write `backend/src/test/java/com/notifications/MainVerticleStartupTest.java` asserting: config is resolved before any listener, `HTTP_PORT`/`PORT` is honored, `SERVICE_ROLE=api` starts HTTP while `worker` does not, missing production config fails the start future, and shutdown drains within `SHUTDOWN_GRACE_SECONDS`
- [X] T039 [P] [US2] Write `backend/src/test/java/com/notifications/api/OpenAPIHandlerTest.java` asserting `/api/v1/openapi.yaml` is served on the main HTTP port and no second listener exists

### Test approval gate

- [X] T040 [US2] **TEST APPROVAL GATE**: obtain explicit user approval of the tests in T038/T039; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T041–T047 are blocked until this gate passes

**T040 approval (2026-12-05):** approved by user (session) for the six T038/T039 startup and OpenAPI cases; T041–T047 unblocked.

### Implementation

- [X] T041 [US2] Refactor `backend/src/main/java/com/notifications/MainVerticle.java` to use `AppConfig`, bind `HTTP_PORT`/`PORT`, select `SERVICE_ROLE` (`api`, `worker`, local `all`), and implement graceful shutdown
- [X] T042 [US2] Add startup ordering and fail-fast connectivity in `MainVerticle.java`: validate config → initialize telemetry → connect PostgreSQL → connect Temporal (when required) → create delivery transport → bind listener; return a clear 503 path instead of a half-started process (FR-002, FR-003)
- [X] T043 [US2] Move OpenAPI serving onto the main HTTP port in `backend/src/main/java/com/notifications/api/OpenAPIHandler.java` and `NotificationVerticle.java`; remove the 8081 listener, `OPENAPI_PORT`, and `OPENAPI_CONTRACT_PATH`, and update `backend/src/main/resources/contracts/openapi.yaml`
- [X] T044 [US2] Commit `backend/Dockerfile` as a multi-stage non-root runtime image (Java 21, read-only-friendly, `EXPOSE` from config, healthcheck) and update `backend/.dockerignore` to exclude `.env*`, tests, and build output without excluding the packaged contract
- [X] T045 [US2] Update `docker-compose.yml`: add a one-shot `migrate` service running Flyway, make `backend` depend on its successful completion, remove the init-SQL mount, and set `APP_ENV=local`, `SERVICE_ROLE=all`, `DELIVERY_TRANSPORT=inmemory`, `AUTH_MODE=disabled`, `HTTP_PORT=8080` (FR-005)
- [X] T046 [US2] Update `docker-compose.yml` frontend service to pass `PORT=8080`, `API_BASE_URL=http://localhost:8080`, `WS_BASE_URL=ws://localhost:8080`, and `AUTH_MODE=disabled`, mapped to host port 3000 (FR-005, FR-039)
- [X] T047 [US2] Update `README.md` with the one-command local start, the configuration contract link, the main-port OpenAPI location, and the fail-fast behavior; remove the stale 8081/Redis instructions

### Validation

- [X] T048 [US2] Run quickstart sections 2.1 and 2.4: `docker compose up --build`, health/OpenAPI/metrics checks, then `docker run --rm -e APP_ENV=production -e SERVICE_ROLE=api notification-backend:local` and confirm exit under 10s, zero listener, one aggregated error, and no secret echo

**T041–T048 evidence (2026-12-05):** `mvn -B test` green (69 tests); compose stack healthy, migrate applied v2, `/health`, `/api/v1/openapi.yaml`, `/metrics` return 200; fail-fast image exits 1 in 1s with one aggregated line and no secret echo; compose stopped/removed.

**Checkpoint**: Local stack works with one command; production misconfiguration fails before traffic; the image is buildable from tracked inputs.

---

## Phase 5: User Story 3 - Serve the frontend independently from another origin (Priority: P1)

**Goal**: One frontend image runs on Cloud Run at `$PORT`, reads absolute API/WS URLs and Identity Platform settings at runtime, requires sign-in (Google + email/password + GitHub), and needs no backend release.

**Independent Test**: Build once, deploy to two environments with different runtime values, and complete schedule/list/cancel/live delivery from `app.<env>.<base>` over HTTPS/WSS without a rebuild.

### Tests first

- [X] T049 [P] [US3] Write `frontend/tests/config.test.js` for `window.__APP_CONFIG__` parsing: valid config, missing/invalid values render a configuration error, no relative fallback, and WSS derivation under HTTPS
- [X] T050 [P] [US3] Write `frontend/tests/auth.test.jsx` for the FirebaseUI provider configuration: Google and password always offered, GitHub present when configured, no anonymous path in cloud mode, auth disabled only locally
- [X] T051 [P] [US3] Write `frontend/tests/api.test.js` and `frontend/tests/socket.test.js` for absolute base URLs, bearer header/token refresh, `wss://` derivation, and the `Sec-WebSocket-Protocol: bearer, <token>` handshake

### Test approval gate

- [X] T052 [US3] **TEST APPROVAL GATE**: obtain explicit user approval of the tests in T049–T051; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T053–T061 are blocked until this gate passes

**T052 approval (2026-12-05):** approved by user (session) for T049–T051; T053–T061 unblocked.

### Implementation

- [X] T053 [P] [US3] Implement `frontend/src/config.js` to read and validate `window.__APP_CONFIG__` (`apiBaseUrl`, `wsBaseUrl`, auth provider settings) and return a renderable error instead of a fallback
- [X] T054 [P] [US3] Implement `frontend/src/auth/AuthProvider.jsx`, `frontend/src/auth/SignInGate.jsx`, and `frontend/src/auth/firebaseui-theme.css` with Firebase/Identity Platform and FirebaseUI for Google, email/password, and GitHub; scope the brand theme under `.auth-shell`, expose the current token and `sub`, and keep auth in the existing SPA with no separate auth frontend
- [X] T055 [US3] Update `frontend/src/api.js` to use the configured absolute base URL and attach `Authorization: Bearer <token>` to every request, preserving all existing request/response shapes
- [X] T056 [US3] Update `frontend/src/useNotificationSocket.js` to use the configured WSS URL, send the bearer subprotocol, reconnect with backoff, and recover missed notifications by listing
- [X] T057 [US3] Update `frontend/src/App.jsx` to use the authenticated `sub` as `userId`, remove the manual user-id input, add sign-out, and keep schedule/list/cancel behavior unchanged
- [X] T058 [US3] Update `frontend/index.html` to load `/config.js` before the bundle and `frontend/vite.config.js` to keep the dev proxy local-only (never in the production image)
- [X] T059 [P] [US3] Create `frontend/nginx.conf.template` with `listen ${PORT}`, `/healthz`, `/config.js` `Cache-Control: no-store`, `index.html` revalidation, immutable hashed `/assets/*`, HSTS, and `$uri`-only WebSocket access logging
- [X] T060 [P] [US3] Create `frontend/docker-entrypoint.d/40-runtime-config.sh` to generate `/tmp/config.js` from the environment and fail startup on missing required cloud values
- [X] T061 [US3] Commit `frontend/Dockerfile` using `nginxinc/nginx-unprivileged:alpine` as UID 101, template the configured port, add the healthcheck, and ensure the build needs no backend URL at build time

**T053–T061 evidence (2026-12-05):** frontend suite 7 files / 63 tests green; Docker image builds from tracked inputs with no build-time backend URL; runtime `/config.js` is generated from env (`no-store`), `/healthz` 200, index revalidates, assets immutable; container refuses `AUTH_MODE=disabled` over https and refuses identity-platform without AUTH_* values; compose frontend serves host 3000 → container 8080. Local cross-origin (`http://localhost:3000` + `ws://localhost:8080`) schedule/list/live frame confirmed; T063 staging half remains blocked on Cloud Run.

### Cloud Run deploy and validation

- [ ] T062 [US3] Build and push the frontend image, then deploy it through `infra/modules/cloud-run/`: apply `infra/envs/staging` with the digest, set `PORT`, `API_BASE_URL`, `WS_BASE_URL`, and `AUTH_*`, verify the `app.staging.<base_domain>` domain mapping and managed certificate, and record the service URL and revision (FR-038, FR-041)
- [ ] T063 [US3] Run the local cross-origin check with `docker compose up --build`: load `http://localhost:3000`, schedule/list/cancel and receive a live frame via `ws://localhost:8080`; verify `/config.js` is `no-store`, `index.html` revalidates, hashed assets are immutable, and an API-down start shows a retry (not a crash). Then confirm the staging Cloud Run revision serves `/config.js` and `/healthz`; the full staging cross-origin flow is validated in T084 after the backend deploy.

**Checkpoint**: The frontend image is environment-agnostic, authenticated, deployed as its own Cloud Run service with a domain mapping, and works cross-origin without a proxy.

---

## Phase 6: User Story 4 - Operate durable, self-hosted Temporal (Priority: P1)

**Goal**: API and worker scale independently from one image; delivery crosses replicas through Pub/Sub fan-out; Temporal is self-hosted with pinned versions, mTLS, schema/namespace Jobs, an internal-only UI, and durable persistence separate from app data.

**Independent Test**: With pending schedules, restart a Temporal pod and fail over its database — every accepted schedule is delivered or cancellable; with Temporal stopped, schedule requests return 503 and create no row.

### Tests first

- [X] T064 [P] [US4] Write `backend/src/test/java/com/notifications/delivery/PubSubDeliveryBusTest.java` for per-replica subscription creation, idempotent reuse, startup failure in cloud, publish envelope, and shutdown deletion
- [X] T065 [P] [US4] Update `backend/src/test/java/com/notifications/temporal/activities/PushWebSocketActivityTest.java` and `CheckConnectionActivityTest.java` for publish-then-poll terminal states, no-presence short-circuit, duplicate events, and missing rows
- [X] T066 [P] [US4] Add `backend/src/test/java/com/notifications/persistence/DeliveryCancelRaceTest.java` with Testcontainers proving cancel-before-delivery writes no frame and cancel-after-delivery returns 400

**T064–T066 evidence (2026-12-05):** tests written and compile fails only on intentionally missing APIs (`PubSubDeliveryBus`, publish-then-poll constructor, presence-repository constructor); no unrelated compile errors.

### Test approval gate

- [X] T067 [US4] **TEST APPROVAL GATE**: obtain explicit user approval of the tests in T064–T066; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T068–T074 are blocked until this gate passes

**T067 approval (2026-12-05):** approved by user (session) for T064–T066; T068–T074 unblocked.

### Backend delivery

- [X] T068 [US4] Implement `backend/src/main/java/com/notifications/delivery/PubSubDeliveryBus.java`: `ws-delivery-<pod-name>` subscription created before ready, ack/nack rules, message attributes, subscription TTL, and graceful delete
- [X] T069 [US4] Update `backend/src/main/java/com/notifications/websocket/WebSocketSessionManager.java` to register/heartbeat/delete presence with `instance_id` and keep only local sessions authoritative
- [X] T070 [US4] Update `backend/src/main/java/com/notifications/temporal/activities/CheckConnectionActivity.java` to read global presence instead of local sockets
- [X] T071 [US4] Update `backend/src/main/java/com/notifications/temporal/activities/PushWebSocketActivity.java` to publish the minimal event and poll the row for `delivered`/`cancelled`/`failed` with a bounded timeout
- [X] T072 [US4] Remove `backend/src/main/java/com/notifications/concurrency/NotificationLockRegistry.java` and its callers; move cancel/delivery precedence entirely to the repository row lock in `NotificationVerticle.java` and `NotificationRepository.java`
- [X] T073 [US4] Add Temporal-unavailable handling to `NotificationVerticle.java`: schedule returns `503`, the inserted row is deleted, no workflow is started, and the test asserts zero orphan rows (FR-021)
- [X] T074 [US4] Add worker startup to `MainVerticle.java` with `WORKER_MAX_CONCURRENT_ACTIVITIES`, `WORKER_MAX_CONCURRENT_WORKFLOW_TASKS`, and drain semantics; keep `NotificationDeliveryWorkflow` and its interfaces unchanged

**T068–T074 evidence (2026-12-05):** PubSubDeliveryBus with per-replica subscription/TTL/graceful delete; presence-backed WebSocketSessionManager plus 30s heartbeat; CheckConnectionActivity reads global presence; PushWebSocketActivity publishes then polls with bounded timeout; NotificationLockRegistry deleted and row locks own cancel/deliver precedence; Temporal-unavailable schedule returns 503 and deletes the row; worker concurrency wired from config. Backend suite 80 tests green (includes new zero-orphan test). T075+ (Temporal Helm/K8s) not yet implemented.

### Temporal deployment

- [X] T075 [P] [US4] Create `infra/temporal/versions.env` pinning the Temporal Helm chart, server, and admin-tools image versions (FR-013, FR-019)
- [X] T076 [P] [US4] Create `infra/temporal/values-staging.yaml` and `values-production.yaml` with redundant frontend/history/matching/worker services, Cloud SQL persistence/visibility, and resource settings (FR-013, FR-015)
- [X] T077 [P] [US4] Create `k8s/temporal/schema-job.yaml` running `temporal-sql-tool` update as an idempotent, locked Job before server rollout (FR-014)
- [X] T078 [P] [US4] Create `k8s/temporal/namespace-job.yaml` creating the `notifications` namespace with 7-day retention, idempotently (FR-015)
- [X] T079 [P] [US4] Create `k8s/temporal/mtls.yaml` with cert-manager issuers/certificates for frontend, internode, and client TLS; mount client certs into the backend (FR-016)
- [X] T080 [P] [US4] Create `k8s/temporal/temporal-ui.yaml` as an internal-only service behind IAP; assert it is absent from the public Ingress (FR-017)
- [X] T081 [US4] Create `k8s/base/backend-api-deployment.yaml`, `backend-worker-deployment.yaml`, `backend-service.yaml`, `hpa.yaml`, and `pdb.yaml` with role-specific args, probes, `minAvailable: 1`, and the research sizing (FR-020, FR-029)
- [X] T082 [US4] Create `k8s/base/kustomization.yaml` and `k8s/overlays/staging/` + `k8s/overlays/production/` with digest, replica, env, and domain patches; include the migration Job and Temporal schema/namespace Jobs in rollout order (FR-026)

**T075–T082 evidence (2026-12-06):** `infra/temporal/versions.env` pins chart 1.8.0, server/admin-tools 1.32.2, UI 2.56.1; `values-{staging,production}.yaml` render redundant frontend/history/matching/worker services, PDBs, zone spread, Cloud SQL default+visibility stores with TLS/host verification and resource limits (production larger); `helm template` produced 24 resources. `k8s/temporal/schema-job.yaml` runs idempotent `temporal-sql-tool setup-schema` + default/visibility `update-schema` in one parallelism-1 Job before rollout; `namespace-job.yaml` idempotently creates `notifications` with 168h retention; `mtls.yaml` defines the cert-manager CA/ClusterIssuer and internode/frontend/client certificates (backend mounts `temporal-client-tls`); `temporal-ui.yaml` is an internal `gce-internal` Ingress behind IAP and absent from the public Ingress; `external-secrets.yaml` syncs the Temporal DB password and CA. Both overlays build 50 resources with no placeholders, and both CD workflows now apply manifests, wait for ESO secrets/certificates, run the app migration and Temporal schema Jobs, `helm upgrade --install` Temporal with the DB host, run the namespace Job, then wait for backend/Temporal rollouts; rollback includes `helm rollback`. cert-manager is installed by CD when absent; External Secrets Operator is a checked cluster prerequisite.

### First staging deploy and validation

- [ ] T083 [US4] Perform the first manual staging deploy before CI/CD exists: build and push the backend digest to Artifact Registry, run the migration Job, apply `k8s/overlays/staging`, wait for API/worker readiness, and verify `https://api.staging.<base_domain>/health`; keep the staging API non-public (internal ingress or an explicit allowlist) until T117 validates auth; record digests and commands in `ops/drills/evidence-template.md`
- [ ] T084 [US4] Validate cross-replica delivery in staging: scale API to 2, connect a socket, schedule, kill the holder pod, confirm exactly one frame, no duplicate/loss, cancel precedence, that killing worker/Temporal pods loses zero accepted schedules, and that a client with an invalid Temporal certificate is rejected; also complete the US3 cross-origin schedule/list/cancel/live-delivery check from `app.staging.<base_domain>` against the deployed backend

**Checkpoint**: Delivery works across replicas; Temporal is durable, pinned, mTLS-protected, and internal-only; schedule requests fail fast without orphaning rows; a real staging deployment exists before later staging proofs.

---

## Phase 7: User Story 5 - Trace and observe a notification end to end (Priority: P2)

**Goal**: One trace connects HTTP → DB → Temporal workflow/activity → Pub/Sub → WebSocket delivery; logs carry trace/span IDs with redaction; the existing Prometheus contract is untouched; dashboards, alerts, and measurements cover the required signals.

**Independent Test**: Schedule a notification with tracing enabled, find the trace by `notification.id` within one minute, confirm all spans and correlated logs, then stop the collector and confirm scheduling/delivery still succeed.

### Tests first

- [X] T085 [P] [US5] Add `backend/src/test/java/com/notifications/observability/TracePropagationTest.java` for W3C context through Temporal headers and Pub/Sub `traceparent`, plus collector-down isolation (requests succeed, export drops after the bounded queue)
- [X] T086 [P] [US5] Add `backend/src/test/java/com/notifications/observability/MetricsContractTest.java` freezing `notifications_total`, `notification_delivery_latency_seconds` buckets, `websocket_connections_active`, `event_loop_lag_seconds`, and asserting no duplicate registry/series

### Test approval gate

- [X] T087 [US5] **TEST APPROVAL GATE**: obtain explicit user approval of the tests in T085/T086 and the trace/log field list in `contracts/telemetry.md`; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T088–T092 are blocked until this gate passes

**T087 approval (2026-12-05):** approved by user (session) for T085/T086 and the `contracts/telemetry.md` trace/log field list; T088–T092 unblocked.

### Instrumentation

- [X] T088 [US5] Add `http.server` and `websocket.connection` spans with route/method/status/outcome attributes in `backend/src/main/java/com/notifications/api/NotificationVerticle.java` and `websocket/WebSocketSessionManager.java`
- [X] T089 [US5] Wrap the Hikari `DataSource` with OpenTelemetry JDBC instrumentation in `backend/src/main/java/com/notifications/persistence/DataSourceFactory.java` and add `db.*` attributes per `contracts/telemetry.md`
- [X] T090 [US5] Add `pubsub.publish`, `pubsub.consume`, and `websocket.delivery` spans with `notification.id`, `delivery.attempt`, and outcome attributes in the delivery bus, consumer, and `PushWebSocketActivity.java`
- [X] T091 [US5] Wire Temporal `OpenTelemetryPlugin` with the app-owned SDK in `MainVerticle.java`; do not create a second tracer provider, exporter, or metric reader
- [X] T092 [US5] Finish `StructuredLogger.java` usage across auth, authorization, rate-limit, schedule, delivery, and startup paths so `trace_id`, `span_id`, `service`, `env`, and `notification_id` appear with no title/body/owner/query string

**T090/T092 evidence (2026-12-06):** `PubSubDeliveryBus` emits `pubsub.publish`; new `DeliveryConsumer` subscribes, emits `pubsub.consume` + `websocket.delivery` with `notification.id`, `delivery.attempt`, and `delivery.outcome`/`websocket.outcome`, marks the row delivered under the repository lock, writes the frame, and increments `notifications_total{status="delivered"}` plus delivery latency. `MainVerticle` wires the consumer only in the API role. `DeliveryConsumerTest` proves local-session frame delivery, no cross-replica write, and cancel precedence (3 tests). `StructuredLogger` now covers auth failures, authorization denials, rate limits, scheduling, delivery, websocket connect/reject, and startup; sensitive fields (`userId`, `email`, `title`, `body`, tokens, passwords, idempotency keys) are redacted. Backend suite: **122 tests, 0 failures**.

### Collector, dashboards, alerts

- [X] T093 [P] [US5] Create `k8s/observability/otel-collector.yaml`: OTLP/gRPC 4317 ClusterIP, memory limiter/batch/resource detection, tail sampling (100% errors, 10% success in production, 100% staging), and Google Cloud exporters with Workload Identity
- [X] T094 [P] [US5] Create `k8s/observability/servicemonitor.yaml` for optional 15-second `/metrics` scraping by each API/worker pod (endpoint not routed through public Ingress)
- [X] T095 [P] [US5] Write `ops/runbooks/alerting.md` mapping every alert to owner, escalation, dashboard, and runbook; this file must exist before T096 links dashboards and T097 links policies (FR-062)
- [X] T096 [P] [US5] Add the six dashboards from `contracts/telemetry.md` under `ops/grafana/dashboards/` (service, delivery, WebSocket, Temporal, data/events, security/cost) with links to the T095 runbook
- [ ] T097 [US5] Add Terraform alert policies in `infra/modules/observability/` for availability, delivery success/latency, worker backlog, Temporal failures, Pub/Sub age/errors, DB saturation, event-loop lag, WS auth, cert expiry, secret age, budget, and collector-down; each links the T095 runbook
- [X] T098 [US5] Add a Cloud Monitoring uptime check and SLO alerts in `infra/modules/observability/` for 99.9% availability, 99.5% delivery success, p95 delivery ≤5s, and 5-minute alert firing (SC-008)

**T093–T098 evidence (2026-12-05, updated 2026-12-08):** `k8s/observability/otel-collector.yaml` (OTLP, tail sampling, Workload Identity placeholder), `k8s/observability/servicemonitor.yaml` (15s in-cluster `/metrics`), `ops/runbooks/alerting.md`, six dashboards under `ops/grafana/dashboards/` (JSON parsed), Terraform uptime check plus availability/p95/certificate/DB/PubSub-age/event-loop/queue-depth/error alerts with runbook labels. T098 completes the SLO set with a PromQL delivery-success alert (99.5% over 30m, 300s duration, 60s evaluation) after removing the duplicate `delivered` counter increment from `PushWebSocketActivity` (the consumer owns the frame write and metric). T097 remains partial: worker backlog, Temporal failures, WS auth failures, secret age, collector-down lack a wired metric. T099–T101 remain blocked on staging/GCP.

### Measurement

- [ ] T099 [US5] Create `ops/load/k6-notifications.js` for schedule + WebSocket delivery, run it against staging as a pre-auth baseline, and record p95 delivery latency, delivery success, and availability in `ops/drills/load-test.md`; fail under 99.5% delivery or p95 >5s (SC-008)
- [ ] T100 [US5] Add `ops/load/verify-traces.mjs` to sample notifications in staging and query Cloud Trace by `notification.id`; record the percentage visible within one minute in `ops/drills/trace-coverage.md` as a pre-auth baseline; fail under 95% (SC-005)
- [ ] T101 [US5] Validate: enable `docker-compose.observability.yml`, confirm Prometheus/Grafana and collector-down startup, then in staging verify one trace, correlated redacted logs, unchanged metrics, and a deliberate alert firing within 5 minutes

**Checkpoint**: A notification is traceable end to end, telemetry failure is isolated, the metrics contract is intact, and SC-005/SC-008 have measured evidence.

---

## Phase 8: User Story 6 - Expose the public API safely (Priority: P2)

**Goal**: Public traffic is TLS 1.2+/HSTS, authenticated with OIDC bearer tokens (REST and WS), ownership-enforced, rate-limited, WAF-protected, and runs on private, default-deny, restricted-PSS infrastructure with rotating secrets.

**Independent Test**: From the internet, unauthenticated schedule/WS, cross-user access, and over-limit requests are rejected, the DB has no public address, while an authorized client completes the full flow.

### Tests first

- [X] T102 [P] [US6] Write `backend/src/test/java/com/notifications/auth/TokenVerifierTest.java` and `AuthHandlerTest.java` for RS256/issuer/audience/exp/iat/nbf/sub validation including clock skew, `401` with `WWW-Authenticate: Bearer`, `403` on `userId != sub`, `404` for another user's resource, bearer WS subprotocol, and rejection of query-string tokens
- [X] T103 [P] [US6] Write `backend/src/test/java/com/notifications/ratelimit/TokenBucketRateLimiterTest.java` for per-identity and per-IP buckets, burst behavior, `429` + `Retry-After`, WS handshake refusal, and two identities behind one shared IP not exhausting each other's identity bucket
- [X] T104 [P] [US6] Write `backend/src/test/java/com/notifications/api/CorsOriginTest.java` for allowed-origin preflight, unlisted REST origin rejection, WS `Origin` rejection, and exposed `Retry-After`

**T102–T104 tests (2026-12-05):** added 10 `TokenVerifierTest` cases, 10 `AuthHandlerTest` cases, 6 `TokenBucketRateLimiterTest` cases, and 5 `CorsOriginTest` cases. `mvn -Dtest=... test` is red only because the T106/T107/T108 production classes (`AuthContext`, `AuthException`, `AuthHandler`, `TokenVerifier`, `CorsPolicy`, `RateLimitDecision`, `TokenBucketRateLimiter`) do not exist yet. Awaiting T105 approval.

### Test approval gate

- [X] T105 [US6] **TEST APPROVAL GATE**: obtain explicit user approval of the tests in T102–T104 and the `403`/`404` ownership matrix in `data-model.md`; record approver/date in `specs/004-gcp-production-deployment/tasks.md`; T106–T111 are blocked until this gate passes

**T105 approval (2026-12-05):** approved by user (session) for T102–T104 tests and the `403`/`404` ownership matrix in `data-model.md`; T106–T111 unblocked.

### Backend security

- [X] T106 [P] [US6] Implement `backend/src/main/java/com/notifications/auth/AuthContext.java`, `JwksCache.java`, and `TokenVerifier.java` using Nimbus; cache JWKS with refresh on unknown `kid`
- [X] T107 [US6] Implement `backend/src/main/java/com/notifications/auth/AuthHandler.java` and apply it to every REST route and the WS upgrade in `NotificationVerticle.java`; derive owner from `sub` and enforce the ownership matrix in `data-model.md`
- [X] T108 [P] [US6] Implement `backend/src/main/java/com/notifications/ratelimit/RateLimitDecision.java` and `TokenBucketRateLimiter.java` with bounded expiry and no unbounded identity map
- [X] T109 [US6] Wire the CORS allowlist, `Authorization`/`Content-Type`/`Idempotency-Key` headers, `Retry-After` exposure, WS origin check, idle timeout, and frame/message limits in `NotificationVerticle.java` and `WebSocketSessionManager.java` (FR-042, FR-047, FR-055)
- [X] T110 [US6] Enforce cloud-only modes in `backend/src/main/java/com/notifications/config/AppConfig.java`: reject `AUTH_MODE=disabled`, `SERVICE_ROLE=all`, `DELIVERY_TRANSPORT=inmemory`, localhost DB/Temporal, plaintext Temporal, wildcard/HTTP CORS, and placeholders outside `APP_ENV=local` (FR-003, FR-046)
- [X] T111 [US6] Add ownership-filtered queries in `NotificationRepository.java` (detail/cancel/list/stats) and audit events for auth/authz/secret/admin outcomes in `StructuredLogger.java`; never log the token, subject, email, or requested `userId` (FR-054)

**T106–T111 evidence (2026-12-06):** `AuthContext`, `AuthException`, `JwksCache` (refresh on unknown `kid`, Google x509 fallback), `TokenVerifier` (RS256, issuer, audience, exp/nbf/iat, skew, `sub`), `AuthHandler` (REST + `bearer` WS subprotocol, no query tokens), `RateLimitDecision`/`TokenBucketRateLimiter` (bounded map, `Retry-After`), and `CorsPolicy` implemented. `NotificationVerticle` applies auth/CORS/limits to every REST route and the WS upgrade, calls `requireSelf` on schedule/list/stats/WS, and uses `findByIdAndUserId` for detail/cancel so foreign rows are 404. `MainVerticle` builds the verifier/JWKS cache/limiter from `AppConfig`; WS idle/frame/message limits come from `HttpServerOptions`. `AuthHandler` audits `auth_failure`/`authorization_denied` with route and reason only. `NotificationSecurityWiringTest` proves the verticle (not a hand-built router) enforces 401, 403, CORS headers, WS origin rejection, and 429 + `Retry-After`. Backend suite: **118 tests, 0 failures**. T110 verified in `AppConfig` (cloud rejects `SERVICE_ROLE=all`, disabled auth, inmemory transport, localhost DB/Temporal/OTLP, plaintext Temporal, wildcard/HTTP CORS, placeholders).

### Kubernetes security and edge

- [X] T112 [P] [US6] Create `k8s/base/namespace.yaml` with restricted Pod Security labels and `serviceaccounts.yaml` mapping api/worker/temporal/collector/ESO to least-privilege GCP service accounts via Workload Identity
- [X] T113 [P] [US6] Create `k8s/base/networkpolicies.yaml` with default-deny plus explicit API, worker, Temporal, database, ingress, DNS, and observability paths (FR-049)
- [X] T114 [P] [US6] Create `k8s/base/external-secrets.yaml` with `SecretStore`/`ExternalSecret` resources for DB password, CA, and OAuth secrets; no secret values committed (FR-009, FR-011)
- [X] T115 [US6] Create `k8s/base/ingress.yaml`, `backendconfig.yaml` (Cloud Armor, `timeoutSec: 3600`, health check), `frontendconfig.yaml` (HTTPS redirect, TLS 1.2 policy), and `managed-certificate.yaml`; delete `k8s/frontend.yaml` and the old frontend Ingress branch (FR-028, FR-045, FR-048)
- [X] T116 [US6] Add TLS 1.2+/HSTS behavior to the backend HTTP responses and the frontend nginx template, with plaintext refused/redirected at the edge; harden `k8s/base/backend-api-deployment.yaml`, `backend-worker-deployment.yaml`, and Temporal/collector workloads with non-root, `allowPrivilegeEscalation: false`, read-only root filesystem where possible, `seccompProfile: RuntimeDefault`, dropped capabilities, and requests/limits (FR-050)

**T112–T116 evidence (2026-12-06):** `k8s/base/` now holds namespace restricted-PSS labels for `notifications`/`temporal`; Workload Identity service accounts for api/worker/collector/ESO/temporal; default-deny NetworkPolicies with explicit DNS, ingress, Cloud SQL, Temporal, collector, and Google API paths; namespaced `SecretStore`/`ExternalSecret` for DB URL/user/password, CA, and both OAuth secrets; API/worker deployments with runAsNonRoot 10001, read-only root, no privilege escalation, dropped caps, RuntimeDefault seccomp, `/tmp` emptyDir, probes, requests/limits; API Service with BackendConfig/NEG annotations; BackendConfig (`timeoutSec: 3600`, Cloud Armor `notifications-<ENV>-armor`, `/health`); FrontendConfig HTTPS redirect + `notifications-<ENV>-tls12`; ManagedCertificate and Ingress for `/api`, `/ws`, `/health` only; PDB and CPU HPAs (API 2–10 at 60%, worker 1–5 at 70%). Deleted `k8s/frontend.yaml` and the frontend branch in `k8s/ingress.yaml`. Backend responses add HSTS/nosniff/frame-deny; frontend nginx keeps HSTS and adds `server_tokens off`. Collector uses the base service account and runs as 65532 with RuntimeDefault seccomp; Temporal deployment runs as 1000 without privilege escalation. All 23 YAML files parse; backend **118 tests, 0 failures**, frontend **63 tests**. Placeholders `<ENV>/<PROJECT_ID>/<BASE_DOMAIN>` are supplied by the staging/production overlays (T082). T117 remains blocked on GCP.
- [ ] T117 [US6] Validate staging security: HSTS/TLS, `401`/`403`/`404`/`429`, private Cloud SQL, Cloud Armor OWASP/flood blocks, restricted PSS, default-deny NetworkPolicies, digest-pinned images, ESO rotation without rebuild, a public Temporal UI probe returning no route, and a staging credential denied by production; use the quickstart test-user procedure for the two-user checks until T124 automates it

**Checkpoint**: The API is safe to expose publicly; every unauthenticated or cross-user path is rejected; infrastructure enforces least privilege and project isolation.

---

## Phase 9: User Story 7 - Release through CI/CD with security gates (Priority: P2)

**Goal**: Pull requests run tests, config validation, and secret/image/manifest/IaC scans; a merge deploys staging, runs E2E, and promotes the identical digest to production after manual approval, with rollback on failure and a defined patch timeline.

**Independent Test**: Open a PR with a fake secret and a privileged container — the pipeline blocks it. Merge a valid change, see staging deploy + E2E, approve production, and confirm the same digest is used. An overdue critical finding blocks promotion.

- [X] T118 [P] [US7] Create `.github/workflows/ci.yml` with backend `mvn -B verify`, frontend `npm ci && npm test && npm run build`, config fixtures, `gitleaks`, a PR-image Trivy scan failing on critical/high unless an approved exception is recorded, Syft SBOM, `terraform fmt -check`/`validate`, `kubeconform`, `conftest` over `infra/policies/`, and `actionlint`
- [X] T119 [P] [US7] Create `.github/workflows/build.yml` to build backend and frontend images once, push by digest to Artifact Registry, record provenance/SBOM, sign with cosign, and expose digests as outputs
- [X] T120 [P] [US7] Create `.github/workflows/cd-staging.yml`: WIF auth, `terraform apply`, migration Job, `kustomize` backend deploy, Cloud Run frontend deploy with the built digest, smoke checks, existing E2E, cross-replica WS, and rollback on failed smoke
- [X] T121 [P] [US7] Create `.github/workflows/cd-production.yml` with a protected GitHub Environment approval, reuse of the exact staging digests for backend and frontend, migration/deploy/smoke, and the same rollback path; never rebuild
- [X] T122 [P] [US7] Create `.github/workflows/scheduled-security.yml` for dependency, image, IaC drift (`terraform plan -detailed-exitcode`), and policy checks, creating dated remediation issues for critical/high findings
- [X] T123 [P] [US7] Add `.gitleaks.toml` (allowlist only generated fixtures, never real values) and any `kubeconform`/`conftest` configuration needed by T118
- [X] T124 [P] [US7] Create `e2e/scripts/seed-test-user.mjs` and `ops/runbooks/test-user.md` to create/rotate a dedicated staging Identity Platform test user from a Secret Manager-held password; document cleanup and never commit credentials
- [X] T125 [P] [US7] Implement `e2e/lib/auth.mjs` to obtain the test-user token from environment inputs without committing credentials, and add `--base-url`/`--token` flags to `e2e/run.mjs`
- [X] T126 [P] [US7] Update `e2e/lib/api.mjs` to attach bearer headers and `e2e/lib/ws.mjs` to use the `bearer` subprotocol; keep all existing scenarios working with auth disabled locally
- [X] T127 [US7] Write `ops/runbooks/vulnerability-patch.md` defining critical 7 calendar days, high 30 days, moderate 90 days, emergency 24 hours for exploited critical, and the approved-exception record; wire `.github/workflows/scheduled-security.yml` and `cd-production.yml` to block promotion when a critical/high finding is overdue and unexcepted (FR-052, FR-053)
- [X] T128 [US7] Document the required GitHub environment protection rules, WIF provider restrictions, and required reviewers in `ops/runbooks/ci-cd.md`; confirm no service-account key exists
- [ ] T129 [US7] Validate the pipeline: a fake-secret/privileged-container PR is blocked, an overdue critical finding blocks production, main deploys staging and passes E2E, production approval promotes the same backend/frontend digests, failed smoke keeps the previous revision, and logs mask secrets

**T118–T128 evidence (2026-12-06):** `.github/workflows/ci.yml` runs backend `mvn -B verify`, frontend install/test/build, gitleaks, PR image Trivy + Syft SBOM, `terraform fmt -check`/`validate`, conftest, kubeconform, kustomize builds, and actionlint. `build.yml` builds both images once, pushes to Artifact Registry, records provenance/SBOM, signs by digest with cosign, and uploads `image-digests.json`. `cd-staging.yml` uses WIF, applies Terraform with the frontend digest, runs the migration Job, deploys with `kubectl apply -k`, waits for rollouts, smokes `/health`, seeds/signs in the E2E test user, runs the existing E2E and cross-replica WS script, and rolls back deployments on failure. `cd-production.yml` requires the protected `production` environment, consumes the staging-verified artifact, scans both digests with Trivy before deploy, and never rebuilds. `scheduled-security.yml` runs dependency/image/IaC drift/policy scans daily and opens dated remediation issues. `.gitleaks.toml` and `.trivyignore` allow only fixtures/exceptions; `ops/security/exceptions.md` records approvals. T124–T126 add `e2e/lib/auth.mjs`, `e2e/scripts/seed-test-user.mjs`, `e2e/scripts/verify-cross-replica-ws.mjs`, `--base-url`/`--token`/remote mode without Docker, bearer REST headers, and the `bearer` WS subprotocol; local auth-disabled scenarios still run. Runbooks `test-user.md`, `vulnerability-patch.md`, and `ci-cd.md` cover seeding/rotation, patch SLAs plus promotion blocking, and GitHub/WIF protection. `actionlint` is clean; all workflow YAML parses; kustomize staging/production builds succeed with no placeholders; backend **118 tests**, frontend **63 tests** green. T129 remains blocked on real GitHub/GCP; cross-replica validation needs two test-user tokens. T082 is complete: kustomization, staging/production overlays, the migration Job, and the Temporal schema/namespace Jobs in CD rollout order are documented in the T075–T082 evidence.

**Checkpoint**: Releases are repeatable, gated, digest-pinned, patch-timeline-enforced, and reversible from the pipeline.

---

## Phase 10: User Story 8 - Recover, migrate, and roll back without losing schedules (Priority: P3)

**Goal**: Runbooks match the deployed topology; restore, failover, upgrade-rollback, and release-rollback drills produce recorded evidence; the Compose-to-staging-to-production cutover is phased with a tested reverse path.

**Independent Test**: Run the documented restore, failover, Temporal upgrade-rollback, and release-rollback drills in staging and roll back one release; no accepted schedule is lost and each step/evidence record is complete.

- [X] T130 [P] [US8] Write `ops/runbooks/temporal-failure.md` and `ops/runbooks/temporal-upgrade.md` with detection, impact, mitigation, ordered upgrade, compatibility checks, and chart/image rollback that preserves in-flight workflows
- [X] T131 [P] [US8] Write `ops/runbooks/database-failover.md` and `ops/runbooks/backup-restore.md` for app and Temporal instances, including restore-to-new-instance and RPO/RTO verification
- [X] T132 [P] [US8] Write `ops/runbooks/certificate-rotation.md` and `ops/runbooks/secret-rotation.md` covering cert-manager/ESO refresh, rollout, audit, and failed-rotation recovery
- [X] T133 [P] [US8] Write `ops/runbooks/websocket-incident.md` and `ops/runbooks/release-rollback.md` covering socket storms, cross-replica delivery failures, digest rollback, Cloud Run traffic rollback, image-pull failure, and schema compatibility
- [X] T134 [US8] Write `ops/runbooks/cutover.md` with the phased Compose → staging → production order (DNS, TLS, auth, frontend config), communication plan, and reverse path (FR-058, FR-063)
- [X] T135 [P] [US8] Write `ops/runbooks/regional-capacity.md` for quota exhaustion, regional degradation, node pressure, and frontend-before-backend recovery, with detection, mitigation, escalation, and rollback

**T130–T135 evidence (2026-12-07):** created `ops/runbooks/temporal-failure.md`, `temporal-upgrade.md`, `database-failover.md`, `backup-restore.md`, `certificate-rotation.md`, `secret-rotation.md`, `websocket-incident.md`, `release-rollback.md`, `cutover.md`, and `regional-capacity.md`, plus `ops/drills/evidence-template.md` covering the alert path, Temporal upgrade, restore, failover, release rollback, and cutover. Each runbook matches the deployed topology (Temporal Helm 1.8.0/server 1.32.2, Cloud SQL app + Temporal instances, cert-manager mTLS, ESO, Pub/Sub per-replica delivery, Cloud Run frontend) and states detection, impact, mitigation, verification, escalation, and rollback. T136–T141 remain blocked on real GCP/staging execution; the template is ready for their evidence.
- [ ] T136 [US8] Verify `ops/runbooks/alerting.md` and the Terraform alert policies from T097: every alert has owner, dashboard, runbook, escalation, and a tested 5-minute notification path; record the firing test in `ops/drills/evidence-template.md`
- [ ] T137 [US8] Run the Temporal upgrade-rollback drill: upgrade one patch with `infra/temporal/versions.env`, verify schema/namespace jobs and in-flight workflows, then roll back chart/images and confirm zero accepted-schedule loss
- [ ] T138 [US8] Run the restore drill in staging: app DB to a new instance (15m RPO / 4h RTO) and Temporal persistence (1h RPO / 8h RTO), verify counts/history/namespace, and record evidence in `ops/drills/evidence-template.md`
- [ ] T139 [US8] Run the failover drill: delete Temporal/API/worker pods and fail over both Cloud SQL instances; confirm zero accepted-schedule loss and recovery within objective (FR-061)
- [ ] T140 [US8] Run the release rollback drill: `kubectl rollout undo` API/worker and shift Cloud Run traffic to the previous frontend revision within 30 minutes; confirm schema compatibility and record digests/migration versions (FR-060)
- [ ] T141 [US8] Run the phased staging cutover from an empty staging project and the full E2E suite with the Identity Platform test user; measure provisioning-to-healthy-deploy ≤90 minutes (SC-001), rerun trace coverage ≥95% within one minute after auth/security are enabled (SC-005), and rerun the k6 load test for availability/delivery/p95 after auth/security are enabled (SC-008); attach all three results to `ops/drills/evidence-template.md`

**Checkpoint**: Every failure mode in the spec has a tested runbook and recorded evidence; the cutover, Temporal upgrade, and release rollback are reversible.

---

## Phase 11: Polish & Cross-Cutting Concerns

- [X] T142 [P] Update `README.md` with the production architecture, environment promotion flow, and links to `specs/004-gcp-production-deployment/quickstart.md`, `infra/README.md`, and the runbooks; remove single-instance/manual-SQL guidance
- [X] T143 [P] Reconcile `contracts/configuration.md`, `contracts/openapi.yaml`, `backend/src/main/resources/contracts/openapi.yaml`, Compose env, Kustomize env, and the Cloud Run module env; delete every unused setting (`REDIS_URL`, `OPENAPI_PORT`, `OPENAPI_CONTRACT_PATH`)
- [ ] T144 [P] Run the full local gate: `cd backend && mvn -B verify`, `cd frontend && npm ci && npm test`, `node e2e/run.mjs`, `terraform fmt -check -recursive`, `terraform validate` in both env roots, `kubectl kustomize k8s/overlays/staging`, `kubectl kustomize k8s/overlays/production`, and `actionlint`

**T144 local-gate evidence (2026-12-07):** backend `mvn -B verify` BUILD SUCCESS with **122 tests**; frontend `npm ci && npm test -- --run` **63 tests**; local `node e2e/run.mjs` **PASS** (happy-path, idempotent-duplicate, cancel-before-delivery, cancel-after-delivery, offline-then-reconnect, temporal-unavailable); `terraform fmt -check -recursive infra` clean; kustomize builds for staging and production succeed (50 resources each); actionlint clean. `terraform validate` in both env roots remains blocked because the provider registry is unreachable from this environment (HashiCorp downloads are geo-blocked); CI runs it, but no local result exists. T144 stays unchecked until `terraform validate` can run.
- [X] T145 [P] Run `gitleaks detect` over the repository and built images' config, scan committed manifests and Terraform state for placeholders/secrets, and fix every finding (SC-002)

**T142/T143/T145 evidence (2026-12-07):** `README.md` now documents the production architecture (Identity Platform, Pub/Sub fan-out, Cloud SQL, OTel, GKE + Cloud Run, digest promotion) and links the quickstart, `infra/README.md`, and runbooks; single-instance/manual-SQL guidance removed. Both OpenAPI copies are identical v1.2 (bearer security, 401/403/404/429, `x-websocket-auth`); `contracts/configuration.md`, Compose, Kustomize configmap, and Cloud Run env were reconciled and `REDIS_URL`/`OPENAPI_PORT`/`OPENAPI_CONTRACT_PATH` have no live references. `gitleaks detect --config .gitleaks.toml --redact` scanned 25 commits with no leaks; `*.tfvars` is gitignored; no Terraform state exists in the tree; overlays contain no `<...>` placeholders; manifests reference Secret Manager via ESO only. Built-image scans run in CI (`image-scan`/`scheduled-security`); no images were built during this local pass.
- [ ] T146 Validate the complete `specs/004-gcp-production-deployment/quickstart.md` (local, staging, security, trace, load, failover, rollback, restore, production promotion) and record pass/fail evidence in `ops/drills/evidence-template.md`
- [X] T147 Final constitution review: TDD evidence and signed test-approval gates, durable orchestration, fail-fast with no orphan rows, idempotent scheduling, cancel precedence, no silent fallbacks, unchanged metrics/API contracts, and no secret in git/images/manifests

**T147 constitution review (2026-12-07):** TDD gates T040, T052, T067, T087, and T105 are recorded with approver/date. Durable orchestration is Temporal-backed with Pub/Sub per-replica fan-out; `DeliveryConsumer` marks delivered under the repository row lock so cancel wins. Fail-fast/no-orphan behavior is covered by startup, zero-orphan 503, and delivery/cancel race tests; scheduling is idempotency-key guarded. No silent local fallback exists in cloud config (`AppConfig` rejects disabled auth, in-memory transport, localhost endpoints, plaintext Temporal, wildcard/HTTP CORS, and placeholders). Metrics and OpenAPI contracts are unchanged and covered by contract tests. Backend **122 tests**, frontend **63 tests**, both green; `mvn -B verify` BUILD SUCCESS. No secret is committed (gitleaks clean; manifests use ESO). Exceptions: T144 cannot run `terraform validate` locally (provider registry geo-blocked) and T146 needs real staging/GCP; both stay unchecked.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies; start immediately. T005 creates the evidence template every validation task uses.
- **Foundational (Phase 2)**: Depends on Setup; blocks every user story. Tests T007–T009 and gate T010 precede implementation T011–T018. T011 (AppConfig) must precede T012 and all backend stories; T013 (migrations) must precede T014.
- **US1 (Phase 3)**: Can start after Foundational in parallel with US2/US3 coding. Policy gate T033 precedes T036/T037. The deployed-health check moves to T083.
- **US2 (Phase 4)**: Depends on Foundational (T011–T018). Gate T040 precedes T041–T047. Unblocks US3, US4, US6.
- **US3 (Phase 5)**: Frontend code can be written in parallel with US2, but T062 deploy needs US1 T027/T030 and T061; T063 needs a running backend. Gate T052 precedes T053–T061.
- **US4 (Phase 6)**: Depends on US2 and Foundational T014–T017. Gate T067 precedes T068–T074. T083 is the first real staging deploy and unblocks US5 T101, US6 T117, and US8 drills.
- **US5 (Phase 7)**: Depends on US4 T083 for staging data and on US1 T028 for retention/alert resources. Gate T087 precedes T088–T092. T096 must precede T097.
- **US6 (Phase 8)**: Depends on US2 for routing and US1 for network/load-balancer/secrets/Cloud Run modules; can overlap US4/US5. Gate T105 precedes T106–T111. T117 needs T083.
- **US7 (Phase 9)**: Depends on US1–US6 because every gate and deploy step targets them. T120/T121 deploy both backend and frontend; T124 precedes T125; T127 precedes T129's overdue-finding check.
- **US8 (Phase 10)**: Depends on US7 for automated deploys and on all prior stories for the drills.
- **Polish (Phase 11)**: Depends on every desired story being complete.

### User Story Completion Order

```text
Foundational ──┬── US1 (environment + Cloud Run module) ──────────────┐
               ├── US2 (backend config) ──┬── US3 (frontend + deploy) ──┤
               │                         ├── US4 (Temporal + first deploy) ──┤
               │                         └── US6 (security) ───────────┤
               │                              US5 (telemetry + measurement) ─┤
               └─────────────────────────────────────────────────────────────┴── US7 (CI/CD) ── US8 (recovery)
```

US1 and US2 are the MVP pair; US3, US4, and US6 make the public product usable; US5 proves operability and measures SC-005/SC-008; US7 automates release; US8 proves recovery.

### Within Each Story

- Tests first and failing before implementation; the `TEST APPROVAL GATE` task records explicit user approval before any implementation task in that phase.
- Models/interfaces before services; services before endpoints/manifests.
- Every backend slice ends with `mvn test` green; every frontend slice with `npm test` green.
- Keep `NotificationDeliveryWorkflow` and its activity interfaces unchanged (research decision 21).

### Parallel Opportunities

- Setup: T003, T004, T005.
- Foundational: T006/T008/T009 tests; T016/T018 and T017 after interfaces.
- US1: T019–T029 are independent module directories; T030/T031 wait for the modules; T034/T035 are documentation and can run beside them.
- US2: T038/T039 tests; T044 (Dockerfile) parallel with T045/T046 (Compose).
- US3: T049–T051 tests; T053/T054; T059/T060.
- US4: T064–T066 tests; T075–T080 Temporal assets; T081/T082 manifests.
- US5: T085/T086 tests; T093–T096 collector/dashboards/alerting docs; T099/T100 measurement scripts.
- US6: T102–T104 tests; T106/T108; T112–T114 Kubernetes security files.
- US7: T118–T126 workflows, test-user tooling, and E2E are separate files.
- US8: T130–T133 and T135 runbooks are separate files.

---

## Parallel Example: User Story 1

```bash
# Launch the independent Terraform modules together:
Task: "Create infra/modules/network/"
Task: "Create infra/modules/gke/"
Task: "Create infra/modules/cloudsql/"
Task: "Create infra/modules/artifact-registry/"
Task: "Create infra/modules/secrets/"
Task: "Create infra/modules/identity-platform/"
Task: "Create infra/modules/load-balancer/"
Task: "Create infra/modules/cloud-run/"
Task: "Create infra/modules/observability/"
Task: "Create infra/modules/budget/"
```

## Parallel Example: User Story 4

```bash
# Temporal assets do not touch application code:
Task: "Create infra/temporal/versions.env"
Task: "Create infra/temporal/values-staging.yaml and values-production.yaml"
Task: "Create k8s/temporal/schema-job.yaml"
Task: "Create k8s/temporal/namespace-job.yaml"
Task: "Create k8s/temporal/mtls.yaml"
Task: "Create k8s/temporal/temporal-ui.yaml"
```

---

## Implementation Strategy

### MVP First

1. Complete Phase 1 (Setup).
2. Complete Phase 2 (Foundational), including the test-approval gate.
3. Complete US1 (Phase 3) to provision staging and the Cloud Run module.
4. Complete US2 (Phase 4) to build and validate the backend locally.
5. **STOP and VALIDATE**: quickstart sections 2.1, 2.4, and the Terraform provisioning check. This is the smallest environment/backend increment; the first staging deploy (T083) follows US4 because it needs Temporal and the K8s manifests.

### Incremental Delivery

1. Setup + Foundational → shared core green with approved tests.
2. US1 + US2 → provisioned staging + buildable backend (MVP).
3. US3 → independent SPA on Cloud Run with domain mapping and sign-in.
4. US4 → durable Temporal + first staging deployment + cross-replica delivery.
5. US6 → safe public exposure.
6. US5 → end-to-end traces, dashboards, alerts, and SC-005/SC-008 measurements.
7. US7 → automated gated promotion and patch timeline.
8. US8 → drills, runbooks, and phased cutover with SC-001/SC-005/SC-008 evidence.

### Parallel Team Strategy

- Team A: US1 Terraform modules (including Cloud Run), then US7 workflows.
- Team B: US2 backend config/image, then US4 delivery/Temporal/first deploy.
- Team C: US3 frontend runtime/auth/Cloud Run deploy, then US5 instrumentation/measurement.
- Team D: US6 security/manifests after US2, then US8 runbooks/drills.
- Integrate at the Phase 6 checkpoint and again before US7.

---

## Notes

- [P] tasks touch different files and have no incomplete dependency.
- Tests are mandatory by constitution, not optional sample tasks. No implementation task may start before its phase's `TEST APPROVAL GATE` is signed.
- Never merge with a red `mvn test` or `npm test`.
- Commit after each task or logical group; do not mix infra modules and app changes in one commit.
- Stop at each checkpoint to validate the story independently.
- `spec-impl/` is an untracked scratch copy and is intentionally excluded from every task.
