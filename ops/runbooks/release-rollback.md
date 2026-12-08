# Release rollback runbook

Every release is a pair of digest-pinned images. Rollback uses the previous
digests; it never rebuilds. Target: restore service within 30 minutes.

## When to roll back

- Smoke check or E2E fails after deploy.
- Error rate, delivery p95, or availability breaches the SLO.
- A security or data-integrity regression is found.

## Backend rollback

1. Identify the current and previous ReplicaSets:
   `kubectl -n notifications rollout history deployment/backend-api` and
   `deployment/backend-worker`.
2. `kubectl -n notifications rollout undo deployment/backend-api` and
   `deployment/backend-worker`.
3. Wait for rollout status and verify `/health`, a schedule, and a delivery.
4. If the bad release included a migration, confirm the previous app version
   is compatible with the forward-only schema. Migrations must be additive for
   one release; if not, restore the database per `backup-restore.md`.

## Frontend rollback (Cloud Run)

1. List revisions: `gcloud run revisions list --service
   notifications-frontend-<env> --region <region>`.
2. Shift traffic to the previous healthy revision:
   `gcloud run services update-traffic notifications-frontend-<env>
   --to-revisions <revision>=100 --region <region>`.
3. Verify the runtime `/config.js` points at the expected API and the app
   loads.

## Image-pull failure

- `ImagePullBackOff` usually means a wrong digest, a deleted artifact, or a
  missing Artifact Registry permission.
- Confirm the digest exists and the node service account can read the
  repository. Roll back to the previous digest rather than editing the tag.
- Never fall back to `:latest`.

## Temporal schema compatibility

- App and Temporal schema changes are forward-only and must be compatible with
  the previous release for one rollout window.
- If rollback crosses an incompatible migration, stop and restore to the
  pre-release backup; do not run a downgrade script.

## Evidence

Record the failed digest, rollback digests, start/end time, migration version,
smoke/E2E result, and the first successful delivery in
`ops/drills/evidence-template.md` for T140.
