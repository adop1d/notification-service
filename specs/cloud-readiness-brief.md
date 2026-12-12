# Cloud Readiness Brief

This document has two parts:

- **Part A** — a ready-to-paste prompt for `/speckit.specify`.
- **Part B** — the technical plan and recommendations that should inform
  `/speckit.plan` afterwards.

Use Part A only when creating the specification. Part B is context for the
planning step and for the decisions that still need to be made.

---

## Part A — Prompt for `/speckit.specify`

```text
Prepare the notification system for a production deployment on Google Cloud.

## Current state

The repository contains a working notification system:

- Java 21 / Vert.x 4.5 backend with an HTTP API, WebSocket delivery, and a
  Temporal worker in the same process.
- PostgreSQL 16 with a SQL schema in
  backend/src/main/resources/db/migration/DatabaseMigration.sql.
- React 19 + Vite frontend served by nginx, currently proxying /api and /ws to
  the backend.
- Temporal 1.37 SDK; the local stack runs temporalio/auto-setup.
- Prometheus metrics on GET /metrics and an E2E runner under e2e/.
- Basic Kubernetes manifests under k8s/ and a Docker Compose stack for local
  development.
- An OpenTelemetry helper class exists but is never initialized.

## Goal

Make the system deployable and operable in production on Google Cloud while
preserving the existing API and WebSocket contracts and keeping local
development working.

The target architecture is:

- GKE Standard for the backend API, the delivery worker, and a self-hosted
  production Temporal cluster.
- Cloud SQL for PostgreSQL as the application database, with a separate
  database or instance for Temporal persistence.
- Artifact Registry for container images.
- Secret Manager for all secrets, delivered to workloads through External
  Secrets Operator and Workload Identity. No secret in git, in an image, or in
  a plain Kubernetes manifest.
- The frontend deployed independently from the backend as its own Cloud Run
  service, so it can later move to another container host or cloud. It must
  support configurable API and WebSocket base URLs at runtime, not only at build
  time. Cloud CDN in front of Cloud Run is a later optimization, not part of the
  first release.
- OpenTelemetry traces, metrics, and logs exported through an OpenTelemetry
  Collector to Google Cloud Observability (and optionally Grafana).
- Terraform for infrastructure, Helm or Kustomize for workloads, and GitHub
  Actions as the CI/CD system, authenticating to Google Cloud through Workload
  Identity Federation.

## Required outcomes

1. A documented configuration contract that separates non-secret configuration
   from secrets, defines defaults only for local development, and fails fast at
   startup when a required production value is missing.
2. No hardcoded credentials, hosts, or ports that prevent deployment. The
   service must respect the port supplied by the platform, and the frontend
   must not depend on the backend being on the same origin.
3. A production Temporal deployment plan: persistence, schema management,
   namespaces, mTLS, internal-only UI, backups, retention, upgrades, and
   independent scaling of the worker.
4. A repeatable, environment-specific deployment (dev, staging, production)
   with separate GCP projects or clearly isolated namespaces, least-privilege
   service accounts, and no long-lived service account keys.
5. OpenTelemetry instrumentation for HTTP requests, WebSocket connections,
   Temporal workflows and activities, and database calls, with trace context
   propagated across asynchronous boundaries. Existing Prometheus metrics must
   remain available and must not be duplicated or broken.
6. A frontend release process independent from the backend: container image,
   runtime configuration, cache headers, CORS allowlist, secure WebSocket
   connections, and deployment as its own Cloud Run service. Cloud CDN may be
   added later without changing the application.
7. Security controls appropriate for a public API: TLS everywhere, API
   authentication, rate limiting, network policies, private database
   connectivity, Pod Security Standards, image scanning, and secret rotation.
8. Observability and operations: dashboards, alerts, SLOs, structured logs with
   trace correlation, backup and restore drills, and runbooks for Temporal and
   database failures.
9. A migration and rollback plan that can move from the current local/Compose
   setup to staging and then production without breaking existing clients.
10. Automated GitHub Actions checks for configuration validation, secret
    scanning, container vulnerabilities, manifest policy, and end-to-end tests
    against a staging environment.

## Constraints

- Cloud provider: Google Cloud.
- Temporal is self-hosted; do not depend on Temporal Cloud.
- The frontend must remain independently deployable.
- Keep the existing REST and WebSocket API behaviour and the current E2E
  scenarios working.
- Local development with Docker Compose must remain simple and must not require
  real cloud credentials.
- Prefer managed Google services where they reduce operational risk, but keep
  the application portable enough to move the frontend elsewhere.
- Do not introduce a new programming language or rewrite the application.
- CI/CD runs on GitHub Actions; do not make Cloud Build a requirement.

## Out of scope for this specification

- Implementing the deployment itself; this specification defines requirements
  and acceptance criteria.
- Changing the notification product behaviour or data model.
- Multi-region active-active operation.
- Mobile clients.

## Open decisions to resolve during clarification

- GKE Autopilot versus GKE Standard (Temporal and mTLS may require Standard).
- Cloud SQL instance sizing and whether Temporal uses the same instance or a
  dedicated one.
- Authentication provider for the public API (Google Identity Platform, an
  external OIDC provider, or another option).
- Whether Cloud CDN should be placed in front of Cloud Run after launch, based
  on traffic and latency measurements.
- OpenTelemetry backend: Google Cloud Trace/Monitoring only, or also Grafana.
- Domain names, DNS ownership, and TLS certificate management.
- Budget and expected traffic, including whether the current single worker
  deployment is sufficient.

## Success criteria

- A new environment can be created from code and deployed without manual
  secret handling.
- No secret or credential appears in git, container images, or committed
  manifests.
- The backend starts successfully with only the documented environment
  variables and fails with a clear error when a required one is missing.
- The frontend can be served from a different origin and still schedule,
  list, cancel, and receive WebSocket notifications.
- A scheduled notification produces a trace that spans the HTTP request, the
  Temporal workflow, the activity, and the WebSocket delivery.
- The existing E2E suite passes against staging.
- A Temporal pod restart and a database failover do not lose scheduled
  notifications.
- Dashboards and alerts cover availability, delivery success, latency, worker
  backlog, and WebSocket connections.
```

---

## Part B — Technical plan and recommendations

### Target architecture

```text
Internet
  |
  +-- Cloud DNS + Global HTTPS Load Balancer + managed certificate
        |
        +-- Frontend (Cloud Run, own service)
        |     nginx + React build, runtime config.js
        |     optional later: Cloud CDN via Serverless NEG
        |
        +-- API ingress (GKE Gateway or NGINX ingress)
              |
              +-- backend API Deployment (Vert.x HTTP + WebSocket)
              +-- worker Deployment (Temporal worker only)
              +-- Temporal frontend (internal Service)
                    |
                    +-- Temporal history / matching / worker services
                    +-- Temporal persistence (Cloud SQL PostgreSQL)
                    +-- Temporal visibility store
                    +-- Temporal UI (internal, behind IAP)

Cloud SQL PostgreSQL (application DB, private IP)
Secret Manager + External Secrets Operator + Workload Identity
Artifact Registry
OpenTelemetry Collector -> Cloud Trace / Cloud Monitoring / Grafana
```

### Why these choices

- **GKE Standard** rather than Autopilot: self-hosted Temporal needs control
  over StatefulSets, certificates, and some privileged or host-level settings;
  Standard also makes node pools and persistent volumes predictable.
- **Cloud SQL** for the application database: managed backups, PITR, HA, and
  private IP remove a large operational burden.
- **Separate Temporal persistence**: Temporal writes heavily and has its own
  schema and retention. Keeping it in a separate database (or instance) avoids
  coupling application and orchestration storage.
- **Frontend on Cloud Run**: the app is a Vite SPA, but Cloud Run keeps the
  frontend as a portable container that can move to another cloud, gives
  revision-based rollback and traffic splitting, and avoids the fixed cost of a
  dedicated HTTPS load balancer at low traffic. It also leaves room for a future
  BFF or SSR without re-architecting. The trade-off is cold starts and the need
  to listen on `$PORT`; Cloud CDN can be added later if traffic justifies it.
- **External Secrets Operator**: keeps Kubernetes manifests free of secrets and
  supports rotation. Workload Identity removes JSON service account keys.

### Configuration contract

Non-secret configuration (ConfigMap or plain env vars):

- `APP_ENV` — `local`, `staging`, `production`
- `HTTP_PORT` — must actually be used by the HTTP server
- `OPENAPI_PORT` — must actually be used, or be removed
- `TEMPORAL_ADDRESS`
- `TEMPORAL_NAMESPACE`
- `TEMPORAL_TLS_ENABLED`
- `POSTGRES_URL`
- `POSTGRES_USER`
- `RETRY_INITIAL_BACKOFF_MS`
- `CORS_ALLOWED_ORIGINS`
- `OTEL_EXPORTER_OTLP_ENDPOINT`
- `OTEL_SERVICE_NAME`
- `OTEL_RESOURCE_ATTRIBUTES`
- `OTEL_TRACES_SAMPLER`
- `LOG_LEVEL`

Secrets (Secret Manager -> External Secrets -> Kubernetes Secret):

- `POSTGRES_PASSWORD`
- Temporal mTLS certificate, key, and CA
- Any future API signing keys or OAuth client secrets

Frontend runtime configuration:

- `API_BASE_URL`
- `WS_BASE_URL`
- Optional auth issuer/client id
- Served as a small `config.js` so one build can be promoted across
  environments; if that is rejected, build once per environment instead.

Rules:

- No production default for a secret. Missing secret means startup failure with
  a clear message.
- Local development may keep safe defaults through Compose interpolation and a
  committed `.env.example`; the real `.env` stays ignored.
- Remove `REDIS_URL` and the Redis service: the application does not use Redis.
- Do not put the password inside the JDBC URL; keep user and password separate.

### Temporal production design

- Use the official Temporal Helm chart or Temporal Operator; do not run
  `temporalio/auto-setup` in production.
- Separate schema setup and upgrade jobs from the server deployment.
- Persistence: Cloud SQL PostgreSQL with a dedicated database; visibility store
  configured explicitly.
- Namespaces: at least `default` for production and a separate namespace for
  staging; apply retention policies per namespace.
- mTLS between clients, workers, and the Temporal frontend; certificates from
  cert-manager or Secret Manager, rotated automatically.
- Temporal UI is internal only: private Service, accessed through IAP or a
  bastion; never exposed on the public ingress.
- Worker: split the current combined backend process into an API deployment and
  a worker deployment using the same image and a role flag, so each scales
  independently.
- Backups: back up the Temporal database together with the application database;
  test restore; document RPO/RTO.
- Upgrades: pin chart and image versions, read Temporal upgrade notes, roll one
  service at a time, and keep a rollback path.
- Monitoring: history/matching service health, task backlog, workflow task
  timeouts, activity failures, and persistence latency.

### Frontend independence

- Deploy as its own Cloud Run service, built from a dedicated image; do not use
  the backend ingress or the local Compose network.
- Remove the nginx proxy assumption. The frontend calls the API and WebSocket
  endpoints from runtime configuration; nginx only serves static assets.
- The container must listen on `$PORT`, run as non-root, and serve a generated
  `config.js` so one build can be promoted across environments.
- Backend must allow the frontend origin through CORS and validate WebSocket
  origins.
- Use `wss://` in production; no mixed content.
- Cache `index.html` briefly and hashed assets for a long time; invalidate on
  release.
- Provide a preview/staging origin and a production origin, each with its own
  configuration.
- Cloud CDN via a Serverless NEG is optional later; it must not change the
  application contract.
- If the frontend moves to another cloud later, only DNS, CORS, and the
  config values should change.

### OpenTelemetry

- Initialize the existing `Telemetry` helper from `MainVerticle`; today it is
  dead code.
- Export OTLP to a Collector (DaemonSet or Deployment) rather than directly from
  every pod.
- Instrument:
  - inbound HTTP requests and outgoing WebSocket writes;
  - Temporal workflow and activity boundaries, including context propagation;
  - JDBC calls;
  - scheduled-versus-delivered latency.
- Add trace and span IDs to structured logs.
- Keep the existing Prometheus `/metrics` endpoint. Either let the Collector
  scrape it or migrate metrics to OTLP, but do not emit duplicate series from
  two independent registries.
- Sampling: parent-based, with a lower ratio in production; always sample errors
  where the backend supports it.
- Redact notification bodies and user identifiers from traces and logs where
  they are not needed.
- Dashboards and alerts: request rate/errors/latency, delivery success and
  latency, worker backlog, Temporal task failures, WebSocket connections,
  event-loop lag, database saturation.

### Kubernetes and platform hardening

- Namespaces: `notifications`, `temporal`, `observability`, `external-secrets`.
- Deployments: non-root, read-only root filesystem where possible, resource
  requests/limits, readiness and liveness probes, PodDisruptionBudget, HPA.
- NetworkPolicies: default deny; allow only API -> database, worker -> Temporal,
  backend -> Temporal, ingress -> API, observability scraping.
- Pod Security Standards: restricted profile for application pods.
- Service accounts: one per workload, Workload Identity bound to the minimum
  GCP roles.
- Images: pinned digests, scanned in CI, signed if the pipeline supports it.
- Ingress: managed certificate, HSTS, request size limits, timeouts suitable
  for WebSocket upgrades.
- API protection: authentication, rate limiting, and Cloud Armor/WAF in front of
  the public ingress. The current API has no authentication and must not be
  exposed as-is.

### Data and migrations

- Keep the SQL schema under version control and introduce a migration tool
  (Flyway or Liquibase) instead of relying on `docker-entrypoint-initdb.d` in
  production.
- Run migrations as a Kubernetes Job before rollout, with a lock to prevent
  concurrent runs.
- Cloud SQL: private IP, automated backups, PITR, maintenance window, and a
  read replica only if read load requires it.
- Test restore into a scratch instance at least once before production.

### CI/CD

- GitHub Actions is the CI/CD system; Cloud Build is not required.
- Authenticate to Google Cloud with Workload Identity Federation (GitHub OIDC),
  not JSON service account keys.
- Steps: test, build, scan, push to Artifact Registry, run Terraform plan/apply,
  render manifests, migrate, deploy, smoke test, promote.
- Separate workflows or environments for staging and production, with a manual
  approval gate for production.
- Store Terraform state in a versioned, locked GCS bucket with restricted IAM;
  never in the repository or a runner.
- No long-lived keys; no secrets in logs; mask sensitive values.
- Keep the existing unit suites and E2E runner; add a staging E2E job.

### Phases

1. **Decisions and baseline** — confirm GKE mode, database topology, auth
   provider, domain, and OTel backend. Frontend hosting is fixed to Cloud Run.
2. **Configuration and secrets** — config contract, validation, Compose
   interpolation, `.env.example`, remove unused settings, make ports effective.
3. **Container and manifest hygiene** — non-root images, health checks, pin
   versions, track or generate Dockerfiles and lockfiles, split API and worker.
4. **GCP foundation** — Terraform for projects, VPC, GKE, Cloud SQL, Artifact
   Registry, Secret Manager, IAM, DNS, certificates, budgets.
5. **Temporal production** — Helm/Operator, persistence, schema jobs, mTLS,
   namespaces, internal UI, backups, monitoring.
6. **Application deployment** — Helm/Kustomize per environment, HPA, PDB,
   NetworkPolicy, ingress, CORS, API auth.
7. **Frontend independence** — Cloud Run service, `$PORT`, runtime config,
   cache policy, cross-origin testing; CDN deferred until traffic justifies it.
8. **OpenTelemetry** — collector, instrumentation, trace propagation,
   dashboards, alerts, SLOs.
9. **CI/CD and security** — GitHub Actions with WIF, scanning, policy checks,
   migration job, rollback.
10. **Staging validation and cutover** — E2E, load, Temporal/database failure
    drills, restore drill, DNS cutover, runbooks.

### Risks

- Self-hosted Temporal is the largest operational risk: upgrades, persistence,
  and mTLS need owner and runbooks.
- The API currently has no authentication; exposing it publicly is unacceptable.
- Ports and the frontend backend host are hardcoded today.
- Dockerfiles and the frontend lockfile are ignored by git; reproducible builds
  require fixing that.
- OTel can block the event loop or duplicate metrics if initialized carelessly.
- GKE + Cloud SQL + Temporal + observability has a non-trivial monthly cost;
  budget alerts are part of the plan.
- Cross-origin WebSockets and mixed content are common failure points when the
  frontend moves to another domain.
- Cloud Run cold starts can add latency; use a minimum instance only if
  measurements show it is needed. Without a CDN, high static traffic costs more
  than a bucket-based setup.
- Secret rotation and certificate expiry need automated ownership.

### Acceptance checklist

- [ ] Terraform creates a fresh environment without manual steps.
- [ ] No secret in git, image, or committed manifest.
- [ ] Backend fails fast with a clear message when a required variable is
      missing.
- [ ] Frontend works from a different origin over HTTPS/WSS.
- [ ] A notification produces one trace across HTTP, workflow, activity, and
      WebSocket.
- [ ] E2E passes against staging.
- [ ] Temporal restart and database failover do not lose notifications.
- [ ] Dashboards and alerts cover the agreed SLOs.
- [ ] Backup restore has been tested.
- [ ] Rollback to the previous release has been tested.
