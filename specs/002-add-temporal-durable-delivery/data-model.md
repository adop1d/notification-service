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
| created_at | TIMESTAMP | not null, default now() | Record creation timestamp |
| delivered_at | TIMESTAMP | nullable | Actual delivery timestamp |
| error_message | TEXT | nullable | Error message on failure |
| temporal_workflow_id | VARCHAR(255) | nullable | Links to Temporal workflow execution |

## Indexes

- (user_id, status) — supports list-by-user queries with status filter
- (scheduled_at, status) — supports delivery scheduler queries

## State Transitions

- scheduled → sending (delivery attempt begins)
- sending → delivered (WebSocket push confirmed)
- sending → failed (delivery error, retry or exhaustion)
- sending → cancelled (user cancelled before delivery)
- failed → sending (retry with backoff, if attempts remain)
- cancelled → terminal (no further transitions)

## Validation Rules

- scheduled_at must be in the future (rejected if past)
- title must be 1-200 characters
- body must not be empty
- user_id must not be empty
- channel must be 'websocket' (MVP)
- max_attempts must be >= 1
