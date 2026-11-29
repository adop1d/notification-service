# Data Model: Durable Delivery via Temporal

## Entity: Notification

| Field | Type | Constraints | Description |
|---|---|---|---|
| id | UUID | PK, not null | Unique notification identifier |
| user_id | VARCHAR(255) | not null, indexed | Recipient user identifier |
| title | VARCHAR(200) | not null | Notification title |
| body | TEXT | not null | Notification body content |
| scheduled_at | TIMESTAMPTZ | not null, indexed | Scheduled delivery time |
| status | VARCHAR(20) | not null, default 'scheduled' | Lifecycle state: scheduled, sending, delivered, failed, cancelled |
| channel | VARCHAR(50) | not null, default 'websocket' | Delivery channel |
| attempts | INT | not null, default 0 | Current delivery attempt count |
| max_attempts | INT | not null, default 5 | Maximum delivery attempts before failure |
| idempotency_key | VARCHAR(255) | nullable | Optional client-supplied key that makes schedule submission idempotent |
| created_at | TIMESTAMP | not null, default now() | Record creation timestamp |
| delivered_at | TIMESTAMP | nullable | Actual delivery timestamp; set only when the push write succeeds |
| error_message | TEXT | nullable | Error message on failure |
| temporal_workflow_id | VARCHAR(255) | nullable | Links to Temporal workflow execution |

## Indexes

- `(user_id, status)` — supports list-by-user queries with status filter
- `(scheduled_at, status)` — supports delivery scheduler queries
- `UNIQUE (user_id, idempotency_key) WHERE idempotency_key IS NOT NULL` — enforces one notification per user per idempotency key

## State Transitions

- `scheduled → sending` (a delivery attempt begins)
- `scheduled → cancelled` (cancel accepted before any attempt)
- `sending → delivered` (WebSocket write succeeded; final, no cancel possible afterwards)
- `sending → cancelled` (cancel accepted before the push write; the attempt aborts)
- `sending → failed` (only after `max_attempts` is exhausted; terminal for cancellation)
- `failed → sending` (only via an explicit retry path; the automatic workflow does not retry after exhaustion)
- `delivered`, `failed`, and `cancelled` are terminal for cancellation; `failed` is not cancellable per FR-007

## Concurrency Rules

- **Cancel vs push**: the delivery activity and the cancel handler serialize on a per-notification lock. Inside the lock the activity re-reads `status`; `cancelled` aborts before the socket write, otherwise the write and the `delivered` update both happen under the lock.
- **Duplicate schedule**: the unique partial index on `(user_id, idempotency_key)` decides the winner; the loser returns the existing row.
- **Single instance**: the process-level lock is sufficient because the spec supports one backend instance. A database lock or distributed lock is required before horizontal scaling.

## Validation Rules

- `scheduled_at` must be in the future (rejected if past)
- `title` must be 1–200 characters
- `body` must not be empty
- `user_id` must not be empty
- `channel` must be `websocket` (MVP)
- `max_attempts` must be >= 1
- `idempotency_key` must be 1–255 characters when present
