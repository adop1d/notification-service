# Quickstart: Scheduled Notifications

## Prerequisites

- Docker and Docker Compose installed
- Java 21+ installed (for local backend run without Docker)
- Temporal server accessible (via Docker Compose)

## Setup

1. Clone the repository and navigate to the project root.
2. Start the local stack:

   ```bash
   docker compose up -d
   ```

   This launches PostgreSQL, Redis, Temporal server, and the Vert.x backend.

3. Verify the backend is healthy:

   ```bash
   curl http://localhost:8080/api/v1/notifications/stats?userId=test-user
   ```

## Validation Scenarios

### Scenario 1: Schedule and receive a notification in real time

1. Open a WebSocket connection to `ws://localhost:8080/ws/notifications?userId=test-user`.
2. Schedule a notification for 2 minutes ahead:

   ```bash
   curl -X POST http://localhost:8080/api/v1/notifications \
     -H 'Content-Type: application/json' \
     -d '{"userId":"test-user","title":"Test","body":"Hello","scheduledAt":"<ISO 8601 time 2 minutes from now>","channel":"websocket"}'
   ```
3. At the scheduled time, verify the WebSocket receives:
   ```json
   {"type":"notification","id":"<uuid>","title":"Test","body":"Hello","deliveredAt":"<ISO 8601>"}
   ```

### Scenario 2: Cancel a scheduled notification

1. Schedule a notification for 10 minutes ahead.
2. Cancel it before delivery:

   ```bash
   curl -X DELETE http://localhost:8080/api/v1/notifications/<id>
   ```
3. Verify the notification is never delivered (status = cancelled).

### Scenario 3: List notifications with filters

1. Schedule multiple notifications for a user.
2. Query:

   ```bash
   curl "http://localhost:8080/api/v1/notifications?userId=test-user&status=scheduled"
   ```
3. Verify only scheduled notifications are returned.

## Teardown

```bash
docker compose down
```
