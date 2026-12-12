# Temporal upgrade and rollback runbook

Versions are pinned in `infra/temporal/versions.env`:
chart `1.8.0`, server and admin-tools `1.32.2`, UI `2.56.1`. The backend uses
the Temporal Java SDK and must stay within the server's supported SDK range.

## Before the upgrade

1. Read the Temporal server and chart release notes for the target versions.
2. Confirm the backend SDK supports the target server and that no workflow
   history replay change is required.
3. Take a Cloud SQL backup of the Temporal instance and record the backup ID.
4. Upgrade staging first and run the delivery E2E suite before production.
5. Confirm `temporal-client-tls`, `temporal-internode-tls`, and
   `temporal-frontend-tls` are `Ready` and not close to expiry.

## Ordered upgrade

1. Update `infra/temporal/versions.env` and the image tags in
   `infra/temporal/values-staging.yaml` / `values-production.yaml`.
2. Apply the schema Job with the new admin-tools image and wait for completion:
   `kubectl -n temporal delete job temporal-schema --ignore-not-found`, then
   apply `k8s/temporal/schema-job.yaml` with the environment DB host and wait
   for `condition=complete`.
3. Run `helm upgrade temporal temporal/temporal --version <chart> -n temporal
   -f infra/temporal/values-<env>.yaml` with the DB host overrides used by CD.
4. Wait for `deployment/temporal-frontend` and the other server deployments.
5. Run the namespace Job and confirm retention is still `168h`.
6. Roll the backend worker and API deployments so the SDK reconnects:
   `kubectl -n notifications rollout restart deployment/backend-worker` and
   `deployment/backend-api`.
7. Verify a new schedule, a delayed schedule, and an in-flight workflow created
   before the upgrade.

## Compatibility checks

- `temporal operator cluster health` is `SERVING`.
- `temporal operator namespace describe -n notifications` succeeds.
- Workflow histories created before the upgrade replay without
  non-determinism errors.
- Schema version in the Temporal database is the version shipped with the new
  server; schema updates are forward-only.
- The UI can list the `notifications` namespace through the internal ingress.

## Rollback

1. `helm rollback temporal -n temporal --wait` restores the previous chart and
   image tags. Confirm the release revision with `helm history temporal`.
2. Roll the backend deployments back to the previous digests.
3. Keep the schema at the upgraded version unless Temporal documents a
   downgrade path. Older servers are expected to read the newer schema for the
   supported upgrade window; if they cannot, restore the pre-upgrade backup to
   a new instance and repoint secrets.
4. Verify cluster health, namespace, and delivery. Do not delete the release
   or namespace during rollback.

## Evidence

Record chart/server/UI versions, schema Job result, upgrade and rollback times,
in-flight workflow IDs, and delivery results in
`ops/drills/evidence-template.md` for T137.
