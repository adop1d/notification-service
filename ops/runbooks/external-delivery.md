# External delivery channels runbook

External channels (email, webpush) add a provider behind a config switch. No
release rebuilds images to change the provider: set the environment, roll the
worker, then the API, and verify. The default is always `none`.

## Provider selection

| Variable | Values | Notes |
|---|---|---|
| `EXTERNAL_DELIVERY_PROVIDER` | `none`, `resend`, `fcm` | Exactly one. `none` rejects new external schedules with `channel_not_active`. |
| `EXTERNAL_DELIVERY_MAX_ATTEMPTS` | 1–10, default 5 | Per-notification send attempts before `provider_unavailable`. |
| `EXTERNAL_DELIVERY_ATTEMPT_TIMEOUT_MS` | 1000–30000, default 10000 | Per HTTP attempt. |
| `EXTERNAL_DELIVERY_BACKOFF_MS` | 100–60000, default 1000 | Base for exponential transient backoff. |

`resend` also needs `RESEND_API_KEY` (worker-only Secret) and
`EMAIL_FROM_ADDRESS`, optional `EMAIL_FROM_NAME`, `EMAIL_REPLY_TO`.
`fcm` needs `FCM_PROJECT_ID` and the public `FCM_VAPID_PUBLIC_KEY` on the
frontend. Provider-specific secrets that are unused under `none` warn but do
not fail startup.

Tasks that need real staging, FCM, or database access are collected in
[`external-delivery-pending.md`](./external-delivery-pending.md).

Switching providers is a config change plus a rolling restart. The workflow
uses the provider active when it runs, never a fallback provider or WebSocket.

## Activate a provider

1. Confirm the worker-only Secret exists:
   `kubectl -n notifications get externalsecret notifications-provider-secret`
   and that `deployment/backend-api` does NOT mount it.
2. Set the non-secret values in the environment overlay's configmap and the
   worker env (provider, sender address, FCM project id).
3. Roll the worker first so in-flight workflows resolve the new provider:
   `kubectl -n notifications rollout restart deployment/backend-worker`.
   `kubectl -n notifications rollout status deployment/backend-worker`.
4. Roll the API so new schedules accept the channel:
   `kubectl -n notifications rollout restart deployment/backend-api`.
5. Verify startup logs contain `provider_configuration_changed` with the
   provider name and no secret value.

Stranded `scheduled` notifications created while the provider was `none` are
not expected; the API rejects those schedules up front.

## Canary and smoke

1. Opt in a test user through `PUT /api/v1/delivery-destinations/email` or
   `/webpush` (verified identity only).
2. Schedule one notification for ~1 minute ahead on the new channel.
3. Expect exactly one provider request, status `delivered`, and one user-visible
   message. For push, confirm the service worker displays once.
4. Schedule one permanent failure (bad token or rejected address) and confirm
   `failed` with a stable `errorCode`, no retry, and an invalidated destination
   where applicable.

## Drain and deactivate

1. Set `EXTERNAL_DELIVERY_PROVIDER=none` in the environment overlay.
2. Roll the worker, wait for active external workflows to finish or exhaust
   their attempts, then roll the API.
3. New email/webpush schedules now return 400 `channel_not_active`; existing
   destinations stay stored but inactive.
4. Watch `notification_external_delivery_total` return to zero and confirm no
   `provider_*` errors appear after the drain window.

## Rollback

- Config-only rollback: revert the overlay value to `none` and repeat the
  drain steps. Schema changes are additive, so the previous release is
  compatible; no image rebuild and no migration reversal are needed.
- Bad secret or auth: rotate the secret, refresh the ExternalSecret, restart
  the worker. `provider_auth_failed` alerts until then.
- The `notifications.channel` CHECK constraint was validated with legacy rows
  in place; if it fails, the migration aborts without rewriting data. Report
  the offending rows and fix data deliberately.

## Verification queries

- `kubectl -n notifications logs deployment/backend-worker | grep external_`
  returns only ids, channel, provider, attempt, outcome, errorCode; never
  title, body, email, token, or authorization.
- `notification_external_delivery_total{outcome="failed"}` grouped by
  `error_code` should be flat when idle.
- `notification_destination_invalid_total` spikes only after a real device
  unregisters or an email changes.
- `SELECT status, error_code, count(*) FROM notifications WHERE channel IN
  ('email','webpush') GROUP BY 1,2;`

## Staging drill evidence

Record date, operator, provider, and timings for: `none` → active → one
success → `none` → a schedule rejected with `channel_not_active`. Store the
evidence with `ops/drills/evidence-template.md`. Migration duration and lock
behaviour from a restored staging backup belong in the same record.
