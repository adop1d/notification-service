# Quickstart: Durable Delivery via Temporal

## Prerequisites

- Docker and Docker Compose
- Java 21, Maven
- A WebSocket client (`websocat`, `wscat`, or a browser console)

## Setup

1. Start the stack (rebuild so the backend image matches the current code):
   ```
   docker compose up -d --build
   ```
   This launches PostgreSQL, Redis (unused by this feature), the Temporal server, and the backend.

2. Verify the backend is healthy:
   ```
   curl http://localhost:8080/health
   ```
   Port 8081 serves the OpenAPI contract; port 8080 serves the API, WebSocket, and health endpoint.

3. Open the Temporal UI at http://localhost:8082 to inspect running workflows.

## Validation Scenarios

### Scenario 1: Schedule → delivery within 5 seconds of the scheduled time (SC-001, SC-002)

1. Connect a WebSocket client: `ws://localhost:8080/ws/notifications?userId=usuario-1`
2. Schedule a notification for one minute from now:
   ```
   curl -X POST http://localhost:8080/api/v1/notifications \
     -H "Content-Type: application/json" \
     -H "Idempotency-Key: demo-1" \
     -d '{"userId":"usuario-1","title":"Test","body":"Hola","scheduledAt":"<now+1m ISO-8601>","channel":"websocket"}'
   ```
   Expect `201` with `temporalWorkflowId` set and `status: scheduled`.
3. Restart the backend before the scheduled time (`docker compose restart backend`).
4. Expect the message on the WebSocket within 5 seconds of the scheduled time, and `status: delivered` with `deliveredAt` set in PostgreSQL.

### Scenario 2: Duplicate submission → one notification (FR-008)

1. Repeat the exact Scenario 1 request with the same `Idempotency-Key`.
2. Expect `200` and the same `id`, not a second notification.
3. Repeat without the header; expect `201` and a new `id`.

### Scenario 3: Cancel before delivery → never delivered (FR-003, SC-003)

1. Schedule a notification for one minute from now.
2. Connect a WebSocket client for the user.
3. Cancel before delivery:
   ```
   curl -i -X DELETE http://localhost:8080/api/v1/notifications/{id}
   ```
   Expect `204`.
4. Wait past the scheduled time; expect no WebSocket message and `status: cancelled`.
5. Cancel the same notification again; expect `400` (no longer cancellable).

### Scenario 4: Cancel after delivery → rejected (FR-007)

1. Complete Scenario 1 so the notification is `delivered`.
2. Cancel it:
   ```
   curl -i -X DELETE http://localhost:8080/api/v1/notifications/{id}
   ```
   Expect `400` and an unchanged `delivered` status.

### Scenario 5: Offline → reconnect → immediate delivery (FR-004, SC-004)

1. Schedule a notification for one minute from now with no WebSocket client connected.
2. Let the scheduled time pass and confirm `status` is `sending` or `failed` with `attempts > 0`.
3. Connect the WebSocket client.
4. Expect the notification within 5 seconds of connecting, without waiting for the next backoff interval.

### Scenario 6: Retry exhaustion → failed (FR-005)

1. Schedule a notification with no client connected and leave it offline through all `maxAttempts` (default 5).
2. Expect `status: failed` and no further delivery attempts.

### Scenario 7: Temporal unavailable → fail fast (Edge case)

1. Stop the Temporal service (`docker compose stop temporal`).
2. Submit a schedule request.
3. Expect `503` and no notification row created.

## Observed Results (T044 / T046)

Run against the Docker Compose stack with a rebuilt backend:

| Scenario | Result |
|---|---|
| Schedule + WebSocket delivery | `201`, message received, status `delivered`, attempts `1` |
| Duplicate `Idempotency-Key` | `200` with the same `id` |
| Cancel before delivery | `204`, status `cancelled`, no message |
| Cancel after delivery | `400`, status remains `delivered` |
| Offline then reconnect | message received after reconnect, attempts `3–4` |
| Retry exhaustion | status `failed`, attempts `5`, error `max attempts exhausted` |
| Backend restart before scheduled time | status `delivered` at the scheduled time (about 0.9s late) |
| Temporal stopped | `503` in about 6.5s, no row left behind |

## Run Tests

```
cd backend && mvn test
```

## Teardown

```
docker compose down
```
