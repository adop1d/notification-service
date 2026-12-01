# US4 evidence — constitution ratification

Date: 2026-11-30

## Commands and results

```sh
git show HEAD:.specify/memory/constitution.md | diff - .specify/memory/constitution.md
# exit 0, no output

grep -nE '\[[A-Z_]+\]|TODO|TBD|scratch' .specify/memory/constitution.md
# exit 1, no matches

git status --short .specify/memory/constitution.md
# no output (clean)
```

Reviewed commit before amendment: `b32248f65175b846b58ac1b3d665083c7723dfde`
("Reconcile spec/plan with verified baseline; retire duplicate FRs").

## Principle review against the code

- **I. Durable Orchestration** — `NotificationVerticle.startWorkflow` starts the Temporal
  workflow before returning `201`; a start failure deletes the row and returns `503`
  (verified by the E2E `temporal-unavailable` scenario: 503 and no row).
- **II. Test-First** — `backend` has 21 passing tests (activities, workflow branches,
  metrics registry); the frontend has 41 passing tests. Red states were observed for
  the metrics, filters, API, socket, form, and list tests before implementation.
- **III. Fail-Fast on Infrastructure Unavailability** — Temporal down → 503 with no
  durable row; PostgreSQL failure surfaces as a 500 from the insert path, with no row.
- **IV. Idempotent Scheduling** — E2E `idempotent-duplicate`: same key returns `200`
  with the same id, one row, one WebSocket message.
- **V. Cancel-Precedence** — cancel and delivered persistence share the per-notification
  lock; E2E covers cancel before delivery (`204`, remains `cancelled`, no message past
  the scheduled time) and cancel after delivery (`400`, remains `delivered`).
- **Stack & deployment** — Java 21, Vert.x 4.5.11, Temporal 1.37.0, PostgreSQL 16,
  Redis 7 present but unused; Compose runs one backend instance; k8s manifests are
  added in US5.
- **Observability** — structured JSON logs and Prometheus metrics are real. The
  constitution claimed OpenTelemetry tracing, but
  `backend/src/main/java/com/notifications/observability/Telemetry.java` is never
  initialized (no callers of `Telemetry.init()` / `tracer()`). This disagreement was
  recorded as an amendment rather than implemented.

## Amendment

Version bumped `1.0.0` → `1.0.1`. The observability sentence now states that the
OpenTelemetry helper is present but not initialized, so tracing is not part of the
current contract. Affected module: `Telemetry.java`; no runtime behavior change.
Rollback: revert the clause and the version bump.

Commit: `167dd794cbff83efc76ea7363c8e951f921dff9a` — "Amend constitution to 1.0.1:
tracing helper is not initialized".

Re-verification after the commit: `HEAD` diff empty, placeholder grep empty, working
tree clean.
