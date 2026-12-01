# US1 / US2 evidence — browser flow and end-to-end runner

Date: 2026-11-30 (local, America/New_York)

## US1 — browser flow (SC-001)

Stack: `docker compose up -d --build`, UI at `http://localhost:3000`.

Steps performed in a real browser (Playwright automation, headless Chromium) against
the composed stack:

1. Opened `http://localhost:3000/`.
2. Set User ID to `browser-1796088622953` and clicked **Apply**.
3. Waited for the connection badge to read **Connected**.
4. Scheduled a notification 9 seconds ahead through the form.
5. Measured from clicking **Schedule** until the row showed `delivered`.

Observed row:

```text
delivered | Browser flow 2026-12-01T01:30:22.953Z | 0/5 | 30/11/2026, 9:30:34 p.m. |
30/11/2026, 9:30:34 p.m. | notification-718ad66a-4628-48ea-9c8f-bf4d3a5883b1
```

Elapsed from submit to delivered: **9,255 ms** — well under the 2-minute SC-001 budget.
The scheduled and delivered timestamps match, and the workflow id is the expected
`notification-<uuid>`.

Screenshot: [us1-browser.png](us1-browser.png)

## US2 — E2E runner (T032)

Commands run from the repository root:

```sh
node e2e/run.mjs
node e2e/run.mjs
node e2e/run.mjs --break-delivery
```

Run 1 (`runId=1796089041814-add126aa`, 2026-12-01T01:37:59Z):

```text
PASS happy-path (…)
PASS idempotent-duplicate (…)
PASS cancel-before-delivery (16539ms)
PASS cancel-after-delivery (30ms)
PASS offline-then-reconnect (6322ms)
PASS temporal-unavailable (12276ms)

E2E PASS
scenarios: happy-path=passed, idempotent-duplicate=passed, cancel-before-delivery=passed, cancel-after-delivery=passed, offline-then-reconnect=passed, temporal-unavailable=passed
```

Run 2 (`runId=1796089100991-a9f84e34`, 2026-12-01T01:39:16Z):

```text
E2E PASS
scenarios: happy-path=passed, idempotent-duplicate=passed, cancel-before-delivery=passed, cancel-after-delivery=passed, offline-then-reconnect=passed, temporal-unavailable=passed
```

Deliberate break (`--break-delivery`):

```text
broken-delivery observed as expected: WebSocket delivery timed out after 12000ms
cleanup: restarting backend
cleanup: deleted rows for e2e-1796089159184-fa568067%
E2E FAIL: delivery did not arrive after backend stop (expected for --break-delivery)
```

Exit code: **1** (expected). The backend was restarted by the runner and `/health`
returned 200 again.

Cleanup verification for the current runs:

```sh
docker compose exec -T postgres psql -U notifications -d notifications \
  -tAc "select count(*) from notifications where user_id like 'e2e-<runId>%';"
```

Result: `0` for both run prefixes. (A pre-existing manual `e2e-user` row from
2026-11-29 was removed during final hygiene; see the polish evidence.)

Notes:

- The cancel-before-delivery scenario now also asserts the row is still `cancelled`
  after the scheduled time has passed, which caught a silently dropped cancel signal
  (fixed by signalling through `newUntypedWorkflowStub(workflowId)`).
- The `temporal` CLI calls inside the runner pass `--address temporal:7233`; inside
  the container `localhost` resolves to `::1`, where the frontend does not listen.

## T052 — release gate

All three gates were run from the repository root on the final code revision:

```sh
cd backend && mvn -q test
cd frontend && npm test
node e2e/run.mjs
```

Results:

| Gate | Command | Result |
|------|---------|--------|
| Backend unit/activity tests | `mvn test` | 24 tests, 0 failures, 0 errors, 0 skipped |
| Frontend unit/component tests | `npm test` | 5 files, 41 tests passed |
| End-to-end runner | `node e2e/run.mjs` | `E2E PASS`, runId `1796090197959-0437ce9e` |

Final E2E run (2026-12-01T01:56:37Z):

```text
PASS happy-path (10038ms)
PASS idempotent-duplicate (11243ms)
PASS cancel-before-delivery (16537ms)
PASS cancel-after-delivery (26ms)
PASS offline-then-reconnect (6372ms)
PASS temporal-unavailable (11496ms)
cleanup: deleted rows for e2e-1796090197959-0437ce9e%

E2E PASS
```

Environment note: the k6 load test left roughly 8,000 running Temporal workflows
whose activities kept the worker saturated, so the first gate attempt timed out on
the first WebSocket delivery even though the database rows had been removed. The
workflows were terminated, then the stack was reset with
`docker compose -f docker-compose.yml -f docker-compose.observability.yml down -v`
and brought back up with a build. The gate above ran on that clean stack. This is
an artefact of the load test sharing the same Temporal namespace, not a product
failure; the post-load state is recorded in `observability.md`.
