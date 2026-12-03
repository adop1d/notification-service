# Configuration Contract

This contract is the single source for backend and frontend configuration. Values are supplied as environment variables by Compose, Kubernetes (`env`/`envFrom`), External Secrets, or Cloud Run. No other environment-specific settings may be read by the application.

## Rules

- The backend reads configuration once at startup. It never falls back to a cloud default, localhost, or placeholder in `staging`/`production`.
- All validation errors are collected and reported together before any listener is bound. The process exits non-zero.
- Secret values are never logged, echoed in CI, placed in image layers, or committed. Only variable names appear in errors.
- `local` is the only environment where localhost, plaintext Temporal, disabled auth, and in-memory delivery are allowed.
- Empty strings are treated as missing. Values such as `changeme`, `password`, `localhost`, `example`, `<...>`, and `TODO` are rejected in cloud environments.
- Configuration changes require a new pod/revision; secret rotation uses External Secrets refresh plus a rollout and does not rebuild the image.

## Error shape

The startup error is one line (or one JSON log record in production) with the environment and every failing variable:

```text
Invalid configuration for APP_ENV=production: POSTGRES_PASSWORD is required; AUTH_MODE must be identity-platform when APP_ENV is staging or production; CORS_ALLOWED_ORIGINS must contain only https origins
```

The process exits `1` without opening `HTTP_PORT` or connecting to Temporal.

## Backend variables

### Core

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `APP_ENV` | no | `local` | required: `staging` or `production` | Enum. Controls local-only modes, auth enforcement, and telemetry/security defaults. |
| `SERVICE_ROLE` | no | `all` | required: `api` or `worker` | Enum. `all` is local-only. API starts HTTP/WS and Pub/Sub subscriber; worker starts Temporal workers and publisher. |
| `HTTP_PORT` | no | `8080` | required (platform-supplied) | Integer 1–65535. The only HTTP listener; `/health`, `/api/v1/*`, `/ws/notifications`, `/metrics`, and `/api/v1/openapi.yaml` share it. |
| `LOG_LEVEL` | no | `info` | `info` (debug allowed temporarily) | `debug`, `info`, `warn`, `error`. |
| `SHUTDOWN_GRACE_SECONDS` | no | `30` | `30` | Positive integer. Stops accepting requests, drains WebSockets, closes workers/DB. |

### PostgreSQL

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `POSTGRES_URL` | no | `jdbc:postgresql://localhost:5432/notifications?sslmode=disable` | required | Must start with `jdbc:postgresql://`; no userinfo; no `user=`/`password=` parameters; cloud requires `sslmode=verify-full` and a private-IP host. |
| `POSTGRES_USER` | no | `notifications` | required | Non-empty; runtime user has DML only, no DDL. |
| `POSTGRES_PASSWORD` | **yes** | `notifications` | required from Secret Manager/ESO | Non-empty; never logged. |
| `POSTGRES_SSL_ROOT_CERT_PATH` | no | empty | required with `verify-full` | Readable file path mounted from the Cloud SQL server CA secret. |
| `DB_POOL_MAX_SIZE` | no | `10` | `10` | Positive integer; must fit Cloud SQL connection limits across replicas. |
| `DB_POOL_MIN_IDLE` | no | `2` | `2` | Non-negative integer ≤ max size. |

### Temporal

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `TEMPORAL_ADDRESS` | no | `localhost:7233` | required | `host:port`; cloud host must be the in-cluster Temporal frontend, not localhost. |
| `TEMPORAL_NAMESPACE` | no | `default` | required (`notifications`) | Non-empty namespace created by the namespace Job. |
| `TEMPORAL_TLS_ENABLED` | no | `false` | required: `true` | Boolean. Cloud rejects plaintext. |
| `TEMPORAL_TLS_CERT_PATH` | no | empty | required when TLS | Readable client certificate file. |
| `TEMPORAL_TLS_KEY_PATH` | **yes** | empty | required when TLS | Readable client key file; never logged. |
| `TEMPORAL_TLS_CA_PATH` | no | empty | required when TLS | Readable CA file. |
| `RETRY_INITIAL_BACKOFF_MS` | no | `1000` | `1000` | Positive integer; existing exponential backoff base. |
| `WORKER_MAX_CONCURRENT_ACTIVITIES` | no | `20` | `20` | Positive integer. |
| `WORKER_MAX_CONCURRENT_WORKFLOW_TASKS` | no | `10` | `10` | Positive integer. |

### Auth and CORS

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `AUTH_MODE` | no | `disabled` | required: `identity-platform` | Enum. `disabled` is rejected outside `local`. |
| `AUTH_ISSUER` | no | empty | required | `https://securetoken.google.com/<project-id>`; HTTPS URL. |
| `AUTH_AUDIENCE` | no | empty | required | GCP project ID; non-empty. |
| `AUTH_JWKS_URL` | no | empty | required | `https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com`; HTTPS. |
| `CORS_ALLOWED_ORIGINS` | no | `http://localhost:5173,http://localhost:3000` | required | Comma-separated absolute origins; no `*`, paths, or trailing slash; cloud requires `https`. Used for REST CORS and WebSocket `Origin` validation. |

### Delivery transport

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `DELIVERY_TRANSPORT` | no | `inmemory` | required: `pubsub` | Enum. `inmemory` is rejected outside `local`; cloud requires `pubsub`. |
| `PUBSUB_PROJECT_ID` | no | empty | required with `pubsub` | GCP project ID. |
| `PUBSUB_TOPIC` | no | `notification-delivery` | required | Valid topic name; created by Terraform. |
| `PUBSUB_SUBSCRIPTION_PREFIX` | no | `ws-delivery` | required | Prefix for the per-replica subscription; the pod name is appended. |
| `PUBSUB_ACK_DEADLINE_SECONDS` | no | `30` | `30` | Positive integer. |
| `PUBSUB_MESSAGE_RETENTION_SECONDS` | no | `600` | `600` | ≥ 600 (Pub/Sub minimum). |
| `PUBSUB_SUBSCRIPTION_TTL_SECONDS` | no | `86400` | `86400` | Positive integer; orphan cleanup. |

### Observability

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `OTEL_EXPORTER_OTLP_ENDPOINT` | no | empty (disabled) | required | `http://otel-collector.observability.svc.cluster.local:4317` (gRPC); HTTPS URL if external. |
| `OTEL_SERVICE_NAME` | no | `notification-backend` | `notification-backend` | Non-empty. |
| `OTEL_SERVICE_VERSION` | no | `dev` | git SHA / release | Non-empty. |
| `OTEL_TRACES_SAMPLER` | no | `parentbased_always_on` | `parentbased_always_on` | Parent-based sampler; the Collector applies the production tail-sampling ratio. |
| `OTEL_TRACES_SAMPLER_ARG` | no | empty | empty | 0.0–1.0 when a ratio sampler is selected. |
| `OTEL_EXPORTER_OTLP_TIMEOUT_MS` | no | `3000` | `3000` | Positive integer; export failures must not block requests. |
| `OTEL_BSP_MAX_QUEUE_SIZE` | no | `2048` | `2048` | Positive integer; bounded queue drops rather than blocks. |

### Rate limits and WebSockets

| Variable | Secret | Local default | Staging / production | Validation and consumer |
|---|---|---|---|---|
| `RATE_LIMIT_REQUESTS_PER_MINUTE` | no | `60` | `60` | Positive integer; per authenticated subject. |
| `RATE_LIMIT_IP_REQUESTS_PER_MINUTE` | no | `120` | `120` | Positive integer; per client IP. |
| `RATE_LIMIT_BURST` | no | `20` | `20` | Positive integer; token bucket capacity. |
| `WS_HANDSHAKE_RATE_PER_MINUTE` | no | `10` | `10` | Positive integer; per identity and IP. |
| `WS_MAX_CONNECTIONS_PER_USER` | no | `1` | `1` | Positive integer; one active socket per user, new connection replaces the old (existing behavior). |
| `WS_IDLE_TIMEOUT_SECONDS` | no | `300` | `300` | Positive integer; closes idle sockets. |
| `WS_MAX_FRAME_BYTES` | no | `65536` | `65536` | Positive integer. |
| `WS_MAX_MESSAGE_BYTES` | no | `262144` | `262144` | Positive integer. |

## Secret inventory

| Secret | Stored in | Consumed by | Rotation |
|---|---|---|---|
| `notifications-app-db-password` | Secret Manager → ESO → `POSTGRES_PASSWORD` | Backend API/worker | New secret version + ESO refresh + rollout; no rebuild |
| `notifications-db-ca` | Secret Manager → mounted file | Backend API/worker | New CA version + rollout; no rebuild |
| `temporal-client-tls` | cert-manager Secret → mounted files | Backend API/worker | cert-manager renews; pod restart picks it up |
| `temporal-server-tls` / `temporal-internode-tls` | cert-manager Secrets | Temporal frontend/history/matching | cert-manager renews; rolling restart |
| `github-oauth-client-secret` | Secret Manager | Identity Platform config / Terraform bootstrap | Provider console + new version; no app rebuild |
| `google-oauth-client-secret` | Secret Manager | Identity Platform Google provider | Provider console + new version; no app rebuild |
| `migration-postgres-password` | Secret Manager → migration Job | Flyway Job only | New version before migration; no runtime access |

No secret is passed to the frontend. The Firebase/Identity Platform web configuration (`apiKey`, `authDomain`, `projectId`, `appId`) is public client configuration, not a secret.

## Migration Job variables

| Variable | Secret | Notes |
|---|---|---|
| `MIGRATION_POSTGRES_URL` | no | Same database, private IP, `sslmode=verify-full`. |
| `MIGRATION_POSTGRES_USER` | no | DDL-capable migrator user. |
| `MIGRATION_POSTGRES_PASSWORD` | **yes** | From `migration-postgres-password`. |
| `MIGRATION_POSTGRES_SSL_ROOT_CERT_PATH` | no | Cloud SQL CA file. |
| `FLYWAY_LOCK_RETRY_COUNT` | no | `10` |
| `FLYWAY_CONNECT_RETRIES` | no | `3` |

The runtime app user has no `CREATE`, `ALTER`, or `DROP` privileges. The Job runs once per release before API/worker rollout and exits non-zero on failure.

## Frontend runtime configuration

The container entrypoint writes `/tmp/config.js` from these variables. `index.html` loads it before the bundle. `/config.js` is served with `Cache-Control: no-store`.

| Variable | Local default | Staging / production | Validation |
|---|---|---|---|
| `PORT` | `8080` | Cloud Run supplies it | Integer 1–65535; nginx template listens on it. |
| `API_BASE_URL` | `http://localhost:8080` | required, `https://api.<env>.<base-domain>` | Absolute URL; no trailing slash; cloud must be HTTPS. |
| `WS_BASE_URL` | `ws://localhost:8080` | required, `wss://api.<env>.<base-domain>` | Absolute WS/WSS URL; cloud must be WSS and match the API host. |
| `AUTH_MODE` | `disabled` | required: `identity-platform` | `disabled` is local-only. |
| `AUTH_API_KEY` | empty | required when auth enabled | Identity Platform web API key (public). |
| `AUTH_AUTH_DOMAIN` | empty | required when auth enabled | `<project-id>.firebaseapp.com` or Identity Platform domain. |
| `AUTH_PROJECT_ID` | empty | required when auth enabled | GCP project ID. |
| `AUTH_APP_ID` | empty | required when auth enabled | Identity Platform app ID (public). |
| `AUTH_PROVIDERS` | `google.com,password` | `google.com,password,github.com` | Comma list; must include Google and password; unknown providers rejected. |

Generated file:

```js
window.__APP_CONFIG__ = {
  apiBaseUrl: "https://api.staging.example.com",
  wsBaseUrl: "wss://api.staging.example.com",
  auth: {
    apiKey: "...",
    authDomain: "...",
    projectId: "...",
    appId: "...",
    providers: ["google.com", "password", "github.com"]
  }
};
```

If a required value is missing in the browser, the app renders a configuration error and does not call the API or open a socket. It never silently falls back to a relative URL.

## Removed settings

| Setting | Reason |
|---|---|
| `REDIS_URL` | Redis is unused and removed from Compose, Kubernetes, docs, and config. |
| `OPENAPI_PORT` | The OpenAPI document is served on `HTTP_PORT`; no second listener. |
| `OPENAPI_CONTRACT_PATH` | The contract is packaged on the classpath and served at `/api/v1/openapi.yaml`. |

## CI validation

1. `AppConfigTest` runs the production fixture with each variable missing, blank, placeholder, malformed, or contradictory and asserts the aggregated error and exit-before-listener behavior.
2. `RuntimeConfigTest` validates `config.js` generation and the browser error path.
3. `gitleaks` scans the repository; the Docker build context excludes `.env*`.
4. Terraform variables marked `sensitive` are never printed; `terraform plan` output is masked in CI.
5. The staging deploy fails before rollout if the rendered ConfigMap/Secret manifest contains a placeholder or a missing required name.
