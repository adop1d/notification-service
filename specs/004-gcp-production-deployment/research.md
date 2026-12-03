# Research: Google Cloud Production Deployment

## Summary

All `NEEDS CLARIFICATION` items in the plan's Technical Context are resolved. The design keeps the existing application contract and adds the smallest production topology that satisfies the requirements: GKE Standard for the backend API/worker and self-hosted Temporal, Cloud Run for the frontend, private Cloud SQL, Identity Platform, Pub/Sub fan-out, OpenTelemetry through a Collector, Terraform, and GitHub Actions with OIDC. The decisions below record what was chosen, why, and which alternatives were rejected.

## Decisions

### 1. Runtime topology: GKE Standard for backend/Temporal, Cloud Run for the frontend

**Decision**: Run the backend API and worker as separate Deployments from the same image on a private regional GKE Standard cluster. Run self-hosted Temporal in the same cluster, in its own namespace. Run the React SPA as its own Cloud Run service.

**Rationale**: The API needs long-lived WebSocket connections and the worker needs a long-running Temporal poller; both fit GKE naturally. Temporal's Helm chart, StatefulSet-oriented components, mTLS, and internal UI also fit GKE. Cloud Run gives the frontend a managed HTTPS endpoint, independent release, `$PORT`, and simple traffic rollback, which is exactly US3. One region keeps latency and cost predictable for the initial release.

**Alternatives considered**:
- All services on Cloud Run — rejected: Cloud Run request-scoped instances are a poor fit for Temporal workers and long-lived WebSocket fan-out; the self-hosted Temporal control plane is not a Cloud Run workload.
- All services on GKE — viable, but the frontend would lose the independent Cloud Run release/traffic model the spec asks for.
- App Engine or Cloud Functions — rejected: no fit for Temporal or the existing Vert.x server.

### 2. Infrastructure as code: Terraform with a GCS backend and per-environment state

**Decision**: Use Terraform 1.9+ with reusable modules under `infra/modules`, separate root modules under `infra/envs/staging` and `infra/envs/production`, and a GCS backend per environment with object versioning and state locking. A small `infra/bootstrap` root creates the project APIs, state bucket, Workload Identity Federation pool/provider, and bootstrap IAM; everything after that is applied by CI using federated identity.

**Rationale**: Terraform is the most common GCP IaC tool, has first-class resources for every service in scope, and supports `-detailed-exitcode` drift checks. Separate state files give the strongest isolation between staging and production; GCS locking prevents concurrent applies. Bootstrap is the only step that needs an operator with project-creation rights, and it is documented and idempotent.

**Alternatives considered**:
- Pulumi — capable, but adds a Node/Python runtime and a second language to the repository.
- Config Connector — Kubernetes-native, but it puts infrastructure lifecycle inside the cluster it creates, which complicates bootstrap and teardown.
- `gcloud` scripts — rejected: no plan/diff, no state, no reliable idempotency.

### 3. Application manifests: Kustomize base + overlays; Temporal from its pinned Helm chart

**Decision**: Keep application workloads in Kustomize `base/` and `overlays/{staging,production}`. Deploy Temporal from the official Helm chart with pinned chart/server/admin-tools versions in `infra/temporal/versions.env`, and keep schema/namespace/mTLS resources as small Kubernetes Jobs/manifests.

**Rationale**: Kustomize matches the existing plain-manifest repository and makes image-digest/replica/env/domain overlays explicit without a templating language. Temporal's chart already encodes its many services, ports, and probes; reimplementing it in raw YAML would be error-prone. Pinning chart and image versions makes upgrades reviewable and reversible.

**Alternatives considered**:
- Helm for the application too — adds a chart and values indirection for four small workloads.
- Raw Temporal manifests — rejected: too much surface to maintain and upgrade.
- Temporal Operator — viable, but the chart is sufficient for one namespace and simpler to pin/rollback for this scale.

### 4. Backend configuration: typed `AppConfig` with aggregated fail-fast validation

**Decision**: Replace direct `System.getenv` reads with a typed `AppConfig` loaded once in `MainVerticle`. It validates `APP_ENV`, `SERVICE_ROLE`, port, PostgreSQL URL/user, Temporal address/namespace/TLS files, auth issuer/audience/JWKS, CORS origins, delivery transport, Pub/Sub topic, OTel endpoint/sampler, log level, worker concurrency, shutdown grace, and rate-limit values. It accumulates all errors and exits non-zero before binding a listener. Local defaults exist only for `APP_ENV=local`; staging/production reject blanks, placeholders, localhost, plaintext Temporal, wildcard CORS, and disabled auth.

**Rationale**: FR-001..008 require one documented contract, aggregated errors, no cloud defaults, and a clear failure before traffic. A single typed object is testable without starting Vert.x and prevents validation logic from spreading across verticles. The complete contract is in [contracts/configuration.md](contracts/configuration.md).

**Alternatives considered**:
- SmallRye/MicroProfile Config — adds a framework and CDI assumptions that the Vert.x app does not use.
- Per-verticle `System.getenv` reads — rejected: validation is incomplete and failures appear after the listener starts.
- Spring Boot — rejected: a rewrite, not a deployment change.

### 5. Authentication: Identity Platform + FirebaseUI; backend verifies tokens with Nimbus

**Decision**: Use Google Identity Platform as the identity provider. The SPA uses the Firebase JS SDK and FirebaseUI with Google, email/password, and GitHub providers. The backend verifies Identity Platform ID tokens as RS256 JWTs using Nimbus JOSE + JWT: issuer `https://securetoken.google.com/<project-id>`, audience `<project-id>`, Google's securetoken JWKS, `exp`/`iat`, and a non-empty `sub`. The token `sub` is the owner. Local development keeps `AUTH_MODE=disabled`; staging/production force `AUTH_MODE=identity-platform` and fail startup if disabled. WebSockets carry the token in the `Sec-WebSocket-Protocol` subprotocol (`["bearer", "<jwt>"]`), not in the query string.

**Rationale**: Identity Platform supplies managed password hashing, verification, reset, brute-force protection, Google sign-in, and additional providers without a separate auth service, matching the clarification and FR-045..055. Nimbus is a small, well-tested JWT/JWKS library and avoids the heavier Firebase Admin SDK. A subprotocol keeps the token out of URLs, access logs, and browser history while remaining usable by the browser WebSocket API. The existing `userId` query parameter remains for contract compatibility and is checked against `sub`.

**Alternatives considered**:
- Firebase Admin SDK — correct but pulls a large dependency tree for token verification only.
- Auth0/Okta — adds a second vendor and a separate auth service, explicitly out of scope.
- Custom auth — rejected: password reset, verification, and brute-force handling are out of scope and high risk.
- IAP only — cannot provide the app's user identity to WebSocket delivery or own the `userId` contract.
- Token in `?token=` — rejected: leaks into logs/history and is harder to redact.

### 6. Ownership, CORS, and rate limiting

**Decision**: Enforce ownership in one `AuthHandler`/route guard: missing or invalid token → `401`; a supplied `userId` that differs from `sub` → `403`; a resource not owned by `sub` → `404` (no existence leak); all list/stats/detail/cancel/WS paths are covered. CORS allows only configured origins, methods, and headers (`Authorization`, `Content-Type`, `Idempotency-Key`), exposes `Retry-After`, and handles preflight. WebSocket handshakes validate `Origin` against the same allowlist. API-level token buckets enforce per-identity and per-IP limits and return `429` with `Retry-After`; Cloud Armor enforces edge IP/volumetric limits and OWASP rules.

**Rationale**: FR-045..055 require a single owner rule and documented rejection responses, while preserving every success shape. A 404 for another user's resource avoids enumeration. App-level limits know the authenticated subject; edge limits absorb traffic before it reaches GKE. This combination avoids reintroducing Redis solely for counters.

**Alternatives considered**:
- Cloud Armor only — cannot rate-limit by token subject.
- Redis-backed counters — Redis is being removed; the extra dependency is not justified for per-replica approximate limits at this scale.
- 403 for all ownership failures — leaks whether a notification ID exists.

### 7. Cross-replica delivery: Pub/Sub fan-out with one subscription per API replica and DB row-lock delivery

**Decision**: The worker's `PushWebSocketActivity` publishes a minimal event `{notificationId, attempt}` to a Pub/Sub topic and then polls the notification row for a terminal state for a bounded interval. Each API replica creates its own subscription (`ws-delivery-<pod-name>`) at startup, so every subscription receives a copy of every event; it deletes the subscription on graceful shutdown and relies on an expiration policy for crashes. A replica that holds the user's local socket performs the write inside a database transaction: `SELECT ... FOR UPDATE`, verify `status='sending'`, write the frame, update `status='delivered'`, commit. Replicas without the socket acknowledge without writing. Cancel uses the same row condition; whoever locks first wins. A `websocket_presence` table (updated on connect/ping, removed on close, expired by heartbeat) lets `CheckConnectionActivity` answer globally without publishing when nobody is connected. Local mode uses an explicit in-process `DeliveryBus`, never a silent production fallback.

**Rationale**: Pub/Sub delivers each message to each subscription, not to every subscriber of one subscription. A single shared subscription would load-balance and usually miss the replica holding the socket. Per-replica subscriptions provide the required broadcast. The DB row lock is the single coordination primitive that preserves cancel precedence and makes duplicate events harmless. Polling the row avoids a second response topic and gives the activity a definite delivered/not-delivered result. Minimal events keep payloads small and let each replica read the current row.

**Alternatives considered**:
- One shared subscription — rejected: not a broadcast; fails when the socket is on another replica.
- Redis pub/sub — explicitly out of scope and being removed.
- Cloud Tasks/Eventarc — one consumer semantics; not broadcast.
- Direct replica-to-replica HTTP — requires service discovery and is more fragile than Pub/Sub.
- Worker writes directly via a remote socket — impossible; sockets live in API processes.
- Firestore/Realtime Database — new datastore and consistency model; not justified.

### 8. Persistence: HikariCP + Flyway `V1`/`V2`, migration Job, separate database users

**Decision**: Add HikariCP and a shared `DataSource`; wrap it with OpenTelemetry JDBC instrumentation. Convert the existing schema to `V1__baseline.sql` using idempotent `CREATE TABLE IF NOT EXISTS`/`ADD COLUMN IF NOT EXISTS`, and add `V2__websocket_presence.sql`. Run Flyway from a one-shot `migrate` service in Compose and a Kubernetes Job before each rollout. In cloud, the Job uses a migrator user with DDL rights; the runtime app uses a DML-only user. Flyway settings: `cleanDisabled=true`, `validateOnMigrate=true`, `lockRetryCount=10`, `connectRetries=3`.

**Rationale**: FR-061/FR-063 require versioned, locked migrations that run before the new revision and remain backward compatible. A Job avoids races between replicas and keeps DDL credentials out of the runtime. Idempotent `V1` lets an existing Compose volume with no Flyway history converge instead of being skipped by a baseline. HikariCP is necessary for production connection reuse and Cloud SQL connection limits; the existing per-query `DriverManager` calls would exhaust connections under load.

**Alternatives considered**:
- Liquibase — capable, but Flyway's SQL-first model fits the existing single SQL file and the team's Java/Maven stack.
- Auto-migrate on app startup — rejected: concurrent replicas race and require DDL rights at runtime.
- Keep init SQL only — no version history, no lock, no ordered upgrades.
- `baselineOnMigrate` — rejected as the primary path because it would skip `V1` on an existing schema; idempotent `V1` is safer for both empty and existing databases.

### 9. Temporal: pinned Helm chart, dedicated Cloud SQL, schema/namespace Jobs, mTLS, IAP UI

**Decision**: Deploy Temporal from the official Helm chart with pinned chart, server, and admin-tools versions. Use a dedicated Cloud SQL PostgreSQL 16 instance with separate `temporal` and `temporal_visibility` databases. Run `temporal-sql-tool` schema setup/update Jobs before the server rollout, and an idempotent namespace Job (`notifications`, retention 7 days) after the server is healthy. Enable mTLS with cert-manager-issued certificates for frontend, internode, and client connections; the backend mounts its client certificate/key/CA from the cert-manager Secret. Expose Temporal UI only through an internal-only endpoint protected by IAP; never through the public API host. Enable Cloud SQL automated backups + PITR, and keep the previous chart values for rollback.

**Rationale**: FR-013..022 require pinned versions, ordered schema changes, mTLS, internal UI, backups, and upgrade/rollback. The chart supplies the redundant frontend/history/matching/worker services; Cloud SQL supplies durable persistence and managed backups. cert-manager automates rotation, avoiding manual certificate files. A namespace Job makes retention explicit and repeatable. Keeping Temporal on its own instance isolates its load and recovery from app data.

**Alternatives considered**:
- `temporalio/auto-setup` — rejected for production: no controlled schema upgrade, no mTLS, no production topology.
- Temporal Cloud — explicitly out of scope.
- Shared app Cloud SQL instance — rejected: recovery and load isolation requirements; separate databases alone do not isolate failover.
- Manual certificate files — rejected: rotation would require rebuild/redeploy and manual files.

### 10. Observability: app-owned OTel SDK + Temporal plugin + Collector tail sampling

**Decision**: Initialize one OpenTelemetry SDK in the backend at startup from `AppConfig`, set it as the global SDK, and pass it to Temporal's `OpenTelemetryPlugin` (`io.temporal:temporal-opentelemetry:1.37.0`) so client/worker interceptors share the same tracer provider and exporter instead of creating a second SDK. Instrument HTTP/WS entry points manually, wrap the Hikari `DataSource` with JDBC instrumentation, and add spans around Pub/Sub publish/consume and the delivery write. Send OTLP to an in-cluster Collector that exports traces/logs/metrics to Google Cloud Observability. Keep the existing Prometheus `/metrics` endpoint and `MetricsRegistry` names/types/labels; do not create a second Prometheus registry. Use a parent-based sampler at the app (`parentbased_always_on`) and a Collector tail-sampling policy that keeps 100% of errors and a configurable lower percentage of successful traces in production (100% in staging). Structured logs include trace/span IDs, service, environment, severity, and a non-sensitive notification reference; bodies and raw user IDs are never logged.

**Rationale**: FR-030..037 require one trace across HTTP → DB → workflow → activity → WS, async propagation, non-blocking export, redaction, and preserved Prometheus semantics. Temporal's plugin is the supported way to propagate W3C context through workflow/activity boundaries; passing the app SDK avoids duplicate exporters and duplicate metrics. Tail sampling is the only way to keep 100% of error traces while reducing successful-trace volume, because error status is known only after a span ends. The Collector decouples the app from Google availability and provides batching/retry.

**Alternatives considered**:
- Direct OTLP exporters from the app — fewer moving parts, but couples request paths to Google availability and duplicates Temporal instrumentation when the plugin creates its own SDK.
- OpenTelemetry Java agent — adds a runtime agent and configuration outside the image; harder to test and reason about with Temporal.
- Head sampling only — cannot guarantee error traces are retained.
- Replacing Prometheus with OTel metrics — breaks the existing dashboard/contract and risks duplicate series; the Prometheus endpoint remains for the first release.

### 11. Frontend runtime: nginx-unprivileged, `$PORT`, `/tmp/config.js`, no proxy

**Decision**: Build the SPA with Vite, then serve it from `nginxinc/nginx-unprivileged:alpine` as UID 101. Use an nginx template for `listen ${PORT};`, write `config.js` from environment variables to `/tmp/config.js` at startup, and serve it at `/config.js` with `no-store`. `index.html` is `no-cache`; hashed `/assets/*` are immutable. Remove the `/api` and `/ws` proxy and SPA-fallback to the local backend; use absolute `API_BASE_URL` and `WS_BASE_URL` from runtime config. Add `/healthz` for Cloud Run startup probes. The Dockerfile and lockfile are committed.

**Rationale**: FR-038..044 require runtime configuration, another origin, no same-origin proxy, `$PORT`, non-root, and cache rules. nginx-unprivileged avoids running as root and supports templating without a new runtime. Writing to `/tmp` avoids permission issues with the image's HTML directory while still serving `config.js` with no-store. Absolute URLs work in Compose, staging, and production.

**Alternatives considered**:
- Build-time `VITE_*` variables — rejected: one image could not be promoted across environments.
- Node/Express or Caddy runtime — adds a server process/dependency for static files.
- Root nginx on port 80 — fails non-root/`$PORT` requirements.
- Keeping the proxy — violates independent origin and independent rollback.

### 12. Public edge: GKE Ingress + managed certificate + Cloud Armor; Cloud Run domain mapping

**Decision**: Expose the API at `api.<env>.<base-domain>` through a GKE Ingress with a Google-managed certificate, `FrontendConfig` (HTTPS redirect, TLS 1.2 SSL policy), and `BackendConfig` (Cloud Armor security policy, `timeoutSec: 3600`, health check). Expose the SPA at `app.<env>.<base-domain>` through Cloud Run domain mapping with a managed certificate. Terraform owns the static IP, DNS records, Cloud Armor policy, and SSL policy. HSTS is emitted by both the backend and the frontend nginx. Cloud CDN is not enabled for the first release; the architecture leaves it attachable to the Cloud Run/LB frontend without app changes.

**Rationale**: GKE Ingress is the smallest way to get a managed cert, Cloud Armor, and WebSocket timeouts on GKE. Cloud Run domain mapping gives the SPA a managed HTTPS endpoint on another origin without operating a second GKE ingress. `timeoutSec: 3600` prevents the default 30-second proxy timeout from killing idle WebSockets. A single region keeps the managed cert and DNS simple.

**Alternatives considered**:
- Global external Application Load Balancer for both services — more flexible but adds serverless NEG/backend-service wiring before it is needed.
- Cloud Run for the backend — rejected in decision 1.
- Self-managed certificates — rejected: manual renewal and files, violating FR-028.
- Cloud CDN now — not required; adds cache-invalidation work before there is traffic.

### 13. Secrets and identity: Secret Manager + External Secrets + Workload Identity

**Decision**: Store database passwords, OAuth/provider secrets, and any future auth keys in Secret Manager. External Secrets Operator syncs only the secrets each workload needs into Kubernetes Secrets. Each workload uses its own Kubernetes ServiceAccount bound to a least-privilege Google ServiceAccount via Workload Identity: API (Pub/Sub subscribe/create/delete, Secret access, trace/metric/log write), worker (Pub/Sub publish, Temporal client, trace/metric/log write), Temporal server (Cloud SQL, Secret access), Collector (trace/metric/log write), ESO (Secret access), cert-manager (DNS/CA as needed). No service-account keys exist in git, images, or CI. GitHub Actions uses WIF with a provider restricted to the repository and protected environments.

**Rationale**: FR-009..012 require Secret Manager, Workload Identity, no SA keys, least privilege, and rotation without rebuild. ESO keeps secret delivery declarative and refreshable. Separate identities prevent the worker from subscribing or the API from publishing if not needed. WIF removes long-lived CI credentials.

**Alternatives considered**:
- Sealed Secrets/SOPS — encrypted secrets still live in git and rotation is manual.
- Secret Manager CSI driver — viable, but ESO gives a simpler Kubernetes Secret contract for env/file mounts and is already a common pattern.
- One shared service account — violates least privilege.

### 14. CI/CD: GitHub Actions + OIDC/WIF, build once, digest promotion

**Decision**: Use GitHub Actions. PR workflow: backend `mvn -B verify`, frontend `npm ci && npm test && npm run build`, config-contract tests, `gitleaks`, Trivy image scan, SBOM (Syft), `terraform fmt/validate`, `kubeconform`, `conftest`, and `actionlint`. Build workflow: build backend and frontend images once, push to Artifact Registry, record digests, generate SBOMs, sign with cosign, and expose the digests as outputs. Staging workflow on `main`: WIF auth, Terraform apply, migration Job, Kustomize deploy, smoke, existing E2E, cross-replica WS. Production workflow: manual approval through a protected GitHub Environment, reuse the exact staging digests, apply Terraform, migrate, deploy, smoke; on failure restore the previous digest/revision. Every deploy logs the revision, digest, migration versions, and rollback result with secrets masked.

**Rationale**: FR-064..069 require PR gates, no keys, build once/promote the same digest, manual production approval, tested rollback, and scheduled scans. GitHub Actions is already the repository host. Digest promotion prevents "works in staging, different image in production." Protected environments provide the approval and audit trail.

**Alternatives considered**:
- Cloud Build — viable, but adds a second CI system and duplicate GitHub integration; not mandatory per the spec.
- Rebuilding per environment — rejected: the tested artifact would differ.
- Long-lived service-account keys — rejected by FR-009/FR-065.
- Manual `kubectl apply` — not reproducible or auditable.

### 15. Environments: two dedicated projects, separate state, one automation path

**Decision**: Staging and production each get a dedicated GCP project, VPC, GKE cluster, Cloud SQL instances, Artifact Registry repository, Identity Platform config, Secret Manager namespace, service accounts, and Terraform state prefix. Local development remains a single Compose project. The same modules and manifests are rendered with different tfvars/overlays; no environment-specific branches.

**Rationale**: FR-023..029 and the clarification require one project per cloud environment and isolation. Separate projects make IAM, quotas, billing, and teardown boundaries unambiguous. The same automation path satisfies "same automation dev/staging/prod" while local stays credential-free.

**Alternatives considered**:
- Namespaces in one project — weaker isolation; a project-level IAM mistake can cross environments.
- Terraform workspaces in one project — still shares project-level quotas/IAM; separate roots are clearer.
- Separate repositories — rejected: drift and duplicated automation.

### 16. Backups, retention, and recovery objectives

**Decision**: App Cloud SQL: automated daily backups + PITR, 7-day retention, RPO 15 minutes / RTO 4 hours. Temporal Cloud SQL: automated daily backups + PITR, 7-day retention, RPO 1 hour / RTO 8 hours. Temporal namespace retention 7 days; Pub/Sub message retention 10 minutes; subscription expiration 1 day; Cloud Logging 30 days; Cloud Trace 30 days; Cloud Monitoring metrics 24 months. Restore drills quarterly (staging monthly for the first release) with recorded row counts and timings. Backups are restored to a new instance first; cutover is a separate step.

**Rationale**: FR-019/FR-020/FR-057/FR-062 require backups, restore drills, and explicit RPO/RTO. The values are conservative for a small system and fit Cloud SQL PITR. Restoring to a new instance avoids destroying the source during a drill. Retention balances forensics with cost.

**Alternatives considered**:
- Longer retention — more cost with no requirement.
- Cross-region backups — not required for single-region scope; can be added later.
- Logical `pg_dump` only — slower restore and no PITR.

### 17. Initial sizing and autoscaling

**Decision**: Baseline: regional GKE cluster with a system node pool and a general `e2-standard-4` pool (3 nodes, autoscaled 3–6); API 2 replicas min / 10 max at 60% CPU; worker 1 min / 5 max at 70% CPU; frontend Cloud Run 1 min / 10 max, concurrency 80; PDB `minAvailable: 1` for API and worker. Cloud SQL app `db-custom-2-7680`, Temporal `db-custom-4-15360`, both prod HA; staging uses smaller non-HA tiers. Budget input with 80% and 120% forecast alerts.

**Rationale**: FR-029 requires capacity/autoscaling/PDB and budget alerts. The values are deliberately small for the initial load and can be tuned in tfvars without code changes. API min 2 preserves availability during a node/pod restart; worker min 1 is enough for the initial backlog.

**Alternatives considered**:
- Fixed replicas — fails availability/restart requirements.
- Larger baseline — unnecessary cost before load data.
- KEDA/Temporal-backlog autoscaling — useful later; CPU HPA is sufficient for the first release and simpler to operate.

### 18. Numeric limits and retention defaults

**Decision**: Defaults in the configuration contract: REST 60 requests/minute per identity and 120/minute per IP with burst 20; WebSocket handshakes 10/minute per identity/IP; 1 concurrent WebSocket connection per user (a new connection replaces the old one, preserving existing behavior); 300-second idle timeout; 64 KiB max frame; 256 KiB max message; 30-second shutdown grace; 20 concurrent activities and 10 concurrent workflow tasks per worker. All are configurable per environment. Production sampling keeps 100% of errors and 10% of successful traces; staging keeps 100%.

**Rationale**: FR-036/FR-052/FR-053 require configurable limits and retry hints. The numbers protect a small service without blocking normal use; they are validated positive and bounded. WebSocket limits also bound per-connection memory.

**Alternatives considered**:
- No app limits — Cloud Armor alone cannot protect authenticated abuse.
- Much lower limits — would break E2E/load tests and normal use.
- Hardcoded limits — violates the config contract.

### 19. Domains and certificates

**Decision**: Require `base_domain` as a Terraform input. Staging uses `api.staging.<base_domain>` and `app.staging.<base_domain>`; production uses `api.<base_domain>` and `app.<base_domain>`. DNS A/AAAA records and the static IP are Terraform-managed; certificates are Google-managed (GKE ManagedCertificate for the API, Cloud Run domain mapping for the SPA). No certificate files are committed or manually renewed.

**Rationale**: The spec leaves domains to planning but requires parameterization and managed renewal. This naming is predictable, keeps origins separate, and makes staging/production symmetric.

**Alternatives considered**:
- One host with path routing — would make the frontend same-origin and lose independent origins.
- Manually uploaded certificates — violates managed renewal.
- Hardcoded example.com — would not be promotable.

### 20. Testing strategy: unit/integration first, staging E2E, drills as evidence

**Decision**: Unit-test config, token verification, ownership, rate limiting, presence, delivery-bus selection, and metric/log redaction. Use Testcontainers PostgreSQL for migrations and row-lock delivery/cancel races. Keep local E2E with auth disabled and add staging E2E with a real Identity Platform test user, bearer subprotocol, cross-replica WebSocket delivery, config-failure proof, rate-limit proof, and trace lookup. Run failover, restore, and rollback drills in staging and record evidence. Production deployment is blocked until staging E2E and all PR gates pass.

**Rationale**: FR-064..069 and SC-001..015 require repeatable proof, not just configuration. Testcontainers exercises the actual PostgreSQL locking semantics; a fake cannot prove cancel precedence. Staging E2E covers Identity Platform, Cloud Armor, managed TLS, and cross-origin WSS that local Compose cannot.

**Alternatives considered**:
- Local-only E2E — cannot prove cloud identity/TLS/WAF expectations.
- Mocked Pub/Sub only — does not prove per-replica subscriptions or IAM.
- Manual acceptance — not repeatable or auditable.

### 21. Workflow compatibility and rollout

**Decision**: Keep `NotificationDeliveryWorkflow`, its signals, task queue, and activity interfaces unchanged. Only activity implementations and persistence change: `CheckConnectionActivity` reads global presence, and `PushWebSocketActivity` publishes/polls instead of writing locally. No Temporal workflow versioning is required for 004 because this is the first production release; staging workflows are drained before cutover. Any future workflow logic change uses `Workflow.getVersion`/new workflow type and a drain plan.

**Rationale**: The constitution requires durable orchestration and versioned workflow changes. Keeping the workflow definition avoids in-flight compatibility risk and makes the first production cutover simpler. The delivery semantics change is confined to activities, which Temporal retries safely.

**Alternatives considered**:
- New workflow type for 004 — unnecessary for a first production release; would duplicate the state machine.
- Changing the workflow to remove `CheckConnectionActivity` — rejected: the current wait/reconnect behavior is still correct with a global presence check.

### 22. Local development: one command, explicit local modes, no cloud credentials

**Decision**: Compose runs PostgreSQL, a one-shot `migrate` service, backend (`APP_ENV=local`, `SERVICE_ROLE=all`, `DELIVERY_TRANSPORT=inmemory`, `AUTH_MODE=disabled`), and the frontend with `API_BASE_URL=http://localhost:8080`, `WS_BASE_URL=ws://localhost:8080`, auth disabled. Remove Redis and the backend dependency on it. The Vite dev server may keep its proxy for `npm run dev`; the production image never proxies. OTel export is optional locally (empty endpoint disables it) and required in cloud. `docker compose up --build` remains the single command.

**Rationale**: FR-004/FR-006 require local one-command startup without cloud credentials. Explicit local modes are not silent production fallbacks; `AppConfig` rejects them outside `APP_ENV=local`. Keeping the workflow and DB coordination local exercises the same delivery path minus Pub/Sub.

**Alternatives considered**:
- Pub/Sub emulator in Compose — closer to cloud but heavier and slower; not required for the local contract. Cloud staging E2E covers the real transport.
- Requiring cloud credentials locally — violates the spec.
- Keeping Redis — unused and explicitly removed.

### 23. OpenAPI and error contract

**Decision**: Serve the OpenAPI document from the main HTTP port at `/api/v1/openapi.yaml` (and `/openapi.yaml`) and remove the separate `8081` listener and `OPENAPI_PORT`. Preserve all existing paths, request fields, success status codes, and success JSON. Add `bearerAuth` security, `401`, `403`, `404` (ownership), `429` with `Retry-After`, and an `x-websocket-auth` extension describing the bearer subprotocol. Update the classpath resource and the feature contract together.

**Rationale**: FR-001/FR-008 ban unused settings and hardcoded ports. A second listener adds a port, probe, and deployment surface for one static document. Existing consumers of `/api/v1/openapi.yaml` keep working; only the port changes in local docs.

**Alternatives considered**:
- Keep 8081 — another port to expose/secure; no requirement.
- Remove the endpoint — breaks the documented contract location.
- Serve from Cloud Storage — adds a bucket/CDN path without benefit.

### 24. Rollback and migration compatibility

**Decision**: Every deploy records the image digest and migration versions. Application rollback uses `kubectl rollout undo` for API/worker (or `kubectl set image` to the previous digest) and Cloud Run traffic to the previous revision for the frontend. Migrations are additive/backward compatible for one release; no destructive migration ships in the same release as code that stops using the column. The rollback runbook restores the previous digest first, verifies health/smoke, then decides whether a schema forward-fix is needed. A failed smoke in CI triggers the same rollback automatically.

**Rationale**: FR-060/FR-062 and SC-006 require rollback within 30 minutes with a compatible schema. Digest-based rollback is deterministic; additive migrations let the previous code run against the new schema. Automatic rollback on smoke failure prevents a bad revision from serving traffic.

**Alternatives considered**:
- Rebuild the previous commit — slower and not guaranteed identical.
- Roll back the database with the app — risky and usually unnecessary for additive changes.
- Blue/green — more infrastructure than needed for this scale.

## Resolved Open Questions

| Open question from the spec | Resolution |
|---|---|
| Domains | `api.<env>.<base_domain>` and `app.<env>.<base_domain>`; production drops the `.<env>` segment. `base_domain` is a required Terraform input. |
| Telemetry details | OTel SDK + Temporal plugin + Collector; Cloud Trace/Logging/Monitoring; 30-day logs/traces, 24-month metrics; 100% errors + 10% successful traces in production. |
| Retention | App DB 7 days backups + PITR; Temporal DB 7 days + PITR; Temporal namespace 7 days; Pub/Sub 10 minutes; logs/traces 30 days. |
| Numeric rate limits | 60/min identity, 120/min IP, burst 20; WS 10 handshakes/min, 1 connection/user, 300s idle, 64 KiB frame, 256 KiB message. |
| Budget | Required Terraform input; alerts at 80% actual and 120% forecast. |
| Provider setup | Google and email/password enabled by Terraform/Identity Platform; GitHub OAuth client secret stored in Secret Manager; authorized domains include both Cloud Run hosts. |
