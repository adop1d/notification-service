# Delivery Event Contract

Version: 1.0.0  
Applies to: staging, production, and the local in-memory transport  
Owner: backend delivery path

## Purpose

The worker must deliver a notification through the API replica that currently holds the user's
WebSocket. The worker cannot write another replica's socket, so it publishes a small delivery
event. Every API replica receives a copy because each replica owns its own Pub/Sub subscription;
only the replica with the local socket writes the frame and marks the notification delivered.

Temporal remains the durable scheduler. Pub/Sub is transport only: it does not replace the
workflow, the task queue, or the `notifications` row. An event is never the source of truth for
notification content or status.

## Topology

| Item | Value |
|------|-------|
| Topic | `notification-delivery` (overridable with `PUBSUB_TOPIC`) |
| Subscription prefix | `ws-delivery` (overridable with `PUBSUB_SUBSCRIPTION_PREFIX`) |
| Subscription per replica | `ws-delivery-<pod-name>` |
| Publisher | worker role only |
| Subscriber | every API role replica |
| Message retention | 10 minutes |
| Ack deadline | 30 seconds |
| Subscription expiration | 1 day after the replica disappears |
| Ordering | Not required; ordering key is not used |
| Dead-letter topic | None in the first release |

Each API replica creates its subscription at startup, before reporting ready. Creating an
existing subscription is idempotent, so a restarted pod with the same name reuses it. If
subscription creation fails in `staging` or `production`, startup fails; the process must not
report ready while it cannot receive delivery events. On graceful shutdown the replica stops
pulling, drains in-flight handlers up to `SHUTDOWN_GRACE_SECONDS`, then deletes its subscription.
A crashed replica leaves a subscription that expires after one day; it never receives another
replica's events because subscriptions are independent.

The local transport is a single in-memory fan-out bus selected explicitly with
`DELIVERY_TRANSPORT=inmemory`. It implements the same publish/subscribe methods. There is no
silent fallback from `pubsub` to `inmemory`; a cloud deployment that cannot initialise Pub/Sub
fails fast.

## Message format

Pub/Sub message data is UTF-8 JSON:

```json
{
  "notificationId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "attempt": 2
}
```

| Field | Type | Required | Rules |
|-------|------|----------|-------|
| `notificationId` | UUID string | yes | Existing `notifications.id`; never a title, body, user id, email, or token |
| `attempt` | integer | yes | Delivery attempt that produced the event, `>= 1`; informational only |

Message attributes:

| Attribute | Required | Value |
|-----------|----------|-------|
| `eventType` | yes | `notification.delivery` |
| `schemaVersion` | yes | `1` |
| `traceparent` | no | W3C trace context injected by the publisher for span linkage |
| `tracestate` | no | W3C trace state when present |

The event deliberately contains no `userId`. A consumer must load the notification row to learn
the owner and current status. This keeps user identifiers out of Pub/Sub and prevents a stale
event from bypassing the database ownership check.

Unknown fields are ignored. A breaking payload change requires a new `eventType` or a new topic,
not a reinterpretation of version 1. Additive fields may ship under `schemaVersion` 1 only when
old consumers can ignore them safely.

## Producer contract

The worker publishes only while the workflow's `PushWebSocketActivity` is executing:

1. The activity checks `websocket_presence` for the notification owner. If no replica reports a
   live connection, it returns `false` without publishing; the workflow waits for reconnect or
   the next retry.
2. If presence exists, the activity publishes one event, then polls the `notifications` row with
   a bounded timeout until the status becomes `delivered`, `cancelled`, or `failed`.
3. If the row becomes `delivered`, the activity returns `true`.
4. If the row becomes `cancelled` or `failed`, the activity returns `false`; the workflow exits
   without another attempt.
5. If the poll times out, the activity returns `false`. The workflow applies its existing
   backoff/reconnect logic and may publish another event for a later attempt.

Publishing is at-least-once. The publisher does not wait for an application acknowledgement
from a particular replica; the row status is the acknowledgement that matters.

A publish failure is a transient activity failure. The workflow retries according to its
existing activity options and backoff. It must not mark the notification delivered on publish
success alone.

## Consumer contract

Every API replica pulls its own subscription. For each event:

1. Parse the envelope. Malformed events are logged without payload contents and acknowledged;
   they cannot be retried into a valid event.
2. Load the notification row by `notificationId`. A missing row is acknowledged.
3. If the row status is not `sending`, acknowledge. This covers `delivered`, `cancelled`, and
   `failed`, and makes duplicate events harmless.
4. If the local replica has no WebSocket session for the row's owner, acknowledge. Another
   replica has its own copy of the event and may hold the socket.
5. If the local replica holds the socket, open a database transaction and lock the row with
   `SELECT ... FOR UPDATE`.
6. Re-check that the status is still `sending` inside the transaction. If not, roll back and
   acknowledge.
7. Write the existing `DeliveryMessage` frame to the local socket, update the row to `delivered`
   with `delivered_at`, and commit.
8. Acknowledge only after the commit succeeds.

Transient database or socket errors are negatively acknowledged so Pub/Sub redelivers, subject
to the ack deadline. Permanent outcomes (missing row, wrong status, no local socket) are
acknowledged. A duplicate delivery after a lost acknowledgement finds `delivered` and is
acknowledged without writing a second frame.

A consumer must not trust `attempt` as an authorization or ordering signal. It exists for
diagnostics and for the worker's retry bookkeeping.

## Cancel precedence

Cancellation and delivery race on the same row:

- Cancel transaction: lock the row, require status `scheduled` or `sending`, set `cancelled`,
  commit, then signal the workflow.
- Delivery transaction: lock the row, require status `sending`, write the frame, set
  `delivered`, commit.

The first transaction to acquire the row lock wins. If cancel wins, the delivery transaction
sees `cancelled`, does not write, and acknowledges the event. If delivery wins, cancel returns
`400` and the notification is final. No in-memory lock participates in this decision; the
database row is the only cross-replica primitive.

Presence is advisory. A stale presence row may cause an event to be published when no socket
exists; the consumer acknowledges it and the worker's poll times out, which is a normal retry
path. Presence must never authorize a write.

## Presence contract

`websocket_presence` is written by the API replica that owns the socket:

- On successful WebSocket upgrade: upsert `user_id`, `instance_id`, `connected_at`, and
  `last_seen_at`.
- Every 30 seconds: update `last_seen_at` only when `instance_id` still matches.
- On close: delete only when `instance_id` still matches, so a replacement socket is not removed
  by the old connection's close handler.
- Rows older than 90 seconds are treated as disconnected and may be deleted by a maintenance
  query.

`WS_MAX_CONNECTIONS_PER_USER=1` means a new connection replaces the old one. The replacement
upserts presence with the new instance id and closes the previous local session where possible.
A replica that does not hold the user's socket must not write a delivery frame.

## IAM and network

| Principal | Required permissions |
|-----------|----------------------|
| Worker Kubernetes service account | `pubsub.topics.publish` on `notification-delivery` |
| API Kubernetes service account | `pubsub.subscriptions.create`, `get`, `delete`, `consume`, and `pubsub.topic.attachSubscription` on the topic/project |
| Migration/ops identities | No Pub/Sub delivery permissions |

Use Workload Identity; no service-account keys. The topic and subscriptions are private. No
public endpoint, push subscription, or unauthenticated HTTP bridge is created. NetworkPolicies
allow the API and worker to reach Pub/Sub through Google APIs; they do not open ingress.

## Observability

Required spans:

- `pubsub.publish notification.delivery` in the worker activity, with `messaging.system=google_pubsub`,
  `messaging.destination.name=notification-delivery`, `notification.id`, and `delivery.attempt`.
- `pubsub.consume notification.delivery` in each API replica, linked to the publish span through
  the message's `traceparent`; same non-sensitive attributes.
- `websocket.delivery` around the row lock, frame write, and commit, with `notification.id` and
  the outcome (`delivered`, `cancelled`, `not_local`, `duplicate`).

The publish and consume spans must not include the message body, title, token, email, or raw user
id. Trace linkage is described further in `contracts/telemetry.md`.

Recommended alerts:

- Oldest unacknowledged message age above 60 seconds for any `ws-delivery-*` subscription.
- Publish failures above 0 for 5 minutes.
- Consumer handler errors above 0 for 5 minutes.
- Subscription count mismatch with ready API replicas for 10 minutes.

## Failure behaviour

| Failure | Behaviour |
|---------|-----------|
| Pub/Sub unavailable in the worker | Activity fails and retries; notification remains `sending`/scheduled; no row is marked delivered |
| Pub/Sub unavailable in an API replica | Replica fails readiness or stops consuming; worker poll times out and retries; other replicas continue |
| Event arrives after delivery | Row is `delivered`; event is acknowledged, no second frame |
| Event arrives after cancel | Row is `cancelled`; event is acknowledged, no frame |
| Socket closes during write | Transaction rolls back or write fails; event is nacked or worker retries; no delivered status without a completed write |
| Database unavailable during consume | Event is nacked; Pub/Sub redelivers until ack deadline/retention |
| Duplicate events | Conditional row update makes at most one delivery frame |

## Local transport

`DELIVERY_TRANSPORT=inmemory` provides the same `publish` and `subscribe` contract in one
process. It is selected explicitly only when `APP_ENV=local`. Tests cover duplicate events,
cancel-before-delivery, cancel-after-delivery, missing row, and no-local-socket acknowledgement.
The local transport must not be used as a fallback when Pub/Sub initialisation fails.
