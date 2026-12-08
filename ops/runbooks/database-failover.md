# Database failover runbook

Two private Cloud SQL for PostgreSQL instances back the system:

- app instance: notifications, schedules, presence, delivery state.
- Temporal instance: workflow histories, namespaces, task queues.

Both use TLS with the Cloud SQL server CA. The app connects through Hikari;
Temporal connects with `temporal-db-secret` and `temporal-db-ca`.

## Detection

- `database-saturation` alert (CPU above 80% for 10 minutes), API 5xx rate,
  Hikari connection timeouts, Temporal frontend `UNAVAILABLE`, or Pub/Sub
  backlog with `no_local_session`.
- `gcloud sql instances describe <instance> --format='value(state,availabilityType)'`.
- Cloud SQL metrics: `database/cpu/utilization`, `database/disk/utilization`,
  `postgresql/num_backends`.

## Impact

| Instance | Impact |
|---|---|
| App down | API reads/writes fail; accepted workflows remain in Temporal |
| Temporal down | Delivery pauses; accepted schedules remain in the Temporal DB |
| Zone outage | HA failover should be automatic; expect a short connection reset |

## Failover

1. Confirm the outage is zonal and the instance has an HA replica.
2. Trigger failover only when automatic failover did not complete:
   `gcloud sql instances failover <instance>`.
3. Wait for `state=RUNNABLE` and the new primary IP. Private IP normally stays
   the same; if it changes, update the `notifications-postgres-url` and
   `notifications-temporal-url` secret versions, then force ESO sync.
4. Restart API, worker, and Temporal server pods so pools and gRPC channels
   reconnect: `kubectl -n notifications rollout restart deployment/backend-api
   deployment/backend-worker`; `kubectl -n temporal rollout restart
   deployment/temporal-frontend deployment/temporal-history
   deployment/temporal-matching deployment/temporal-worker`.
5. Do not delete rows or jobs during failover. Temporal retries activities.

## Verification

- `kubectl -n notifications logs deploy/backend-api` shows successful DB
  queries and no TLS errors.
- `temporal operator cluster health` is `SERVING`.
- A scheduled notification reaches `delivered`; presence rows are current.
- Cloud SQL connections return below the pool limit.

## RPO/RTO

- App database: RPO 15 minutes, RTO 4 hours.
- Temporal database: RPO 1 hour, RTO 8 hours.

These objectives are validated by the T138 restore drill and T139 failover
drill; record timings in `ops/drills/evidence-template.md`.

## Escalation

On-call backend engineer owns the first 15 minutes. Escalate to the database
owner for a failed automatic failover, data corruption, or a restore. Escalate
to the engineering lead if RTO is at risk.
