# Contract: E2E Runner

## Command

```bash
node e2e/run.mjs
```

Run from the repository root. The reference stack must already be up (`docker compose up -d --build`). The runner does not invoke `mvn test` or `npm test`.

## Prerequisites

- Node 22+ (global `fetch` and `WebSocket`; the reference host has Node 26).
- Docker with the Compose plugin.
- The Compose stack running with services `postgres`, `temporal`, `backend`.
- No host `temporal` CLI or `psql` is required; both run inside their containers.

## Environment

| Variable | Default | Purpose |
|---|---|---|
| `BASE_URL` | `http://localhost:8080` | API base URL |
| `WS_URL` | derived from `BASE_URL` (`ws://...`) | WebSocket base URL |
| `COMPOSE_PROJECT_DIR` | repository root | Directory for `docker compose` commands |
| `E2E_TIMEOUT_MS` | `20000` | Per-scenario delivery timeout |

## Flags

| Flag | Behavior |
|---|---|
| *(none)* | Run all release scenarios in order |
| `--break-delivery` | Schedule a notification, stop the `backend` service immediately after `201`, wait for a delivery that cannot arrive, and exit non-zero. Restarts the backend and cleans up in `finally`. Used to prove the happy-path assertion is not vacuous. |

## Scenarios (default run)

1. **Happy path** — schedule 8–10 seconds ahead, assert `201`, workflow exists, WebSocket message received, `deliveredAt` set, delivery within 5 seconds of `scheduledAt`.
2. **Idempotent duplicate** — repeat the same request with the same `Idempotency-Key`; assert the second response is `200` with the same id, the list contains one row, and exactly one WebSocket message is observed.
3. **Cancel before delivery** — schedule 15 seconds ahead, cancel immediately; assert `204`, final status `cancelled`, and no WebSocket message after the scheduled time.
4. **Cancel after delivery** — use the delivered notification from scenario 1; assert `DELETE` returns `400` and the status remains `delivered`.
5. **Offline then reconnect** — schedule 5 seconds ahead with no client, wait past the scheduled time, connect, and assert delivery within 5 seconds of connecting and final status `delivered`.
6. **Temporal unavailable** — stop `temporal`, submit a schedule request, assert `503`, assert no row for that user, restart `temporal`, wait for the stack to be healthy, then continue.
7. **Repeatability** — every scenario uses `e2e-<runId>-*` user ids; cleanup deletes only that prefix. A second run with a new `runId` must pass without manual cleanup.
8. **Broken delivery** — separate `--break-delivery` invocation; expected exit code is non-zero with a delivery-timeout message.

## Workflow Existence Check

```bash
docker compose exec -T temporal \
  temporal workflow describe --workflow-id "notification-<id>" --namespace default \
  --address temporal:7233
```

Exit code `0` means the durable workflow exists. The command runs inside the auto-setup container, where the CLI is available. `--address temporal:7233` is required because `localhost` resolves to `::1` inside that container and the Temporal frontend does not listen there.

## Cleanup

Always runs in a `finally` block:

```bash
docker compose exec -T postgres psql -U notifications -d notifications \
  -c "DELETE FROM notifications WHERE user_id LIKE 'e2e-<runId>%'"
```

The runner restarts any service it stopped (`temporal`, `backend`) and waits for `/health` before exiting. Temporal workflow histories may remain; they are not notification data and do not affect later runs.

## Exit Codes

| Code | Meaning |
|---|---|
| `0` | Every scenario passed |
| `1` | Assertion failure, timeout, HTTP/WebSocket error, or unexpected status |
| `2` | Prerequisite failure (stack not reachable, Compose command failed) |
| `130` | Interrupted (SIGINT); cleanup still attempted |

## Output

Human-readable lines per scenario with timestamps, notification ids, HTTP statuses, and observed delivery latency. On failure, print the scenario name, the expected vs observed value, and the last 50 lines of the relevant service log (`docker compose logs --tail=50 backend|temporal`). The final line is `E2E PASS` or `E2E FAIL: <reason>`.

## Non-Goals

- Browser automation; US1 browser behavior is validated manually and by frontend unit tests.
- Load testing; k6 covers that separately.
- Parallel scenario execution; scenarios share the stack and run sequentially.
- Production environments; the runner stops and starts local Compose services.
