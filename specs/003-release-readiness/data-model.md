# Data Model: Release Readiness — Usable UI, Automated E2E, and Operational Evidence

This feature adds no database tables or columns. The persisted `Notification` entity from [002/data-model.md](../002-add-temporal-durable-delivery/data-model.md) is unchanged. The models below describe the new UI view state, E2E fixtures, evidence records, and operational series.

## Existing Entity: Notification (consumed, unchanged)

| Field | Type | Notes |
|---|---|---|
| `id` | UUID string | Returned by schedule and used for detail/cancel |
| `userId` | string | Free-text identifier; no authentication |
| `title` | string | 1–200 characters |
| `body` | string | Non-empty |
| `scheduledAt` | ISO-8601 string | UTC instant |
| `status` | enum | `scheduled`, `sending`, `delivered`, `failed`, `cancelled` |
| `channel` | string | `websocket` only |
| `attempts` / `maxAttempts` | integer | Delivery attempt counters |
| `createdAt` | ISO-8601 string | Creation time |
| `deliveredAt` | ISO-8601 string or null | Set only after a successful push |
| `errorMessage` | string or null | Failure/cancel reason |
| `temporalWorkflowId` | string or null | Durable workflow identity |

**State transitions** (unchanged): `scheduled → sending`, `scheduled/sending → cancelled`, `sending → delivered`, `sending → failed`. `delivered`, `failed`, and `cancelled` are terminal for cancellation.

## UI View Model

### NotificationView

The API response is used as-is; the UI adds no persisted fields.

| Field | Type | Display rule |
|---|---|---|
| `id` | string | Shown in the schedule success result and used as the list key |
| `title`, `body` | string | Rendered as text |
| `status` | enum | Badge with a stable label; drives cancel visibility |
| `attempts`, `maxAttempts` | integer | Shown as `attempts/maxAttempts` |
| `scheduledAt` | ISO string | Rendered in local time |
| `deliveredAt` | ISO string or null | Rendered in local time; `—` when null |
| `temporalWorkflowId` | string or null | Shown after schedule; `—` when null |
| `errorMessage` | string or null | Shown for failed/cancelled rows |

### ScheduleFormState

| Field | Type | Validation |
|---|---|---|
| `title` | string | Required, trimmed, 1–200 characters |
| `body` | string | Required, non-blank |
| `scheduledAtLocal` | string (`datetime-local`) | Required; parsed in the browser timezone; must be strictly after now |
| `channel` | string | Fixed to `websocket` |
| `submitting` | boolean | Disables submit while a request is in flight |
| `error` | string or null | Inline validation or backend error |
| `result` | NotificationView or null | Successful schedule result (id, status, workflow id) |
| `idempotencyKey` | string (ref) | Generated on first submit; reused on retry; cleared on success or edit |

**Derived values**: `scheduledAtIso = new Date(scheduledAtLocal).toISOString()`; `isFuture = new Date(scheduledAtLocal).getTime() > Date.now()`.

### NotificationFilters

| Field | Type | Values |
|---|---|---|
| `status` | string | `all`, `scheduled`, `sending`, `delivered`, `failed`, `cancelled` |
| `from` | string (`datetime-local`) or empty | Inclusive lower bound on `scheduledAt` |
| `to` | string (`datetime-local`) or empty | Inclusive upper bound on `scheduledAt` |

**Rules**:
- An invalid status cannot be selected (fixed `<select>` options).
- `from > to` shows a validation message and does not filter.
- Filters apply client-side; clearing all restores the full list.
- Empty list, empty filtered result, and request failure are three distinct render states.

### ConnectionState

| Value | Meaning | UI |
|---|---|---|
| `idle` | No userId selected | No badge / prompt |
| `connecting` | Socket opening | "Connecting…" |
| `connected` | Socket open | "Connected" |
| `reconnecting` | Socket closed; retry scheduled | "Reconnecting…" |
| `disconnected` | Explicitly stopped or userId cleared | "Disconnected" |

**Transition rule**: every `connected` entry triggers a list reload. A userId change closes the old socket before opening the new one and clears the rendered list.

### RequestState (list/schedule/cancel)

| Field | Type | Notes |
|---|---|---|
| `loading` | boolean | List only; shows a loading indicator |
| `error` | string or null | Backend `error` field or network message; always paired with a retry action |
| `notice` | string or null | Non-error feedback (e.g. "Notification cancelled") |

## E2E Models

### TestRun

| Field | Type | Description |
|---|---|---|
| `runId` | string | `<timestamp>-<random>`; embedded in every user id |
| `userPrefix` | string | `e2e-<runId>` |
| `baseUrl` | string | `http://localhost:8080` by default |
| `startedAt` | ISO string | Evidence timestamp |
| `results` | ScenarioResult[] | Ordered scenario outcomes |
| `exitCode` | integer | `0` only when every scenario passes |

### ScenarioResult

| Field | Type | Description |
|---|---|---|
| `name` | string | e.g. `happy-path`, `idempotent-duplicate` |
| `status` | `passed` / `failed` | Final outcome |
| `startedAt`, `finishedAt` | ISO string | Duration evidence |
| `observations` | object | Status codes, notification ids, message timestamps |
| `failure` | string or null | Assertion/timeout message |

### Fixture / Cleanup Scope

- User ids: `e2e-<runId>-<scenario>`.
- Notification rows are created only through the API.
- Cleanup: `DELETE FROM notifications WHERE user_id LIKE 'e2e-<runId>%'` in a `finally` block.
- A second run uses a new `runId`; no row, workflow id, or port assumption is shared with the first run.
- Temporal histories may remain after row deletion; they are not notification data and do not affect later runs.

## Evidence Records

### OperationalEvidence

| Field | Type | Description |
|---|---|---|
| `command` | string | Exact command run |
| `date` | ISO date/time | When it ran |
| `environment` | string | Host, Compose project, image tags |
| `observed` | object | Metric values, HTTP results, dashboard panel states |
| `limitations` | string[] | e.g. no Kubernetes cluster, tracing not initialized |

Stored as Markdown under `specs/003-release-readiness/evidence/`:
- `e2e.md` — commands, pass/fail, deliberate-break exit code, repeat run.
- `observability.md` — `/metrics` samples, Grafana panel results, k6 summary and thresholds.
- `constitution.md` — `HEAD` diff, placeholder search, review notes.
- `kubernetes.md` — apply/dry-run command, accepted resources, unverified items.

### Metric Series (contract summary)

| Series | Type | Labels | Source |
|---|---|---|---|
| `notifications_total` | counter | `status` | schedule (201), sending, delivered, failed, cancelled |
| `notification_delivery_latency_seconds` | histogram | none | successful push (`now - scheduledAt`) |
| `websocket_connections_active` | gauge | none | `WebSocketSessionManager.size()` |
| `event_loop_lag_seconds` | gauge | none | existing registry, retained |

Full exposition rules are in [contracts/metrics.md](contracts/metrics.md).

## Deployment Inventory

| Resource | Kind | Key configuration |
|---|---|---|
| `postgres` | Deployment, PVC, Service | `postgres:16`, init SQL ConfigMap, `pg_isready` probes |
| `temporal` | Deployment, Service | `temporalio/auto-setup`, `DB=postgres12`, `POSTGRES_SEEDS=postgres`, TCP 7233 probe |
| `temporal-ui` | Deployment, Service | `temporalio/ui`, `TEMPORAL_ADDRESS=temporal:7233`, HTTP 8082 probe |
| `backend` | Deployment, Service | image `notifications/backend:1.0.0`, `envFrom` ConfigMap/Secret, `/health` probes, port 8080 |
| `frontend` | Deployment, Service | nginx image, port 80, HTTP `/` probe |
| `notifications-ingress` | Ingress | `/api`, `/ws`, `/health` → backend; `/` → frontend |

The ConfigMap holds non-secret settings (`TEMPORAL_ADDRESS`, `POSTGRES_URL`, `REDIS_URL`, `HTTP_PORT`); the Secret holds `POSTGRES_USER` and `POSTGRES_PASSWORD`. Redis is not deployed because no code path uses it.

## Validation Rules (UI)

- `userId` must be non-blank before applying; applying trims whitespace.
- Schedule requires non-blank title/body and a future time; a time equal to now is rejected.
- The schedule request is not sent when client validation fails.
- `Idempotency-Key` is generated per attempt and never truncated.
- Cancel is offered only for `scheduled` and `sending`.
- A `204` cancel updates the row to `cancelled`; a `400` shows the backend message and reloads the row.
- Network failure never produces an empty list or a success state; it shows an error with retry.
- List filters cannot produce an invalid status value.
