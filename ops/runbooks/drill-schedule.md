# Drill Schedule

Every drill uses `ops/drills/evidence-template.md` and records the outcome before the
next release. Staging is the rehearsal environment; production drills run only after
the same drill passes in staging.

## Cadence

| Drill | Before first production release | After that | Runbook |
|---|---|---|---|
| Backup restore (app DB + Temporal DB) | Once, then again after the cutover | Quarterly | `backup-restore.md` |
| Cloud SQL failover / pod deletion | Once | Quarterly | `database-failover.md`, `temporal-failure.md` |
| Temporal upgrade and rollback | Once | Every Temporal upgrade, and quarterly | `temporal-upgrade.md` |
| Release rollback (backend + frontend) | Once | Every quarter and after any failed release | `release-rollback.md` |
| Certificate / secret rotation | Once | Quarterly or 30 days before expiry | `certificate-rotation.md`, `secret-rotation.md` |
| Alert firing test | Once | Quarterly | `alerting.md` |
| k6 load test (SC-008) | Once, pre-auth and post-auth | Every quarter and before peak events | `../load/k6-notifications.js` |
| Trace coverage (SC-005) | Once, pre-auth and post-auth | Quarterly | `../load/verify-traces.mjs` |

## Rules

- The pre-production column must be complete before the first production deploy.
- A failed drill blocks the next production promotion until the finding is fixed and
  the drill passes.
- Record the approver, the evidence links, and any follow-up issue in the evidence file.
- Restore drills always restore to a new instance first; never overwrite the live
  database to shorten the drill.
- Production drills require an approved change window and a named rollback owner.
