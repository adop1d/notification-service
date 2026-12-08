# Alerting and on-call runbook

Every alert below is owned by the on-call backend engineer. Alerts link to a
dashboard in the notification themselves. Use the dashboard UID and the
matching file under `ops/grafana/dashboards/`.

## Severity and escalation

| Severity | Page | Response | Escalate after |
|---|---|---|---|
| P1 | Immediate | Acknowledge, open the dashboard, follow the alert action | 15 min without mitigation → engineering lead |
| P2 | Business hours | Triage same day | 4 h → engineering lead |
| P3 | Next business day | Fix in the next planned change | Weekly review |

P1: availability/SLO burn, delivery stopped, data loss, certificate expired,
budget hard stop. P2: elevated errors, latency, queue age, database saturation,
collector down. P3: security/cost trends, secret rotation due.

## Alert map

| Alert | Signal | Threshold | Dashboard | First action |
|---|---|---|---|---|
| Availability SLO | Uptime check `notification-api` | < 99.9% over 1 h | `svc-overview` | Check GKE/Ingress/LB health; roll back last revision |
| Error rate | Log metric `errors` | > 10 per 5 min | `svc-overview` | Inspect `severity=ERROR` logs and trace exemplars |
| Delivery success SLO | `notifications_total{status="failed"}` ratio | > 0.5% over 30 min | `delivery` | Check Pub/Sub backlog and worker logs; pause rollout |
| Delivery p95 | `notification_delivery_latency_seconds` | > 5 s for 5 min | `delivery` | Check Temporal worker slots, DB locks, Pub/Sub age |
| Worker backlog | Pub/Sub `num_undelivered_messages` for `ws-delivery-*` | > 100 for 5 min | `temporal` | Scale worker/API; check Temporal availability |
| Temporal failures | `errors` matching `temporal` | > 5 per 10 min | `temporal` | Check Temporal frontend and history pods; verify mTLS certs |
| Pub/Sub age | `oldest_unacked_message_age` | > 300 s | `delivery` | Check subscription/pod health and ack/nack logs |
| Pub/Sub errors | `delivery_failures` | > 5 per 10 min | `delivery` | Check consumer nacks and dead-letter policy |
| Database saturation | Cloud SQL CPU utilization | > 80% for 10 min | `data-events` | Check pool size, slow queries, locks; scale up if sustained |
| Event loop lag | `event_loop_lag_seconds` | > 0.5 s for 5 min | `svc-overview` | Check blocking JDBC/Temporal calls; shed load |
| WS auth failures | Log metric `ws_auth_failures` | > 20 per 5 min | `websocket` | Check Identity Platform/JWKS, token clock skew, abuse |
| Certificate expiry | Uptime SSL `time_until_ssl_cert_expires` | < 14 days | `security-cost` | Verify managed cert renewal; re-apply load balancer |
| Collector down | Uptime check `otel-collector-health` | 2 consecutive failures | `svc-overview` | Check collector pod, Workload Identity, exporter quota |
| Budget | Billing budget 80% / 120% forecast | configured in `infra/modules/budget` | `security-cost` | Identify spend driver; disable non-prod or raise budget with owner approval |

## Dashboards

| UID | File | Contents |
|---|---|---|
| `svc-overview` | `01-service-overview.json` | availability, error rate, latency, event-loop lag, collector health |
| `delivery` | `02-delivery.json` | delivery success, p95, Pub/Sub backlog/age, failure logs |
| `websocket` | `03-websocket.json` | active connections, handshake/auth failures, disconnect reasons |
| `temporal` | `04-temporal.json` | worker slots, workflow/activity failures, task backlog, Temporal pod health |
| `data-events` | `05-data-events.json` | Cloud SQL CPU/connections/locks, Flyway version, Pub/Sub publish/ack |
| `security-cost` | `06-security-cost.json` | 401/403/429 rates, cert expiry, budget, secret rotation age |

## SLOs

- Availability: 99.9% of uptime-check probes pass over 30 days; burn alerts at
  1 h and 6 h windows.
- Delivery success: at least 99.5% of accepted notifications reach `delivered`
  within 5 minutes; failed terminal count divided by accepted count.
- Delivery latency: p95 `notification_delivery_latency_seconds` ≤ 5 s, measured
  over 5-minute windows.

## Collector access

The `otel-collector` Kubernetes service account must be bound to
`otel-collector@<PROJECT_ID>.iam.gserviceaccount.com` through Workload Identity.
Grant the GSA `roles/logging.logWriter`, `roles/monitoring.metricWriter`, and
`roles/cloudtrace.agent`. The collector is private (ClusterIP); only the
backend and worker pods send OTLP to `otel-collector:4317`.

## Secret rotation and budget review

Identity Platform OAuth secrets are seeded out of band and never appear in
Terraform state. Review Secret Manager versions quarterly and after any
operator departure; rotate through the provider console, then add a new
Secret Manager version with `infra/bootstrap/seed-provider-secrets.sh`.
Budget alerts are owned by the project owner, not the on-call engineer.
