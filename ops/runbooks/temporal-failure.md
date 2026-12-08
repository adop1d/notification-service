# Temporal failure runbook

Temporal is the source of truth for in-flight delivery. Schedules already
accepted stay in the namespace and PostgreSQL; the API keeps accepting new
schedules while workers retry. Delivery is paused, not lost, during an outage.

## Detection

- Alerts: `temporal` failures, worker backlog, delivery p95, Pub/Sub oldest
  unacked message, and API error rate. See `ops/runbooks/alerting.md`.
- `kubectl -n temporal get pods` and `kubectl -n temporal get events`.
- `kubectl -n temporal exec deploy/temporal-admintools -- temporal operator cluster health`.
- Cloud SQL Temporal instance CPU, connections, and disk in `data-events`.
- Backend logs for `temporal_worker_started` failures and gRPC `UNAVAILABLE`.

## Impact

| Failure | User impact | Data risk |
|---|---|---|
| Frontend unavailable | New workflows cannot start; existing histories continue | None |
| History/matching unavailable | Workflows stall; schedules remain in DB | None if DB healthy |
| Worker unavailable | Notifications stay `sending` and retry | None |
| Temporal DB unavailable | Workflows and schedules pause | Restore from backup if lost |
| mTLS expired | All clients fail closed | None |

## Mitigation

1. Confirm the Temporal PostgreSQL instance is healthy before touching pods.
2. Restart only the unhealthy component, not the whole namespace:
   `kubectl -n temporal rollout restart deployment/temporal-frontend`
   (or `temporal-history`, `temporal-matching`, `temporal-worker`).
3. If pods are pending, check node pressure and quotas in
   `regional-capacity.md`; scale the node pool instead of deleting pods.
4. If the failure is certificate-related, follow `certificate-rotation.md`.
5. If the frontend is healthy but workers are not, check the backend worker
   logs, `TEMPORAL_ADDRESS`, and the `temporal-client-tls` secret mount.
6. Never delete the `notifications` namespace or the Temporal database to
   "reset" a failure. Both contain accepted schedules.

## Verification

- `temporal operator cluster health` returns `SERVING`.
- `temporal operator namespace describe -n notifications` succeeds.
- A test notification scheduled through the API reaches `delivered`.
- Pub/Sub `oldest_unacked_message_age` returns below 60 seconds.

## Escalation

Page the on-call backend engineer first. Escalate to the engineering lead after
15 minutes without mitigation, and to the database owner if the Temporal
instance is unavailable or restore is required.

## Rollback

If a chart or image change caused the failure, follow the rollback section in
`temporal-upgrade.md`. Rolling back the chart keeps the database and namespace;
do not restore an older database unless the schema is incompatible and the
upgrade runbook explicitly says so.
