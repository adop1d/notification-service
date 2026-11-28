# Research: Durable Delivery via Temporal

## Summary

Resolved technical decisions required before Phase 1 design: Temporal server image selection, Temporal Java SDK version, and Temporal client/worker wiring pattern in Vert.x. All NEEDS CLARIFICATION markers from the spec were already resolved during `/speckit.specify`; this document captures the remaining implementation-time technical choices.

## Decisions

### 1. Temporal server image: `temporalio/server-auto-setup:latest`

**Decision**: Use `temporalio/server-auto-setup` for the docker-compose Temporal service.

**Rationale**: `temporalio/server:1.23.0` requires Cassandra and is explicitly ruled out. `temporalio/server-auto-setup` bundles Temporal server with PostgreSQL as the persistence store and auto-configures the schema on startup, matching the project's existing PostgreSQL 16 dependency. It is the simplest single-container option for local dev that does not require a separate Cassandra cluster or manual docker.yaml configuration.

**Alternatives considered**:
- `temporalio/server` with docker.yaml — requires separate Cassandra; rejected per constraint.
- Official Temporal docker-compose (multi-service: temporal, postgresql, temporal-ui, etc.) — more operational overhead than needed for MVP; the backend already runs PostgreSQL, but `server-auto-setup` keeps local dev simpler.

### 2. Temporal Java SDK version

**Decision**: Temporal Java SDK `1.23.x` (latest stable compatible with Java 21).

**Rationale**: Java 21 compatibility is required. The Temporal Java SDK 1.x line supports Java 17+ and integrates cleanly with Vert.x via the async client API. Version pinned to avoid breaking changes between minor releases.

### 3. Temporal client + worker wiring in Vert.x

**Decision**: Instantiate `WorkflowClient` and `WorkerFactory` in `MainVerticle`, deploy the worker on a dedicated worker event loop (not the Vert.x event loop) to avoid blocking event-loop threads with Temporal blocking calls. The Temporal client is injected into `NotificationVerticle` so the schedule endpoint can start workflow executions. If Temporal is unavailable at startup, the verticle fails fast with a clear error — no silent best-effort mode.

**Rationale**: Temporal SDK calls are blocking; running them on the Vert.x event loop would cause event-loop starvation. A dedicated worker thread pool preserves Vert.x non-blocking guarantees while enabling durable orchestration.

## Open Items

None — all research questions resolved.
