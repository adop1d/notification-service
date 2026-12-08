# Backup and restore runbook

Cloud SQL automated backups and point-in-time recovery cover both instances.
Restores always create a new instance; never restore over the live primary.

## Backups

- App instance: automated backups enabled, 7-day retention, PITR on.
- Temporal instance: automated backups enabled, 7-day retention, PITR on.
- Before any upgrade or migration, take an on-demand backup and record its ID:
  `gcloud sql backups create --instance=<instance>`.
- Schema migrations are forward-only. A restore is the rollback path for a
  destructive migration.

## Restore to a new instance

1. Choose the recovery timestamp inside the retention window.
2. Create the target: `gcloud sql instances clone <source> <target>
   --point-in-time <RFC3339 timestamp>`.
3. Wait for `RUNNABLE`, then verify the new private IP and TLS certificate.
4. Validate data before repointing anything:
   - app: `select count(*) from notifications;` and the newest
     `created_at`/`delivered_at`.
   - Temporal: `temporal operator namespace describe -n notifications` and a
     workflow count for the last hour.
5. Add new Secret Manager versions for the URL, user, password, and CA that
   point at the restored instance. Force ESO sync and restart the consumers.
6. Run the schema Job only if the restored schema is older than the deployed
   server version; never run it against a newer schema.
7. Keep the original instance stopped or intact until the restore is verified
   and the incident is closed.

## RPO/RTO verification

- App: data loss no older than 15 minutes; restore complete within 4 hours.
- Temporal: data loss no older than 1 hour; restore complete within 8 hours.
- Record backup ID, chosen timestamp, clone start/end, row counts, namespace
  and workflow checks, and the first delivered notification after repointing
  in `ops/drills/evidence-template.md` for T138.

## Failure handling

- If the clone fails, retry with a later timestamp or a different zone; do not
  delete the source.
- If the app cannot connect after repointing, check the CA secret and
  `POSTGRES_SSL_ROOT_CERT_PATH`; a CA mismatch fails closed.
- If Temporal cannot connect, check `temporal-db-secret` and
  `temporal-db-ca`, then restart the server deployments.
