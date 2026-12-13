# Feature Specification: External Delivery Channels

**Feature Branch**: `006-external-delivery-channels`

**Created**: 2026-12-12

**Status**: Draft

**Input**: User description: "Design external delivery when the dashboard is closed, with two possible integrations: Resend for transactional email and GCP FCM for web push. Both may exist in code, but only one must be active per deployment. No automatic fallback between providers and no duplicate deliveries. `websocket` remains the default channel and its behaviour does not change."

**Related specifications**: `001-scheduled-notifications` (base service), `002-add-temporal-durable-delivery` (durable workflow), `004-gcp-production-deployment` (GCP topology, secrets, IAM, observability), and `005-frontend-redesign` (closed; this feature adds only a reference to it and does not modify it).

## Clarifications

### Session 2026-12-12

- Q: Should the channel selector, consent controls, and push service worker ship as part of this feature, or should this feature deliver only the backend/API contract with the UI in a follow-up? → A: Ship the minimal UI in this feature: channel selector, email consent, web push consent/registration, and service worker.
- Q: Should asynchronous Resend bounces and complaints invalidate the email destination in this release, or is provider acceptance the only email delivery signal for now? → A: Acceptance-only: no bounce/complaint webhook in this release; `delivered` means the provider accepted the message, and the limitation is documented.
- Q: When the identity email changes or becomes unverified after email opt-in, should the system move the destination to the new email, invalidate it and require a new opt-in, or keep the old destination? → A: Mark the old destination invalid, require a fresh opt-in with the new verified email, and fail pending notifications with `destination_invalid`.
- Q: For this release, should each user have exactly one active web push destination, or should multiple browsers or devices each receive the same push? → A: Exactly one active web push destination per user; a new registration replaces the previous token, and multi-device fan-out is deferred.
- Q: For this release, should transactional email be plain text only, include a minimal escaped HTML alternative, or use a branded HTML template? → A: Plain text plus a minimal escaped HTML alternative that preserves line breaks only; no user-authored markup, links, images, or branding.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Receive an email after the dashboard is closed (Priority: P1)

A user with a verified identity email explicitly opts in to email delivery, schedules a notification with `channel = email`, closes the dashboard, and later receives the notification by email. The user can see whether the provider accepted the message, and the dashboard is not required at delivery time.

**Why this priority**: This is the primary reason for the feature: delivery must no longer depend on the panel being open. Email is the lowest-friction external channel and can reuse the verified identity already present.

**Independent Test**: With a deployment configured for Resend, a user opts in, schedules an email notification for a near-future time, closes the dashboard, and observes `delivered` after the provider accepts the message. The same notification is never also sent over WebSocket.

**Acceptance Scenarios**:

1. **Given** an authenticated user whose identity token carries a verified email, **When** the user opts in to email delivery, **Then** the destination is stored as active and only a masked form is ever returned.
2. **Given** an active email destination and a deployment with Resend active, **When** the user schedules a notification with `channel = email`, **Then** the notification is accepted with that channel and a durable workflow is started.
3. **Given** an email notification whose scheduled time arrives while the dashboard is closed, **When** the provider accepts the message, **Then** the notification becomes `delivered`, the provider message reference is recorded, and no WebSocket connection is required.
4. **Given** no `channel` field, **When** the user schedules, **Then** the notification is created as `websocket` exactly as today.
5. **Given** a deployment where Resend is not the active external provider, **When** the user requests `channel = email`, **Then** the request is rejected before any row or workflow is created with a stable reason and the draft is preserved in the interface.
6. **Given** no email consent, a revoked consent, or an unverified identity email, **When** the user requests an email notification, **Then** the request is rejected and no workflow is started.
7. **Given** a provider transient failure (rate limit, timeout, or server error), **When** the workflow retries, **Then** the message is sent once, attempts are visible, and a later success produces `delivered`.
8. **Given** a provider permanent rejection (invalid recipient, suppressed address, or malformed sender), **When** the workflow receives it, **Then** the notification becomes `failed` with a stable reason, is not retried, and no other provider is attempted.
9. **Given** an email notification that has not yet been accepted by the provider, **When** the user cancels it, **Then** it becomes `cancelled` and is never sent.
10. **Given** an email notification already accepted by the provider, **When** the user cancels it, **Then** the request is rejected because delivery is final.

---

### User Story 2 - Receive a web push after the dashboard is closed (Priority: P2)

A user grants browser notification permission, registers the browser as a push destination, schedules a notification with `channel = webpush`, closes the dashboard, and receives a web push. The browser does not show the same notification twice when a provider retry occurs.

**Why this priority**: Web push is the second approved external integration. It reaches users without email but requires a browser permission, a service worker, and token management, so it follows email.

**Independent Test**: With a deployment configured for FCM, a test browser grants permission, registers, schedules a push, closes the page, and receives exactly one browser notification. The API shows `delivered` after FCM accepts the message.

**Acceptance Scenarios**:

1. **Given** a browser that grants notification permission, **When** the user opts in to web push, **Then** the push destination is stored as active and the registration token is never returned to any client.
2. **Given** an active push destination and a deployment with FCM active, **When** the user schedules `channel = webpush`, **Then** the notification is accepted and a durable workflow is started.
3. **Given** a push notification whose scheduled time arrives while no dashboard tab is open, **When** FCM accepts the message, **Then** the notification becomes `delivered` and the service worker displays it once.
4. **Given** a duplicated delivery attempt for the same notification, **When** the service worker receives it again, **Then** it does not display a second browser notification for the same notification identifier.
5. **Given** FCM reports the token as unregistered or invalid, **When** the workflow handles the result, **Then** the notification becomes `failed` with a stable reason, the destination is marked invalid, and later schedules are rejected until the user registers again.
6. **Given** a token refresh, **When** the browser registers the new token, **Then** it replaces the previous destination without creating a second active subscription.
7. **Given** a deployment where FCM is not the active external provider, **When** the user requests `channel = webpush`, **Then** the request is rejected before any row or workflow is created.
8. **Given** a provider transient failure, **When** the workflow retries, **Then** the message is retried with backoff and the final outcome is one terminal state.

---

### User Story 3 - Trust that a notification is sent once and its outcome is precise (Priority: P1)

A user and an operator can tell exactly what happened to an external notification: it was accepted by the configured provider, it failed permanently, or it was cancelled. A notification is never sent through two channels, is never retried forever, and never claims `undelivered` when no WebSocket was involved.

**Why this priority**: External delivery moves the product into a trust-sensitive domain. A duplicate email or a silent failure is worse than a clear failure.

**Independent Test**: Run a matrix of success, permanent failure, rate limit, timeout, duplicate activity, cancel-before-send, cancel-after-acceptance, and provider-switch cases. Every notification ends in exactly one terminal state; no case produces two user-visible messages; the provider that supports idempotency receives at most one send.

**Acceptance Scenarios**:

1. **Given** a scheduled external notification, **When** the workflow runs, **Then** only the provider for its channel is called; the WebSocket path is not used and no fallback provider is called.
2. **Given** a repeated workflow activity or a provider retry after an ambiguous response, **When** the second call is made, **Then** the send is tied to the same notification and attempt identity, the idempotent provider receives the same key, and the database records only one terminal outcome.
3. **Given** a notification delivered by email or web push, **When** it is read, **Then** its status is `delivered` and it is never reported as `undelivered`.
4. **Given** a notification that exhausted retries, **When** it is read, **Then** its status is `failed` with a stable error code and an attempt count.
5. **Given** a cancel at the same time as an external send, **When** the database row is locked, **Then** exactly one outcome wins: `cancelled` before provider acceptance or `delivered` after acceptance.
6. **Given** a provider is deactivated while external notifications are pending, **When** their workflows reach delivery, **Then** they become `failed` with a clear `provider_not_active` reason and are not sent through another provider.

---

### User Story 4 - Activate, drain, and roll back a provider by configuration (Priority: P2)

An operator can deploy both integrations with no external provider active, then enable exactly one provider through environment configuration and a controlled rollout, without rebuilding the image. The operator can disable it again and see pending external notifications reach a clear terminal state.

**Why this priority**: The feature must be safe to introduce and reverse in a live deployment. A provider switch that requires emergency code changes is an operational risk.

**Independent Test**: Deploy with `provider = none`, enable Resend in staging, verify an email, switch to `none`, verify new email requests are rejected and pending external notifications fail with `provider_not_active`, then restore `none` and confirm WebSocket behaviour is unchanged.

**Acceptance Scenarios**:

1. **Given** the application starts with no external provider configured, **When** it becomes ready, **Then** only `websocket` notifications are accepted and both provider implementations are present but dormant.
2. **Given** a valid provider configuration and secret, **When** the worker and API are rolled out, **Then** the provider becomes active without a new image build.
3. **Given** both providers requested, an unknown provider value, or a missing required variable, **When** the application starts, **Then** startup fails with every invalid variable named and no listener is opened.
4. **Given** the provider is disabled, **When** a user requests an external channel, **Then** the request is rejected with a stable reason and no workflow is created.
5. **Given** a rollback to `provider = none`, **When** pending external workflows run, **Then** they terminate as `failed` with `provider_not_active`; existing WebSocket notifications and schedules are unaffected.
6. **Given** a provider activation, **When** the rollout completes, **Then** only one provider is active and no automatic failover exists.

---

### User Story 5 - Operate external delivery without exposing personal data (Priority: P2)

An operator can see volume, latency, outcomes, and failure reasons per channel and provider, and can investigate a failure without email addresses, push tokens, notification bodies, or provider credentials appearing in logs, metrics, traces, or alerts.

**Why this priority**: External delivery introduces regulated personal data and third-party credentials. Observability must not become the leak.

**Independent Test**: Send successful and failing notifications through fake providers, then inspect metrics, logs, traces, and dashboards. Every signal identifies channel, provider, attempt, outcome, and error code, and no signal contains an email address, token, body, or credential.

**Acceptance Scenarios**:

1. **Given** an external send, **When** metrics are scraped, **Then** counters and latency are labelled by channel, provider, outcome, and error code only.
2. **Given** any external delivery path, **When** logs are searched, **Then** they contain the notification identifier, channel, provider, attempt, and outcome, but never the body, email address, push token, or provider secret.
3. **Given** an external send, **When** a trace is inspected, **Then** it shows workflow, provider call, and persistence spans with channel/provider/outcome attributes and no payload.
4. **Given** a sustained provider failure or a spike in invalid destinations, **When** the alert evaluates, **Then** it fires with channel/provider/error-code context and no personal data.
5. **Given** a destination is invalidated, **When** the event is counted, **Then** only a reason category is recorded.

---

### Edge Cases

- The destination is revoked after scheduling but before the scheduled time.
- The identity email changes or becomes unverified after opt-in.
- The browser permission is revoked, the service worker is unregistered, or the FCM token expires.
- The provider accepts the message but the response is lost; a retry must not produce a second user-visible message.
- The provider returns `429` repeatedly, then succeeds on the last attempt.
- The provider is down for the whole retry window.
- The provider responds `401`/`403` because credentials are wrong.
- The provider rejects the sender address or the recipient as invalid.
- The user cancels while an external send is in flight.
- The operator switches the active provider while external notifications are pending.
- A user requests an external channel in an environment where that channel is inactive.
- A user has no destination, an unverified email, or a push token from another project.
- The notification body exceeds an external provider limit.
- A duplicate workflow activity, a workflow replay, or a duplicate Pub/Sub-style signal reaches the activity.
- Existing WebSocket notifications are replayed by Temporal after the workflow code changes.
- An external notification has zero attempts because it was cancelled before the first send.
- The same user opens multiple browser profiles or devices and registers more than one push token.
- The email provider later reports a bounce or complaint after acceptance (asynchronous provider feedback).
- The frontend is served from a different origin than the API; CORS, service worker scope, and VAPID configuration must still work.

## Resolved Design Decisions

The five questions in the request are resolved as follows and are normative for the plan and tasks.

| Question | Decision | Consequence |
|---|---|---|
| Is the channel chosen per notification or per user? | **Per notification.** The existing `channel` field is the authority and stays required with a default of `websocket`. Destinations and consent are per user and per channel. | A user may schedule a WebSocket notification and an email notification. Changing a destination never changes an existing notification's channel. |
| What happens when the destination becomes invalid? | The notification ends as **`failed`** with a stable reason (`destination_invalid`, `destination_revoked`, or `consent_missing`). The destination is marked invalid/revoked; later schedules are rejected until the user re-consents. There is **no fallback** to another channel or provider. | The user gets a clear, terminal outcome instead of a silent attempt through another path. |
| How is double sending between WebSocket and email/push avoided? | The channel is **exclusive** and immutable. The workflow has one branch per channel and calls exactly one transport. A database row-lock transition guarantees one terminal state. Provider retries reuse a deterministic idempotency identity, and the browser service worker deduplicates by notification id. | No notification can be delivered through two channels; provider retries cannot create a second user-visible message. |
| Which states and retries apply per provider? | All channels keep the existing statuses. External channels use `sending`, `delivered`, `failed`, and `cancelled`; `undelivered` remains WebSocket-only. Transient provider errors are retried with exponential backoff and jitter up to a configured maximum; permanent errors are not retried. | `failed` always means an external attempt was made or refused and will not be retried; `undelivered` keeps its current meaning. |
| How is a provider activated and reverted without a risky redeploy? | One environment variable selects `none`, `resend`, or `fcm`, validated at startup with the provider's required settings. Activation and rollback are configuration-only changes followed by a normal rolling restart of the same image. Pending notifications carry their channel; if that channel's provider is inactive at delivery time they fail with `provider_not_active`. | No image rebuild, no second scheduler, no automatic failover. A rollout is still required because the application reads configuration once at startup. |

## Requirements *(mandatory)*

### Functional Requirements

#### Channel contract

- **FR-001**: The system MUST accept `channel` values `websocket`, `email`, and `webpush`, reject any other value with a stable `400` error, and preserve `websocket` as the default when the field is absent or blank.
- **FR-002**: The system MUST reject an external channel when its provider is not the single active provider, before inserting a notification or starting a workflow, with the stable reason `channel_not_active`.
- **FR-003**: The system MUST keep the existing WebSocket scheduling, delivery, cancellation, retry, presence, and payload behaviour unchanged.
- **FR-004**: The channel of a notification MUST be immutable after creation and MUST be returned by every read representation.
- **FR-005**: The system MUST choose the channel per notification, not per user; destinations and consent MUST be stored per user and per channel.
- **FR-006**: The system MUST ship both Resend and FCM implementations in the same build while allowing only one to be active in a deployment.

#### Destination and consent

- **FR-007**: An email destination MUST be the verified email of the authenticated identity. The system MUST NOT accept an arbitrary email address in the scheduling request.
- **FR-008**: The system MUST require an explicit, recorded opt-in before accepting an email notification and MUST reject the request when the identity email is missing or unverified.
- **FR-009**: A web push destination MUST be registered from a browser that has granted notification permission, MUST record the opt-in, and MUST store the registration token as a protected value that is never returned to a client.
- **FR-010**: The system MUST keep at most one active web push destination per user for this release; a refreshed token replaces the previous one instead of creating a second active destination.
- **FR-011**: Delivery destination endpoints MUST be authenticated, owner-scoped, rate-limited, and MUST return only a masked destination plus channel, status, and consent timestamps.
- **FR-012**: Revoking consent MUST deactivate the destination. A pending notification for a revoked destination MUST end as `failed` with `destination_revoked`.
- **FR-013**: A destination marked invalid by a permanent provider response MUST not be used again; new schedules for that channel MUST be rejected until the user registers or consents again.
- **FR-014**: The system MUST re-check consent and destination validity immediately before each external send, not only when the notification is scheduled. Before each email send, it MUST resolve the current verified identity email from the identity provider and compare it with the stored destination; a mismatch, or a missing or unverified identity, MUST mark the destination invalid and fail the notification with `destination_invalid`; an identity lookup that cannot be completed MUST fail closed with `identity_lookup_failed`. Pending notifications for an invalidated destination MUST fail with `destination_invalid` and a new opt-in MUST be required.
- **FR-015**: The system MUST never place an email address, push token, or notification body in a URL, log line, metric label, trace attribute, error message, or client-visible destination response.

#### Provider integration

- **FR-016**: The backend MUST define one provider interface with a send operation and a result that distinguishes accepted, transient failure, permanent failure, and provider-not-active outcomes.
- **FR-017**: The Resend implementation MUST send the notification title as the subject, the body as both a plain-text part and a minimal escaped HTML part that preserves line breaks only, using a configured verified sender, and MUST send a deterministic idempotency key derived only from the notification identifier and stable across retries, so an ambiguous response cannot create a second send within the provider's idempotency window. The HTML part MUST NOT render user-authored markup, links, images, or branding.
- **FR-018**: The FCM implementation MUST send a web push message to the registered token with the title, body, and the notification identifier in the data payload, using a configured GCP project and application-default/workload identity credentials.
- **FR-019**: Both provider calls MUST have a bounded per-attempt timeout and MUST NOT block the event loop.
- **FR-020**: Transient failures (timeouts, connection errors, `429`, and `5xx`) MUST be retried with exponential backoff and jitter up to a configured maximum; permanent failures (`4xx` validation, invalid recipient, unregistered token, authentication failure) MUST NOT be retried.
- **FR-021**: A provider failure MUST NOT trigger another provider, another channel, or any automatic fallback.
- **FR-022**: Provider credentials MUST come from Secret Manager, workload identity, or the platform secret mechanism; they MUST NOT appear in source, images, Terraform state, logs, or client bundles.
- **FR-023**: The service MUST fail at startup, before opening a listener or connecting to Temporal, when the selected provider's required configuration is missing, malformed, or contradictory.

#### Workflow and state

- **FR-024**: Temporal MUST remain the only scheduler. The workflow MUST branch on the notification channel and MUST keep the existing WebSocket branch behaviour.
- **FR-025**: The external branch MUST wait for the scheduled time, mark `sending`, resolve the destination, call exactly one provider, and persist exactly one terminal outcome; it MUST NOT perform the WebSocket connection check.
- **FR-026**: The attempt count MUST increment before each external provider call, and the maximum MUST be configurable within a bounded range.
- **FR-027**: `delivered` MUST mean the configured provider accepted the message. It MUST NOT be interpreted as inbox delivery, push display, or user read.
- **FR-028**: `failed` MUST be used for permanent provider rejection, invalid destination, missing consent, inactive provider, exhausted retries, provider authentication/configuration failure, or an identity lookup that could not be completed (`identity_lookup_failed`).
- **FR-029**: `undelivered` MUST remain reserved for the WebSocket "no live connection was ever available" outcome and MUST NOT be produced by an external channel.
- **FR-030**: A conditional database transition under a row lock MUST ensure only one terminal state and MUST prevent a duplicate `delivered` write for the same notification.
- **FR-031**: Cancellation MUST win only before the provider accepts the message; after acceptance the notification is `delivered` and cancellation is rejected. This boundary MUST be tested.
- **FR-032**: Workflow changes MUST use Temporal versioning or draining so existing scheduled WebSocket executions replay safely; the new channel input MUST default to `websocket` when absent for old histories.
- **FR-033**: The existing status values `scheduled`, `sending`, `delivered`, `failed`, `undelivered`, and `cancelled` MUST remain valid; any new error code MUST be additive.
- **FR-034**: API responses MUST expose a stable, non-sensitive error code and a human-safe message; raw provider response bodies MUST NOT be returned or stored.

#### Configuration, Terraform, and IAM

- **FR-035**: The deployment MUST expose one provider selector with values `none`, `resend`, and `fcm`, plus the provider-specific non-secret settings and secret references.
- **FR-036**: Terraform MUST create the required Secret Manager containers, ExternalSecret mappings, environment variables, and service-account bindings for the selected provider, and MUST keep the provider selector in per-environment configuration.
- **FR-037**: IAM MUST be least-privilege: the worker identity may send messages and read the active provider's credential; the API identity may read and write destinations for its own users but MUST NOT read the sending credential; the frontend MUST receive no secret.
- **FR-038**: FCM authentication MUST use workload identity or application-default credentials, not a committed service-account key. Resend authentication MUST use a Secret Manager value injected into the worker.
- **FR-039**: The frontend MUST provide the minimal controls needed to use the feature: a channel selector, email consent, web push consent/registration, and a service worker. Its runtime configuration MUST expose only the public FCM project, VAPID public key, and API/WS endpoints needed to register a push destination; no provider secret may reach the browser.
- **FR-040**: Local development MUST default to no external provider and MUST NOT require cloud credentials; Compose may enable a fake provider for tests.
- **FR-041**: The OpenAPI contract MUST document the new channel values, destination endpoints, error codes, and additive response fields without breaking existing clients.

#### Observability

- **FR-042**: Metrics MUST count external attempts and outcomes by channel, provider, outcome, and error code, and MUST record provider latency by channel and provider.
- **FR-043**: Logs MUST be structured and include notification id, channel, provider, attempt, outcome, duration, and error code where applicable; they MUST NOT include body, title-derived personal data, email address, push token, or credential.
- **FR-044**: Traces MUST include a span for the external provider call and the persistence of the outcome, with channel/provider/attempt/outcome attributes and no payload.
- **FR-045**: Alerts MUST cover a sustained external failure rate, provider authentication failures, and a spike in invalid destinations, with no personal data in alert labels.
- **FR-046**: Existing Prometheus metric names, types, labels, and semantics MUST remain unchanged; new metrics MUST be additive.

#### Testing, migration, and rollback

- **FR-047**: Unit tests MUST cover both provider implementations with fakes/stubs, configuration validation, destination validation, workflow branching, retries, permanent failures, cancel races, and "no fallback".
- **FR-048**: Contract tests MUST verify the exact Resend and FCM request shape, idempotency header/body, authentication, timeout, and response mapping against local stubs.
- **FR-049**: Integration tests MUST use PostgreSQL to verify the schema, destination ownership, consent revocation, invalid-destination transitions, and the single-terminal-state row lock.
- **FR-050**: E2E tests MUST run against a staging deployment with the active provider's test mode or controlled recipient, verify `delivered` and exactly one user-visible message, and scan logs for personal data.
- **FR-051**: A Flyway migration MUST add the destination storage and the channel constraint additively. Existing rows MUST remain `websocket`; no destructive backfill is required.
- **FR-052**: Rollback MUST be possible by setting the provider to `none` and rolling back the same image; pending external notifications MUST end `failed` with `provider_not_active`, and the schema MUST remain backward-compatible.
- **FR-053**: Existing WebSocket tests, OpenAPI success payloads, status codes, and WebSocket handshake behaviour MUST continue to pass without modification.

### Key Entities

- **Notification**: The existing durable scheduled item. It gains an explicit channel domain (`websocket`, `email`, `webpush`), a stable error code, an optional provider message reference, and the existing attempt counters. The channel is immutable.
- **Delivery Destination**: A user-owned, per-channel target. It holds the channel, a protected destination value (verified email or FCM registration token), a status (`active`, `invalid`, `revoked`), consent timestamps, and a masked display value. One active destination per user and channel in this release.
- **Delivery Attempt**: The logical record of one provider call for a notification, represented by the attempt counter and the terminal outcome. It must be traceable without storing message content or personal data.
- **Provider Configuration**: Deployment-level, not user data. It selects exactly one of `none`, `resend`, or `fcm` and carries the required non-secret settings and secret references.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: With an active external provider and a valid consented destination, at least 95% of scheduled external notifications are accepted by the provider within 60 seconds of their scheduled time and show `delivered` within 5 seconds of acceptance.
- **SC-002**: In a 1,000-notification retry and failure matrix, zero notifications produce more than one user-visible message; for the provider with a documented idempotency key, zero notifications produce more than one provider send.
- **SC-003**: 100% of external failures expose a stable error code and a non-sensitive explanation; zero external notifications end as `undelivered`.
- **SC-004**: 100% of schedule requests with an inactive external channel, missing consent, unverified email, or invalid destination are rejected before any notification row or workflow is created.
- **SC-005**: A log, metric, trace, and alert audit finds zero occurrences of email addresses, push tokens, notification bodies, or provider credentials.
- **SC-006**: An operator can enable or disable an external provider in 15 minutes or less using configuration and a rolling restart, with no image build.
- **SC-007**: After a provider rollback to `none`, 100% of already-pending external notifications reach a terminal `failed` state with `provider_not_active`, and WebSocket delivery continues without regression.
- **SC-008**: All existing WebSocket acceptance tests and OpenAPI success contracts pass unchanged.
- **SC-009**: At least 90% of users who opt in to email or web push successfully receive their first notification without contacting support.
- **SC-010**: A destination invalidated by the provider is never used for a later notification; 100% of subsequent schedules are rejected until re-consent.

## Assumptions

- The identity provider returns a verified email claim for users who opt in to email; users without one cannot use the email channel until the claim exists.
- Resend has a verified sending domain and a configured sender address per environment; the feature does not build a template editor, campaign system, or marketing consent.
- FCM is enabled in the GCP project and the frontend is served over HTTPS, which the browser Push API requires.
- The existing single-region production topology from `004-gcp-production-deployment` remains; no new scheduler, queue, or active-active region is introduced.
- External provider acceptance is the delivery boundary for this release; bounce, complaint, open, click, and read tracking are out of scope.
- The dashboard is extended only with the minimum channel selector, consent controls, and push service worker needed to use the feature; it is not redesigned and `005-frontend-redesign` is not modified.
- The existing idempotency key, ownership checks, authentication, rate limiting, and fail-fast startup rules apply to the new endpoints.
- One active push destination per user is acceptable for the first release; multi-device fan-out is a later decision.
- Notification titles and bodies may contain personal data and are sent to the provider as necessary, but are never logged or used as metric labels.
- The provider selector is read once at startup, so changing it requires a rolling restart of the same image; this is the approved "no risky redeploy" path.

## Dependencies

- `001-scheduled-notifications` and `002-add-temporal-durable-delivery` for the notification model, Temporal workflow, idempotency, and cancel precedence.
- `004-gcp-production-deployment` for GKE, Cloud SQL, Secret Manager, External Secrets, workload identity, Cloud Run, and the existing observability stack.
- Resend account, verified domain, sender address, and API key.
- Firebase/GCP project with FCM enabled, a web app registration, a VAPID key pair, and a service account allowed to send FCM messages.
- The React frontend from `005-frontend-redesign` for the channel selector, consent controls, and service worker registration, without altering its closed design artifacts.

## Out of Scope

- Marketing campaigns, segmentation, audience lists, or a template editor.
- More than one external provider active in the same deployment.
- Open, click, read, bounce, complaint, or conversion analytics.
- Rewriting or replacing the existing WebSocket delivery path.
- SMS, native mobile push, WhatsApp, or any channel other than email and web push.
- A general-purpose user profile, account deletion, or a full consent-management platform.
- Multi-region active-active delivery or a second scheduler.

## Risks

- **Acceptance is not inbox or display**: Resend and FCM returning success only means the provider accepted the message. Bounces, spam placement, browser dismissal, and permission revocation can still make the user miss it. The product must not promise more than acceptance.
- **FCM has no documented idempotency key**: an ambiguous timeout can cause a duplicate provider send. The database terminal guard plus service-worker deduplication by notification id reduces the user-visible impact but cannot eliminate the provider-side duplicate. This must be monitored and documented.
- **Push support varies**: browser and OS support for web push, service worker lifetime, and VAPID configuration differ; iOS and private browsing are the highest-risk cases.
- **PII in the destination store**: verified emails and registration tokens are personal data. Database access, backups, retention, and deletion need explicit ownership; this spec only requires protection and non-exposure.
- **Provider switching mid-flight**: changing the active provider while notifications are pending turns those notifications into `provider_not_active` failures. Operators must drain or accept that outcome.
- **Workflow versioning**: adding channel-aware logic to a live workflow can break replay of existing executions if versioning is skipped.
- **Secret and IAM drift**: the existing secret module grants broad access. Least-privilege changes must be verified in staging before production, or the worker may lose access to the database while gaining provider access.
- **Deliverability feedback is asynchronous**: an address accepted today may be reported invalid later, after the notification is already `delivered`. The model records acceptance, not final deliverability.
- **Scope pressure from the frontend**: the service worker and consent UI can grow into a redesign. The feature must keep them minimal and must not reopen `005-frontend-redesign`.

## Open Questions

1. **Environment assignment**: which provider is active in staging and which in production (`resend`, `fcm`, or `none` per environment)? The feature supports one per deployment, but the concrete assignment is an operational decision.
2. **Destination retention**: how long should an invalid email or push token be retained before deletion, and what happens on account deletion?
3. **Provider SLA**: what is the accepted retry window and maximum attempt count per environment, given provider rate limits and user expectations?
