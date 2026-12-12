# Secret rotation runbook

Secret Manager holds every runtime secret. External Secrets Operator (ESO)
syncs them into Kubernetes; no secret value is committed or stored in
Terraform state.

## Inventory and owners

| Secret | Consumer | Rotation |
|---|---|---|
| `notifications-postgres-password` | API, worker, migration Job | 90 days or on suspicion |
| `notifications-temporal-password` | Temporal server | 90 days or on suspicion |
| `notifications-postgres-ssl-root-cert` | API, worker, migration Job | with CA rotation |
| `notifications-temporal-ssl-root-cert` | Temporal server | with CA rotation |
| `notifications-google-oauth-client-secret` | Identity Platform provider | provider schedule |
| `notifications-github-oauth-client-secret` | Identity Platform provider | provider schedule |
| `notifications-e2e-user-password` | staging E2E only | 90 days |

## Rotation

1. Create a new Secret Manager version; never delete the current version.
2. For a database password, change the Cloud SQL user password first, then add
   the matching secret version.
3. Force ESO to refresh: `kubectl -n notifications annotate externalsecret
   notifications-secret force-sync=$(date +%s) --overwrite` (and
   `temporal-db` in the temporal namespace).
4. Restart the consumers that read the secret at startup: API, worker,
   migration Job on next run, and the Temporal server for its DB password.
5. For OAuth client secrets, update the Identity Platform provider and the
   frontend runtime configuration together; old sessions may need re-login.
6. Verify a new schedule, a delivery, and a Temporal workflow after restart.

## Audit

Record the secret name, version, operator, timestamp, affected workloads, and
verification result. Do not log secret payloads, tokens, or connection strings
with passwords.

## Failed rotation recovery

- The previous version remains enabled; restore it by adding a new version
  with the old value or by pointing ESO at the previous version.
- If the database password was changed before the secret update, use the
  Cloud SQL console to reset it to the previous value, then retry in order.
- If a workload crash-loops on configuration, inspect the aggregated config
  error; never disable validation to force startup.
- Rotate the deployer or CI credentials immediately if a secret was exposed;
  revoke old sessions and review Cloud Audit Logs.
