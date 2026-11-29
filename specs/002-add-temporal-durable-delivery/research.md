# Research: Durable Delivery via Temporal

## Summary

Resolves the design questions left open by the spec clarifications of 2026-11-28: delivery timing tolerance, the cancel-vs-push cutoff, idempotent schedule submission, reconnect-triggered retry, single-instance connection tracking, and the Temporal server image that initializes its schema. All NEEDS CLARIFICATION markers in the spec are closed.

## Decisions

### 1. Delivery timing tolerance: 5 seconds

**Decision**: Treat "on time" as delivery within 5 seconds of `scheduled_at` for a connected user.

**Rationale**: SC-001 requires a measurable line. Temporal timers fire close to the target, and a WebSocket write is sub-second; 5 seconds absorbs timer skew, activity scheduling, and reconnect jitter without hiding a real regression. A 1-second target would make CI flaky.

**Alternatives considered**:
- 1 second — too tight for workflow timer + activity dispatch under load; flaky tests.
- 30 seconds — tolerates a missed timer cycle and would hide scheduling defects.

### 2. Cancel cutoff: the push write is the point of no return

**Decision**: Cancellation is honored until the notification bytes are written to the user's WebSocket. The delivery activity takes a per-notification lock, re-reads status from PostgreSQL, aborts if `cancelled`, otherwise writes the push and marks the notification `delivered` while still holding the lock. The cancel endpoint takes the same lock. Once `delivered`, cancel returns 400 ("no longer cancellable").

**Rationale**: A signal can always arrive after bytes leave the server; promising otherwise is untestable. Making the lock the single serialization point yields a deterministic acceptance test: cancel before the lock wins, cancel after loses.

**Alternatives considered**:
- Cancel signal checked only at activity start — loses races with a long-running push; test would be flaky.
- Database row lock (`SELECT ... FOR UPDATE`) — works but adds a transaction across a network write; the single-instance process lock is sufficient and cheaper.
- Marking `cancelled` even after a write — leaves a record that contradicts what the user saw.

**Constraint**: the process lock is valid only under the single-instance deployment (see decision 6).

### 3. Idempotent schedule submission: optional `Idempotency-Key`

**Decision**: Accept an optional `Idempotency-Key` header on `POST /api/v1/notifications`. Store it in `notifications.idempotency_key` with a unique partial index on `(user_id, idempotency_key) WHERE idempotency_key IS NOT NULL`. A repeat with the same user and key returns the existing notification with 200 instead of creating a new one and starting a second workflow. Requests without the header always create a new notification.

**Rationale**: Workflow start is not idempotent on its own, and client retries after timeouts are the common duplicate source. A partial unique index makes the guarantee enforceable in the database rather than in application logic.

**Alternatives considered**:
- Client-generated notification UUID — pushes key generation to the client; changes the existing contract.
- Deduplicate on identical payload within a time window — heuristic, can suppress legitimate repeats.

### 4. Reconnect triggers an immediate delivery attempt

**Decision**: The workflow waits for either the backoff timer or a `reconnect` signal: `Workflow.await(backoff, () -> cancelled || reconnected)`. The WebSocket connect handler signals every non-terminal workflow for that user. On wake, if `reconnected` is set, the next attempt runs immediately and the backoff budget is not consumed beyond the attempt itself.

**Rationale**: FR-004 and SC-004 require delivery immediately on reconnect. A signal is the only durable way to notify a workflow that has no poller; `Workflow.await` keeps the workflow deterministic and does not burn a timer.

**Alternatives considered**:
- Poll connection state from an activity every second — wastes history events and adds latency.
- Only retry on the backoff schedule — fails SC-004's "immediately on reconnect".

**Note**: the connect handler must query non-terminal notifications for the user (`status IN ('scheduled','sending','failed')`) to know which workflow IDs to signal.

### 5. Connection tracking: in-memory, single instance

**Decision**: Keep the existing `WebSocketSessionManager` (userId → session map) as the only connection registry. Redis pub/sub remains unused and is out of scope for this feature.

**Rationale**: The spec limits deployment to one backend instance, so the workflow and the user's socket always live in the same process. Redis would add a hop and a second source of truth with no current benefit.

**Alternatives considered**:
- Redis pub/sub now — needed only for horizontal scaling; deferred with a documented limit.

### 6. Temporal server image: `temporalio/auto-setup`

**Decision**: Use `temporalio/auto-setup:latest` for the Temporal server with `DB=postgres12`, `DB_PORT`, `POSTGRES_USER`, `POSTGRES_PWD`, and `POSTGRES_SEEDS`. This replaces the custom `temporal` + `temporal-setup` services.

**Rationale**: The image runs the schema migration (`schema_version`, visibility and default stores) before starting the server, resolving the previous schema-initialization blocker. It is the image used by the official `temporalio/docker-compose` PostgreSQL example, verified against that repository.

**Alternatives considered**:
- `temporalio/server:latest` with a mounted `config.yaml` — previous state; required manual schema initialization and failed with `relation "schema_version" does not exist`.
- `temporalio/server-auto-setup` — not a published image name; the correct tag is `temporalio/auto-setup`.

### 7. Temporal Java SDK version: 1.37.0

**Decision**: Pin `io.temporal:temporal-sdk:1.37.0`.

**Rationale**: Already implemented in `backend/pom.xml`; supports Java 21 and the signal/`Workflow.await` APIs used above. Shading via `maven-shade-plugin` with `ServicesResourceTransformer` is required for gRPC `NameResolverProvider` discovery.

**Alternatives considered**:
- 1.23.x — the version previously recorded in this document; superseded by the implemented 1.37.0.

### 8. Temporal client and worker wiring in Vert.x

**Decision**: Instantiate `WorkflowClient` and `WorkerFactory` in `MainVerticle`; run the worker on a dedicated thread pool, never on a Vert.x event loop. Fail fast at startup if Temporal is unreachable.

**Rationale**: Temporal SDK calls block. Event-loop starvation would break both the REST API and WebSocket heartbeats. Failing fast matches the spec's "no silent non-durable mode" rule.

**Alternatives considered**:
- Worker on the Vert.x event loop — blocks the event loop during activity polling.
- Lazy client creation per request — hides an unavailable server until the first schedule request.

## Open Items

None. `tasks.md` has been regenerated for the 2026-11-28 clarifications and all tasks are complete. The implementation and end-to-end results are recorded in `quickstart.md`.
