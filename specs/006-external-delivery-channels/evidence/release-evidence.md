# Release evidence — external delivery channels (006)

Date: 2026-12-13. Scope: local/CI verification of the additive delivery
channels; no staging or production mutation was performed in this workspace.

Development phase closed 2026-12-13: implementation, tests, and local
verification are complete. Operational acceptance remains open for T054, T074,
T086, T087, and T089, which need real infrastructure. Follow
`ops/runbooks/external-delivery-pending.md` when it exists; the feature stays
dormant, not archived, until those checks pass.

## Automated results

- `backend/`: `mvn test` — BUILD SUCCESS, 172 tests, 0 failures, 0 errors,
  1 skipped (the opt-in live Resend check without credentials).
- Live provider check: `ResendEmailProviderLiveTest` ran against the real Resend
  API on 2026-12-13 with the test sender and delivered an email to the account
  address. It exercises the provider request, idempotency header, and response
  mapping; it does not cover the Identity Platform identity lookup.
- `frontend/`: `npm test` — 22 files, 172 tests, all passed.
- The destination API reports `availableChannels`; the dashboard hides channel
  setup this deployment cannot activate and keeps active destinations
  removable.
- New backend suites: provider request/error mapping (Resend, FCM), destination
  repository and migration, exactly-once terminal writes, workflow external
  branch (accepted, permanent, transient exhaustion, cancel, no fallback), API
  channel/consent/auth wiring, metrics contract, PII log redaction, span
  attributes.
- New frontend suites: `push.test.jsx`, `delivery-preferences.test.jsx`,
  channel selector and fallback in `schedule-form.test.jsx`, service-worker
  duplicate suppression.
- Terraform envs now declare provider/sender/VAPID variables and expose the
  non-secret backend settings; FCM public config is passed to Cloud Run.
- `WorkflowReplayTest` replays a real pre-change WebSocket history and a
  generated external-branch history.
- `e2e/push.mjs` covers register → schedule → close → one display → log
  assertions; it skips without a real FCM web app. `e2e/package.json` pins the
  Playwright/ws dependencies.
- `ops/scripts/terraform-plan.sh` and `ops/scripts/check-migration.sh` wrap the
  T087 and T089 checks.
- `tofu fmt -check -recursive infra/` and `tofu validate` pass in both envs
  (OpenTofu used because the Terraform binary download is blocked here).
- Rendered kustomize overlays pass `kubeconform -strict`, `conftest verify`
  passes 5/5, and both overlays render successfully.

## Configuration review

- Local default is `EXTERNAL_DELIVERY_PROVIDER=none`.
- Cloud fixtures set `none`; activation is config + rolling restart.
- The API deployment does not mount the worker-only provider Secret.
- Migration V4 is additive: new table/indexes, nullable columns, NOT VALID
  CHECK then VALIDATE, no backfill.

## Not executed here (requires infrastructure)

- Web-push E2E (T054): the scenario exists, but executing it needs a real FCM
  web app, VAPID key, browser, and a test user token.
- Staging drill `none` → provider → success → `none` (T074) and the E2E/soak
  suite (T086).
- `terraform plan` (T087): fmt/validate pass; use
  `ops/scripts/terraform-plan.sh` with GCP credentials and `TF_STATE_BUCKET`.
- Restored-backup migration timing (T089): use `ops/scripts/check-migration.sh`
  with the restored `DATABASE_URL`.

`kubeconform` (rendered overlays), `conftest verify`, and overlay rendering
(T088) were executed here and passed.

These remaining items must be completed against staging before release
approval. No secrets or personal data are recorded in this file. Captured
histories were sanitized (user id, title, body) before commit.
