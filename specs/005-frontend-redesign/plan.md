# Implementation Plan: Frontend Redesign and Modernization

**Branch**: `005-frontend-redesign` | **Date**: 2026-12-08 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/005-frontend-redesign/spec.md`

## Summary

Redesign the private notification dashboard in place with the existing React 19 + Vite 6 SPA. The visual direction is **Dispatch Ledger**: a warm paper-and-ink workspace with a deep green accent, editorial system-serif headings, system-sans UI text, and mono timestamps. Desktop becomes a two-column workspace — a compact scheduling slip on the left and a chronological activity ledger on the right — with a single column below 1024 px. Status is expressed as text, icon, and tint rather than color alone; technical metadata moves behind a disclosure; every loading, empty, filtered-empty, error, offline, reconnecting, and live-delivery state gets a designed treatment.

The change is presentation and interaction only. `/config.js` and its HTTPS validation, Identity Platform/FirebaseUI sign-in, REST payloads, bearer WebSocket subprotocol, nginx, Cloud Run, and the backend remain untouched. No new runtime dependency is introduced. The existing 63 tests remain green, with new tests for states, errors, keyboard use, and accessibility.

A separate ADR records the platform decision: keep React/Vite rather than migrate the dashboard to Astro. The dashboard has no public content or SEO need; an Astro island migration would add a second rendering model around shared auth, WebSocket, and runtime config without reducing the private dashboard's operational risk. Astro remains an option only for a future public landing or documentation surface, never for this dashboard.

## Technical Context

**Language/Version**: JavaScript ES2022, React 19.1, Vite 6.4.6, Node.js 22 in the container build.

**Primary Dependencies**: React 19.1, ReactDOM 19.1, Firebase 10.14.1, FirebaseUI 6.1.0, nginx-unprivileged 1.27. No new runtime dependency. Test-only addition: `axe-core` for automated accessibility scans.

**Storage**: None. Notification data stays on the server. The browser holds only the existing in-memory schedule draft, filter state, and session state; no localStorage, sessionStorage, cookies, or IndexedDB is added.

**Testing**: Vitest 2.1.9, jsdom 31, React Testing Library, `@testing-library/user-event`, `jest-dom`, and the existing dependency-free Node E2E runner. New tests use `axe-core` directly (not `vitest-axe`); `color-contrast` is disabled in jsdom because jsdom cannot compute rendered colors, and contrast is checked separately against the token pairs.

**Target Platform**: Evergreen desktop and mobile browsers, 360–1440 px, served by nginx on Cloud Run; local Docker Compose with auth disabled. No native app, no server-side rendering, no new hosting surface.

**Project Type**: Single-page web application, frontend-only feature inside the existing `frontend/` workspace.

**Performance Goals**: Initial dashboard JavaScript at or below 200 KB gzip; LCP under 2.5 s on a simulated 4G connection; no layout shift from live updates; no external blocking font or stylesheet. Current baseline is 193.73 KB gzip JavaScript and 8.23 KB gzip CSS, leaving 6.27 KB of headroom under the 200 KB budget; splitting FirebaseUI out of the dashboard entry is the intended way to keep new component code inside it.

**Constraints**: Preserve the `/config.js` runtime contract and its HTTPS validation; preserve sign-in behavior, `local-user` auth-disabled mode, REST request shapes, and the bearer WebSocket subprotocol; keep all 63 existing tests behaviorally covered; keep the existing E2E scenarios passing; do not modify backend, OpenAPI, WebSocket server, authentication configuration, database, Terraform, Kubernetes, Cloud Run, nginx, or Docker configuration; never place secrets, tokens, email addresses, notification titles, or notification bodies in the bundle, source maps, browser console, or request URLs.

**Scale/Scope**: One private dashboard, five prioritized user stories, 45 functional requirements, 15 success criteria. The implementation is an incremental component and token refactor of `frontend/src`, not a parallel application.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle / gate | Assessment |
|---|---|
| I. Durable Orchestration | **N/A / PASS**. No scheduler, workflow, activity, task queue, or Temporal code is touched. The dashboard continues to display server state and does not become a scheduling authority. |
| II. Test-First (TDD) | **PASS**. Each implementation phase has explicit failing tests and a recorded `TEST APPROVAL GATE` before implementation, following the 004 pattern. `npm test` remains mandatory per slice, and the constitution's `mvn test` gate still runs at the final evidence step even though no backend file changes. |
| III. Fail-Fast on Infrastructure Unavailability | **N/A / PASS**. No backend behavior changes. The existing runtime-config failure screen remains fail-fast and is translated, not relaxed; no guessed endpoint fallback is introduced. |
| IV. Idempotent Scheduling | **PASS**. The form keeps the existing `Idempotency-Key` lifecycle: one key per draft, reused across retries, cleared on edit and success. Payload and API client remain unchanged. |
| V. Cancel-Precedence | **PASS**. Cancellation remains a server decision. The UI adds confirmation and maps a rejected cancellation to the existing refresh path; it never assumes success or overrides the server's delivered state. |
| Technology Stack & Deployment | **PASS**. React 19, Vite 6, Firebase/FirebaseUI, nginx, and Cloud Run remain. No runtime, framework, or infrastructure migration. |
| Development Workflow & Quality Gates | **PASS**. OpenAPI, REST/WS contracts, structured logs, metrics, and tracing are untouched. Frontend tests, accessibility checks, bundle budget, contrast checks, and the existing E2E runner become the feature's quality gates. |
| Governance | **PASS**. No constitution amendment is required. The feature preserves the existing contracts and adds no conflicting principle. |

**Post-design re-check**: **PASS**. The design is frontend-only and reversible. It does not change durable orchestration, idempotency, cancel precedence, fail-fast behavior, API/WS contracts, auth, or infrastructure. The only intentional behavioral changes are presentation, confirmation, state recovery, and accessibility.

## Project Structure

### Documentation (this feature)

```text
specs/005-frontend-redesign/
├── spec.md
├── plan.md
├── tasks.md
├── quickstart.md
├── checklists/
│   └── requirements.md
└── adr/
    └── 0001-frontend-platform.md
```

`DESIGN.md` lives at the repository root because it is the durable design-system reference for the product, not a one-off feature note.

### Source Code (repository root)

```text
frontend/
├── index.html                              # lang="es", Spanish title/description
├── package.json                            # existing scripts + check:bundle, check:contrast
├── scripts/
│   ├── check-bundle-budget.mjs             # parse dist/index.html, gzip, enforce 200 KB
│   └── check-contrast.mjs                  # parse token pairs, compute WCAG ratios
├── src/
│   ├── main.jsx                            # Spanish config-error shell
│   ├── App.jsx                             # orchestrator: data, filters, cancel, announcements
│   ├── styles.css                          # base, layout, components, states
│   ├── styles/
│   │   └── tokens.css                      # light/dark tokens, type, space, radius, motion
│   ├── copy.js                             # Spanish copy, status labels, announcement text
│   ├── format.js                           # local date/time, placeholders, filter summary
│   ├── errors.js                           # user-facing error mapping
│   ├── useAnnouncements.js                 # deduped polite/assertive live-region queue
│   ├── useNotificationSocket.js            # status object, online/offline, manual retry
│   ├── api.js                              # unchanged request contract
│   ├── filters.js                          # unchanged filter logic; Spanish range message
│   ├── config.js                           # unchanged validation contract
│   ├── components/
│   │   ├── AppHeader.jsx
│   │   ├── ConnectionBadge.jsx
│   │   ├── ScheduleForm.jsx
│   │   ├── FilterBar.jsx
│   │   ├── NotificationList.jsx
│   │   ├── NotificationItem.jsx
│   │   ├── ConfirmDialog.jsx
│   │   ├── SkeletonList.jsx
│   │   ├── EmptyState.jsx
│   │   ├── ErrorState.jsx
│   │   ├── InlineNotice.jsx
│   │   ├── OfflineBanner.jsx
│   │   ├── ConfigErrorScreen.jsx
│   │   └── icons.jsx
│   └── auth/
│       ├── AuthProvider.jsx                # behavior unchanged
│       ├── SignInGate.jsx                  # Spanish app-owned shell; lazy FirebaseUI
│       ├── firebaseui.js                   # dynamic-import boundary for FirebaseUI + CSS
│       └── firebaseui-theme.css            # token-based restyle of the widget container
└── tests/
    ├── setup.js                            # dialog shim/cleanup as needed
    ├── app.test.jsx                        # schedule, refresh, live delivery, cancel outcomes
    ├── states.test.jsx                     # loading, empty, filtered-empty, error, offline
    ├── keyboard.test.jsx                   # skip link, tab order, dialog, focus return
    ├── a11y.test.jsx                       # axe-core scans on every state
    ├── confirm-dialog.test.jsx             # name, focus, Tab containment, Escape, return
    ├── presentation.test.js                # copy, format, errors, placeholders
    ├── announcements.test.js               # dedupe and queue
    ├── filters.test.js                     # existing + Spanish range message
    ├── config.test.js                      # existing validation coverage
    ├── api.test.js                         # existing request contract
    ├── socket.test.js                      # extended hook contract
    ├── schedule-form.test.jsx              # validation, busy, idempotency, copy
    ├── notification-list.test.jsx          # ledger semantics, details, cancel states
    └── auth.test.jsx                       # Spanish shell, lazy FirebaseUI, behavior
```

**Structure Decision**: Keep the existing single-frontend structure. No backend or infrastructure directory is touched. The redesign adds presentation modules under `frontend/src/components`, design tokens under `frontend/src/styles`, and validation scripts under `frontend/scripts`.

## Design System and Visual Direction

The full system, audit, alternatives, component anatomy, and QA rules are in [DESIGN.md](../../DESIGN.md). The implementation contract is summarized here.

### Selected direction

**Dispatch Ledger** — a calm operational logbook. The interface feels like a well-kept dispatch desk: warm paper, dark ink, one deep green accent, fine rules, and precise timestamps. It is not a generic SaaS card grid, not a dark developer console, and not a soft productivity template.

- Desktop ≥1024 px: two columns. Left: scheduling slip (about 360–380 px). Right: activity ledger. The ledger is the dominant surface.
- Below 1024 px: one column, form first, activity second.
- Activity rows are hairline-separated ledger entries, not identical floating cards.
- Technical metadata lives in a native `<details>` disclosure labeled “Detalles técnicos”.
- Light-first; automatic dark “night shift” tokens via `prefers-color-scheme`. No theme toggle.
- References: Swiss timetable and ledger typography, operational logbooks, railway departure boards. No decorative imagery, no stock photos, no emoji.

### Token contract

Tokens are defined in `frontend/src/styles/tokens.css` and consumed by name. No component may introduce an ad-hoc color, font family, spacing, radius, shadow, or duration.

**Color roles** (light / dark):

| Token | Light | Dark | Use |
|---|---|---|---|
| `--color-paper` | `#F6F3EC` | `#161512` | page background |
| `--color-surface` | `#FFFDF8` | `#1E1C18` | panels, ledger surface |
| `--color-surface-raised` | `#FFFFFF` | `#26231E` | dialog, raised control |
| `--color-ink` | `#1E1C18` | `#F2EEE5` | primary text |
| `--color-ink-muted` | `#625D53` | `#B8B1A3` | secondary text |
| `--color-ink-subtle` | `#7A7468` | `#948C7D` | tertiary metadata |
| `--color-line` | `#D9D2C3` | `#3A362F` | hairline borders |
| `--color-line-strong` | `#B8AE9C` | `#5A5348` | emphasis borders |
| `--color-accent` | `#1F5C4A` | `#8FD3B8` | primary action, focus |
| `--color-accent-hover` | `#174A3B` | `#A8E3CB` | hover |
| `--color-accent-soft` | `#E3EFE9` | `#243B32` | selected/soft accent |
| `--color-danger` | `#A32A2A` | `#F0A3A3` | destructive text/actions |
| `--color-danger-soft` | `#F7E4E1` | `#3E2424` | destructive tint |
| `--color-warning` | `#7A5200` | `#E8C56B` | warning text |
| `--color-warning-soft` | `#FBF0D5` | `#3A3020` | warning tint |
| `--color-info` | `#1E4E79` | `#9CC4E8` | informational text |
| `--color-info-soft` | `#E4EEF7` | `#243241` | informational tint |
| `--color-success` | `#1F5C4A` | `#8FD3B8` | success text |
| `--color-success-soft` | `#E3EFE9` | `#243B32` | success tint |
| `--color-neutral-soft` | `#ECE8DF` | `#2C2822` | neutral tint |
| `--color-focus` | `#1F5C4A` | `#8FD3B8` | focus ring |

Measured contrast ratios against the relevant surfaces are recorded in DESIGN.md; all text pairs meet WCAG AA and all focus rings meet 3:1.

**Typography**:

- `--font-display`: `ui-serif, Georgia, "Times New Roman", serif` — wordmark, page title, section titles. Roman only; no italic headings.
- `--font-ui`: `system-ui, -apple-system, "Segoe UI", sans-serif` — body, labels, buttons.
- `--font-mono`: `ui-monospace, SFMono-Regular, Menlo, Consolas, monospace` — timestamps, counts, technical identifiers.
- Scale: 0.75, 0.875, 1, 1.125, 1.375, 1.75, 2.25 rem, with a 1.15–1.55 line-height range. Page title 2.25 rem desktop / 1.75 rem mobile.
- No external font request, no icon font, no decorative emoji.

**Space, radius, border, shadow, motion**:

- 4 pt scale: 4, 8, 12, 16, 20, 24, 32, 40, 48, 64 px (`--space-1` … `--space-16`).
- Radii: 2 px (`--radius-xs`, status stamps), 4 px (`--radius-sm`, inputs/buttons), 8 px (`--radius-md`, dialog).
- Borders: 1 px hairline. No thick card borders.
- Shadow: only the dialog, `--shadow-dialog`; no card shadows.
- Motion: 120 ms fast, 160 ms base, 200 ms slow, ease-out. Row highlight fades over 600 ms. All non-essential motion is removed under `prefers-reduced-motion: reduce`.
- Icons: inline SVG, 16/20/24 px, 1.5 px stroke, currentColor, accessible names only where the icon is the sole control label.

### Component responsibilities

| Component | Responsibility |
|---|---|
| `AppHeader` | Product wordmark, page title, account/sign-out, connection badge, skip link target context. |
| `ConnectionBadge` | Connecting/connected/reconnecting/disconnected with text, icon, last-update detail, retry action. |
| `ScheduleForm` | Title/body/local time, character count, inline validation, busy state, idempotent retry, Spanish confirmation. |
| `FilterBar` | Status, from/to dates, active-filter summary, clear-all, inline range error. |
| `NotificationList` | Semantic list, chronological order, loading/empty/error/filtered-empty states, live item updates. |
| `NotificationItem` | Ledger row: title, status stamp, scheduled/delivered times, details disclosure, cancel action, busy/error state. |
| `ConfirmDialog` | Native `<dialog>` confirmation, safe initial focus, Escape, focus return. |
| `SkeletonList` | Stable loading geometry matching the final ledger. |
| `EmptyState` / `ErrorState` / `InlineNotice` | Designed recovery surfaces; never plain text dead ends. |
| `OfflineBanner` | Reconnecting/offline banner with manual retry; keeps existing content readable. |
| `ConfigErrorScreen` | Blocking Spanish configuration failure with operator detail disclosure. |
| `useAnnouncements` | Deduped polite/assertive live-region queue. |
| `useNotificationSocket` | Connection status object, online/offline awareness, manual retry, last-connected metadata. |
| `SignInGate` | App-owned Spanish shell and loading state; lazy FirebaseUI chunk; unchanged auth behavior. |

## Component and State Architecture

### App orchestration

`App.jsx` remains the single orchestrator. It owns:

- `notifications`, `hasLoaded`, `refreshing`, `listError`, `filters`, `rowStates`, `notice`, and the announcement queue.
- The initial load, manual retry, socket-open reconciliation, filter application, schedule upsert, and cancellation flow.
- The distinction between first load (skeleton), background reconciliation (keep content, show subtle progress), and refresh failure (keep content, show a non-blocking error). A failed refresh must not blank the list.
- The cancellation confirmation target and busy state. The dialog lives at the App level so focus return and announcements are centralized.
- The `aria-live` regions: one polite region for deliveries and successful cancellations, one assertive region for actionable errors.

The data path stays the same: `listNotifications(userId)` -> `notifications`; `scheduleNotification(payload, key)` -> upsert; `useNotificationSocket(userId, onMessage, onOpen)` -> upsert by id and reconcile on open; `cancelNotification(id)` -> 204 update or 400 refresh.

### State model

| State | Trigger | Surface | Recovery / announcement |
|---|---|---|---|
| Initial loading | first list request | skeleton ledger, stable layout | no empty message; no live announcement |
| Ready | data loaded | ledger + filters | none |
| Empty | loaded, no notifications | empty state with “Programar una notificación” | focus moves to form on CTA |
| Filtered empty | filters active, no matches | filtered-empty state with “Limpiar filtros” | no error styling |
| List error | list request fails | error state with retry; filters preserved | assertive error; retry keeps filters |
| Background refresh | socket open / manual retry | subtle progress; existing rows stay | no blanking, no duplicate announcement |
| Schedule validation error | invalid draft | inline field messages | focus first invalid field |
| Schedule request error | API/network failure | inline notice, draft preserved | assertive; retry reuses idempotency key |
| Schedule success | 2xx | confirmation with title/time; form cleared | focus confirmation or new item; polite |
| Cancel confirmation | user activates cancel | modal dialog | safe action focused; Escape returns focus |
| Cancel success | 204 | row becomes cancelled | polite announcement; focus to item heading |
| Cancel rejected (delivered) | 400 | row refreshes to delivered; explanatory notice | assertive; no false success |
| Offline | `navigator.onLine === false` or socket down | banner; existing content readable | automatic retry + manual retry |
| Reconnecting | socket retry | badge/banner state | polite once when resumed |
| Live delivery | socket message | row highlight + upsert | one polite announcement per id+status |
| Duplicate/malformed frame | socket message | no visual change | no announcement |
| Runtime config error | `loadConfig` throws | blocking config screen | Spanish explanation; no endpoint fallback |
| Auth loading | Firebase auth resolving | app-owned loading shell | no dashboard flash |

### Socket hook contract

`useNotificationSocket` keeps the existing protocol but returns an object:

```js
{
  status: 'connecting' | 'connected' | 'reconnecting' | 'disconnected',
  lastConnectedAt: number | null,
  retryCount: number,
  retryNow: () => void,
}
```

It keeps the 2-second automatic retry, bearer subprotocol, token provider, malformed-frame ignore, and reload-on-open behavior. It adds `online`/`offline` listeners and transitions to `disconnected` when the browser is offline or after five consecutive failed attempts; `retryNow` resets the delay and attempts immediately. The 5 existing socket tests are updated to the new return shape; the wire contract is unchanged.

### Dialog and focus

Use a native `<dialog>` with `showModal()` and a test shim in `frontend/tests/setup.js` for jsdom. The dialog has `aria-labelledby` and `aria-describedby`, the safe action receives initial focus, Tab stays inside, Escape closes, and focus returns to the cancel trigger when it still exists. If the row's cancel action disappears after a successful cancellation, focus moves to the updated item heading or the ledger heading with `tabindex="-1"`.

### Announcements

`useAnnouncements` maintains a dedupe key of `notificationId:status` plus a FIFO queue capped at 10 pending messages so rapid socket frames do not overwrite each other. It never announces the initial list load. Cancellation success emits one polite message; delivered rejection emits one assertive message; reconnect emits one polite “Las actualizaciones en vivo se reanudaron.” Duplicate frames are ignored by `upsertById` and by the announcement dedupe key.

## Accessibility

- One `<main id="main-content">`, a skip link “Saltar al contenido principal”, one `h1`, and logical `h2`/`h3` order.
- Every interactive control is reachable in visual order with Tab/Shift+Tab; no positive `tabindex`.
- Focus ring: 2 px `--color-focus`, 2 px offset, at least 3:1 against adjacent colors. Never remove focus styling without an equivalent.
- Form errors use `aria-invalid="true"` and `aria-describedby` pointing to the inline message; submit moves focus to the first invalid field.
- The cancellation dialog has an accessible name and description, traps focus, closes on Escape, and returns focus.
- Status uses text + icon + tint. No color-only meaning. Status labels are consistent across form, filters, list, announcements, and technical details.
- `aria-live="polite"` for deliveries, cancellation success, and reconnect; `aria-live="assertive"` for errors that need immediate action. The regions are visually hidden but present before updates.
- Touch targets are at least 44 × 44 px for buttons, links, and form controls; inline text links inside prose are exempt.
- The layout survives 200% zoom and 360 px width without clipping or horizontal scrolling in the primary flow.
- `prefers-reduced-motion: reduce` removes row highlights, skeleton shimmer, and non-essential transitions; state changes remain immediate and understandable.
- Automated scans use axe-core on ready, loading, empty, filtered-empty, error, and offline states with `color-contrast` disabled in jsdom; contrast is verified separately by `scripts/check-contrast.mjs`.

## Copy and Language

All application-owned copy is Spanish, direct, and calm. Dates and times use the browser's local time zone and an explicit “tu hora local” label; the timezone name is shown when `Intl.DateTimeFormat().resolvedOptions().timeZone` is available. No backend jargon in the primary view: “workflow”, “Temporal”, “idempotency”, “payload”, and raw IDs live only inside “Detalles técnicos”, if at all.

**Status vocabulary**: Todas, Programada, Enviando, Entregada, Fallida, Cancelada. Unknown values display “Estado desconocido” and remain inspectable.

**Error formula**: what happened + what the user can do + whether the draft/filters were preserved. Examples:

- “No pudimos cargar las notificaciones. Revisa tu conexión e inténtalo de nuevo.”
- “No pudimos programar la notificación. Tu borrador sigue aquí; vuelve a intentarlo.”
- “Esta notificación ya se entregó y no se puede cancelar.”
- “La fecha de inicio debe ser anterior a la fecha de fin.”

**FirebaseUI limitation**: FirebaseUI 6.1.0 ships English provider labels and does not expose runtime localization in the npm build. This feature keeps the widget, restyles its container, and translates every app-owned sign-in string. Replacing FirebaseUI with a localized custom sign-in UI is explicitly out of scope because authentication is out of scope; it is recorded as a follow-up in DESIGN.md and the ADR.

## Testing Strategy

### Unit and component tests

- Keep every existing behavioral test; update assertions only where presentation or copy intentionally changes.
- Add `presentation.test.js` for Spanish status labels, date/time formatting, placeholders, and error mapping.
- Add `announcements.test.js` for dedupe, queue order, initial-load suppression, and polite/assertive regions.
- Add `states.test.jsx` for skeleton, empty, filtered-empty, list error, schedule error, cancel error, offline, reconnect, and config error.
- Add `keyboard.test.jsx` for skip link, tab order, form error focus, dialog trap/Escape/focus return, and keyboard-only cancel/filter flows.
- Add `confirm-dialog.test.jsx` for accessible name/description, safe initial focus, Tab containment, Escape close, and focus return.
- Add `a11y.test.jsx` with axe-core on ready, loading, empty, filtered-empty, error, and offline states; assert one main landmark, one `h1`, labeled controls, and status text.
- Extend `notification-list.test.jsx`, `schedule-form.test.jsx`, `socket.test.js`, `auth.test.jsx`, and `app.test.jsx` for the new contracts.
- Use the existing fake-timer setup for socket/announcement tests; do not add Playwright.

### Test approval gates

Each phase writes its tests first, runs them red, and records explicit user approval in `tasks.md` before implementation. No phase may skip its gate. The gates cover foundational utilities/socket, US1 scheduling, US2 list/filter/cancel, US3 states/recovery, US4 connection/live delivery, and US5 keyboard/a11y.

### Manual and scripted validation

- `npm run check:contrast` verifies the token pairs and records ratios in DESIGN.md.
- `npm run build && npm run check:bundle` enforces the 200 KB gzip initial-JS budget; the script sums entry module scripts and preloads from `dist/index.html` and prints the total.
- Lighthouse (or the browser performance panel) on the Lighthouse mobile "Slow 4G" profile (1.6 Mbps down / 750 kbps up / 150 ms RTT, 4× CPU throttle) verifies LCP < 2.5 s.
- `docker compose up --build` validates the local stack with auth disabled, `/config.js`, REST, WebSocket, and the UI.
- `node e2e/run.mjs` validates the existing scenarios: happy path, idempotent duplicate, cancel before delivery, cancel after delivery, offline reconnect, Temporal unavailable.
- Manual keyboard-only pass, screen-reader pass, 360/375/414/768/1024/1440 px pass, 200% zoom pass, and reduced-motion pass.

## Performance and Bundle Strategy

The current build is 193.73 KB gzip JS and 8.23 KB gzip CSS. The redesign adds components, tokens, and SVG icons, so the plan keeps the dashboard entry under budget by:

1. **No new runtime dependency.** Only `axe-core` is added, as a dev dependency.
2. **No external fonts or icon fonts.** System serif/sans/mono and inline SVG.
3. **Lazy-load FirebaseUI.** `SignInGate` dynamically imports `frontend/src/auth/firebaseui.js`, which imports `firebaseui` and its CSS. Authenticated dashboard users do not download the widget; unauthenticated users load it only on the sign-in screen. This is the main source of headroom.
4. **No new global CSS framework.** Extend the existing `styles.css` with tokens and component styles; keep the CSS small.
5. **No analytics, polyfills, or animation library.** Motion is CSS-only.
6. **Stable layout.** Skeleton geometry matches ledger rows; row highlights use background/outline rather than size changes; live updates do not cause layout shift.
7. **Budget check in CI/local.** `check:bundle` fails the build if the initial dashboard entry exceeds 200 KB gzip. If the auth chunk is counted on the sign-in screen, document it separately rather than silently exceeding the dashboard budget.

If the budget still fails, the fallback is to reduce first-load work (defer non-critical detail rendering, split the technical-details view) before considering any new dependency or framework change.

## Security and Privacy

- No new network origin, endpoint, or storage. `api.js` and `config.js` contracts are unchanged.
- No token, email, notification title, or notification body is written to `console`, included in a URL, or embedded in the bundle. The UI may render the signed-in user's email because it already does; it must not log it.
- Error mapping never renders raw server bodies, stack traces, or internal identifiers as the primary message. Technical details show only safe fields (status code, attempts, workflow label, notification id) inside a disclosure.
- Runtime config errors show a generic Spanish message; raw validation detail is available only in a technical disclosure and contains no secrets.
- No analytics, tracking, advertising, or experimentation script.
- Existing security headers, nginx config, CSP, and Cloud Run configuration remain untouched.

## Contracts and Migration Impact

**No contract changes.** The `/config.js` runtime configuration shape and HTTPS validation are unchanged. The REST payloads, `Idempotency-Key` header, `Authorization` bearer token, WebSocket `/ws/notifications?userId=` URL, and `bearer` subprotocol are unchanged. No OpenAPI, backend, auth provider, database, Terraform, Kubernetes, Cloud Run, nginx, or Docker change is part of this feature.

The existing frontend configuration contract in `specs/004-gcp-production-deployment/contracts/configuration.md` remains the authority. This feature adds no `contracts/` directory because there is no contract delta. The quickstart includes a guard step that fails if any file outside `frontend/`, `DESIGN.md`, `README.md`, and `specs/005-frontend-redesign/` changes.

**Migration strategy**: in-place, incremental, reversible. Tokens and primitives land first; each user story then replaces one region of the existing UI while preserving the data path. Reverting the feature commits restores the previous UI without any infrastructure rollback, because no server, config, or deployment artifact changes.

## Phased Delivery

1. **Foundation**: tokens, base layout, copy/format/errors, announcements, icons, socket status contract, app shell.
2. **US1 Scheduling**: form validation, character count, local time, busy/idempotent retry, Spanish confirmation, focus management.
3. **US2 Activity**: ledger list, status stamps, technical details, filters, cancel confirmation, delivered rejection.
4. **US3 States**: skeleton, empty, filtered-empty, list error, schedule/cancel error, offline banner, config error.
5. **US4 Live delivery**: connection badge detail, online/offline, manual retry, reconcile on reconnect, deduped announcements.
6. **US5 Accessibility**: keyboard, focus, landmarks, labels, axe scans, reduced motion, zoom.
7. **Polish**: responsive matrix, contrast/bundle/LCP evidence, full suite, E2E, contract guard, final constitution review.

## Risks and Mitigations

| Risk | Mitigation |
|---|---|
| Bundle exceeds 200 KB gzip after adding components | Lazy-load FirebaseUI, no runtime deps, no fonts, budget script in the gate. |
| FirebaseUI provider labels remain English | Documented limitation; app-owned copy is Spanish; replacement is explicitly out of scope and tracked as a follow-up. |
| Copy changes break existing tests | Update assertions intentionally; keep behavioral coverage; review each changed test in the phase gate. |
| Socket hook API change breaks callers/tests | Change all callers in one slice; update the 5 socket tests and App tests; protocol untouched. |
| Native `<dialog>` unsupported in jsdom | Add a test shim in `setup.js`; verify real browser behavior manually. |
| Dark-mode contrast regressions | Token-only colors, `check:contrast` script, axe scans, manual dark-mode pass. |
| Live updates cause layout shift or duplicate announcements | Stable skeleton/row geometry, `upsertById`, id+status announcement dedupe, no page reload. |
| Existing E2E depends on old UI text | Run E2E after each story; update only UI selectors, never scenarios or backend behavior. |
| Scope creep into auth/backend/infra | Contract guard in quickstart; explicit out-of-scope list; no changes outside frontend/docs allowed. |

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

No constitution violations. The component split is justified by the state and accessibility requirements in the spec, not by a framework or platform change. The single new dev dependency (`axe-core`) is test-only and does not affect the runtime bundle.
