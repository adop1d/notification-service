# Implementation Plan: External Delivery Channels

**Branch**: `006-external-delivery-channels` | **Date**: 2026-12-12 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/006-external-delivery-channels/spec.md`

## Summary

Add email (Resend) and web push (FCM) as first-class notification channels without changing the default `websocket` path. The existing `channel` column already exists but the API rejects everything except `websocket`; the workflow always checks WebSocket presence. This plan makes the channel contract real, adds a provider boundary with two implementations, branches the Temporal workflow by channel, adds per-user destination/consent storage, and makes provider selection a startup-validated environment setting with exactly one active provider.

The change is additive and reversible. A single Flyway migration adds destination storage and a channel check constraint. Both provider implementations ship in one image. `EXTERNAL_DELIVERY_PROVIDER=none|resend|fcm` selects one at startup; enabling or rolling back is a configuration change plus a rolling restart of the same image, never an image rebuild. A provider failure is terminal according to the retry policy and never falls back to the other provider or to WebSocket.

## Plan-time Baseline Corrections

Verified in the repository on 2026-12-12:

- `ScheduleRequest` defaults `channel` to `websocket`; `NotificationVerticle` rejects any other value with `400 "channel must be 'websocket'"` (around lines 316–318).
- `AuthContext` exposes only `subject`, `issuer`, and `expiresAt`; `TokenVerifier` does not extract `email` or `email_verified`, so email opt-in requires an additive auth-context change.
- `NotificationDeliveryInput` has no channel field; `NotificationDeliveryWorkflowImpl` always calls `CheckConnectionActivity` and `PushWebSocketActivity`, and only produces `undelivered`/`failed` for WebSocket.
- `notifications.channel` is `VARCHAR(50) NOT NULL DEFAULT 'websocket'` with no check constraint. `attempts` defaults to 0 but the insert hardcodes `max_attempts = 12`.
- `AppConfig` has no provider, Resend, or FCM settings. `RESEND_API_KEY` and `FCM_*` do not exist.
- `MetricsRegistry` increments a per-channel map but never renders it; there is no external delivery metric.
- `backend/src/main/resources/contracts/openapi.yaml` (v1.2.0) declares `channel enum: [websocket]` and has no destination endpoints.
- The Flyway chain is V1 baseline, V2 presence, V3 retry window. There is no destination table.
- `infra/modules/secrets` grants every created secret to both the API and worker service accounts. Least privilege requires per-secret grants for provider credentials.
- FCM is not provisioned: no Firebase Cloud Messaging API, no sender service account, no workload identity binding, no VAPID key. Identity Platform already exists.
- The frontend has Firebase auth and runtime config but no service worker or push registration.
- `backend/pom.xml` already has `vertx-web-client` and the Google Cloud Pub/Sub client; no new runtime framework is needed. FCM HTTP v1 and Resend can use the existing HTTP client; the Google auth library is needed for FCM bearer tokens.

## Technical Context

**Language/Version**: Java 21 (backend), React 19.1/Vite 6 (frontend), HCL with Terraform 1.9+ (infrastructure), YAML (Kubernetes, workflows), Bash (entrypoints and runbooks).

**Primary Dependencies**: Existing Vert.x 4.5.11, Temporal Java SDK 1.37.0, PostgreSQL JDBC, HikariCP, Flyway 10, Jackson, OpenTelemetry, Google Cloud Pub/Sub client, React 19.1, Firebase 10.14.1. Add `com.google.auth:google-auth-library-oauth2-http` for FCM service-account/ADC bearer tokens (or reuse the Google Cloud client auth path already present). Add no email SDK: Resend is one HTTP POST. Test-only: WireMock or the Vert.x local HTTP server, Testcontainers PostgreSQL (already present).

**Storage**: PostgreSQL 16 through the existing app database. New table `delivery_destinations` holds one active row per `(user_id, channel)`; the destination value is a protected email or opaque FCM registration token. Notification rows gain `error_code` and `provider_message_id` (both nullable). Flyway `V4__external_delivery_channels.sql` is additive.

**Testing**: JUnit 5 + Vert.x JUnit 5 for provider, config, workflow, repository, and API tests; Testcontainers PostgreSQL for migration/ownership/row-lock tests; local HTTP stubs for Resend and FCM contract tests; the dependency-free Node E2E runner against staging with provider test mode or a controlled recipient; Vitest/RTL for the minimal consent/channel UI; `terraform validate`/`plan`, `kubeconform`, `gitleaks`, and Trivy in CI.

**Target Platform**: The existing GCP staging and production environments from `004-gcp-production-deployment`: GKE API/worker roles, Cloud SQL, Secret Manager + External Secrets, Cloud Run frontend. Local Docker Compose defaults to `provider=none`.

**Project Type**: Backend service + Temporal worker + minimal frontend surface + infrastructure/operations. Existing layout is extended, not replaced.

**Performance Goals**: External sends start within 1 second of `scheduledAt` and complete within a 10-second per-attempt timeout; p95 provider acceptance latency under 5 seconds for Resend and FCM when the provider is healthy; no event-loop blocking; workflow retries bounded by configuration. Existing WebSocket p95 delivery target is unchanged.

**Constraints**: Preserve all existing REST/WS success payloads, status codes, `Idempotency-Key` semantics, cancel precedence, ownership checks, rate limits, startup validation, structured logs, Prometheus names, and OTel setup. One active external provider per deployment. No automatic fallback. No duplicate sends. Never log body, email, token, or credential. Secrets in Secret Manager/workload identity only. No new scheduler. No change to `005-frontend-redesign` artifacts.

**Scale/Scope**: Low-to-moderate traffic consistent with 004: API 2–10 replicas, worker 1–5 replicas. Five user stories, 53 functional requirements, 10 success criteria. One new table, two new backend packages (`delivery/external`, destination persistence), one workflow branch, two provider implementations, four destination endpoints, one frontend service worker and consent surface, and Terraform/IAM for one provider per environment.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle / gate | Assessment |
|---|---|
| I. Durable Orchestration | **PASS**. Temporal remains the only scheduler. External delivery adds a branch inside the existing workflow, not a new scheduler, queue, or timer. The scheduled time, cancel signal, and workflow history stay in Temporal/PostgreSQL. |
| II. Test-First (TDD) | **PASS**. Every phase has failing tests and an explicit `TEST APPROVAL GATE` before implementation, following the 001–005 pattern. Provider contract tests and workflow tests are written before code. `mvn test`, `npm test`, and the E2E suite are mandatory per slice. |
| III. Fail-Fast on Infrastructure Unavailability | **PASS**. Startup validates the selected provider and all required settings before opening a listener. A bad provider value, both providers, a missing secret, or an invalid sender fails the process with every variable named. No silent fallback to `none` or to the other provider. |
| IV. Idempotent Scheduling | **PASS**. The existing `Idempotency-Key` behavior is unchanged. External sends add a deterministic provider idempotency identity and a conditional `status = 'sending'` terminal write, so duplicate activities and retries cannot create a second terminal outcome. |
| V. Cancel-Precedence | **PASS**. The existing row lock remains the boundary. Cancel before provider acceptance writes `cancelled`; after acceptance the provider has the message, the row becomes `delivered`, and cancel is rejected. The external branch adds no second write path. |
| Technology Stack & Deployment | **PASS**. Java 21, Vert.x 4.5.11, Temporal 1.37.0, PostgreSQL 16, Flyway, GKE roles, Cloud Run, Secret Manager, and OTel are retained. Resend is an HTTP call; FCM is an HTTPS API with workload identity. No new application runtime or scheduler. |
| Development Workflow & Quality Gates | **PASS**. OpenAPI remains the REST authority and gains an additive delta. Existing Prometheus metrics keep their names/types/labels/semantics; new metrics are additive. Structured logs and OTel traces are extended without payloads. Workflow changes use Temporal versioning. |
| Governance | **PASS**. No constitution amendment is required. The feature preserves all five core principles and the approved topology; it adds one provider integration boundary and one destination table. |

**Post-design re-check**: **PASS**. The design is additive, reversible, and limited to one active provider. Existing WebSocket executions are protected by a version patch and a default `websocket` channel for old inputs. No clarification blocks planning; the open questions in the spec are operational decisions with safe defaults.

## Project Structure

### Documentation (this feature)

```text
specs/006-external-delivery-channels/
├── spec.md
├── plan.md
├── tasks.md
├── data-model.md
├── contracts/
│   └── openapi.delta.yaml
└── checklists/
    └── requirements.md
```

### Source Code (repository root)

```text
backend/src/main/java/com/notifications/
├── api/
│   ├── NotificationVerticle.java              # channel validation, destination routes
│   └── ScheduleRequest.java                   # channel enum/default (already exists)
├── config/
│   └── AppConfig.java                         # provider selector + provider settings
├── delivery/
│   └── external/
│       ├── ExternalDeliveryProvider.java      # send(request) -> result
│       ├── ExternalDeliveryRequest.java
│       ├── ExternalDeliveryResult.java
│       ├── ProviderFactory.java               # selects the one active provider
│       ├── ResendEmailProvider.java
│       └── FcmPushProvider.java
├── persistence/
│   ├── DeliveryDestinationRepository.java     # consent + destination rows
│   └── NotificationRepository.java            # error_code, provider_message_id, guarded terminal write
├── temporal/
│   ├── NotificationDeliveryInput.java         # channel field, old inputs default websocket
│   ├── NotificationDeliveryWorkflowImpl.java  # channel branch + Workflow.getVersion
│   └── activities/
│       ├── SendExternalNotificationActivity.java
│       └── SendExternalNotificationActivityIntf.java
└── observability/
    ├── MetricsRegistry.java                   # external delivery metrics
    └── StructuredLogger.java                  # redaction rules unchanged

backend/src/main/resources/
├── contracts/openapi.yaml                     # additive delta applied here
└── db/migration/V4__external_delivery_channels.sql

backend/src/test/java/com/notifications/
├── delivery/external/                         # provider and factory tests
├── persistence/                               # destination + guarded terminal tests
├── temporal/                                  # workflow branch/retry/cancel tests
├── api/                                       # channel/destination contract tests
└── config/                                    # provider validation tests

frontend/
├── public/firebase-messaging-sw.js            # service worker: display + dedupe
├── src/push.js                                # permission, getToken, register/refresh
├── src/components/DeliveryPreferences.jsx     # consent/channel controls (minimal)
└── tests/push.test.jsx                        # permission/consent/registration tests

infra/
├── modules/secrets/                           # Resend secret, per-secret grants
├── modules/fcm/                               # (new) FCM API, sender SA, workload identity
├── envs/staging/main.tf
├── envs/production/main.tf
└── envs/*/terraform.tfvars.example

k8s/
├── base/configmap.yaml                        # EXTERNAL_DELIVERY_PROVIDER + provider settings
├── base/external-secrets.yaml                 # RESEND_API_KEY mapping
├── base/backend-api-deployment.yaml           # provider env, no sending secret
└── base/backend-worker-deployment.yaml        # provider env + sending secret
```

### Design Decisions

1. **Channel is per notification; destination is per user/channel.** The API already treats `channel` as a request field. Keeping it there preserves the existing contract and makes the channel explicit and immutable. A user-level default channel is deliberately not added in this release.
2. **One provider selector, validated at startup.** `EXTERNAL_DELIVERY_PROVIDER` is `none` by default locally and required in cloud. There is no "both" value. `ProviderFactory` returns either a working provider or a disabled provider that rejects external channels; it never returns two.
3. **Email destination is the verified identity email, not a free-form address.** This prevents the API from becoming an email-sending relay. The opt-in is stored separately; the identity claim is checked at opt-in, and at send the worker resolves the current verified email through the Identity Platform Admin API and compares it with the stored destination. A mismatch invalidates the destination and fails the notification without sending.
4. **Web push is FCM web push, not raw Web Push.** The browser uses the Firebase JS SDK to obtain an FCM registration token after `Notification.requestPermission()`. The backend sends FCM HTTP v1 messages. One active token per user in this release; a refreshed token replaces it.
5. **Both providers ship; only one is wired.** `ProviderFactory` constructs both classes, but only the selected one is returned as active. The inactive implementation has no credentials and is never called. When no provider is active the factory returns a disabled guard that returns `provider_not_active`; this is a real fail-closed state, not a silent no-op. This allows the same image to be promoted across environments.
6. **Workflow branch, not a second workflow.** `NotificationDeliveryInput` gains `channel`; old histories deserialize it as `null` and are treated as `websocket`. `Workflow.getVersion("external-delivery-v1", Workflow.DEFAULT_VERSION, 1)` gates the new branch so existing executions replay. The WebSocket branch keeps the same activity sequence.
7. **Terminal write is guarded by the row lock.** `NotificationRepository.persistDelivery` already updates under a lock. The external path uses a conditional update from `sending` to `delivered`/`failed`; a second activity retry gets zero rows and does not re-send. The Resend idempotency key is the notification identifier, stable across attempts; the attempt number is metadata only. FCM has no client idempotency key, so it relies on the database guard and the service-worker dedupe.
8. **No fallback by construction.** The activity receives the notification channel and asks the factory for that channel's provider. If the provider is not active, it returns `provider_not_active`; it never asks for the other provider.
9. **Provider switching is configuration-only.** The provider is read once at startup. Activation is: update the ConfigMap/ExternalSecret, roll the worker, roll the API, smoke test. Rollback is the same in reverse. In-flight external notifications of a deactivated channel fail with `provider_not_active`; operators drain or accept that outcome. No image rebuild and no schema change are needed.
10. **Minimal frontend surface.** The feature adds a channel selector to the existing schedule form, an email consent toggle, a web push registration control, and `firebase-messaging-sw.js`. It does not alter the 005 visual system, tokens, or layout beyond the small controls required to use the feature.

## Phase 0 — Research Decisions

| # | Question | Decision | Rationale |
|---|---|---|---|
| 1 | Does Resend support an idempotency key? | Yes; send `Idempotency-Key` on `POST /emails` and treat a repeated key as the same send. | Avoids duplicates on Temporal activity retries. Verify the provider's retention window during contract tests and keep the retry window inside it. |
| 2 | Does FCM HTTP v1 support an idempotency key? | No documented client idempotency key. | Use the database terminal guard, a deterministic `data.notificationId`, and service-worker dedupe. Accept and document the residual provider-side duplicate risk on ambiguous timeout. |
| 3 | How does the backend authenticate to FCM? | Workload identity (GKE KSA → GSA) with `roles/firebasecloudmessaging.admin` or a custom role containing `cloudmessaging.messages.create`; ADC in the worker. | No JSON key, no secret in the pod, least privilege. |
| 4 | How does the backend authenticate to Resend? | `RESEND_API_KEY` from Secret Manager → ESO → worker env. | Consistent with the existing secret pattern; API never gets the key. |
| 5 | Where does the verified email come from? | At opt-in, the Identity Platform ID token claim (`email`, `email_verified`). At send, the worker resolves the current identity email through the Identity Platform Admin API and compares it with the stored destination. | Tokens are unavailable at delivery time, so a fresh lookup is the only way to honor a later email change. The lookup is read-only and never returns the email to a client or log. |
| 13 | How is an identity email change detected? | At each email send, the worker calls Identity Platform `accounts:lookup` by subject, then compares `email` and `emailVerified` with the stored destination. A mismatch or unverified result marks the destination invalid and fails with `destination_invalid`; a lookup failure fails closed with `identity_lookup_failed`. | No new scheduler; the check belongs to the send attempt. No caching beyond one attempt, so a change cannot be masked by stale state. |
| 6 | How is the push token obtained? | Firebase JS SDK `getToken(messaging, { vapidKey })` after permission; service worker receives messages. | Matches the FCM choice and the existing Firebase stack. |
| 7 | What does `delivered` mean? | Provider accepted the message. | Attempting to track inbox/display would require provider webhooks and analytics, which are out of scope. |
| 8 | What happens to a pending notification when the provider is switched off? | `failed` with `provider_not_active`. | Deterministic, no silent fallback, no infinite wait. |
| 9 | Is a new workflow type better than branching? | Branch with `Workflow.getVersion`; keep one workflow type. | Preserves the existing workflow ID/history and the cancel/reconnect signals. A new type would duplicate the schedule and cancel surface. |
| 10 | How are old workflow inputs handled? | `channel == null` means `websocket`. | Existing histories do not have the field; defaulting preserves replay. |
| 11 | Should a scheduled notification snapshot its destination? | No; resolve the active destination at send time. | Respects revocation and avoids stale PII copies. A revoked/invalid destination fails clearly. |
| 12 | Should the API allow an arbitrary `recipientEmail`? | No. Only the verified identity email. | Prevents abuse as an email relay and removes a major security risk. |

## Phase 1 — Design

### Data model

See [data-model.md](data-model.md). Summary:

- `delivery_destinations`: `id`, `user_id`, `channel`, `destination_value` (email or token), `display_hint`, `status`, `consented_at`, `invalidated_at`, `revoked_at`, `created_at`, `updated_at`; unique active row per `(user_id, channel)`.
- `notifications`: add `error_code VARCHAR(64) NULL`, `provider_message_id VARCHAR(255) NULL`; add a check constraint `channel IN ('websocket','email','webpush')` (validated after backfill; all existing rows are `websocket`).
- No separate attempts table: the existing `attempts` counter plus terminal outcome is enough for this release. Attempt-level detail lives in logs/traces with no PII.

### Contracts

The served OpenAPI contract is `backend/src/main/resources/contracts/openapi.yaml`. Apply [contracts/openapi.delta.yaml](contracts/openapi.delta.yaml) additively:

- `ScheduleRequest.channel` enum becomes `[websocket, email, webpush]`; default remains `websocket`.
- `NotificationResponse.channel` enum is added; `errorCode` is added as nullable.
- New authenticated destination paths:
  - `GET /delivery-destinations` — list masked destinations.
  - `PUT /delivery-destinations/email` — `{ "consent": true }`, uses the verified identity email.
  - `DELETE /delivery-destinations/email` — revoke.
  - `PUT /delivery-destinations/webpush` — `{ "token": "...", "consent": true }`, registers/replaces the FCM token.
  - `DELETE /delivery-destinations/webpush` — revoke.
- New stable error codes: `channel_not_active`, `consent_required`, `destination_missing`, `destination_unverified`, `destination_invalid`, `destination_revoked`, `provider_not_active`, `provider_rate_limited`, `provider_unavailable`, `provider_auth_failed`, `provider_rejected`, `payload_too_large`.
- New `409` for a destination conflict (unverified email, inactive channel) and `400` for malformed destination input. Existing success payloads/status codes are unchanged.

### Workflow design

```text
run(input):
  timer = wait until scheduledAt (existing)
  await(cancelled || timer done)
  if cancelled: persist cancelled; return
  if input.channel == null || input.channel == "websocket":
      existing deliverWebSocket(input)          # unchanged
  else:
      deliverExternal(input)

deliverExternal(input):
  for attempt in 1..maxAttempts:
      if cancelled: persist cancelled; return
      markSending(notificationId)               # attempts++
      destination = resolveActiveDestination(userId, channel)
      if missing/revoked/invalid: persist failed(reason); return
      if channel == "email":
          identity = resolveIdentityEmail(userId)   # Identity Platform Admin API
          if lookup transient: retry within attempt
          if lookup failed: persist failed("identity_lookup_failed"); return
          if identity missing/unverified or email != destination.value:
              markInvalid(destination); persist failed("destination_invalid"); return
      result = sendExternal(notificationId, userId, channel, title, body,
                            scheduledAt, attempt)
      if result.accepted: persist delivered(providerMessageId); return   # guarded
      if result.permanent: persist failed(result.code); return
      wait backoff(attempt) or cancel/reconnect
  persist failed("provider_unavailable")
```

- The external branch never calls `CheckConnectionActivity` and never publishes to the WebSocket delivery bus.
- For external channels the API persists `max_attempts = EXTERNAL_DELIVERY_MAX_ATTEMPTS` and passes it in `NotificationDeliveryInput`; the workflow always uses the input value, so WebSocket keeps its existing limit and external channels keep their configured bound.
- The WebSocket branch is byte-for-byte the existing sequence; the version patch only decides whether the new branch exists.
- Cancellation during backoff is checked before the next attempt. Cancellation after provider acceptance is rejected by the existing `delivered` check.
- `reconnect` is a no-op for external channels; it only short-circuits backoff if a WebSocket notification is in progress.

### Provider design

```java
public interface ExternalDeliveryProvider {
    String name();                                  // "resend" | "fcm"
    ExternalDeliveryResult send(ExternalDeliveryRequest request);
}
```

`ExternalDeliveryRequest` is a record of `notificationId`, `userId`, `channel`, `title`, `body`, `scheduledAt`, `attempt`, and the resolved `destination`. It contains no credentials and is never logged.

`ExternalDeliveryResult` is a sealed result or record with `accepted`, `transient`, `permanent`, `notActive`, `errorCode`, and an optional `providerMessageId`. Raw provider bodies are neither returned nor stored.

**Resend** `POST https://api.resend.com/emails` with `Authorization: Bearer <key>`, `Idempotency-Key: <notificationId>`, `from`, `to`, `subject`, `text`/`html`. Treat `200/201/202` as accepted; `429` and `5xx`/timeouts as transient; `400/401/403/404/422` as permanent. Do not retry `401/403`; alert. The key stays stable across attempts; do not append the attempt number.

**FCM** `POST https://fcm.googleapis.com/v1/projects/{project}/messages:send` with an OAuth2 bearer token from ADC and a message `{ token, notification: { title, body }, data: { notificationId } }`. Treat success as accepted; `UNAVAILABLE`, `INTERNAL`, `QUOTA_EXCEEDED`/`429`, and timeouts as transient; `UNREGISTERED`, `INVALID_ARGUMENT`, `SENDER_ID_MISMATCH`, and auth errors as permanent. `UNREGISTERED`/`INVALID_ARGUMENT` also mark the destination invalid.

### Configuration

Add to `AppConfig` and the configuration contract:

| Variable | Secret | Local default | Cloud | Validation |
|---|---|---|---|---|
| `EXTERNAL_DELIVERY_PROVIDER` | no | `none` | required: `none`, `resend`, or `fcm` | Enum; exactly one value; no `both`/`auto`. |
| `EXTERNAL_DELIVERY_MAX_ATTEMPTS` | no | `5` | `5` | Integer 1–10. |
| `EXTERNAL_DELIVERY_ATTEMPT_TIMEOUT_MS` | no | `10000` | `10000` | Integer 1000–30000. |
| `EXTERNAL_DELIVERY_BACKOFF_MS` | no | `1000` | `1000` | Integer 100–60000; exponential base with jitter. |
| `RESEND_API_KEY` | **yes** | empty | required when provider=`resend` | Non-empty; never logged. |
| `EMAIL_FROM_ADDRESS` | no | empty | required when provider=`resend` | Valid address; domain must be verified in Resend. |
| `EMAIL_FROM_NAME` | no | `Notifications` | `Notifications` | Non-empty, bounded. |
| `EMAIL_REPLY_TO` | no | empty | optional | Valid address. |
| `FCM_PROJECT_ID` | no | empty | required when provider=`fcm` | GCP project id; must match the workload identity project. |
| `FCM_VAPID_PUBLIC_KEY` | no | empty | required when provider=`fcm` (frontend config) | Public key only; never a private key. |

Startup validation: if `provider=resend`, require `RESEND_API_KEY`, `EMAIL_FROM_ADDRESS`; if `provider=fcm`, require `FCM_PROJECT_ID` and a usable workload identity/ADC at first send (do not call the network at startup); if `provider=none`, reject provider-specific secrets as unused with a warning, not a failure. In cloud, a missing `EXTERNAL_DELIVERY_PROVIDER` is an error; local defaults to `none`.

### Terraform and IAM

- `infra/modules/secrets`: add `notifications-resend-api-key` as an empty secret seeded out of band; add per-secret IAM maps so the worker (not the API) gets `secretAccessor` on the Resend key. Preserve existing database secret grants.
- `infra/modules/fcm` (new): enable `fcm.googleapis.com` (and `firebase.googleapis.com` if not already enabled); create `notifications-fcm-${env}` GSA; grant `roles/firebasecloudmessaging.admin` or a custom role with `cloudmessaging.messages.create`; bind the worker KSA with `roles/iam.workloadIdentityUser`; output the project id. No key file.
- `infra/modules/identity-platform`: grant the worker GSA `roles/identitytoolkit.viewer` (or a custom role with `firebaseauth.users.get`) only for the email-change lookup; the API identity does not need it. Reuse the existing `AUTH_PROJECT_ID`; no new public variable.
- `infra/envs/*/main.tf`: pass `external_delivery_provider`, `email_from_address`, `fcm_project_id`, `fcm_vapid_public_key`; wire the FCM module and secret. Keep provider assignment per environment in tfvars.
- `k8s/base/configmap.yaml`: add the provider selector and non-secret settings. `k8s/base/external-secrets.yaml`: map `RESEND_API_KEY`. `backend-worker-deployment.yaml`: mount the provider secret and set the worker KSA annotation. `backend-api-deployment.yaml`: no Resend secret; may read destinations only.
- Frontend Cloud Run env: add `FCM_PROJECT_ID`, `FCM_VAPID_PUBLIC_KEY`, and the existing Firebase web config; never the Resend key.

### Observability

- New counters: `notification_external_delivery_total{channel,provider,outcome,error_code}` and `notification_destination_invalid_total{channel,reason}`.
- New histogram: `notification_external_delivery_latency_seconds{channel,provider}` with buckets 0.1–30s.
- Keep existing `notifications_total`, `websocket_connections_active`, delivery latency, and event-loop metrics unchanged. Optionally render the already-collected per-channel counter under a new, documented name; never change an existing name.
- Logs: `external_delivery_started`, `external_delivery_succeeded`, `external_delivery_failed`, `destination_invalidated`, `provider_configuration_changed`. Fields: `notificationId`, `channel`, `provider`, `attempt`, `outcome`, `errorCode`, `durationMs`, `traceId`/`spanId`. No `title`, `body`, `email`, `token`, `authorization`, or raw response.
- Traces: `external.send` span with `notification.channel`, `provider.name`, `delivery.attempt`, `delivery.outcome`, `error.code`; child of the workflow/activity span. No payload attributes.
- Alerts: external failure ratio > 5% for 10 minutes; `provider_auth_failed` > 0; invalid-destination spike; provider latency p95 > 10s. All labels exclude destinations.

### Migration and backfill

`V4__external_delivery_channels.sql`:

1. `CREATE TABLE delivery_destinations (...)` with a partial unique index on `(user_id, channel) WHERE status = 'active'`, plus indexes on `(channel, status)` and `(user_id)`.
2. `ALTER TABLE notifications ADD COLUMN error_code VARCHAR(64) NULL, ADD COLUMN provider_message_id VARCHAR(255) NULL;`
3. Add `CHECK (channel IN ('websocket','email','webpush'))` as `NOT VALID`, then validate. Existing rows are `websocket`, so validation passes. If any legacy unexpected value exists, stop and report before dropping `NOT VALID`; do not silently rewrite.
4. No data backfill: existing notifications stay `websocket`; destinations start empty and are created by explicit consent.

Rollback: `provider=none` + rolling restart is the primary rollback. The schema is additive, so the previous image can run against it. Dropping the table/constraint is only for a full feature revert after external notifications are drained; the runbook documents the order (disable provider, drain/fail pending, deploy previous image, then optionally drop).

## Rollout Sequence

1. Apply Terraform for secrets/FCM/IAM in staging with `EXTERNAL_DELIVERY_PROVIDER=none`.
2. Deploy the new image to staging with `none`; run all existing WebSocket tests and a smoke schedule.
3. Seed the active provider secret/identity; set `provider=resend` or `fcm`; roll the worker, then the API.
4. Verify one email/push end-to-end, then the failure matrix (invalid destination, transient retry, cancel race).
5. Repeat in production with the environment's assigned provider.
6. Rollback: set `provider=none`, roll the worker/API, verify external schedules are rejected and pending ones fail clearly, then decide whether to revert the image. No schema rollback is required.

## Complexity Tracking

| Added complexity | Why it is required | Simpler alternative rejected |
|---|---|---|
| Provider interface + two implementations | The spec requires both providers in code with one active. | A single provider would require a code change to switch and would violate the requirement. |
| Destination/consent table | Email/push require a durable, revocable target that is re-checked at send time. | Storing the destination on each notification duplicates PII and ignores revocation. |
| Workflow branch | The channel changes the delivery semantics; the existing workflow only knows WebSocket presence. | A second workflow type would duplicate schedule/cancel/reconnect logic and split the workflow ID. |
| Minimal service worker and consent UI | FCM web push cannot exist without a service worker and browser permission; consent needs a control. | A backend-only feature cannot register a push destination or capture opt-in. |
| New Terraform FCM module | FCM needs an API, a sender identity, and a workload identity binding. | Reusing the Resend secret for FCM is impossible; a committed key is prohibited. |

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| Duplicate FCM send on ambiguous timeout | Database terminal guard, deterministic `data.notificationId`, service-worker dedupe, alert on duplicate attempt logs. Document the residual provider-side risk. |
| Resend idempotency window shorter than retry window | Keep the retry window inside the provider's documented retention; contract test the repeated key. |
| Provider switch strands pending notifications | Roll worker first; drain or accept `provider_not_active`; runbook lists the expectation. |
| Existing secret module grants too much | Introduce per-secret IAM for provider credentials and verify in staging; do not broaden existing grants. |
| Workflow replay breaks old histories | `Workflow.getVersion` plus `channel == null` → `websocket`; run replay tests with old histories. |
| PII in logs/metrics | Central redaction tests, forbidden-field scan in E2E, code review checklist. |
| Frontend scope creep | Limit to selector, consent toggle, registration button, service worker; no visual redesign; do not edit 005 artifacts. |
| Deliverability beyond provider acceptance | State the boundary in UI copy and docs; bounce webhooks are an explicit open question. |
