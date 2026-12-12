# Quickstart and Validation Guide

Feature: `005-frontend-redesign`  
Audience: implementer, reviewer, release engineer  
Status: validation guide; implementation details live in `tasks.md`.

Use this guide to prove the redesign works without changing the backend, authentication, WebSocket, runtime configuration, or infrastructure.

- Specification: [spec.md](spec.md)
- Plan: [plan.md](plan.md)
- Tasks: [tasks.md](tasks.md)
- Platform decision: [adr/0001-frontend-platform.md](adr/0001-frontend-platform.md)
- Design system: [DESIGN.md](../../DESIGN.md)

## 1. Prerequisites

- Node.js 22+ and npm 10+
- Docker with Compose v2
- `curl` and `jq` for API checks
- A modern browser for manual keyboard, screen-reader, responsive, and performance checks
- No cloud credentials for local validation

Do not place secrets, tokens, emails, or notification content in commands, screenshots, logs, or this guide.

## 2. Planning-artifact check

Before implementation, confirm the feature documentation exists:

```bash
test -f specs/005-frontend-redesign/spec.md
test -f specs/005-frontend-redesign/plan.md
test -f specs/005-frontend-redesign/tasks.md
test -f specs/005-frontend-redesign/adr/0001-frontend-platform.md
test -f specs/005-frontend-redesign/checklists/requirements.md
test -f DESIGN.md
```

Expected: every command exits 0. The spec has no `[NEEDS CLARIFICATION]` markers; the platform decision is recorded as Accepted; `DESIGN.md` documents the three evaluated directions and the selected Dispatch Ledger system.

## 3. Install and baseline

```bash
cd frontend
npm ci
npm test
```

Expected baseline before new work: 7 files, 63 tests, all passing. During the feature, the suite grows with state, error, keyboard, and accessibility tests; the existing behavioral coverage must remain.

Build the production bundle:

```bash
npm run build
ls -lh dist/assets
```

Expected: Vite build succeeds. The pre-redesign baseline is about 193.73 KB gzip JavaScript and 8.23 KB gzip CSS, leaving roughly 6.27 KB of headroom under the 200 KB budget. The implementation is expected to lazy-load FirebaseUI so the dashboard entry has more room.

## 4. Quality commands

After the implementation tasks add these scripts:

```bash
cd frontend
npm run check:contrast
npm run build
npm run check:bundle
```

Expected:

| Command | Pass condition |
|---|---|
| `check:contrast` | Every text pair ≥ 4.5:1; large text, UI, and focus indicators ≥ 3:1; both themes reported. |
| `check:bundle` | Initial dashboard JavaScript ≤ 200 KB gzip; auth chunk reported separately. |
| `npm test` | All existing 63 tests plus new tests pass in one run. |

If `check:bundle` fails, do not add a dependency or change framework. Reduce first-load work or adjust the lazy boundary, then re-run.

## 5. Local stack

From the repository root:

```bash
docker compose up --build
```

Expected services: PostgreSQL, one-shot migration, backend, Temporal, Temporal UI, and frontend. Redis is not part of the stack. No cloud credentials are required.

| Check | Expected |
|---|---|
| UI | <http://localhost:3000> loads with auth disabled |
| Runtime config | `curl -fsS http://localhost:3000/config.js` returns the injected config with `no-store` semantics |
| API | <http://localhost:8080/health> and <http://localhost:8080/api/v1/health> return success |
| OpenAPI | `curl -fsS http://localhost:8080/api/v1/openapi.yaml` returns the existing contract |
| Temporal UI | <http://localhost:8082> loads |
| Auth | Disabled locally; the dashboard uses the existing `local-user` identity |

The local frontend must still load `/config.js` before the app bundle. The config validation must reject insecure endpoints on an HTTPS page and must not fall back to guessed endpoints.

## 6. Manual UX validation

Use a future local date/time for every schedule. Do not use real personal content in screenshots.

### 6.1 Schedule

1. Open the dashboard. Confirm there is one `h1` (“Registro de envíos”), a visible page intro, and a clearly primary “Programar una notificación” area.
2. Submit an empty form. Confirm inline Spanish errors, focus on the first invalid field, and no network request.
3. Enter a title longer than 200 characters. Confirm the counter and the specific limit message; confirm the draft is preserved.
4. Enter a past date/time. Confirm the future-time message and that no request is sent.
5. Schedule a valid notification. Confirm a busy “Programando…” state, duplicate submission prevention, a confirmation naming the title and local time, form clearing, and focus on the confirmation or new ledger item.
6. Force a network failure (stop the backend after filling the form). Confirm the draft is preserved, the message is actionable, and retrying reuses the same idempotency key (no duplicate notification).
7. Confirm no raw notification ID, workflow ID, or status code appears in the primary confirmation.

### 6.2 Activity, filters, and cancellation

1. Confirm the activity is a ledger of hairline-separated items, not a seven-column table. Each item leads with title and status, then scheduled/delivered time.
2. Confirm status uses text + icon + tint: Programada, Enviando, Entregada, Fallida, Cancelada.
3. Open “Detalles técnicos”. Confirm attempts, delivered time, workflow label, and identifier are inside the disclosure; missing values show “Sin entregar”, “Sin intentos”, or “No disponible”.
4. Filter by status and date. Confirm the visible count, active-filter summary, and “Limpiar filtros”.
5. Enter a start date after the end date. Confirm an inline Spanish range message and that the list is not silently emptied.
6. Filter to no matches. Confirm the filtered-empty state and “Limpiar filtros”.
7. Activate “Cancelar” on a scheduled item. Confirm the dialog names the title and scheduled time, “Conservar” has initial focus, Tab stays inside, and Escape closes without cancelling.
8. Confirm cancellation. Confirm the busy state, the row becoming Cancelada, one polite announcement, and focus returning to the item/heading.
9. Cancel an item that is about to deliver, or simulate a 400 delivered response. Confirm the row refreshes to Entregada and the message says delivery is final; no false success.
10. Confirm delivered, failed, and cancelled items do not offer cancellation.

### 6.3 States and recovery

1. Reload with a throttled network. Confirm a skeleton ledger, not an empty state, and a stable layout.
2. Use an empty account. Confirm “Aún no hay notificaciones”, the explanatory body, and the CTA that moves focus to the title field.
3. Stop the backend and retry the list. Confirm the error state, “Reintentar”, and that filters remain selected.
4. With existing rows, force a background refresh failure. Confirm the rows stay visible and the error is non-blocking.
5. Stop the backend or go offline. Confirm the warning banner and “Reintentar ahora”; the existing list remains readable.
6. Restore the connection. Confirm the banner disappears and “Las actualizaciones en vivo se reanudaron.” is announced politely.
7. Break the runtime config (invalid API/WS URL or insecure HTTPS pairing). Confirm the blocking Spanish config screen, a technical-details disclosure, and no guessed endpoint fallback.

### 6.4 Live delivery

1. Schedule a notification a few seconds in the future.
2. Keep the ledger visible. Confirm the item updates in place, highlights once without layout shift, and announces once with its title and new state.
3. Send a duplicate or malformed frame if the test harness allows it. Confirm no duplicate row and no second announcement.
4. Reconnect after an interruption. Confirm the list reconciles to the server state and the user sees one resumed confirmation.

### 6.5 Keyboard and assistive technology

1. Reload and press Tab. Confirm the first focusable element is “Saltar al contenido principal”; activating it reaches `<main>`.
2. Complete schedule, filter, inspect, and cancel using only Tab/Shift+Tab/Enter/Space/Escape.
3. Confirm a visible focus ring at every step, including inputs, buttons, details summary, dialog actions, and the connection badge.
4. Submit an invalid form. Confirm focus moves to the first invalid field and the error is announced.
5. Open the cancel dialog. Confirm the dialog has a name/description, focus stays inside, Escape closes, and focus returns.
6. With a screen reader, confirm the page title, `h1`, form errors, dialog purpose, delivery announcement, and connection status.
7. Confirm status is never conveyed by color alone.

### 6.6 Responsive, zoom, and motion

1. Check 360, 375, 414, 768, 1024, and 1440 px. Confirm no horizontal scroll in the primary flow, no clipped content, and reachable actions.
2. Check 200% zoom. Confirm content remains reachable and the layout may switch to one column without clipping.
3. Enable `prefers-reduced-motion: reduce`. Confirm non-essential transitions/highlights are removed and the flow is not delayed.
4. Check automatic dark mode. Confirm the same hierarchy and AA contrast; there is no manual theme toggle.
5. Confirm long titles, emails, IDs, and workflow names wrap without breaking the layout.

## 7. End-to-end suite

From the repository root, with the Compose stack running:

```bash
node e2e/run.mjs
```

Expected: `E2E PASS` for every existing scenario:

- happy path
- idempotent duplicate
- cancel before delivery
- cancel after delivery
- offline then reconnect
- Temporal unavailable

The redesign must not change the scenarios or the backend behavior. If a selector depends on old UI text, update only the selector, never the scenario.

## 8. Performance validation

```bash
cd frontend
npm run build
npm run check:bundle
```

Record:

| Metric | Target | Evidence |
|---|---|---|
| Initial dashboard JS | ≤ 200 KB gzip | `check:bundle` output |
| Auth chunk | reported separately | build output |
| CSS | small, no framework | build output |
| LCP on Lighthouse mobile “Slow 4G” | < 2.5 s | Lighthouse/performance panel |
| External fonts | none | network panel |
| Layout shift on live update | none | visual/manual check |

If the initial entry exceeds the budget, verify that FirebaseUI is actually lazy-loaded and that the entry does not import the auth wrapper. Do not hide the auth chunk inside the dashboard total.

## 9. Hosted parity

Use the existing staging environment. Do not create new infrastructure.

1. Open the staging URL.
2. Confirm `/config.js` is served before the app bundle and contains the expected API/WS URLs and auth mode. Do not print secrets.
3. Confirm sign-in works with the existing Identity Platform providers. The app-owned auth shell is Spanish; the third-party FirebaseUI provider labels remain English (documented limitation).
4. Confirm the dashboard loads, schedules, filters, cancels, and receives live delivery.
5. Confirm the WebSocket uses the existing `/ws/notifications?userId=` URL and `bearer` subprotocol.
6. Confirm auth-disabled local mode and hosted auth mode both preserve the same dashboard behavior.
7. Confirm no backend, OpenAPI, WebSocket server, auth configuration, or infrastructure change was deployed for this feature.

## 10. Contract guard

From the repository root:

```bash
git diff --name-only
```

Expected changed paths are limited to:

- `frontend/`
- `DESIGN.md`
- `README.md`
- `specs/005-frontend-redesign/`

The following must show no diff:

- `backend/`
- `infra/`
- `k8s/`
- `docker-compose.yml`
- `frontend/nginx.conf.template`
- `frontend/docker-entrypoint.d/40-runtime-config.sh`
- `specs/004-gcp-production-deployment/contracts/`

Also confirm:

- `frontend/src/config.js` validation behavior is unchanged.
- `frontend/src/api.js` request shapes, headers, and status handling are unchanged.
- `frontend/src/auth/AuthProvider.jsx` behavior is unchanged.
- The WebSocket URL and bearer subprotocol are unchanged.
- No OpenAPI or notification payload field was added or renamed.

**No contract update is required.** The `/config.js` runtime configuration contract is unchanged; the existing 004 configuration contract remains authoritative.

## 11. Privacy checks

```bash
cd frontend
grep -RInE "(Bearer|token|password|secret|@)" dist --exclude='*.map' || true
```

This is a heuristic, not a guarantee. Also:

- Search the bundle and source maps for real email addresses, tokens, notification titles, and notification bodies. There should be none.
- Confirm no `console.log`/`console.error` writes tokens, emails, notification content, or raw server bodies.
- Confirm no notification title/body is placed in a URL query string.
- Confirm no analytics, tracking, advertising, or experimentation script was added.

## 12. Troubleshooting

| Symptom | Check |
|---|---|
| Config error screen | `/config.js` exists, is loaded before the bundle, uses absolute API/WS URLs, HTTPS/WSS pairing, and valid auth mode. |
| Sign-in does not appear locally | Local auth is disabled by design; use `local-user`. Do not enable auth locally unless testing the hosted flow. |
| WebSocket never connects | API/WS host pairing, bearer token in hosted mode, `/ws` proxy locally, and backend health. |
| 401/403 in hosted mode | Session/token expiry or provider configuration; do not change backend auth in this feature. |
| Bundle over budget | Verify FirebaseUI is lazy-loaded and the entry does not import the auth wrapper; inspect the Vite chunk report. |
| Dark-mode contrast fails | Use tokens only; run `check:contrast`; do not hand-pick dark hex values. |
| Live update duplicates | Verify `upsertById` and the id+status announcement dedupe; inspect the socket message shape. |

## 13. Acceptance mapping

| Criterion | Evidence |
|---|---|
| ADR justifies platform and migration | `adr/0001-frontend-platform.md` |
| DESIGN.md and 2–3 directions | `DESIGN.md` sections 2–3 |
| All states covered | `states.test.jsx`, manual section 6 |
| Keyboard-only usable | `keyboard.test.jsx`, manual section 6.5 |
| WCAG AA contrast verified | `check:contrast` output + DESIGN.md ratios |
| aria-live tested | `announcements.test.jsx`, `app.test.jsx`, manual section 6.4 |
| Unit/a11y tests added, suite green | `npm test` output |
| Build within budget | `check:bundle` + LCP evidence |
| `/config.js`, auth, WS local/Cloud Run | manual sections 5 and 9 |
| No backend/infra contract change | `git diff --name-only` guard |
