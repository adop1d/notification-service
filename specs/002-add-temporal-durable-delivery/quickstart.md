# Quickstart: Durable Delivery via Temporal

## Prerequisites

- Docker and Docker Compose
- Java 21, Maven
- Backend running on port 8080

## Setup

1. Start the stack:
   ```
   docker compose up -d
   ```
   This launches PostgreSQL, Redis, Temporal server, and the backend.

2. Verify Temporal server is healthy:
   ```
   curl http://localhost:8082/health
   ```

## Validation Scenarios

### Scenario 1: Schedule → durable workflow → delivery at scheduled time

1. Schedule a notification for a near-future time:
   ```
   curl -X POST http://localhost:8080/api/v1/notifications \
     -H "Content-Type: application/json" \
     -d '{"userId":"usuario-1","title":"Test","body":"Hola","scheduledAt":"2026-12-01T10:00:00Z","channel":"websocket"}'
   ```
   Expect `201` with `temporal_workflow_id` present.

2. Connect a WebSocket client: `/ws/notifications?userId=usuario-1`

3. At `scheduledAt`, verify the notification arrives on the WebSocket.

4. Verify in PostgreSQL: status = `delivered`, `delivered_at` set.

### Scenario 2: Cancel before delivery → never delivered

1. Schedule a notification for a future time.
2. Connect a WebSocket client for the user.
3. Cancel before delivery:
   ```
   curl -X DELETE http://localhost:8080/api/v1/notifications/{id}
   ```
   Expect `204`.

4. Verify the notification is never delivered (status = `cancelled` in PostgreSQL).

### Scenario 3: Offline → retry with backoff → failed after max attempts

1. Schedule a notification while the user is offline.
2. Verify delivery is retried with backoff up to `max_attempts`.
3. After exhaustion, verify status = `failed` and no further attempts.

## Run Tests

```
cd backend && mvn test
```

## Teardown

```
docker compose down
```
