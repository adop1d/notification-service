# Quickstart and Validation Guide

Feature: `004-gcp-production-deployment`  
Audience: implementer, reviewer, release engineer  
Status: validation guide; implementation details live in `tasks.md` and the implementation phase.

Use this guide to prove the deployment works end to end. It does not replace the contracts:

- Configuration: [contracts/configuration.md](contracts/configuration.md)
- REST and WebSocket auth: [contracts/openapi.yaml](contracts/openapi.yaml)
- Delivery events: [contracts/delivery-events.md](contracts/delivery-events.md)
- Telemetry: [contracts/telemetry.md](contracts/telemetry.md)
- Data: [data-model.md](data-model.md)
- Decisions: [research.md](research.md)
- Plan: [plan.md](plan.md)

## 1. Prerequisites

Local:

- Docker with Compose v2
- Java 21 and Maven 3.9+
- Node.js 20+ and npm
- `curl`, `jq`, and a WebSocket client (the repository E2E runner is preferred)

Cloud validation:

- Two dedicated GCP projects: one staging, one production
- A base domain with DNS control; staging uses `api.staging.<base>` and `app.staging.<base>`
- Google OAuth client, Identity Platform email/password enabled, GitHub OAuth app
- Terraform 1.9+, `gcloud`, `kubectl`, `helm`, `kustomize`
- Artifact Registry, Cloud SQL, GKE, Pub/Sub, Secret Manager, Cloud Trace/Monitoring/Logging,
  Cloud Armor, and Identity Platform APIs enabled by bootstrap
- GitHub repository with OIDC Workload Identity Federation, protected environments, and required
  reviewers for production
- A monthly budget and alert recipients

Never place secrets in `*.tfvars`, manifests, images, logs, or this guide. Use Secret Manager and
environment variables. `.env*`, `Dockerfile*`, and `package-lock.json` are currently gitignored;
the implementation must commit the Dockerfiles and lockfile and keep only `.env` ignored.

## 2. Local validation

### 2.1 One-command start

```bash
docker compose up --build
```

Expected:

| Check | Expected |
|-------|----------|
| Containers | PostgreSQL, one-shot migration, backend (`SERVICE_ROLE=all`), Temporal, Temporal UI, frontend |
| Redis | No Redis container or `REDIS_URL` |
| Backend health | `curl -fsS http://localhost:8080/health` returns success |
| API health | `curl -fsS http://localhost:8080/api/v1/health` returns success |
| OpenAPI | `curl -fsS http://localhost:8080/api/v1/openapi.yaml` returns the contract; port 8081 is not used |
| Frontend | <http://localhost:3000> loads with auth disabled and the existing manual user id |
| Metrics | `curl -fsS http://localhost:8080/metrics` returns Prometheus text |
| Temporal UI | <http://localhost:8082> loads |
| Cloud credentials | None required |

No migration or manual SQL step is allowed for local startup. The migration service must finish
before the backend becomes ready.

### 2.2 Functional smoke

Schedule with an idempotency key, then repeat it:

```bash
API=http://localhost:8080/api/v1
SCHEDULED_AT="<future-ISO-8601>"

curl -sS -X POST "$API/notifications" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: quickstart-1' \
  -d "{\"userId\":\"local-user\",\"title\":\"Quickstart\",\"body\":\"hello\",\"scheduledAt\":\"$SCHEDULED_AT\",\"channel\":\"websocket\"}"

curl -sS -X POST "$API/notifications" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: quickstart-1' \
  -d "{\"userId\":\"local-user\",\"title\":\"Quickstart\",\"body\":\"hello\",\"scheduledAt\":\"$SCHEDULED_AT\",\"channel\":\"websocket\"}"
```

Expected: the second response returns the existing notification, not a duplicate row or workflow.

Then verify:

```bash
curl -sS "$API/notifications?userId=local-user"
curl -sS "$API/notifications/stats?userId=local-user"
curl -sS -X DELETE "$API/notifications/<id>" -o /dev/null -w '%{http_code}\n'
```

Open the frontend with `local-user`, schedule a notification roughly 20 seconds ahead, and confirm
the WebSocket frame arrives. Cancel another notification before its scheduled time and confirm no
frame arrives. Confirm delivery latency and active connections appear on `/metrics`.

### 2.3 Automated tests

```bash
cd backend && mvn -B test
cd ../frontend && npm ci && npm test
cd .. && node e2e/run.mjs
```

Expected:

- Backend unit tests cover config validation, token verification, ownership, rate limiting,
  presence, delivery bus, duplicate events, cancel precedence, metrics, and log redaction.
- Frontend tests cover runtime config loading, sign-in gating (disabled locally), API/WS URL
  construction, and existing notification flows.
- Existing E2E scenarios pass unchanged: happy path, idempotent duplicate, cancel before and
  after delivery, offline reconnect, Temporal unavailable, and `--break-delivery`.
- `mvn test` is green before any change is considered complete.

### 2.4 Fail-fast configuration

Build the local backend image, then start it in production mode with deliberately missing values:

```bash
docker run --rm \
  -e APP_ENV=production \
  -e SERVICE_ROLE=api \
  notification-backend:local
```

Expected:

- Exit code is non-zero in under 10 seconds.
- No HTTP listener is opened.
- One aggregated error names every missing or invalid required value and the environment, for
  example `APP_ENV=production: missing POSTGRES_URL, AUTH_MODE, AUTH_ISSUER, ...`.
- No secret value appears in the output.

Repeat with a production fixture where `POSTGRES_URL` contains `localhost`, `AUTH_MODE=disabled`,
`DELIVERY_TRANSPORT=inmemory`, a wildcard CORS origin, or a placeholder such as `changeme`. Each
must fail with a specific message. The configuration contract is authoritative.

### 2.5 Local observability

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up --build
```

Expected: Prometheus at <http://localhost:9090> scrapes the backend, Grafana at
<http://localhost:3001> shows the existing notification dashboard, and logs remain JSON. OTLP is
optional locally; the backend must start without a collector.

## 3. Staging validation

### 3.1 Provision and deploy from code

```bash
# Bootstrap creates APIs, the locked state bucket, WIF, and baseline IAM.
terraform -chdir=infra/bootstrap init
terraform -chdir=infra/bootstrap apply -var="project_id=$STAGING_PROJECT"

terraform -chdir=infra/envs/staging init
terraform -chdir=infra/envs/staging apply \
  -var="project_id=$STAGING_PROJECT" \
  -var="base_domain=$BASE_DOMAIN"

gcloud container clusters get-credentials "$STAGING_CLUSTER" --region us-central1 --project "$STAGING_PROJECT"

# CI normally performs these steps; manual validation may use the same rendered output.
kubectl apply -k k8s/overlays/staging
kubectl -n notifications rollout status deploy/backend-api
kubectl -n notifications rollout status deploy/backend-worker
kubectl -n frontend rollout status deploy/frontend
```

Expected:

- All resources are Terraform-managed; remote state is locked and versioned in GCS.
- No service-account keys exist. Workload Identity bindings map each Kubernetes service account
  to a dedicated GCP service account.
- The migration Job completes before API/worker rollout. The runtime users cannot run DDL.
- Images are pulled by digest, scanned, and accompanied by SBOM/provenance.
- A second `terraform apply` and a second manifest apply are no-ops.
- `kubectl -n notifications get pods` shows non-root, read-only-root-filesystem pods with
  resource requests/limits, probes, and a PodDisruptionBudget.
- `kubectl -n notifications get networkpolicy` shows default-deny plus explicit allows.
- The API and SPA are reachable over HTTPS; HTTP redirects to HTTPS; HSTS is present.

### 3.2 Authentication and authorization

Create a staging test user through Identity Platform (Google, email/password, or GitHub). Obtain
an ID token without committing credentials:

```bash
ID_TOKEN=$(curl -sS \
  "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$AUTH_API_KEY" \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"$TEST_EMAIL\",\"password\":\"$TEST_PASSWORD\",\"returnSecureToken\":true}" \
  | jq -r .idToken)
```

Expected:

- `https://app.staging.<base>` presents Google Sign-In, email/password, and GitHub. No anonymous
  notification UI is reachable.
- A valid token can schedule, list, read, and cancel its own notifications.
- Missing/invalid/expired token: `401` with `WWW-Authenticate: Bearer`.
- Token subject A with `userId=B` on schedule/list/stats/WS: `403`.
- Token subject A reading or cancelling B's notification id: `404` (existence is not revealed).
- WebSocket handshake without the `bearer` subprotocol: `401`; with A's token and `userId=B`: `403`.
- Query-string tokens are rejected; the browser uses `Sec-WebSocket-Protocol: bearer, <token>`.
- Signing out removes access; a stale token is rejected after expiry.
- Rate limits return `429` with `Retry-After` on REST and WS handshakes; limits are per identity
  and per IP.

### 3.3 Cross-origin frontend and WebSocket

Open the SPA at `https://app.staging.<base>` and use the browser network panel.

Expected:

- API calls go to `https://api.staging.<base>/api/v1/...`; no same-origin `/api` proxy is used.
- Preflight allows `Authorization`, `Content-Type`, and `Idempotency-Key`; `Retry-After` is
  exposed.
- WebSocket connects to `wss://api.staging.<base>/ws/notifications?userId=<sub>`.
- An origin not in `CORS_ALLOWED_ORIGINS` is rejected for REST and WS.
- Mixed content is impossible: no `http://` or `ws://` URL is emitted under HTTPS.
- `GET /config.js` is `no-store`; `index.html` is revalidated; hashed assets are immutable.
- Rolling the frontend back to the previous Cloud Run revision does not require a backend change,
  and vice versa.

### 3.4 Cross-replica delivery

Scale the API to two replicas, connect a WebSocket, and schedule a notification a few seconds
ahead:

```bash
kubectl -n notifications scale deploy/backend-api --replicas=2
kubectl -n notifications get pods -l app=notification-api -o wide
```

Use the presence table or the WebSocket dashboard to identify the replica holding the session,
then delete that pod before the scheduled time:

```bash
kubectl -n notifications delete pod <holder-pod>
```

Expected:

- The client reconnects to another replica.
- Exactly one frame is written; no duplicate or lost notification.
- The worker publishes a delivery event; every API replica receives a copy; only the replica with
  the socket writes and marks the row delivered.
- The other replicas acknowledge without writing.
- Cancel-before-delivery wins; cancel-after-delivery returns `400`.
- Killing an API replica or worker pod does not lose an accepted schedule. The workflow remains
  durable in Temporal, and the notification is delivered after reconnect/retry.

### 3.5 Trace and telemetry

Schedule a notification, then open Cloud Trace and filter by `notification.id`.

Expected:

- One trace is visible within one minute and contains the HTTP request, database insert, Temporal
  start/workflow/activity, Pub/Sub publish/consume, and WebSocket delivery spans.
- The trace links the asynchronous boundaries; the notification id is on every application span.
- Logs for the request contain the same `trace_id`, `span_id`, service, environment, and severity.
- No title, body, user id, email, token, or idempotency key appears in traces or logs.
- `/metrics` still exposes the four existing series with unchanged names, types, labels, buckets,
  and semantics. There is no duplicate series or second registry.
- With the collector stopped, scheduling and delivery still succeed; telemetry is dropped after
  the bounded queue and an alert fires after five minutes.

### 3.6 Security checks

```bash
curl -sSI "https://api.staging.<base>/health" | grep -i strict-transport-security
curl -sS -o /dev/null -w '%{http_code}\n' "https://api.staging.<base>/api/v1/notifications?userId=me"
openssl s_client -connect "api.staging.<base>:443" -tls1_1 </dev/null
```

Expected:

- HSTS is present; TLS 1.0/1.1 are refused; TLS 1.2+ is accepted.
- Unauthenticated API/WS access is rejected.
- Cloud SQL has no public IP; connections use private IP, TLS, and least-privilege users.
- Cloud Armor blocks the OWASP test payloads and request floods; application rate limits still
  apply behind it.
- Pods run as non-root, read-only root filesystem, `seccompProfile: RuntimeDefault`, with dropped
  capabilities and resource limits.
- NetworkPolicies are default-deny; only required paths are allowed.
- Images are digest-pinned and scanned; no critical/high vulnerability is deployable.
- Secret Manager is the only source of secrets; ESO refresh plus rollout rotates without rebuild.
- Auth failures, authorization decisions, secret access, and admin actions are auditable; secret
  values are absent.

### 3.7 Temporal failure, database failover, and recovery

Use the runbooks and record timestamps and evidence.

Temporal unavailable:

```bash
kubectl -n temporal scale deploy/temporal-frontend --replicas=0
curl -sS -o /dev/null -w '%{http_code}\n' -X POST "https://api.staging.<base>/api/v1/notifications" ...
kubectl -n temporal scale deploy/temporal-frontend --replicas=1
```

Expected: the request returns `503` quickly, the `notifications` row is not left behind, and no
partial schedule exists. Previously accepted schedules remain durable and deliver after Temporal
returns.

Pod restart and Cloud SQL failover:

```bash
kubectl -n notifications delete pod -l app=notification-api
kubectl -n notifications delete pod -l app=notification-worker
gcloud sql instances failover "$STAGING_APP_DB_INSTANCE" --project "$STAGING_PROJECT"
```

Expected: zero accepted schedules are lost; delivery resumes within the objective; the app and
Temporal databases are separate instances; Temporal history is not stored in the app database.

Restore drill:

- Restore the app database to a new Cloud SQL instance and verify notification counts and the
  latest accepted schedule.
- Restore Temporal persistence to a new instance and verify workflow history and namespace.
- Record RPO/RTO evidence; target app RPO 15 minutes/RTO 4 hours and Temporal RPO 1 hour/RTO
  8 hours. Do not cut production over during a drill without the runbook and approval.

### 3.8 Rollback

```bash
kubectl -n notifications rollout undo deploy/backend-api
kubectl -n notifications rollout undo deploy/backend-worker
gcloud run services update-traffic "$STAGING_FRONTEND_SERVICE" \
  --region us-central1 --to-revisions "<previous-revision>=100"
```

Expected:

- The previous image digest is restored; the frontend and backend roll back independently.
- Migrations are additive/backward compatible for one release; the previous app version starts
  against the current schema.
- Smoke tests pass and accepted schedules still deliver.
- Rollback completes within 30 minutes and the exact digests, migration versions, and timestamps
  are recorded in the release record.

### 3.9 CI/CD gates

Open a pull request and confirm all required checks run:

```bash
gh pr checks
```

Expected:

- Backend `mvn -B verify`, frontend `npm ci`, tests, and build.
- Configuration fixture tests, gitleaks, Trivy image scan, Syft SBOM, manifest policy
  (kubeconform/conftest), Terraform fmt/validate, and actionlint.
- No service-account keys; GitHub uses WIF with repository/environment restrictions.
- Main builds once, pushes by digest, records provenance/SBOM, and deploys the same digest to
  staging after migrations and smoke/E2E.
- Production requires manual approval and reuses the exact staging artifact; it does not rebuild.
- A failed smoke test leaves the previous revision serving.
- Logs mask secrets; scheduled vulnerability/policy/IaC drift checks report to the owners.

## 4. Production promotion

1. Confirm staging E2E, cross-replica delivery, trace, security, failover, restore, and rollback
   evidence is current.
2. Approve the protected production environment. The pipeline promotes the recorded digests.
3. Run the production migration Job (backward compatible), then API/worker/frontend rollout.
4. Run smoke checks: health, authenticated schedule, list, WebSocket delivery, cancel, trace,
   `/metrics`, and 401/403/429 behavior.
5. Confirm dashboards and alerts are green; confirm the on-call owner and escalation path.
6. If smoke fails, roll back to the previous digests and keep the previous revision serving.

## 5. Expected results

| Scenario | Pass condition |
|----------|----------------|
| Fresh staging from an empty project | Reproducible in under 90 minutes with no manual secret creation |
| Secrets | Zero secrets in git, images, manifests, logs, or build output |
| Missing production config | Process exits non-zero in under 10 seconds, names every missing/invalid value, opens no listener |
| Local development | One Compose command; no cloud credentials; existing tests/E2E pass |
| Cross-origin SPA | API/WS work from `app.staging.<base>`; origin allowlist enforced; HTTPS/WSS only |
| Auth | Google, email/password, and GitHub work; all sessions authenticated; no anonymous path |
| Ownership | 100% of mismatched reads/writes/WS rejected with 401/403/404 as specified |
| Cross-replica WS | Exactly one delivery across replicas; zero duplicates/losses |
| Temporal/DB failure | Zero accepted-schedule loss; fast 503 with no orphan row when Temporal is down |
| Trace | ≥95% of notifications produce one end-to-end trace visible within one minute |
| Metrics | Existing Prometheus names/types/labels/semantics unchanged; no duplicate series |
| Security | TLS 1.2+, HSTS, private DB, WAF, default-deny NetworkPolicies, restricted PSS, scanned digests |
| Rollback | Previous app/frontend revisions restored within 30 minutes; schema compatible |
| Restore | App 15m RPO/4h RTO; Temporal 1h RPO/8h RTO; drill evidence retained |
| Availability | 99.9% monthly target; ≥99.5% delivery success; p95 ≤5s after scheduled time; alerts <5 minutes |
| CI/CD | All PR gates pass; build once; staging then production promotion by digest; manual prod approval |

## 6. Troubleshooting map

| Symptom | First check |
|---------|-------------|
| Backend exits before listening | Aggregated config error; missing/placeholder/cloud-forbidden value |
| SPA cannot reach API | `config.js`, `API_BASE_URL`, CORS allowlist, preflight |
| WebSocket 401/403 | Bearer subprotocol, token expiry, `userId` vs `sub`, Origin allowlist |
| Notification stuck scheduled | Temporal worker health, task queue, workflow history, worker backlog |
| Notification stuck sending | Pub/Sub subscription per replica, presence row, consumer logs, row lock |
| Duplicate frame | Row status transition and consumer ack; inspect trace and `attempt` |
| Trace missing | Collector health, OTLP endpoint, sampling decision, Cloud Trace permissions |
| Metrics missing | `/metrics` scrape target, NetworkPolicy, registry initialization |
| Migration failure | Flyway lock/version, migrator user, DB connectivity, prior failed version |
| Rollback blocked | Migration compatibility, image digest availability, frontend revision traffic |

## 7. Cleanup

- Staging teardown is scoped to the staging project/state and must not touch production.
- Delete the staging GKE cluster, Cloud SQL instances, Pub/Sub topic/subscriptions, secrets, and
  Artifact Registry images only after exporting the required evidence.
- `terraform destroy` is reviewed against the plan; it must never target the production project.
- Remove temporary test users and OAuth credentials created for validation.
