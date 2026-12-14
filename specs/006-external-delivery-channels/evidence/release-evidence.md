# Release evidence — external delivery channels (006)

Date: 2026-12-13. Scope: local/CI verification of the additive delivery
channels; no staging or production mutation was performed in this workspace.

## Automated results

- `backend/`: `mvn test` — BUILD SUCCESS, 169 tests, 0 failures, 0 errors
  (1 replay fixture skipped until the first external send is captured).
- `frontend/`: `npm test` — 22 files, 170 tests, all passed.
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
- `WorkflowReplayTest` replays the captured WebSocket history; the external
  fixture is still skipped until the first external execution is captured.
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

- Staging drill `none` → provider → success → `none` (T074) and the E2E/soak
  suite (T086).
- `terraform plan` (T087): fmt/validate pass, but a plan needs the GCS state
  bucket and GCP credentials, which are not present here.
- Restored-backup migration timing (T089).
- External Temporal history replay (T090): the WebSocket fixture is captured
  and replays deterministically; capture `external-v1.json` after the first
  successful external send.

`kubeconform` (rendered overlays), `conftest verify`, and overlay rendering
(T088) were executed here and passed.

These remaining items must be completed against staging before release
approval. No secrets or personal data are recorded in this file. Captured
histories were sanitized (user id, title, body) before commit.
