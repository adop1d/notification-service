# Telemetry Contract

Version: 1.0.0  
Applies to: backend, worker, frontend edge, Temporal, and the OpenTelemetry Collector  
Owner: backend observability

## Purpose and invariants

Telemetry must make one notification traceable from the HTTP request through the database, the
Temporal workflow, the delivery event, and the WebSocket write. It must never block a request,
change an API response, or leak notification content, credentials, or raw user identifiers.

Invariants:

1. OpenTelemetry is initialised once, before the HTTP listener and Temporal client/worker start.
2. The application owns the SDK. The Temporal OpenTelemetry plugin receives that SDK; it must not
   create a second exporter, tracer provider, or metric reader.
3. The existing Prometheus endpoint remains the application metrics contract. No OpenTelemetry
   Prometheus exporter and no second registry are added.
4. Collector or backend unavailability degrades telemetry only. Requests, schedules, and
   deliveries continue.
5. A trace can be found by `notification.id`; no search requires a raw user id.

## Resource and configuration

Every span, metric, and log carries:

| Resource attribute | Source | Example |
|--------------------|--------|---------|
| `service.name` | `OTEL_SERVICE_NAME` | `notification-backend` |
| `service.version` | `OTEL_SERVICE_VERSION` | git SHA |
| `deployment.environment` | `APP_ENV` | `staging` |
| `service.instance.id` | pod/instance id | `api-7d9c...` |
| `cloud.provider` | constant | `gcp` |
| `cloud.region` | deployment config | `us-central1` |

Backend configuration is defined in `contracts/configuration.md`. `OTEL_EXPORTER_OTLP_ENDPOINT`
is empty locally and required in cloud environments. The collector endpoint is internal:
`http://otel-collector.observability.svc.cluster.local:4317`.

Initialisation rules:

- Use OTLP/gRPC with a 3-second export timeout and a bounded batch queue of 2048 spans.
- Export asynchronously; never wait for an export on a request, workflow, or activity thread.
- If the endpoint is empty locally, install no-op exporters but keep structured logs and
  `/metrics` working.
- If initialisation fails in staging/production, log a sanitised error and continue serving. Do
  not fail readiness because telemetry is unavailable; alert on missing telemetry separately.
- Temporal: build `OpenTelemetryPlugin.newBuilder().setOpenTelemetry(openTelemetry).build()` and
  pass it through `WorkflowServiceStubsOptions.setPlugins(...)`. The plugin shares the tracer
  provider and propagates W3C context through workflow/activity headers.

## Trace model

### Required span coverage

| Layer | Span name | Created by | Required attributes |
|-------|-----------|------------|---------------------|
| HTTP server | `http.server <METHOD> <route>` | Vert.x/HTTP instrumentation or manual wrapper | `http.request.method`, `http.route`, `http.response.status_code`, `url.scheme`, `server.address` |
| Database | `db.<operation> <table>` | OTel JDBC instrumentation around the Hikari `DataSource` | `db.system=postgresql`, `db.namespace`, `db.operation.name`, `db.collection.name` |
| Temporal client | plugin-generated start span | Temporal OTel plugin | workflow id, workflow type, task queue |
| Workflow | plugin-generated workflow span | Temporal OTel plugin | workflow id, run id, workflow type |
| Activity | plugin-generated activity span | Temporal OTel plugin | activity type, task queue, attempt |
| Pub/Sub publish | `pubsub.publish notification.delivery` | worker activity | `messaging.system=google_pubsub`, `messaging.destination.name`, `notification.id`, `delivery.attempt` |
| Pub/Sub consume | `pubsub.consume notification.delivery` | API delivery consumer | same, plus `messaging.operation=process` |
| WebSocket connection | `websocket.connection` | API upgrade handler | `websocket.outcome` (`accepted`, `unauthorized`, `forbidden`) |
| WebSocket delivery | `websocket.delivery` | API delivery consumer | `notification.id`, `websocket.outcome` (`delivered`, `cancelled`, `not_local`, `duplicate`) |

The Temporal plugin may add its own child spans and attributes. Those are accepted as long as
they carry the workflow/activity identifiers and no payloads. Do not rename or duplicate plugin
spans manually.

### One-trace requirements

For a scheduled notification, the trace must contain, in order or through explicit links:

1. `http.server POST /api/v1/notifications`
2. the insert `db.*` span
3. the Temporal start-workflow span
4. the workflow span
5. the delivery activity span
6. `pubsub.publish notification.delivery`
7. `pubsub.consume notification.delivery` on the API replica
8. `websocket.delivery`

Temporal propagates context through its headers. Pub/Sub propagation uses the message
`traceparent`/`tracestate` attributes; the consumer creates a span link to the publish context
when a direct parent relationship would misrepresent the asynchronous boundary. The notification
id is present on every application-created span from scheduling through delivery.

### Attributes and privacy

Allowed identifiers:

- `notification.id` (UUID)
- workflow id/run id
- task queue, activity type, attempt
- route template, method, status code, duration
- `auth.provider` (`google.com`, `password`, `github.com`) and `auth.outcome`
- `rate_limit.scope` (`identity`, `ip`) and `rate_limit.outcome`

Forbidden in span names, attributes, events, and status descriptions:

- notification `title` or `body`
- `userId`, email, display name, token, authorization header, cookie
- `Idempotency-Key`
- raw SQL, bind parameters, or database URLs with credentials
- WebSocket frame payloads
- IP addresses as user identifiers (edge/network telemetry may retain them under its own policy,
  but application spans must not)

Use `notification.id` as the correlation key. Do not add a second user identifier to compensate.

## Log contract

Backend logs remain one-line JSON on stdout. Required fields:

```json
{
  "timestamp": "2026-12-02T18:04:11.482Z",
  "severity": "INFO",
  "service": "notification-backend",
  "env": "production",
  "trace_id": "4bf92f3577b34da6a3ce929d0e0e4736",
  "span_id": "00f067aa0ba902b7",
  "message": "notification scheduled",
  "notification_id": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "http.method": "POST",
  "http.route": "/api/v1/notifications",
  "http.status_code": 201,
  "duration_ms": 42
}
```

Rules:

- `timestamp` is RFC 3339 UTC. `severity` is `DEBUG`, `INFO`, `WARN`, `ERROR`, or `FATAL`.
- `service`, `env`, `trace_id`, and `span_id` are present when a span exists. A valid trace id is
  retained even when the span is not sampled.
- `notification_id` is the only notification identifier. Do not log title, body, or owner.
- `error_type` and a sanitised `error_message` are allowed; stack traces must not contain
  credentials, connection strings, tokens, or request bodies.
- Authentication logs use `auth.outcome`, `auth.provider`, and `http.route`; never the token,
  subject, email, or query string.
- Authorization logs use `authz.outcome` and `http.route`; never the requested `userId`.
- Rate-limit logs use `rate_limit.scope` and `rate_limit.outcome`; never the identity or IP value.
- Secret and admin events record the action, resource type, and outcome, never the secret value.
- Redact `Authorization`, `Cookie`, `Set-Cookie`, `Idempotency-Key`, `POSTGRES_PASSWORD`,
  `TEMPORAL_TLS_KEY_PATH` contents, OAuth client secrets, and any `*_PASSWORD`/`*_SECRET` value.
- Access logs for `/health`, `/api/v1/health`, `/metrics`, and `/healthz` are excluded from
  application logs and sampled out at the edge where possible.
- The WebSocket handshake carries `userId` in the query for contract compatibility. Application
  and edge access logs must not record query strings for `/ws/notifications`; configure the load
  balancer/nginx log format to log `$uri` without `$args` and disable full-request logging for
  that path. Cloud Armor/LB logs that cannot redact the query must be excluded from the
  application log sink.

Log levels: `LOG_LEVEL` controls application logs; production defaults to `INFO`. Debug logs must
still obey redaction.

## Application metrics contract

The existing endpoint and series are unchanged:

| Metric | Type | Labels | Semantics |
|--------|------|--------|-----------|
| `notifications_total` | counter | `status` (`scheduled`, `sending`, `delivered`, `failed`, `cancelled`) | Increment on each notification status transition, exactly as today |
| `notification_delivery_latency_seconds` | histogram | none | Delivery latency; buckets `0.1, 0.25, 0.5, 1, 2, 5, 10, 30`; emits `_count` and `_sum` |
| `websocket_connections_active` | gauge | none | Locally active WebSocket sessions on the replica |
| `event_loop_lag_seconds` | gauge | none | Current event-loop lag |

Endpoint rules:

- Path `/metrics`, main HTTP port, Prometheus text format
  (`text/plain; version=0.0.4; charset=utf-8`).
- No authentication inside the cluster; the endpoint is not routed through the public Ingress.
- Scrape interval 15 seconds; one scrape target per API/worker pod that exposes the endpoint.
- `MetricsRegistry` remains the single application registry. Do not add an OTel Prometheus
  exporter, a second `/metrics` handler, or Temporal SDK metrics to this output.
- Names, types, labels, bucket boundaries, and semantics are frozen. Additions require a contract
  update and must not change existing series.

Temporal SDK metrics are exported through the OpenTelemetry plugin to Cloud Monitoring, not to
`/metrics`. Cloud SQL, Pub/Sub, GKE, and Cloud Run metrics come from Google Cloud. No metric is
double-published into the application registry.

## Collector contract

The Collector runs in the `observability` namespace as an internal Deployment/Service:

- OTLP/gRPC on `4317`, internal ClusterIP only; no public Service or Ingress.
- Receivers: OTLP. Processors: memory limiter, resource detection, batch, tail sampling.
- Exporters: Google Cloud Trace for traces, Google Cloud Logging for logs, Google Cloud
  Monitoring/Managed Prometheus for metrics.
- Tail sampling policy: retain 100% of traces with `ERROR` status or an error event; retain 10% of
  successful traces in production and 100% in staging. Head sampling at the application stays
  `parentbased_always_on` so errors are never dropped before the tail decision.
- Collector failure must not affect application readiness. Applications drop telemetry after the
  bounded queue and continue. Alert when the collector is unavailable for 5 minutes.
- Collector service account uses Workload Identity with only trace/metric/log write permissions.
  NetworkPolicy allows OTLP ingress from `notifications` and `temporal` namespaces and egress to
  Google APIs.

## Dashboards

Versioned definitions live in `ops/grafana/dashboards/` (or the equivalent Terraform-managed
dashboard resource). One dashboard source is authoritative; do not hand-edit dashboards in the
console without committing the export.

| Dashboard | Required panels |
|-----------|-----------------|
| Notifications / Service Overview | Request rate, 5xx rate, p50/p95/p99 latency, pod restarts, CPU/memory, availability |
| Notifications / Delivery | Scheduled/sending/delivered/failed/cancelled counts, delivery success rate, delivery latency p95, attempts, worker activity failures/timeouts |
| Notifications / WebSocket | Active connections, handshakes by outcome, auth failures, deliveries by outcome, disconnects, cross-replica delivery count |
| Notifications / Temporal | Frontend/history/matching health, task backlog, schedule-to-start latency, activity failures, workflow failures, namespace retention |
| Notifications / Data & Events | Cloud SQL CPU/connections/storage/replication, Pub/Sub oldest unacked message, publish/consume errors, subscription count |
| Notifications / Security & Cost | 401/403/429 rates, Cloud Armor blocks, TLS/certificate expiry, secret rotation age, budget vs actual |

Every panel links to the relevant runbook and uses `notification.id`/trace links for drill-down.

## Alerts and ownership

| Alert | Condition | Severity | Owner / escalation |
|-------|-----------|----------|--------------------|
| API availability | 5xx rate > 1% for 5m or availability < 99.9% monthly burn | P1 | Backend on-call; escalate to platform |
| Delivery success | delivered / accepted < 99.5% for 15m | P1 | Backend on-call |
| Delivery latency | p95 scheduled-to-delivered > 5s for 10m | P2 | Backend on-call |
| Worker backlog | Temporal task backlog > 100 for 10m or schedule-to-start p95 > 30s | P2 | Backend on-call |
| Temporal failures | task failures/timeouts > 0 for 5m | P2 | Backend on-call; Temporal owner |
| Pub/Sub delivery | oldest unacked > 60s or publish/consume errors > 0 for 5m | P2 | Backend on-call |
| Database saturation | CPU > 80%, connections > 80% max, or storage > 80% for 10m | P2 | Platform on-call |
| Event-loop lag | `event_loop_lag_seconds` > 0.5 for 5m | P2 | Backend on-call |
| WebSocket auth | 401/403 handshake rate > 5% for 10m | P3 | Backend on-call |
| Certificate expiry | managed cert < 30 days | P2 | Platform on-call |
| Secret rotation | secret age > 90 days | P3 | Security owner |
| Budget | 80% and 120% of monthly budget | P3 | Engineering manager |
| Collector down | no collector metrics for 5m | P3 | Platform on-call |

Alert policies include an owner, dashboard link, runbook link, and escalation path. P1 pages;
P2 creates a ticket and pages during business hours; P3 is a ticket. Every alert must be tested by
forcing the condition in staging or a synthetic metric.

## Retention, audit, and cost

| Signal | Retention | Notes |
|--------|-----------|-------|
| Application logs | 30 days | Cloud Logging; exclude health/metrics access logs |
| Audit logs (auth/authz/secret/admin) | 30 days in the app sink; Cloud Audit Logs retain GCP admin activity per project policy | No secret values |
| Traces | 30 days | Cloud Trace; 10% success sampling in production |
| Metrics | 24 months | Cloud Monitoring/Managed Prometheus; downsampling allowed |
| Collector debug logs | 7 days | No payloads |

Cost controls: parent-based sampling plus collector tail sampling, batch processors, log exclusion
filters, and retention limits. Budget alerts at 80% and 120% of the monthly target. Telemetry
volume is reviewed monthly; increasing retention or sampling requires a cost note in the change.

## Local behaviour

Local `docker compose` keeps structured JSON logs and `/metrics` without requiring a collector.
`OTEL_EXPORTER_OTLP_ENDPOINT` is empty by default; setting it to the optional observability
overlay enables OTLP export. Local sampling is 100%. No cloud credentials are needed, and the
local path must not require the Collector to start the backend or frontend.
