# Feature Specification: Google Cloud Production Deployment

**Feature Branch**: `004-gcp-production-deployment`

**Created**: 2026-12-02

**Status**: Draft

**Input**: User description: "Prepare the notification system for a production deployment on Google Cloud while preserving the existing REST and WebSocket contracts and keeping local development working." The full brief, including target architecture and accepted constraints, is in `specs/cloud-readiness-brief.md` (Part A).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Create an isolated environment from code (Priority: P1)

A platform engineer provisions a complete staging or production environment from version-controlled automation. The result is an isolated project or namespace with networking, cluster, database, registry, identities, secrets, DNS, and TLS, without creating cloud credentials or copying secrets by hand or editing manifests after the fact. Development stays on local Compose; the one-time provider-console bootstrap for OAuth clients is documented separately.

**Why this priority**: Nothing can be deployed, tested, or recovered until an environment exists and can be recreated identically. Manual setup makes every later guarantee unverifiable.

**Independent Test**: Provision a fresh staging environment from an empty project using only documented inputs and a short-lived federated identity. Deploy the current release and reach the health endpoint. Destroy the environment and recreate it with the same inputs.

**Acceptance Scenarios**:

1. **Given** an empty cloud project and an operator with the documented bootstrap roles, **When** provisioning runs, **Then** all required infrastructure, identities, secrets, and outputs exist and are recorded without manual console steps outside the documented one-time OAuth provider bootstrap.
2. **Given** the same automation and different environment inputs, **When** a second environment is created, **Then** its resources, identities, secrets, and data are isolated from the first and cannot be reached with the first environment's credentials.
3. **Given** an already provisioned environment, **When** provisioning runs again, **Then** it converges without duplicating resources or destroying unrelated state.
4. **Given** a need to retire an environment, **When** teardown runs, **Then** that environment's resources are removed and other environments remain intact.
5. **Given** the repository, **When** an auditor inspects git, built images, and committed manifests, **Then** no credential or secret value is present.

---

### User Story 2 - Start the backend from documented configuration (Priority: P1)

An operator deploys the backend with the documented non-secret settings and secret references. It binds the port the platform provides, connects to its dependencies, and refuses to start when a required production value is missing or invalid.

**Why this priority**: A service that depends on undocumented or hardcoded values cannot be promoted across environments or operated safely. Failing fast prevents a half-configured instance from accepting schedules it cannot fulfil.

**Independent Test**: Run the backend in a local container with only the documented local settings and no cloud credentials. Then run it with production settings while removing one required value at a time and confirm it exits before opening a listener.

**Acceptance Scenarios**:

1. **Given** only the documented non-secret settings and secret references, **When** the backend starts, **Then** it binds the configured port, connects to its dependencies, and reports ready.
2. **Given** a production environment with a missing, blank, or placeholder required value, **When** the backend starts, **Then** it exits non-zero before accepting traffic and names every missing or invalid value and the environment in a single clear error.
3. **Given** a platform that supplies a port, **When** the backend starts, **Then** it binds that port; when no port is supplied, **Then** it uses a documented local default only.
4. **Given** local development, **When** the documented single command is run, **Then** the stack starts without real cloud credentials or manually created secrets.
5. **Given** the source, images, and committed manifests, **When** they are scanned, **Then** no hardcoded host, port, credential, or environment-specific endpoint prevents promotion.
6. **Given** a malformed value such as an invalid URL or unsupported TLS mode, **When** the backend starts, **Then** it fails with an actionable message rather than degrading silently.
7. **Given** startup and request logs, **When** they are inspected, **Then** no secret value appears.

---

### User Story 3 - Serve the frontend independently from another origin (Priority: P1)

A frontend release manager deploys the frontend to its own Cloud Run service and points it at a backend in another environment through runtime configuration. Users can schedule, list, cancel, and receive live notifications over HTTPS and secure WebSockets.

**Why this priority**: The frontend must be releasable on its own schedule and portable to another host later. A same-origin proxy or build-time backend URL would block both goals and break as soon as the services are separated.

**Independent Test**: Deploy one frontend image to a staging service, configure it at runtime to call a backend on a different host, and complete schedule, list, cancel, and live delivery in a browser over HTTPS/WSS.

**Acceptance Scenarios**:

1. **Given** one built frontend image, **When** it is deployed to staging and production with different runtime values, **Then** it calls the correct API and WebSocket endpoints in each environment without being rebuilt.
2. **Given** the frontend and backend are on different origins, **When** a user schedules, lists, cancels, and waits for a delivery, **Then** all operations succeed and the live message arrives.
3. **Given** an origin not on the allowlist, **When** it calls the API or attempts a WebSocket connection, **Then** the request is rejected and the browser receives a clear failure.
4. **Given** the frontend is served over HTTPS, **When** it connects to the backend, **Then** it uses a secure WebSocket and produces no mixed-content error.
5. **Given** a new frontend release, **When** it is deployed, **Then** the entry document and runtime configuration are not served stale while hashed assets use long-lived caching.
6. **Given** a faulty frontend release, **When** it is rolled back, **Then** the previous revision serves traffic without requiring a backend release.
7. **Given** the existing REST and WebSocket contracts, **When** the frontend is separated, **Then** success payloads and delivery behaviour are unchanged for authenticated clients.
8. **Given** missing or invalid runtime configuration, **When** the frontend loads, **Then** it reports a clear configuration error instead of silently falling back to the same origin.
9. **Given** an unauthenticated user, **When** they open the frontend in staging or production, **Then** Google Sign-In, email/password, and at least one additional provider such as GitHub are offered, and no anonymous path is available.

---

### User Story 4 - Operate durable, self-hosted Temporal (Priority: P1)

A platform engineer runs a production Temporal cluster with durable persistence, mutual TLS, namespaced retention, an internal-only UI, backups, and a worker that scales independently from the API.

**Why this priority**: Durable orchestration is the core reliability guarantee. A production cluster that loses state on restart, exposes its UI, or couples worker capacity to API traffic undermines the product's central promise.

**Independent Test**: With pending schedules, restart a Temporal pod and fail over the database; confirm every accepted schedule is still delivered or cancellable. Then stop Temporal and confirm new schedule requests fail fast without creating orphan rows.

**Acceptance Scenarios**:

1. **Given** the API and worker workloads, **When** traffic or backlog changes, **Then** each scales and deploys independently while sharing the same release image.
2. **Given** pending schedules, **When** a Temporal pod restarts, **Then** no accepted schedule is lost and each is delivered or remains cancellable.
3. **Given** pending schedules, **When** the database fails over, **Then** no accepted schedule is lost and processing resumes within the recovery target.
4. **Given** a client without valid certificates, **When** it connects to Temporal, **Then** the connection is rejected; clients and workers with valid, rotated certificates connect over mutual TLS.
5. **Given** the Temporal UI, **When** it is accessed from the public internet, **Then** it is unreachable; authorized operators reach it only through a private or identity-aware path.
6. **Given** a schema version change, **When** the cluster is upgraded, **Then** versioned schema jobs run before the server and no auto-setup image is used in production.
7. **Given** a backup, **When** it is restored into a scratch environment, **Then** workflows and visibility data are usable, retention policies are enforced, and the restore meets the 1-hour recovery point and 8-hour recovery time objectives.
8. **Given** a Temporal upgrade, **When** it is performed, **Then** components are upgraded in a documented order with a tested rollback path.
9. **Given** Temporal is unavailable, **When** a schedule request arrives, **Then** the API returns a clear service-unavailable error and creates no notification row.
10. **Given** a growing task backlog, **When** operators inspect dashboards, **Then** backlog, task timeouts, activity failures, and persistence latency are visible.
11. **Given** a user's WebSocket connection is held by one API replica, **When** the worker delivers a notification from another pod, **Then** the message reaches that connection through the fan-out, and a concurrent cancel on a different replica resolves by the documented precedence rule.

---

### User Story 5 - Trace and observe a notification end to end (Priority: P2)

An on-call engineer follows one scheduled notification from the inbound HTTP request through the Temporal workflow and activity to the WebSocket delivery in a single trace, with correlated logs, dashboards, and alerts.

**Why this priority**: Without a connected trace, failures across asynchronous boundaries are diagnosed by guesswork. Operational signals are also required to prove the service is healthy after cutover.

**Independent Test**: Schedule a notification while tracing is enabled, then open the trace and confirm it contains the HTTP, database, workflow, activity, and WebSocket delivery spans. Confirm the existing metrics endpoint still returns the same series.

**Acceptance Scenarios**:

1. **Given** tracing is enabled, **When** a notification is scheduled and delivered, **Then** one trace contains spans for the HTTP request, database access, workflow, activity, and WebSocket delivery and is visible within one minute.
2. **Given** an asynchronous boundary, **When** control passes from HTTP to Temporal and back to WebSocket delivery, **Then** trace context is preserved and the spans share one trace identifier.
3. **Given** a request or delivery, **When** its structured log entries are inspected, **Then** they include the trace and span identifiers, service, environment, severity, and a non-sensitive notification reference.
4. **Given** the existing Prometheus metrics, **When** telemetry is enabled, **Then** the metrics endpoint keeps the same names, types, labels, and semantics and no series is emitted twice.
5. **Given** production traffic, **When** operators open the dashboards, **Then** they show availability, delivery success, latency, worker backlog, active WebSocket connections, database saturation, event-loop lag, and Temporal task failures.
6. **Given** an SLO breach or sustained error rate, **When** the condition persists for the alert window, **Then** the on-call channel is notified within five minutes with a link to the relevant dashboard and runbook.
7. **Given** the telemetry collector is unavailable, **When** requests are served, **Then** the service continues to accept and deliver notifications and buffers or drops telemetry within configured limits.
8. **Given** traces and logs, **When** they are inspected, **Then** notification bodies and raw user identifiers are absent or irreversibly masked.
9. **Given** production traffic, **When** sampling is configured, **Then** sampling is parent-based, lower in production, and errors are always retained where the platform supports it.

---

### User Story 6 - Expose the public API safely (Priority: P2)

A security engineer exposes the API on the public internet with TLS, authentication, rate limiting, a web application firewall, private database connectivity, default-deny networking, restricted pods, scanned images, and rotating secrets.

**Why this priority**: The current API has no authentication, and exposing it unchanged would let anyone schedule, read, or cancel another user's notifications. Security controls are a release blocker, not a later hardening task.

**Independent Test**: From the public internet, attempt an unauthenticated schedule and WebSocket connection, exceed the rate limit, and probe the database endpoint. Confirm each attempt is rejected while an authorized client still completes the full flow.

**Acceptance Scenarios**:

1. **Given** staging or production, **When** an unauthenticated client calls the API or opens a WebSocket, **Then** the request is rejected with an authentication error and no notification is created or exposed.
2. **Given** an authenticated client, **When** it completes the normal flow, **Then** schedule, list, cancel, stats, and delivery behave as before.
3. **Given** a client exceeding its request or connection budget, **When** it continues, **Then** the service returns a rate-limit response with a retry hint and the WebSocket handshake is refused.
4. **Given** public traffic, **When** it reaches the ingress, **Then** only TLS 1.2 or newer is accepted, plaintext is redirected or refused, and HSTS is present.
5. **Given** the application database, **When** its network exposure is inspected, **Then** it has no public address and only the API and worker identities can connect.
6. **Given** the cluster, **When** network policies are inspected, **Then** default deny applies and only the documented API, worker, Temporal, database, and observability paths are allowed.
7. **Given** application pods, **When** their security context is inspected, **Then** they run as non-root with no privilege escalation, a read-only root filesystem where possible, seccomp, and resource limits under the restricted Pod Security Standard.
8. **Given** a release image, **When** it is scanned, **Then** no critical or high vulnerability is deployed and the image is referenced by digest.
9. **Given** a secret rotation, **When** the new version is published, **Then** workloads receive it without an image rebuild, and the rotation is auditable.
10. **Given** a local environment, **When** authentication is explicitly disabled for development, **Then** that opt-out cannot be enabled in staging or production.
11. **Given** an authenticated client, **When** it requests, cancels, or subscribes to another user's notification, **Then** the request is rejected and no data is exposed.

---

### User Story 7 - Release through CI/CD with security gates (Priority: P2)

A developer opens a pull request. The pipeline runs tests, validates configuration, and scans secrets, images, manifests, and infrastructure. A merge deploys to staging, runs the end-to-end suite, and waits for approval before promoting the identical artifact to production. A failed release can be rolled back.

**Why this priority**: Manual releases and long-lived cloud keys are the main sources of drift and credential risk. Automated gates make the guarantees in this specification repeatable.

**Independent Test**: Open a pull request that introduces a fake secret and a privileged container; confirm the pipeline blocks it. Merge a valid change, confirm staging deployment and E2E, then approve production promotion of the same digest.

**Acceptance Scenarios**:

1. **Given** a pull request, **When** tests, configuration validation, secret scanning, image scanning, manifest policy, or infrastructure validation fails, **Then** the pipeline blocks the change with a clear report.
2. **Given** a GitHub workflow that needs cloud access, **When** it authenticates, **Then** it uses workload identity federation and no long-lived service account key exists.
3. **Given** a successful build, **When** it is promoted, **Then** staging and production run the same image digest and the promotion is recorded.
4. **Given** a merge to the main branch, **When** staging deploys, **Then** schema migrations and smoke checks run first and the existing end-to-end suite passes against staging.
5. **Given** a production promotion, **When** it starts, **Then** it requires an explicit approval and reuses the staging artifact rather than rebuilding.
6. **Given** a failed smoke test or E2E run, **When** the pipeline stops, **Then** the previous revision remains serving and the failure is reported.
7. **Given** a need to roll back, **When** the rollback workflow runs, **Then** the previous image digest and compatible schema are restored within the target window.
8. **Given** pipeline logs, **When** they are inspected, **Then** secret values are masked and never printed.
9. **Given** the default branch, **When** scheduled security and drift checks run, **Then** new vulnerabilities, policy drift, and infrastructure divergence are reported.

---

### User Story 8 - Recover, migrate, and roll back without losing schedules (Priority: P3)

An on-call engineer handles a Temporal or database incident using a runbook. The team migrates from the local Compose stack to staging and then production in controlled phases, runs failure and restore drills, and can roll back a release or the cutover.

**Why this priority**: A deployment that cannot be recovered or reversed is not operable. The drills turn the durability and rollback claims into evidence.

**Independent Test**: Run the documented restore and failover drills in staging, then roll back one release. Confirm no accepted schedule is lost, clients continue to work, and each step is recorded.

**Acceptance Scenarios**:

1. **Given** a Temporal failure, database failover, certificate or secret expiry, WebSocket incident, or failed release, **When** the on-call engineer opens the runbook, **Then** it contains detection, impact, mitigation, escalation, and verification steps that match the deployed system.
2. **Given** a backup, **When** the restore drill runs, **Then** the application database meets its recovery point and recovery time objectives and the evidence is recorded.
3. **Given** pending schedules, **When** a Temporal pod restarts or the database fails over, **Then** no accepted schedule is lost.
4. **Given** a release regression, **When** rollback runs, **Then** the previous revision serves within the target window and the schema remains compatible.
5. **Given** the migration from local Compose, **When** staging is cut over, **Then** the existing REST and WebSocket contracts still work for authenticated clients and the end-to-end suite passes.
6. **Given** production cutover, **When** traffic moves to the new environment, **Then** DNS, TLS, authentication, and frontend configuration are switched in a documented order with a tested reverse path.
7. **Given** a schema change, **When** it is applied, **Then** it is versioned, locked against concurrent runs, backward-compatible with the previous release, and reversible or forward-fixable.
8. **Given** an alert, **When** it fires, **Then** ownership, escalation, and the relevant dashboard and runbook are documented.

---

### Edge Cases

- A required production value is missing, blank, whitespace, or still set to a sample placeholder.
- The platform supplies a different port than the local default, or restarts the process with a new port.
- The frontend is deployed before its API endpoint exists, or the configured endpoint is unreachable or malformed.
- A CORS preflight succeeds but the WebSocket origin is rejected, or an intermediary strips the origin header.
- A load balancer closes an idle WebSocket connection; the client must reconnect and recover missed notifications by listing.
- A database password or Temporal certificate rotates while connections and workflows are in flight.
- A Temporal pod restarts or the database fails over in the middle of a workflow or activity.
- A schema migration job is retried, runs concurrently, or fails halfway.
- A rollback follows a schema change that is not backward-compatible.
- The telemetry collector is down, slow, or applying backpressure.
- Clock skew makes a scheduled time appear to be in the past.
- A cloud quota, region outage, or image-pull failure prevents a rollout.
- A burst of WebSocket connections or a denial-of-service attempt exhausts connection or memory limits.
- Rate limiting misclassifies users behind a shared network address.
- A delivery and a cancel for the same notification reach different API replicas concurrently.
- Local Compose runs with no cloud credentials and no external identity provider.

## Clarifications

### Session 2026-12-02

- Q: With the API and worker running as separately scaled workloads, how should a due notification reach the WebSocket connection held in a specific API replica's memory? → A: Worker publishes each delivery to Cloud Pub/Sub; every API replica receives it and only the replica holding that user's session writes, with cancel/delivery coordination through a shared database primitive.
- Q: How should staging and production be separated in Google Cloud so that one environment's credentials cannot reach the other? → A: A dedicated GCP project per cloud environment (production and staging at minimum); development stays on local Compose.
- Q: After a caller is authenticated, should the API derive the notification owner from the token and reject requests that target another user's data? → A: Owner is the token subject; a mismatched `userId` is rejected with `403`, and ownership is enforced on schedule, list, detail, stats, cancel, and WebSocket subscription. A resource that does not belong to the caller is reported as `404` to avoid leaking existence.
- Q: What recovery point and recovery time objectives must the Temporal persistence database meet? → A: A 1-hour RPO and 8-hour RTO for a full restore; high-availability failover covers routine pod and zone failures.
- Q: How should end users sign in to the frontend in staging and production? → A: Google Identity Platform with its SDK and drop-in UI; Google Sign-In must always be enabled and offered, email/password must be enabled, and additional providers such as GitHub must be available; no separate authentication service is created.

## Requirements *(mandatory)*

### Configuration and Portability

- **FR-001**: The project MUST publish a configuration contract that lists every setting with its purpose, classification as non-secret or secret, whether it is required per environment, its local-only default, its validation rule, and the workload that consumes it.
- **FR-002**: The backend MUST validate all required configuration before opening a listener or connecting to dependencies, exit non-zero on failure, and report every missing or invalid value together with the environment name in one actionable message.
- **FR-003**: Staging and production MUST NOT supply defaults for required values; defaults are permitted only when the environment is explicitly local.
- **FR-004**: Every host, port, URL, and credential MUST come from configuration or a secret reference; the HTTP server MUST bind the port supplied by the platform when present and a documented local default only when absent.
- **FR-005**: Docker Compose MUST start the full local stack with one documented command, no cloud credentials, and no manually created secrets.
- **FR-006**: The configuration contract MUST be machine-checkable and validated both in continuous integration and at startup against the same rules.
- **FR-007**: The configuration contract and deployment MUST NOT include unused settings or services; a dependency that the application does not use MUST be removed or explicitly documented as non-required for production.
- **FR-008**: Startup errors, configuration dumps, and logs MUST redact secret values.

### Secrets and Identity

- **FR-009**: All secrets MUST live in Secret Manager and reach workloads through External Secrets Operator and Workload Identity; no secret value may appear in git, a container image, or a committed manifest.
- **FR-010**: No long-lived service account key may be created or used; GitHub Actions MUST authenticate through workload identity federation, and each workload MUST have its own least-privilege service account.
- **FR-011**: Secret rotation MUST be documented and supported without rebuilding images; workloads MUST either consume the rotated value or restart safely, and a failed rotation MUST NOT expose or retain the old value.
- **FR-012**: Each cloud environment MUST be isolated in its own GCP project, with separate identities, secrets, quotas, and data; credentials from one environment MUST NOT grant access to another.

### Temporal Production

- **FR-013**: Production Temporal MUST be self-hosted with pinned versions, no auto-setup image, redundant frontend, history, matching, and worker services, and persistence on a Cloud SQL PostgreSQL database separate from the application database.
- **FR-014**: Temporal schema setup and upgrades MUST run as versioned, idempotent jobs separate from the server, ordered before the server version that requires them, and protected against concurrent runs.
- **FR-015**: Temporal MUST use a namespace per environment with an explicit retention policy, and its visibility store MUST be explicitly configured and sized.
- **FR-016**: Mutual TLS MUST be enforced for Temporal clients, workers, and internal services; certificates MUST be rotated automatically and plaintext connections MUST be rejected.
- **FR-017**: The Temporal UI MUST be internal only, reachable through a private path or identity-aware proxy, and MUST NOT be exposed on the public ingress.
- **FR-018**: The Temporal database MUST have automated backups and point-in-time recovery and MUST meet a 1-hour recovery point objective and an 8-hour recovery time objective for a full restore; high-availability failover, not restore, covers routine pod and zone failures, and a restore into a scratch environment MUST be demonstrated before production.
- **FR-019**: Temporal upgrades MUST pin chart and image versions, follow a documented component order, check compatibility, and provide a rollback path that does not lose in-flight workflows.
- **FR-020**: The API and the worker MUST be independently deployable and scalable workloads built from the same release image, selected by role, with configurable worker concurrency and a graceful drain. Delivery from the worker to a WebSocket client MUST cross the process boundary through a managed Cloud Pub/Sub fan-out; each API replica MUST write only to its own locally held sessions, and cancel-versus-delivery precedence MUST use a shared database primitive rather than in-process state.
- **FR-021**: Temporal unavailability MUST cause schedule requests to fail fast with a clear service-unavailable response and no orphan database row, while schedules already accepted MUST survive restarts and failovers.
- **FR-022**: Temporal health, task backlog, workflow task timeouts, activity failures, and persistence latency MUST be observable and alertable.

### Environments and Infrastructure

- **FR-023**: Infrastructure as code MUST provision all cloud resources for an environment, use remote state with locking and versioning, be idempotent, and support teardown without affecting other environments.
- **FR-024**: Development, staging, and production MUST be parameterized from the same automation; staging and production MUST each run in a dedicated GCP project with separate secrets and data, and development MUST run locally through the documented Compose command and the same configuration contract.
- **FR-025**: A container registry MUST store all release images with immutable digests, retention rules, and vulnerability scanning.
- **FR-026**: Workloads MUST be deployed from version-controlled Helm or Kustomize definitions per environment, with no manual post-deployment edits and a render diff in continuous integration.
- **FR-027**: Cloud SQL for PostgreSQL MUST use private connectivity, automated backups, point-in-time recovery, a maintenance window, and TLS; production MUST be highly available, and Temporal persistence MUST be separated from application data.
- **FR-028**: DNS and TLS MUST be parameterized per environment, use managed certificates with automated renewal, and avoid manually managed certificate files in the repository.
- **FR-029**: Production MUST define capacity, autoscaling, disruption budgets, node pools, resource requests and limits, and budget alerts.

### Observability

- **FR-030**: The backend MUST initialize telemetry at startup and export traces, metrics, and logs through an OpenTelemetry Collector to Google Cloud Observability; an optional Grafana backend MAY consume the same signals.
- **FR-031**: Telemetry MUST cover inbound HTTP requests, database calls, Temporal client, workflow, and activity boundaries, WebSocket connections, and delivery writes, with context propagated across asynchronous boundaries.
- **FR-032**: A scheduled notification MUST produce one trace that connects the HTTP request, workflow, activity, and WebSocket delivery.
- **FR-033**: Logs MUST be structured, include timestamp, severity, service, environment, trace and span identifiers, and a non-sensitive notification reference, and MUST NOT contain notification bodies or raw user identifiers.
- **FR-034**: The existing Prometheus metrics endpoint MUST remain available with unchanged names, types, labels, and semantics; telemetry MUST NOT emit a duplicate series from a second registry.
- **FR-035**: Dashboards and alerts MUST cover availability, delivery success, delivery latency, worker backlog, active WebSocket connections, database saturation, event-loop lag, and Temporal task failures.
- **FR-036**: Sampling MUST be configurable and parent-based, lower in production, and errors MUST be retained where the platform supports it; telemetry failure or backpressure MUST NOT block request handling.
- **FR-037**: Telemetry MUST have documented retention and cost controls.

### Frontend Independence

- **FR-038**: The frontend MUST be deployed as its own Cloud Run service from its own image, listen on the platform-supplied port, run as non-root, and be releasable and rollbackable independently of the backend.
- **FR-039**: The frontend MUST read the API base URL, WebSocket base URL, and public authentication provider settings (issuer, client ID, and provider configuration) from runtime configuration so one image can be promoted across environments without a rebuild.
- **FR-040**: The frontend MUST NOT depend on a same-origin proxy; it MUST call absolute configured endpoints and use secure WebSockets when served over HTTPS.
- **FR-041**: The frontend MUST serve the entry document and runtime configuration without stale caching while hashed static assets use long-lived immutable caching, and releases MUST invalidate only what changed.
- **FR-042**: The backend MUST enforce a per-environment CORS allowlist and validate WebSocket origins; preflight requests MUST work for allowed origins and unlisted origins MUST be rejected.
- **FR-043**: A CDN MAY be added in front of the frontend later through infrastructure and DNS changes without changing the application, its build, or its runtime contract.
- **FR-044**: A frontend release MUST NOT require a backend release, and a backend release MUST NOT require a frontend rebuild; the existing REST and WebSocket success contracts MUST remain unchanged.

### Security

- **FR-045**: All public traffic MUST use TLS 1.2 or newer with HSTS; plaintext MUST be refused or redirected; internal service traffic MUST use TLS where the platform supports it.
- **FR-046**: Staging and production MUST require API authentication using standards-compliant OIDC bearer tokens, including WebSocket handshakes; local development MAY explicitly disable authentication, but that opt-out MUST be impossible in staging and production. The notification owner MUST be the validated token subject; a request that names a different `userId` MUST be rejected, and ownership MUST be enforced on every read, write, and delivery channel. Google Sign-In MUST be enabled and offered, email/password authentication MUST be enabled and offered through the managed provider, and at least one additional provider such as GitHub MUST also be available; users MAY choose any enabled method, and Google MUST NOT be disabled. The managed provider MUST handle password storage, email verification, password reset, and brute-force protection; the application MUST NOT store credentials.
- **FR-047**: The public API MUST enforce configurable rate limits per identity and per network address, return a retry hint when exceeded, and apply limits to WebSocket handshakes and connection counts.
- **FR-048**: A web application firewall MUST protect the public ingress with managed OWASP-style rules, request size and header limits, and denial-of-service protections.
- **FR-049**: Kubernetes network policies MUST default to deny and allow only the documented API, worker, Temporal, database, ingress, and observability paths.
- **FR-050**: Application pods MUST comply with the restricted Pod Security Standard, run as non-root, disable privilege escalation, use a read-only root filesystem where possible, apply seccomp, and define resource requests and limits.
- **FR-051**: The application database MUST have no public address, accept only private connections from authorized identities, use TLS, and separate application and Temporal database users with least privilege.
- **FR-052**: Release images MUST be scanned for vulnerabilities, accompanied by a software bill of materials, referenced by digest, and blocked from deployment when critical or high findings are present without an approved exception.
- **FR-053**: Dependencies and infrastructure code MUST be scanned on a schedule, and a patch timeline MUST be defined for critical, high, and moderate findings.
- **FR-054**: Authentication failures, authorization decisions, secret access, and administrative changes MUST be auditable and retained for the documented period.
- **FR-055**: WebSocket connections MUST enforce authentication, origin validation, payload and connection limits, idle timeouts, and abuse protection. Each connection MUST be bound to the authenticated subject, and a `userId` that does not match that subject MUST be rejected.

### Operations, Migration, and Recovery

- **FR-056**: Runbooks MUST exist for Temporal failure and upgrade, database failover, certificate and secret rotation, WebSocket incidents, release rollback, and backup restore, and MUST match the deployed topology.
- **FR-057**: Backup and restore drills MUST run before production and on a documented cadence, with recovery point, recovery time, and evidence recorded.
- **FR-058**: The migration from the local Compose stack to staging and then production MUST be phased, preserve the existing REST and WebSocket contracts for authenticated clients, and retain a tested rollback path at each phase.
- **FR-059**: Schema changes MUST use a versioned migration tool rather than database initialization scripts, run as a job before rollout under a lock, and remain backward-compatible with the previous release.
- **FR-060**: A release rollback MUST be tested and MUST restore the previous image digest within the target window while keeping the schema compatible.
- **FR-061**: A Temporal pod restart and a database failover MUST NOT lose any accepted schedule, and recovery MUST complete within the documented objective.
- **FR-062**: Alert ownership, escalation, dashboards, and runbooks MUST be documented and reachable from each alert.
- **FR-063**: DNS, TLS, authentication, and frontend cutover MUST follow a documented order with a tested reverse path and a communication plan.

### Continuous Integration and Delivery

- **FR-064**: Pull-request checks MUST include unit tests, configuration validation, secret scanning, container vulnerability scanning, manifest policy checks, infrastructure validation, and a frontend build.
- **FR-065**: Cloud authentication in GitHub Actions MUST use workload identity federation with least-privilege roles and environment protection; no service account key may be stored.
- **FR-066**: The pipeline MUST build an image once, record its digest and provenance, push it to the registry, and promote the same digest through environments.
- **FR-067**: Merges to the main branch MUST deploy to staging, run migrations and smoke checks, and execute the existing end-to-end suite; production promotion MUST require manual approval and reuse the staging artifact.
- **FR-068**: Every deployment MUST support a tested rollback, produce an audit trail, and mask secret values in logs.
- **FR-069**: Scheduled checks MUST detect new vulnerabilities, policy drift, and infrastructure drift, and MUST report them to the owning team.

### Requirement Coverage

| User story | Primary requirements |
|------------|----------------------|
| US1 — Environment from code | FR-023 to FR-029 |
| US2 — Backend configuration | FR-001 to FR-008 |
| US3 — Independent frontend | FR-038 to FR-044 |
| US4 — Production Temporal | FR-013 to FR-022 |
| US5 — End-to-end observability | FR-030 to FR-037 |
| US6 — Public API security | FR-045 to FR-055 |
| US7 — CI/CD release gates | FR-064 to FR-069, FR-009 to FR-012 |
| US8 — Recovery and migration | FR-056 to FR-063 |

## Key Entities

- **Environment**: A staging or production deployment with its own isolation boundary (a dedicated GCP project for cloud environments), configuration, identities, secrets, data, DNS, and release history; development is the local Compose environment.
- **Workload**: An independently deployable and scalable unit such as the API, worker, frontend, Temporal service, or telemetry collector, identified by image digest, role, service account, and resource profile.
- **Configuration Entry**: A named setting with its classification, required environments, local-only default, validation rule, and consuming workload.
- **Secret Reference**: A named pointer to a Secret Manager value, its rotation owner, and the workloads authorized to consume it; the value itself is never part of the specification or repository.
- **Release**: A versioned set of image digests, workload definitions, schema migrations, and configuration changes that can be promoted and rolled back as one unit.
- **Notification**: The existing user-facing scheduled message; its product behaviour and data model are unchanged by this feature.
- **Delivery Trace**: The connected record of one notification's inbound request, workflow, activity, database access, and WebSocket delivery.
- **Operational Signal**: A dashboard, alert, or service-level objective that describes availability, delivery success, latency, backlog, connections, or saturation.
- **Runbook**: The documented detection, mitigation, escalation, verification, and rollback steps for a named failure mode.
- **Drill**: A recorded exercise that proves backup restore, failover, rollback, or cutover within its objective.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A fresh environment can be provisioned and deployed from code by one engineer in under 90 minutes using documented inputs, with zero manual secret creation or copying during environment provisioning; the documented one-time OAuth provider bootstrap is excluded and seeds its client credentials into Secret Manager without entering Terraform state or git.
- **SC-002**: Secret scanning finds zero credentials or secret values in git, built images, or committed manifests across all environments.
- **SC-003**: The backend starts with only the documented settings and fails within 10 seconds on a missing required production value, naming every problem and opening no listener.
- **SC-004**: The frontend, served from a different origin, completes schedule, list, cancel, and live WebSocket delivery in 100% of end-to-end runs over HTTPS/WSS.
- **SC-005**: At least 95% of sampled notifications produce one trace that connects the HTTP request, workflow, activity, and WebSocket delivery, visible within one minute.
- **SC-006**: The existing end-to-end suite passes 100% against staging, and the local stack still starts with one command and no cloud credentials.
- **SC-007**: A Temporal pod restart and a database failover lose zero accepted schedules, with recovery inside the documented objective and zero recovery point loss for accepted schedules.
- **SC-008**: Production meets a 99.9% monthly availability objective, at least 99.5% delivery success, and a p95 delivery no later than 5 seconds after the scheduled time for connected users; alerts fire within 5 minutes.
- **SC-009**: A backend, frontend, or Temporal rollback completes within 30 minutes and succeeds in 100% of drills without changing the client contract.
- **SC-010**: Every pull request passes the required gates, zero critical or high vulnerabilities reach a deployed environment, and policy violations block the pipeline.
- **SC-011**: In staging and production, 100% of unauthenticated API and WebSocket attempts and 100% of attempts to access another user's notifications are rejected, rate limits return a retry hint, and the database has no public endpoint.
- **SC-012**: A database restore drill meets a 15-minute recovery point and 4-hour recovery time objective for the application database, with evidence recorded.
- **SC-013**: Monthly cloud spend stays within the approved budget, and budget alerts notify the owner before a 20% overrun.
- **SC-014**: A Temporal persistence restore drill meets a 1-hour recovery point and an 8-hour recovery time objective, with evidence recorded.
- **SC-015**: In staging and production, Google Sign-In, email/password, and at least one additional provider such as GitHub are available to every unauthenticated user, 100% of frontend sessions require authentication through an enabled method, and no anonymous path is reachable.

## Scope Boundaries

**In scope**: environment provisioning, configuration and secrets, production Temporal, independent frontend hosting, OpenTelemetry, security controls, observability and operations, migration and rollback, and continuous delivery for the existing notification system.

**Out of scope**: changing notification product behaviour or the data model; a separate authentication service; multi-region active-active operation; mobile clients; a CDN in the first release; Temporal Cloud; making Cloud Build mandatory; rewriting the application or introducing a new programming language; and performing the deployment itself as part of this specification.

## Assumptions

- **Cluster mode**: GKE Standard is the target because self-hosted Temporal, StatefulSets, and mutual TLS need control that Autopilot may restrict. Node pools are separated by workload class.
- **Environment isolation**: Staging and production each run in a dedicated GCP project with their own IAM, quotas, secrets, and data. Development is the local Compose environment and is not provisioned as a cloud project in the first release.
- **Provider bootstrap**: Creating the Google OAuth client and the GitHub OAuth app is a one-time provider-console step outside per-environment provisioning. The operator records the client IDs and secrets through the documented bootstrap procedure into Secret Manager; Terraform and Identity Platform reference the secret names, never the values, so no secret enters state, git, an image, or a manifest.
- **Region and topology**: A single region is sufficient for the first release; multi-region active-active is out of scope.
- **Database topology**: Cloud SQL for PostgreSQL 16 is used with private IP. Production runs a highly available application instance and a dedicated Temporal instance, each in its own project; staging runs smaller instances in its own project, and development uses local PostgreSQL. Initial sizing is small and revised from measurements, not guessed at launch. Temporal's dedicated instance uses HA for routine failover; its backup restore targets a 1-hour RPO and 8-hour RTO.
- **Authentication**: The reference provider is Google Identity Platform using standard OIDC bearer tokens. Google Sign-In is mandatory and always offered; email/password is enabled through the managed user store; additional providers such as GitHub are available. The application does not store passwords; email verification, password reset, and brute-force protection are provider-managed. The exact list beyond these required methods is configuration. The API validates tokens and derives the caller identity; the provider can be replaced with another OIDC issuer without changing the notification contract. The token subject is the notification owner, and requests naming another `userId` are rejected. No separate authentication service is created in this release. Local development explicitly disables authentication.
- **Telemetry backend**: Google Cloud Trace, Monitoring, and Logging are the first-release backend. Grafana is optional and consumes the same signals; it is not required for release. The Prometheus metrics endpoint remains part of the contract.
- **Domains and certificates**: Exact domain names and DNS ownership are decided during planning. The specification requires them to be parameterized, managed, and automatically renewed; it does not fix a name.
- **Traffic and capacity**: Expected traffic is low to moderate. The worker starts with a small replica count but is independently scalable; autoscaling and load tests determine the final size.
- **Budget**: A baseline monthly budget is documented with alerts. Cost optimization of the frontend hosting or a CDN is deferred until measurements justify it.
- **CI/CD ownership**: The GitHub repository can use OIDC federation, protected environments, and required reviewers; repository administrators will configure these controls.
- **Cloud governance**: The target organization permits the required Google Cloud services, organization policies, and quotas, or the provisioning process documents the exceptions.
- **Unused dependencies**: Redis is not used by the current application and is removed from the production topology; local Compose is simplified or documents why a service remains.
- **Contract compatibility**: Existing REST and WebSocket success responses remain unchanged. Authentication and ownership checks add rejection responses and rate limiting adds a retry response; the frontend adds a mandatory sign-in step with Google, email/password, and additional providers. These are documented contract additions, not behaviour changes for authorized clients.
- **Data model**: No notification table or product data model change is required. Schema migration tooling is introduced without altering existing tables.
- **Backend process**: The current single process gains an explicit API or worker role so the same image can serve both deployments; this is a deployment change, not an application rewrite. WebSocket delivery crosses the process boundary through the Pub/Sub fan-out, replacing in-process session lookups and the in-memory cancel lock; constitution amendments 2.0.0 and 2.1.0 authorize this topology and the telemetry contract.
- **E2E against staging**: The existing end-to-end suite can obtain a test identity, including an email/password test user, and run against staging without weakening production authentication.
- **Open decisions**: Domains, telemetry backend details, retention periods, numeric rate limits, and the budget amount are settled in planning. `/speckit.clarify` confirmed GKE Standard, a dedicated GCP project per cloud environment, Google Identity Platform with Google Sign-In mandatory, email/password enabled, and additional providers such as GitHub; Cloud Pub/Sub delivery fan-out; and the Temporal recovery objectives.
