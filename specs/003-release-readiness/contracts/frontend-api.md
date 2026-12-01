# Contract: Frontend → Backend Surface

The UI consumes the existing API and OpenAPI contract without modification. The authoritative schema is [002/contracts/openapi.yaml](../../002-add-temporal-durable-delivery/contracts/openapi.yaml), served at `http://localhost:8081/api/v1/openapi.yaml`. This document fixes the behavior the UI relies on.

## Base URL

Relative paths (`/api/v1/...`, `/ws/notifications`). The Vite dev server proxies to `http://localhost:8080`; nginx proxies to `backend:8080` in Compose and Kubernetes. No CORS configuration is required because the UI and API share an origin.

## POST `/api/v1/notifications`

**Request**

```json
{
  "userId": "alice",
  "title": "Standup",
  "body": "In 10 minutes",
  "scheduledAt": "2026-11-30T10:15:00.000Z",
  "channel": "websocket"
}
```

**Headers**

| Header | Required | Rule |
|---|---|---|
| `Content-Type` | yes | `application/json` |
| `Idempotency-Key` | no | 1–255 characters; the UI sends a UUID. The key is reused only for retries of the same attempt. |

**Success**: `201 Created` with the notification object:

```json
{
  "id": "uuid",
  "userId": "alice",
  "title": "Standup",
  "body": "In 10 minutes",
  "scheduledAt": "2026-11-30T10:15:00Z",
  "status": "scheduled",
  "channel": "websocket",
  "attempts": 0,
  "maxAttempts": 5,
  "createdAt": "2026-11-30T10:05:00Z",
  "deliveredAt": null,
  "errorMessage": null,
  "temporalWorkflowId": "notification-<id>"
}
```

**Idempotent repeat**: `200 OK` with the original notification object. The UI renders the returned `id` and does not append a duplicate list entry.

**Errors** (all JSON `{ "error": "<message>" }`):

| Status | Cause | UI behavior |
|---|---|---|
| `400` | Missing/blank `userId`, title, or body; title > 200 chars; invalid or non-future `scheduledAt`; invalid channel; invalid Idempotency-Key | Show the message inline; do not show a success state or fabricate an id |
| `500` | Persistence failure | Show the message with retry |
| `503` | Temporal unavailable; the row is rolled back | Show the message; the UI must not imply the notification was scheduled |

**Client-side preconditions**: title/body non-blank, `scheduledAt` strictly in the future. A failed precondition prevents the request entirely.

## GET `/api/v1/notifications?userId=<id>`

**Success**: `200 OK` with an array of notification objects (possibly empty).

**Errors**: `400` when `userId` is missing/blank; `500` on query failure.

**UI usage**: fetch the user's full list and apply status/date-range filters client-side. The UI does not send `status`, `from`, or `to` because the backend treats status and date range as mutually exclusive.

**Empty vs error**: an empty array renders an explicit empty state; a failed request renders an error with retry, never an empty list.

## GET `/api/v1/notifications/{id}`

Used to refresh a single row after a rejected cancel or a reconnect. `200` with the object, `404` when absent, `500` on query failure.

## DELETE `/api/v1/notifications/{id}`

**Success**: `204 No Content`; the row becomes `cancelled`.

**Errors**:

| Status | Cause | UI behavior |
|---|---|---|
| `400` | Status is `delivered`, `failed`, or `cancelled` | Explain that it can no longer be cancelled and refresh the row |
| `404` | Unknown id | Show not found and reload the list |
| `500` | Query/cancel failure | Show the message with retry |

**UI rule**: the cancel action is rendered only for `scheduled` and `sending`.

## WebSocket `/ws/notifications?userId=<id>`

**Connection**: standard WebSocket upgrade. The server only pushes; client frames are ignored.

**Delivery message** (JSON text):

```json
{
  "id": "uuid",
  "userId": "alice",
  "title": "Standup",
  "body": "In 10 minutes",
  "scheduledAt": "2026-11-30T10:15:00Z",
  "deliveredAt": "2026-11-30T10:15:00.900Z"
}
```

**UI behavior**:
- Render the message live and upsert it into the list by `id`.
- Show connection state (`connecting`, `connected`, `reconnecting`).
- On reconnect, reload `GET /api/v1/notifications?userId=...` to reconcile missed deliveries.
- On `userId` change, close the old socket before opening the new one and clear the old list.

## Non-Goals

- No authentication headers or cookies.
- No CORS support.
- No pagination.
- No additional channels.
- No changes to the OpenAPI document or response shapes.
