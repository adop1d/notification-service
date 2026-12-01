# Contract: Metrics Exposition

**Endpoint**: `GET /metrics` on the backend API port (default `8080`).

**Response**: `200 OK`, `Content-Type: text/plain; version=0.0.4; charset=utf-8`, Prometheus text exposition format. No authentication (local reference stack). No caching headers are required.

**Scope**: In-process values for the single backend instance. Values reset when the process restarts. The endpoint must remain scrapeable while the API and WebSocket server are running.

## Series

### `notifications_total`

- **Type**: counter
- **Labels**: `status` = `scheduled` | `sending` | `delivered` | `failed` | `cancelled`
- **Increment points**:
  - `scheduled` — once per `201` response from `POST /api/v1/notifications`. A repeated idempotent request returning `200` does not increment.
  - `sending` — when a delivery attempt begins (`PersistDeliveryActivity.markSending`).
  - `delivered` — after the WebSocket write succeeds and the row is persisted as `delivered`.
  - `failed` — when attempts are exhausted (`PersistDeliveryActivity`).
  - `cancelled` — when the workflow persists `cancelled`. The cancel HTTP endpoint does not increment separately, so one cancellation is counted once.
- **Semantics**: event counts, not current-state gauges. A notification that is scheduled and later delivered contributes to both `scheduled` and `delivered`.

### `notification_delivery_latency_seconds`

- **Type**: histogram
- **Labels**: none
- **Unit**: seconds
- **Observation**: `deliveredAt - scheduledAt` at the successful push, recorded in milliseconds and rendered as seconds. Negative values are clamped to zero.
- **Buckets** (cumulative, seconds): `0.1`, `0.25`, `0.5`, `1`, `2`, `5`, `10`, `30`
- **Required series**:
  - `notification_delivery_latency_seconds_bucket{le="<bound>"}`
  - `notification_delivery_latency_seconds_bucket{le="+Inf"}`
  - `notification_delivery_latency_seconds_count`
  - `notification_delivery_latency_seconds_sum`
- **Dashboard**: `histogram_quantile(0.95, rate(notification_delivery_latency_seconds_bucket[5m]))` must be computable. The registry previously emitted a summary; the histogram is the corrected exposition.

### `websocket_connections_active`

- **Type**: gauge
- **Labels**: none
- **Value**: current number of registered WebSocket sessions (`WebSocketSessionManager.size()`).
- **Update points**: after a session registers and after a session unregisters/closes. Replacing an existing session for the same `userId` does not change the count.

### `event_loop_lag_seconds`

- **Type**: gauge
- **Labels**: none
- **Value**: average recorded event-loop lag in seconds; `0` when no samples exist. Retained from the existing registry; not required by this feature's acceptance scenarios.

## Example

```text
# HELP notifications_total Total notifications by status
# TYPE notifications_total counter
notifications_total{status="scheduled"} 4
notifications_total{status="delivered"} 3

# HELP websocket_connections_active Active WebSocket connections
# TYPE websocket_connections_active gauge
websocket_connections_active 1

# HELP notification_delivery_latency_seconds Delivery latency histogram seconds
# TYPE notification_delivery_latency_seconds histogram
notification_delivery_latency_seconds_bucket{le="0.1"} 0
notification_delivery_latency_seconds_bucket{le="0.25"} 1
notification_delivery_latency_seconds_bucket{le="0.5"} 2
notification_delivery_latency_seconds_bucket{le="1"} 3
notification_delivery_latency_seconds_bucket{le="2"} 3
notification_delivery_latency_seconds_bucket{le="5"} 3
notification_delivery_latency_seconds_bucket{le="10"} 3
notification_delivery_latency_seconds_bucket{le="30"} 3
notification_delivery_latency_seconds_bucket{le="+Inf"} 3
notification_delivery_latency_seconds_count 3
notification_delivery_latency_seconds_sum 1.7
```

## Acceptance Checks

- With real schedule/deliver/cancel traffic, `notifications_total` contains at least `scheduled`, `delivered`, and `cancelled` series with non-zero values.
- After at least one delivery, `notification_delivery_latency_seconds_count > 0` and the `+Inf` bucket equals the count.
- Connecting a WebSocket client increases `websocket_connections_active` by one; disconnecting decreases it.
- The Grafana p95 panel renders a value after a scrape interval, not "No data".
