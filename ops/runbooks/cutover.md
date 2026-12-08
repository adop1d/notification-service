# Cutover runbook: Compose to staging to production

The cutover is phased. Each phase ends with a health gate and a decision to
continue or reverse. Accepted schedules are never migrated by hand; the
database and Temporal persistence move as a unit.

## Phase 0: local Compose

1. Run the local stack and `node e2e/run.mjs`; confirm 118 backend and 63
   frontend tests and a live WebSocket frame.
2. Freeze schema changes before the staging cutover.

## Phase 1: staging from an empty project

1. Apply `infra/bootstrap`, then `infra/envs/staging` with the staging tfvars.
2. Install prerequisites: external-secrets operator, cert-manager, then run
   the CD workflow. It applies manifests, waits for secrets/certificates, runs
   the migration Job, applies the Temporal schema, installs the chart, creates
   the namespace, and rolls out API/worker/collector.
3. Configure Identity Platform providers and seed the staging test user with
   `e2e/scripts/seed-test-user.mjs`.
4. Point DNS at the staging load balancer, wait for the managed certificate,
   and confirm HTTPS redirect and TLS 1.2+.
5. Build and deploy the frontend to Cloud Run with the staging API URL and
   Identity Platform runtime config.
6. Health gate: `/health`, E2E with the test user, cross-replica WebSocket,
   trace coverage ≥95% within one minute, and k6 availability/delivery/p95.

## Phase 2: production

1. Repeat Phase 1 in the production project with production tfvars and the
   production GitHub environment approval.
2. Promote the exact staging digests; do not rebuild.
3. Keep the previous release available for rollback and the old Compose stack
   read-only for 24 hours.
4. Health gate: the same checks plus a two-user 401/403/404/429 matrix, Cloud
   Armor blocks, and a credential from staging rejected by production.

## Communication

- Announce the window to stakeholders before Phase 1 and Phase 2.
- Status updates at start, after each health gate, and at completion.
- A failed gate pauses the rollout; it does not skip to the next phase.

## Reverse path

1. Shift frontend traffic back to the previous Cloud Run revision and DNS back
   to the previous endpoint.
2. Roll back backend deployments to the previous digests; keep the database
   and Temporal namespace intact.
3. If the cutover failed before writes, stop the new stack and resume the old
   one. If writes occurred, keep the new database as the source of truth and
   fix forward; do not copy rows backwards.
4. Record the decision, timestamps, digests, and data state.

## Evidence

Attach provisioning-to-healthy time (target ≤90 minutes), trace coverage, load
results, DNS/TLS/auth checks, and the rollback decision to
`ops/drills/evidence-template.md` for T141.
