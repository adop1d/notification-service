# Drill evidence template

Copy this file for each drill and attach the completed copy to the change or
incident. Do not record secrets, tokens, or notification content.

## Drill summary

- Drill:
- Environment:
- Date and operator:
- Release/chart/image digests:
- Migration/schema versions:
- Start and end (UTC):
- Result: pass / fail / partial
- Follow-up issue:

## Alert notification path (T136)

| Alert | Owner | Dashboard | Runbook | Escalation | Fired | Notified in ≤5 min |
|---|---|---|---|---|---|---|
| Availability SLO | on-call backend | `svc-overview` | `alerting.md` | 15 min → lead | | |
| Delivery success SLO | on-call backend | `delivery` | `alerting.md` | 15 min → lead | | |
| Delivery p95 | on-call backend | `delivery` | `alerting.md` | 15 min → lead | | |
| Worker backlog | on-call backend | `temporal` | `alerting.md` | 15 min → lead | | |
| Temporal failures | on-call backend | `temporal` | `temporal-failure.md` | 15 min → lead | | |
| Pub/Sub age | on-call backend | `delivery` | `alerting.md` | 15 min → lead | | |
| Database saturation | on-call backend | `data-events` | `database-failover.md` | DB owner | | |
| Certificate expiry | on-call backend | `security-cost` | `certificate-rotation.md` | 15 min → lead | | |
| Collector down | on-call backend | `svc-overview` | `alerting.md` | 15 min → lead | | |

## Temporal upgrade/rollback (T137)

- Previous/target chart and server versions:
- Schema Job result and duration:
- Namespace Job result:
- In-flight workflow IDs before upgrade:
- Delivery checks after upgrade:
- Rollback command and duration:
- Accepted schedules lost: 0 / count

## Restore (T138)

- Backup ID and recovery timestamp:
- App clone start/end and row count:
- Temporal clone start/end and namespace/workflow count:
- RPO achieved (app ≤15 min, Temporal ≤1 h):
- RTO achieved (app ≤4 h, Temporal ≤8 h):
- First delivered notification after repointing:

## Failover (T139)

- Pods deleted and recovery time:
- App Cloud SQL failover start/end:
- Temporal Cloud SQL failover start/end:
- Accepted schedules lost: 0 / count
- Delivery resumed at:

## Release rollback (T140)

- Failed digests:
- Rollback digests:
- API/worker rollout undo duration:
- Cloud Run revision and traffic shift duration:
- Total time to service (target ≤30 min):
- Schema compatibility confirmed:

## Cutover (T141)

- Provisioning start and healthy deploy (target ≤90 min):
- DNS/TLS/auth/frontend checks:
- E2E result with Identity Platform test user:
- Trace coverage within one minute (target ≥95%):
- k6 availability/delivery/p95 (targets 99.9%, 99.5%, ≤5 s):
- Reverse path tested:

## Sign-off

- Operator:
- Reviewer:
- Date:
