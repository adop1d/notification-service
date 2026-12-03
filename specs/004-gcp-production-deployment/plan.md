# Implementation Plan: Google Cloud Production Deployment

**Branch**: `004-gcp-production-deployment` | **Date**: 2026-12-02 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/004-gcp-production-deployment/spec.md`

## Summary

Deploy the existing Java/Vert.x notification service and React SPA to Google Cloud without changing the successful REST or WebSocket contracts. The backend and self-hosted Temporal run on GKE Standard; the frontend runs on Cloud Run; both use managed HTTPS. PostgreSQL moves to private Cloud SQL, live delivery fans out through Cloud Pub/Sub, Identity Platform supplies sign-in and OIDC tokens, and OpenTelemetry exports through a Collector. Terraform, Kustomize/Helm, Flyway, and GitHub Actions make the environments reproducible and promote the same scanned image digests from staging to production.

Plan-time baseline corrections (verified 2026-12-02):

- The feature branch is `004-gcp-production-deployment`; the plan was created from `main` before the branch was switched.
- The backend has no authentication, no Flyway, no Pub/Sub client, and no initialized telemetry. `MainVerticle` always starts both API and worker roles; HTTP is hardcoded to `8080`, and the OpenAPI server to `8081`.
- Delivery and cancellation coordination use an in-memory `NotificationLockRegistry`; WebSocket sessions and connection checks are local to one process.
- The frontend uses relative API URLs and an nginx `/api` + `/ws` proxy. It has no sign-in UI, no runtime configuration, and runs nginx as root on port 80.
- Redis is defined in Compose but unused. `.gitignore` currently excludes `Dockerfile*`, `.env*`, and `package-lock.json`, so build inputs are not reproducible from git.
- There is no Terraform, no GitHub Actions workflow, and the existing Kubernetes manifests are single-instance, mutable-image, no-security-context manifests.
- `spec-impl/` is an untracked duplicate scratch copy and is not part of this plan.

## Technical Context

**Language/Version**: Java 21 (backend); JavaScript ES2022 + React 19.1 (frontend); HCL with Terraform 1.9+; YAML for Kubernetes, Helm values, and GitHub Actions; Bash for container entrypoints and runbook helpers.

**Primary Dependencies**: Vert.x 4.5.11, Temporal Java SDK 1.37.0, `io.temporal:temporal-opentelemetry:1.37.0`, PostgreSQL JDBC 42.7.3, HikariCP, Flyway 10 with `flyway-database-postgresql`, Google Cloud Pub/Sub Java client, Nimbus JOSE + JWT, OpenTelemetry SDK 1.38.0 and JDBC instrumentation, Jackson 2.17.2; React 19.1, Vite 6, Firebase JS SDK and FirebaseUI; Terraform Google provider, Temporal Helm chart, Kustomize, cert-manager, External Secrets Operator, OpenTelemetry Collector, Cloud Armor, Cloud CDN (reserved for a later release), IAP.

**Storage**: Cloud SQL for PostgreSQL 16 with private IP only. Separate app and Temporal instances in production; the app database holds `notifications` and `websocket_presence`; the Temporal instance holds `temporal` and `temporal_visibility`. GCS stores Terraform state (versioned, locked, one prefix per environment). Artifact Registry stores immutable image digests and SBOM attestations. Secret Manager stores database passwords and OAuth/provider credentials.

**Testing**: JUnit 5 + Vert.x JUnit 5 for backend unit and integration tests; Testcontainers PostgreSQL for migration and row-lock coordination tests; Vitest + jsdom + React Testing Library for the SPA; the existing dependency-free Node E2E runner extended with Identity Platform token acquisition and run against staging; `terraform validate` + `terraform plan`, `kubeconform`, `conftest`/OPA, `gitleaks`, Trivy, Syft, and `actionlint` in CI; provisioning timing for SC-001, trace sampling for SC-005, and a k6 load test for SC-008 against staging; scheduled restore, failover, and rollback drills in staging.

**Target Platform**: Google Cloud, single region (`us-central1` baseline, configurable), with two isolated projects: `staging` and `production`. GKE Standard runs the backend API, backend worker, Temporal, the Collector, ESO, and cert-manager. Cloud Run runs the frontend. GKE Ingress with a managed certificate and Cloud Armor fronts the API; Cloud Run domain mapping with a managed certificate fronts the SPA. Local development remains Docker Compose.

**Project Type**: Web service + single-page application + infrastructure/operations. Existing repository layout is retained and extended; no new application runtime or language is introduced.

**Performance Goals**: 99.9% monthly availability; ≥99.5% notification delivery success; p95 delivery within 5 seconds of `scheduledAt`; alerts within 5 minutes; ≥95% of notifications visible as one trace within 1 minute; environment creation under 90 minutes; rollback within 30 minutes; app database RPO 15 minutes / RTO 4 hours; Temporal RPO 1 hour / RTO 8 hours.

**Constraints**: Preserve `POST/GET/DELETE /api/v1/notifications`, `GET /api/v1/notifications/stats`, and `/ws/notifications?userId=` success payloads and status codes. Add only documented `401`, `403`, `404` (non-owned resource, no existence leak), `429`, and retry responses. No secret in git, images, or manifests. TLS 1.2+ and HSTS on public endpoints. No public database endpoint. Restricted Pod Security Standards, non-root, read-only root filesystems, default-deny NetworkPolicies. Single region, no active-active. Redis is removed. Local Compose must start with one command and no cloud credentials.

**Scale/Scope**: Low-to-moderate initial traffic: API 2–10 replicas, worker 1–5 replicas, frontend 1–10 instances; small Cloud SQL tiers sized from the initial load test; two cloud environments plus local; eight user stories and 69 functional requirements; no product data-model change beyond an ephemeral presence table and Flyway metadata.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle / gate | Assessment |
|---|---|
| I. Durable Orchestration | **PASS**. Temporal remains the only scheduler. Pub/Sub is a transport for a delivery attempt, not a replacement for Temporal. Accepted schedules and workflow history stay in Temporal/PostgreSQL; the workflow definition, task queue, signals, and activity interfaces remain compatible. |
| II. Test-First (TDD) | **PASS**. Config validation, auth/ownership, rate limiting, presence, Pub/Sub fan-out, row-lock delivery, and migration tests are written before implementation and explicitly approved by the user at each phase's test-approval gate. `mvn test` and `npm test` remain mandatory per slice. |
| III. Fail-Fast on Infrastructure Unavailability | **PASS**. Startup validates the complete config and dependency connectivity before opening a listener. Temporal or PostgreSQL unavailability returns a clear `503` and creates no notification row. No silent in-memory fallback exists outside the explicit local mode. |
| IV. Idempotent Scheduling | **PASS**. The existing `Idempotency-Key` behavior is unchanged. Pub/Sub at-least-once delivery is made harmless by the conditional `status = 'sending'` update under a row lock; duplicate events cannot produce duplicate writes. |
| V. Cancel-Precedence | **PASS**. Cancel and delivery contend on the same database row. A delivery locks the row, verifies `sending`, writes to the local socket, and marks `delivered`; cancel wins if it acquires the row first. Once the write completes, cancel sees `delivered` and is rejected. The in-memory lock registry is removed. |
| Technology Stack & Deployment | **PASS**. Java 21, Vert.x 4.5.11, Temporal 1.37.0, and PostgreSQL 16 are retained. Production runs API and worker roles from one image, independently scaled, as amendment 2.0.0 requires. Pub/Sub fan-out replaces process-local delivery; Redis is removed. |
| Development Workflow & Quality Gates | **PASS**. The OpenAPI contract remains the REST/WS authority and gains the auth/error delta. Structured JSON logs and the Prometheus endpoint keep their names, types, labels, and semantics; OTel is initialized per FR-030..037 and constitution amendment 2.1.0, without a second Prometheus registry. Workflow changes, if any, use Temporal versioning/draining. |
| Governance | **PASS**. Amendment 2.0.0 authorizes the API/worker split, Pub/Sub fan-out, and shared DB coordination. Amendment 2.1.0 (2026-12-02) reconciles the observability clause with FR-030..037: the OpenTelemetry SDK is initialized in staging and production, exported through the Collector, and the Prometheus contract is unchanged. This plan adds no conflicting principle. |

**Post-design re-check**: **PASS**. The design keeps the successful API/WS shapes, local Compose behavior, and workflow contract. The added complexity is required by the production requirements: a separate frontend origin, durable Temporal, OIDC auth, cross-replica delivery, observability, and reproducible infrastructure. No unresolved clarification remains.

## Project Structure

### Documentation (this feature)

```text
specs/004-gcp-production-deployment/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 validation guide
├── contracts/
│   ├── configuration.md # Backend/frontend configuration and secret contract
│   ├── openapi.yaml     # REST/WS contract delta with auth and error responses
│   ├── delivery-events.md # Pub/Sub event and subscription contract
│   └── telemetry.md     # Trace, log, metric, and sampling contract
└── tasks.md             # generated task list
```

### Source Code (repository root)

```text
backend/
├── pom.xml                                      # Flyway, HikariCP, Pub/Sub, Nimbus, OTel plugin
├── Dockerfile                                   # committed non-root runtime image
└── src/main/java/com/notifications/
    ├── MainVerticle.java                        # config validation, role selection, graceful drain
    ├── config/
    │   └── AppConfig.java                       # typed env contract + aggregated validation errors
    ├── auth/
    │   ├── AuthContext.java
    │   ├── AuthHandler.java                     # bearer parsing, 401/403 mapping
    │   ├── JwksCache.java
    │   └── TokenVerifier.java                   # Identity Platform RS256/iss/aud/exp validation
    ├── ratelimit/
    │   ├── RateLimitDecision.java
    │   └── TokenBucketRateLimiter.java          # per identity/IP, bounded expiry
    ├── delivery/
    │   ├── DeliveryBus.java
    │   ├── DeliveryEvent.java                   # notificationId, attempt only; no userId
    │   ├── LocalDeliveryBus.java                # explicit local-only transport
    │   └── PubSubDeliveryBus.java               # per-replica subscription + publish
    ├── persistence/
    │   ├── DataSourceFactory.java               # Hikari + private Cloud SQL
    │   ├── NotificationRepository.java          # row-lock delivery, ownership queries
    │   └── WebSocketPresenceRepository.java     # global connection presence
    ├── websocket/
    │   └── WebSocketSessionManager.java         # local sessions + presence registration
    ├── observability/
    │   ├── MetricsRegistry.java                 # existing names/types/labels preserved
    │   ├── StructuredLogger.java                # trace/span fields + redaction
    │   └── Telemetry.java                       # initialized OTel SDK + temporal plugin
    ├── api/
    │   ├── NotificationVerticle.java            # auth, CORS, rate limits, ownership
    │   └── OpenAPIHandler.java                  # served on the main HTTP port
    └── temporal/activities/
        ├── CheckConnectionActivity.java         # global presence lookup
        └── PushWebSocketActivity.java           # publish + poll terminal row state
└── src/main/resources/
    ├── contracts/openapi.yaml
    └── db/migration/
        ├── V1__baseline.sql
        └── V2__websocket_presence.sql
└── src/test/java/com/notifications/           # config, auth, rate limit, delivery, persistence

frontend/
├── Dockerfile                                   # node build → nginx-unprivileged runtime
├── nginx.conf.template                          # ${PORT}, no proxy, cache rules
├── docker-entrypoint.d/40-runtime-config.sh     # writes /tmp/config.js from env
├── index.html                                   # loads /config.js before the bundle
└── src/
    ├── config.js                                # reads window.__APP_CONFIG__ and validates
    ├── auth/
    │   ├── AuthProvider.jsx                     # Firebase/Identity Platform session
    │   ├── SignInGate.jsx                       # FirebaseUI: Google, email/password, GitHub
    │   └── firebaseui-theme.css                 # scoped brand theme for FirebaseUI
    ├── api.js                                   # absolute base URL + bearer token
    ├── useNotificationSocket.js                 # absolute WSS + bearer subprotocol
    └── App.jsx                                  # authenticated userId; no manual user input
└── tests/                                       # config/auth/API/socket tests

infra/
├── bootstrap/                                   # project APIs, state bucket, WIF, bootstrap IAM
├── modules/
│   ├── network/                                 # VPC, subnets, PSA, NAT, firewall, DNS
│   ├── gke/                                     # private regional cluster, node pools, WI
│   ├── cloudsql/                                # app + Temporal instances, backups, PITR
│   ├── artifact-registry/                       # immutable tags, scanning, retention
│   ├── secrets/                                 # Secret Manager + IAM + ESO bindings
│   ├── identity-platform/                       # Google, email/password, GitHub providers
│   ├── load-balancer/                           # static IP, managed cert, Cloud Armor, SSL policy
│   ├── cloud-run/                               # frontend service, IAM, env, domain mapping, traffic
│   ├── observability/                           # dashboards, alerts, log/trace retention
│   └── budget/                                  # budget + 80%/120% alerts
├── envs/
│   ├── staging/                                 # backend.tf, terraform.tfvars
│   └── production/
└── temporal/
    ├── values-staging.yaml
    ├── values-production.yaml
    └── versions.env                             # pinned chart + server/admin-tools images

k8s/
├── base/
│   ├── namespace.yaml                           # restricted PSS labels
│   ├── serviceaccounts.yaml                     # api, worker, temporal, collector, ESO
│   ├── backend-api-deployment.yaml
│   ├── backend-worker-deployment.yaml
│   ├── backend-service.yaml
│   ├── backendconfig.yaml                       # Cloud Armor, timeout 3600s
│   ├── frontendconfig.yaml                      # HTTPS redirect, TLS policy
│   ├── managed-certificate.yaml
│   ├── ingress.yaml                             # api.<env>.<base-domain>
│   ├── external-secrets.yaml
│   ├── networkpolicies.yaml
│   ├── pdb.yaml
│   ├── hpa.yaml
│   └── kustomization.yaml
├── overlays/
│   ├── staging/                                 # digest, replicas, env, domain
│   └── production/
├── temporal/
│   ├── schema-job.yaml                         # temporal-sql-tool update before rollout
│   ├── namespace-job.yaml                      # namespace + retention
│   ├── mtls.yaml                               # cert-manager issuers/certificates
│   └── temporal-ui.yaml                        # internal + IAP
└── observability/
    ├── otel-collector.yaml                     # OTLP in, googlecloud out, tail sampling
    └── servicemonitor.yaml                     # optional Prometheus scrape

ops/
├── runbooks/                                    # failure, upgrade, rotation, rollback, cutover, patch
├── drills/evidence-template.md                  # drill evidence record
└── load/k6-notifications.js                     # SC-005/SC-008 measurement

.github/workflows/
├── ci.yml                                       # tests, scans, IaC/manifest validation
├── build.yml                                    # build once, SBOM, sign, digest output
├── cd-staging.yml                               # migrate, deploy, smoke, E2E
├── cd-production.yml                            # manual approval, same digest
└── scheduled-security.yml                       # dependency/IaC drift/vulnerability scans

e2e/
├── run.mjs                                      # existing scenarios + --base-url/--token
├── scripts/
│   └── seed-test-user.mjs                       # staging Identity Platform test user
└── lib/
    ├── auth.mjs                                 # Identity Platform test-user token
    ├── api.mjs
    ├── ws.mjs                                   # bearer subprotocol support
    └── docker.mjs
```

**Structure Decision**: Keep the existing `backend/` and `frontend/` application split, and add top-level `infra/`, `.github/workflows/`, and expanded `k8s/`, `e2e/`, and `ops/` trees. The backend remains one Maven module and one image with a `SERVICE_ROLE` switch. The frontend moves from the Compose nginx proxy to a standalone Cloud Run image with runtime configuration; the `infra/modules/cloud-run/` module owns its service, runtime environment, domain mapping, IAM, and traffic allocation. Temporal is deployed from its pinned Helm chart into the `temporal` namespace; application manifests use Kustomize base/overlays. `k8s/frontend.yaml` and the frontend branch of the old Ingress are removed when Cloud Run takes over.

## Implementation Strategy

Each slice begins with failing tests or a failing validation, explicit user approval of those tests at the phase gate, then the smallest change that makes them pass. No slice is merged with a failing `mvn test` or `npm test`.

1. **Repository and contract baseline** — commit Dockerfiles, `package-lock.json`, and the frontend nginx template; remove Redis from Compose, manifests, config, and README; fold OpenAPI onto the main HTTP port; write `contracts/configuration.md` and the test matrix for config/auth. This is a prerequisite for every later image and CI job.
2. **Configuration and identity** — introduce `AppConfig` with aggregated validation errors and cloud/local modes; add Identity Platform token verification, ownership checks on every REST/WS path, CORS/WS origin validation, and the per-identity/IP rate limiter with `Retry-After`. Tests cover missing/blank/placeholder values, startup before listener, `401/403/429`, and `AUTH_MODE=disabled` rejection in cloud.
3. **Persistence and migrations** — add HikariCP and Flyway, convert the schema to `V1__baseline.sql` (idempotent for existing volumes) and add `V2__websocket_presence.sql`; add the one-shot migration service to Compose and the Kubernetes migration Job; add separate app/migrator database users in cloud. Tests cover migration convergence and row-lock delivery/cancel races.
4. **Cross-replica delivery** — introduce `DeliveryBus` with an explicit local implementation and Pub/Sub implementation; each API replica creates a per-replica subscription, registers presence, and writes only local sessions. `PushWebSocketActivity` publishes a minimal event and polls the row for a terminal state; `CheckConnectionActivity` reads global presence. Remove `NotificationLockRegistry` and add duplicate-event/cancel-race tests.
5. **Frontend runtime and sign-in** — add the runtime `config.js` contract, absolute API/WS URLs, bearer subprotocol, FirebaseUI gate for Google/email-password/GitHub, a scoped `firebaseui-theme.css` brand theme (no separate auth frontend), and the non-root `$PORT` Cloud Run image. Tests cover missing config, sign-in gating, token attachment, WSS derivation, and unchanged success payloads.
6. **Observability** — initialize the OTel SDK from `AppConfig`, attach the Temporal `OpenTelemetryPlugin`, wrap JDBC with the DataSource instrumentation, add HTTP/WS/Pub/Sub spans, add trace/span fields and redaction to logs, and deploy the Collector with Cloud Trace/Logging/Monitoring exporters. Keep the existing Prometheus registry and names. Tests cover trace propagation, redaction, and telemetry failure isolation.
7. **Infrastructure and platform security** — Terraform modules for projects/APIs, network/PSA, private GKE, Cloud SQL (app + Temporal), Artifact Registry, Secret Manager/ESO, Identity Platform, load balancer/managed cert/Cloud Armor, the frontend Cloud Run service/IAM/domain mapping, budget alerts, and observability resources. Install cert-manager, ESO, and Temporal with pinned versions; run schema and namespace Jobs; expose Temporal UI only through IAP; apply restricted PSS, NetworkPolicies, PDB/HPA, and digest-pinned workloads.
8. **CI/CD and promotion** — GitHub OIDC/WIF, protected environments, build-once digest, SBOM/signature/scan gates, Terraform plan/apply, migration Job, Kustomize and Cloud Run deploy, smoke, existing E2E, and staging-to-production promotion with manual approval. Failed smoke keeps the previous revision; rollback is tested.
9. **Staging proof and operations** — run the first manual staging deploy after the manifests land, then the full E2E suite against staging with a real Identity Platform test user, cross-replica WS test, trace verification, config failure proof, rate-limit proof, k6 load measurement, Temporal/Cloud SQL failover drill, restore drill, and rollback drill. Record evidence and finish the runbooks and alert ownership.

## Complexity Tracking

> The constitution has no numeric complexity ceiling. The rows below are the deliberate additions that a reviewer should scrutinize; each is required by a named requirement and has a simpler alternative that does not meet it.

| Addition | Why needed | Simpler alternative rejected because |
|---|---|---|
| API/worker split with Pub/Sub fan-out | FR-013..022 and amendment 2.0.0 require independent scaling and cross-replica WebSocket delivery. | A single process cannot hold every user's socket or scale the worker independently. One shared Pub/Sub subscription delivers each event to only one replica, not every replica. |
| Per-replica Pub/Sub subscription | Pub/Sub fan-out to every API replica requires a subscription per replica; the worker publishes once. | A broadcast primitive does not exist in Pub/Sub; Redis pub/sub is explicitly out of scope, and a single subscription fails the "only the holder writes" guarantee at scale. |
| Dedicated Temporal Cloud SQL + Helm/schema Jobs | FR-013..022 require mTLS, pinned versions, ordered schema upgrades, backups, and isolation from app data. | The current auto-setup container and shared database cannot satisfy production upgrades, mTLS, or recovery objectives. Temporal Cloud is explicitly out of scope. |
| Identity Platform + app-level JWT verification | FR-045..055 require Google, email/password, and an additional provider, with no separate auth service. | Building password reset/MFA/brute-force handling is out of scope and riskier. IAP alone cannot own application user identity or WebSocket authorization. |
| Flyway migration Job + separate migrator user | FR-061 and FR-063 require versioned, locked, backward-compatible migrations before rollout. | Starting migrations inside every app replica races and requires DDL rights in the runtime user. The current init SQL has no version history or lock. |
| Cloud Armor + app rate limiting | FR-052/FR-053 require WAF/DoS protection and per-identity/IP limits with retry hints. | Cloud Armor cannot see the authenticated subject; app-only limits cannot absorb volumetric attacks before they reach GKE. |
| OTel Collector + Temporal plugin | FR-030..037 require one end-to-end trace and non-blocking export. | Direct exporters duplicate Temporal/client instrumentation, and a blocking exporter would couple request latency to telemetry availability. |
| Separate frontend Cloud Run service | FR-038..044 require independent release, runtime configuration, and another origin. | The current nginx proxy and build-time relative URLs couple frontend and backend releases and cannot move to another origin. |
| Terraform + Kustomize/Helm | FR-023..029 require reproducible, idempotent, isolated environments. | Console/script setup cannot prove convergence, teardown scope, or drift. |

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| Pub/Sub fan-out semantics are easy to get wrong: a single subscription load-balances, it does not broadcast. | Use one subscription per API replica with a deterministic pod-name ID, expiry policy, and startup/shutdown lifecycle; load-test with two replicas; document the contract in `contracts/delivery-events.md`. |
| Identity Platform provider setup (Google OAuth client, GitHub OAuth app, authorized domains) spans Terraform and provider consoles. | Treat provider-console creation as a documented one-time bootstrap outside per-environment provisioning; seed client IDs/secrets into Secret Manager from stdin (never Terraform state), parameterize authorized domains, reference secret names from Terraform, and test all three sign-in methods in staging E2E. |
| The first staging deployment must happen before the CI/CD workflows exist. | Run it as an explicit manual task after the Kustomize overlays and Cloud Run module land; record the digests and commands, then replace it with `cd-staging.yml` in US7 without changing the manifests. |
| Temporal upgrades, schema changes, and mTLS certificate rotation are the highest operational risk. | Pin chart/image versions, run schema Jobs before server rollout, automate certificate renewal with cert-manager, rehearse upgrade/rollback and restore drills in staging, and keep the previous chart/values for rollback. |
| Flyway on an existing database with no schema history can fail or skip columns. | Make `V1__baseline.sql` idempotent (`IF NOT EXISTS`), validate it against a restored local volume and an empty database, keep `cleanDisabled=true`, and test both paths in CI. |
| Cross-origin WebSockets and token attachment are easy to break behind proxies. | Use WSS, an explicit origin allowlist, bearer subprotocol rather than a query token, a 3600-second Ingress/BackendConfig timeout, and a two-replica staging E2E scenario. |
| The initial Cloud SQL/GKE sizing may be wrong or costly. | Start small, publish the budget with 80%/120% alerts, load-test with k6, and keep node/DB autoscaling parameters in tfvars. |
| Secret rotation without rebuild needs a single owner and an expiry calendar. | ESO refreshes Secret Manager values into pods; cert-manager renews certificates; Terraform sets rotation reminders; runbooks name the owner and the verification command. |
| A failed production deploy could leave an incompatible schema. | Migrations are backward compatible for one release, CI runs them before rollout, smoke failure triggers `kubectl rollout undo`/Cloud Run traffic rollback, and the rollback drill restores the previous digest within 30 minutes. |
| No live production workflows exist at the first cutover, but local/staging workflows may be in flight. | Drain or cancel non-terminal staging workflows before the cutover; keep the workflow definition and activity interfaces unchanged; use Temporal versioning for any later change. |

## Phase 0: Research Summary

All unknowns are resolved in [research.md](research.md). The decisions that drive the rest of the plan are:

1. GKE Standard for backend API/worker and Temporal; Cloud Run for the frontend; one region and two dedicated projects.
2. Terraform with a GCS backend and per-environment state; Kustomize for application manifests and the pinned Temporal Helm chart for Temporal.
3. Typed `AppConfig` validation with no cloud defaults; local-only in-process delivery transport; cloud-only Pub/Sub transport.
4. Identity Platform + FirebaseUI in the SPA and Nimbus JOSE/JWT verification in the backend; WebSocket bearer token carried as a subprotocol, not a query parameter.
5. One Pub/Sub subscription per API replica; minimal events; DB row-lock delivery; presence table for global connection checks.
6. Flyway `V1` baseline plus `V2` presence migration, run by a locked Job with a separate migrator user.
7. OTel SDK initialized by the app, Temporal's OpenTelemetry plugin sharing that SDK, JDBC instrumentation, Collector tail sampling, and the existing Prometheus registry untouched.
8. Cloud Armor + GKE Ingress managed cert for the API, Cloud Run domain mapping for the SPA, TLS 1.2 policy, HSTS, and 3600-second WebSocket timeouts.
9. GitHub Actions with OIDC/WIF, build-once digest promotion, Trivy/Syft/cosign gates, protected production approval, and smoke/rollback on every deploy.
10. Initial rate limits, retention, sampling, and budget values are fixed in the configuration contract and can be tuned per environment without code changes.

## Phase 1: Design Summary

- [data-model.md](data-model.md) keeps the `Notification` entity and successful API shapes unchanged, adds the ephemeral `websocket_presence` table and the delivery event/auth/release/environment runtime entities, and records the state transitions protected by the row lock.
- [contracts/configuration.md](contracts/configuration.md) is the single source for backend and frontend variables, local defaults, cloud requirements, secret references, and validation rules.
- [contracts/openapi.yaml](contracts/openapi.yaml) preserves every existing path and success schema and adds bearer security, `401/403/429`, `Retry-After`, and the WebSocket auth extension.
- [contracts/delivery-events.md](contracts/delivery-events.md) defines the minimal Pub/Sub message, per-replica subscription lifecycle, ack/nack behavior, and duplicate/cancel semantics.
- [contracts/telemetry.md](contracts/telemetry.md) fixes span names/attributes, log fields and redaction, Prometheus names/types/labels, sampling, and retention.
- [quickstart.md](quickstart.md) provides the local, staging, security, trace, failover, rollback, and restore validation scenarios with expected results.
