# Data Model: External Delivery Channels

**Feature**: `006-external-delivery-channels` | **Date**: 2026-12-12

This model is additive. Existing `notifications` rows and WebSocket delivery semantics remain valid. No destructive backfill is required.

## Entity: Notification (existing, extended)

| Column | Type | Change | Notes |
|---|---|---|---|
| `id` | `UUID` | unchanged | Primary key. |
| `user_id` | `VARCHAR(255)` | unchanged | Owner; must match the token subject. |
| `title` | `VARCHAR(200)` | unchanged | Becomes the email subject / push title; never logged. |
| `body` | `TEXT` | unchanged | Becomes the message body; never logged. |
| `scheduled_at` | `TIMESTAMPTZ` | unchanged | Delivery target. |
| `status` | `VARCHAR(20)` | unchanged domain | `scheduled`, `sending`, `delivered`, `failed`, `undelivered`, `cancelled`. `undelivered` is WebSocket-only. |
| `channel` | `VARCHAR(50)` | constraint added | Domain `websocket`, `email`, `webpush`; default `websocket`; immutable after insert. |
| `attempts` | `INT` | unchanged | Incremented before each provider/WebSocket attempt. |
| `max_attempts` | `INT` | unchanged | Existing column; the insert currently hardcodes 12. External channels use the configured external maximum instead of inheriting the WebSocket value. |
| `created_at` | `TIMESTAMPTZ` | unchanged | |
| `delivered_at` | `TIMESTAMPTZ` | unchanged | Set when the provider accepts (external) or the socket write completes (WebSocket). |
| `error_message` | `TEXT` | unchanged | Human-safe reason; no provider payload. |
| `error_code` | `VARCHAR(64)` | **new, nullable** | Stable machine code for external failures. |
| `provider_message_id` | `VARCHAR(255)` | **new, nullable** | Resend message id or FCM message name; not a secret, never returned raw to clients. |
| `temporal_workflow_id` | `VARCHAR(255)` | unchanged | |
| `idempotency_key` | `VARCHAR(255)` | unchanged | Existing partial unique index. |

### Constraints and indexes

- `CHECK (channel IN ('websocket','email','webpush'))` added as `NOT VALID`, then `VALIDATE CONSTRAINT` after confirming every existing row is `websocket`.
- Existing indexes remain: `(user_id, status)`, `(scheduled_at, status)`, unique `(user_id, idempotency_key) WHERE idempotency_key IS NOT NULL`.
- New index for external recovery/monitoring: `(channel, status)`.

## Entity: Delivery Destination (new)

One active destination per `(user_id, channel)` in this release.

| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `UUID` | PK | |
| `user_id` | `VARCHAR(255)` | NOT NULL | Owner from the verified token subject. |
| `channel` | `VARCHAR(20)` | NOT NULL, `CHECK IN ('email','webpush')` | `websocket` has no stored destination. |
| `destination_value` | `TEXT` | NOT NULL | Verified email or FCM registration token. Protected at rest; never returned. |
| `display_hint` | `VARCHAR(64)` | NOT NULL | Masked display (e.g. `a***@example.com`, token fingerprint). Safe to return. |
| `status` | `VARCHAR(20)` | NOT NULL, `CHECK IN ('active','invalid','revoked')` | Only `active` can receive. |
| `consented_at` | `TIMESTAMPTZ` | NOT NULL | Explicit opt-in timestamp. |
| `invalidated_at` | `TIMESTAMPTZ` | NULL | Set on permanent provider rejection. |
| `revoked_at` | `TIMESTAMPTZ` | NULL | Set on user revocation. |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

### Constraints and indexes

- Partial unique index: `(user_id, channel) WHERE status = 'active'`. A new registration replaces the old active row in the same transaction (old row becomes `revoked` with `revoked_at`).
- Index `(channel, status)` for invalid-destination reporting.
- No raw destination is ever logged, returned in an error, or used as a metric/trace attribute.
- Email integrity: before each email send, the worker resolves the current identity email through the Identity Platform Admin API and compares it with `destination_value`. A mismatch or unverified identity sets `status = 'invalid'` and fails the notification with `destination_invalid`; a lookup failure fails closed with `identity_lookup_failed`.

## Entity: Delivery Attempt (logical, not a table)

The existing `attempts` counter plus the terminal `status`/`error_code` is the durable record for this release. Per-attempt detail is emitted to structured logs and traces with `notificationId`, `channel`, `provider`, `attempt`, `outcome`, `errorCode`, and duration only. No message body or destination is stored in observability signals.

If audit requirements later demand per-attempt rows, add a separate `notification_delivery_attempts` table in a subsequent migration. It is intentionally out of scope now to keep the change small.

## Entity: Provider Configuration (deployment-level, not database)

Runtime-only. Exactly one of:

| `EXTERNAL_DELIVERY_PROVIDER` | Accepted external channel | Required settings |
|---|---|---|
| `none` | none (WebSocket only) | none; provider-specific secrets are unused |
| `resend` | `email` | `RESEND_API_KEY`, `EMAIL_FROM_ADDRESS`, `EMAIL_FROM_NAME` optional, `EMAIL_REPLY_TO` optional |
| `fcm` | `webpush` | `FCM_PROJECT_ID`, workload identity/ADC, `FCM_VAPID_PUBLIC_KEY` for the frontend |

There is no `both` or `auto` value. Provider-specific values are rejected or ignored only as documented; the process must not silently select a provider.

## State Transitions

### WebSocket (unchanged)

```text
scheduled -> sending -> delivered
scheduled -> sending -> (retry) -> failed | undelivered
scheduled -> cancelled
sending -> cancelled (cancel wins before the socket write)
```

### Email / Web Push

```text
scheduled --(timer)--> sending --(provider accepts)--> delivered
scheduled --(timer)--> sending --(permanent)--------> failed
scheduled --(timer)--> sending --(transient)--> sending ... -> failed (exhausted)
scheduled --(cancel before send)----------------------> cancelled
sending --(cancel before provider acceptance)---------> cancelled
delivered --(cancel after acceptance)-----------------> rejected (400)
```

`undelivered` is never entered for `email` or `webpush`.

## Error Codes

| Code | Status | Meaning | Retry |
|---|---|---|---|
| `channel_not_active` | API 400 (schedule) / 409 (destination opt-in) | The requested external channel has no active provider in this deployment. | No |
| `consent_required` | API 409 | No active opt-in for the channel. | No |
| `destination_missing` | API 409 / delivery `failed` | No destination exists. | No |
| `destination_unverified` | API 409 | Identity email is missing or unverified. | No |
| `identity_lookup_failed` | delivery `failed` | The current identity email could not be resolved; the send fails closed. | No after the lookup retry budget |
| `destination_invalid` | delivery `failed` | Provider permanently rejects the recipient/token, or the identity email no longer matches; destination marked invalid. | No |
| `destination_revoked` | delivery `failed` | Consent was revoked after scheduling. | No |
| `provider_not_active` | delivery `failed` | The provider for this channel is inactive at send time. | No |
| `provider_rejected` | delivery `failed` | Permanent provider 4xx other than rate/auth. | No |
| `provider_auth_failed` | delivery `failed` | Provider 401/403; credentials invalid. Alerts. | No |
| `provider_rate_limited` | delivery `failed` | 429 exhausted the retry budget. | Yes until exhausted |
| `provider_unavailable` | delivery `failed` | Timeout/5xx exhausted the retry budget. | Yes until exhausted |
| `payload_too_large` | API 400 / delivery `failed` | Title/body exceeds the provider limit. | No |
| `cancelled` | — | User cancellation (existing). | No |

`error_message` carries a short human-safe explanation. It never contains a raw provider body, email, token, or full notification content.

## Migration / Backfill

1. Create `delivery_destinations` and its indexes.
2. Add `notifications.error_code` and `notifications.provider_message_id`.
3. Add the channel check constraint as `NOT VALID`.
4. Validate the constraint. If validation fails, abort and report the offending values; do not rewrite them silently.
5. No destination backfill: destinations require explicit consent.

## Rollback

- Runtime rollback: set `EXTERNAL_DELIVERY_PROVIDER=none`, roll worker/API. Pending external notifications end `failed` with `provider_not_active`; WebSocket continues.
- Schema rollback: optional and only after external notifications are drained. Dropping `delivery_destinations` and the new columns is safe for the previous image; the previous image ignores them. Do not drop the channel constraint until no `email`/`webpush` rows remain if the previous image would reject them on read.
- No data is rewritten or deleted by the forward migration, so a rollback cannot lose existing notifications.
