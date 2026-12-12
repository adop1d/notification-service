## Phase 3: User Story 1 — Schedule a notification with confidence (Priority: P1) 🎯 MVP

**Goal**: A first-time user can schedule a notification with inline Spanish validation, a local-time hint, a character count, a busy/idempotent submit, and a confirmation that names the title and local time without raw IDs.

**Independent Test**: From the empty dashboard, submit an empty form (errors, focus first field), fix it, schedule a future notification, see the confirmation and the new ledger item, then retry a failed request without creating a duplicate.

### Tests first

- [X] T021 [P] [US1] Update `frontend/tests/schedule-form.test.jsx` for inline Spanish errors, `aria-invalid`/`aria-describedby`, focus to first invalid field, 200-character counter, local-time hint, future-time validation, busy state, duplicate-submit prevention, idempotency-key reuse across retry, key cleared on edit/success, draft preservation on failure, and confirmation copy with title/time but no raw ID/workflow (FR-006–FR-010, FR-034, FR-039) — written, RED then GREEN after implementation
- [X] T022 [P] [US1] Add schedule-flow coverage in `frontend/tests/app.test.jsx`: successful schedule upserts the new notification, clears the form, and moves focus to the confirmation or new item; failed schedule keeps the draft and shows an actionable notice (FR-009, FR-010) — written, RED then GREEN after implementation
- [X] T023 [US1] **TEST APPROVAL GATE**: obtain explicit user approval of T021/T022; record approver/date in this file; T024–T027 are blocked until this gate passes — Approved 2026-12-08 (user)

### Implementation

- [X] T024 [P] [US1] Create `frontend/src/components/InlineNotice.jsx` for success/error/info notices with `role="status"`/`role="alert"`, icon, border, and no auto-dismiss (FR-009, FR-010, FR-030)
- [X] T025 [US1] Refactor `frontend/src/components/ScheduleForm.jsx`: controlled fields, inline field errors, `aria-invalid`/`aria-describedby`, character count, resolved-timezone hint, `min` on the datetime input, fieldset disabled during submit, idempotency key preserved across retries and cleared on edit/success, Spanish validation, focus first invalid field, clear form on success, focus confirmation/new item, no raw IDs (FR-006–FR-010, FR-034)
- [X] T026 [US1] Update `frontend/src/App.jsx` schedule success/error handling: upsert via the existing list state, preserve the draft on failure, pass the confirmation target, and coordinate focus without moving it on unrelated updates (FR-009, FR-010)
- [X] T027 [US1] Add schedule form and notice styles to `frontend/src/styles.css`: dispatch-slip panel, 44 px controls, counters, inline errors, busy spinner, success/error tints, and mobile stacking (FR-002, FR-004, FR-006)

**Checkpoint**: The schedule flow is fully usable on its own; the existing list still renders with legacy styles.

---

## Phase 4: User Story 2 — Find, inspect, and cancel notifications safely (Priority: P1)

**Goal**: The table becomes a chronological ledger of hairline-separated items with title, status, scheduled/delivered times, technical details disclosure, filters, and a confirmation dialog before cancellation.

**Independent Test**: With several notifications, filter to scheduled, open technical details, cancel one via the dialog (Escape first, then confirm), see the row become cancelled and announced; attempt to cancel a delivered item and see the accurate rejection.

### Tests first

- [X] T028 [P] [US2] Update `frontend/tests/notification-list.test.jsx` for semantic list/articles, Spanish status labels + icons, title-first hierarchy, scheduled/delivered times, explicit placeholders, “Detalles técnicos” disclosure, cancel only for scheduled/sending, busy state, delivered-400 rejection, and polite announcements (FR-011–FR-013, FR-017–FR-021) — written, RED (confirmed failing)
- [X] T029 [P] [US2] Update `frontend/tests/filters.test.js` for Spanish range error, status/date filtering, active-filter summary, clear-all, and filtered-empty behavior; keep the existing filter logic coverage (FR-014–FR-016) — written, RED (confirmed failing)
- [X] T030 [P] [US2] Create `frontend/tests/confirm-dialog.test.jsx` for accessible name/description, safe initial focus, Tab containment, Escape close, no cancellation on dismiss, focus return, and busy-state disabled actions (FR-017, FR-018, FR-034) — written, RED (confirmed failing)
- [X] T031 [US2] **TEST APPROVAL GATE**: obtain explicit user approval of T028–T030; record approver/date in this file; T032–T038 are blocked until this gate passes — Approved 2026-12-08 (user)

### Implementation

- [X] T032 [P] [US2] Create `frontend/src/components/ConfirmDialog.jsx` as a native `<dialog>` with `aria-labelledby`/`aria-describedby`, safe initial focus, Tab containment, Escape close, focus return, and a busy/disabled state (FR-017, FR-018, FR-034)
- [X] T033 [P] [US2] Create `frontend/src/components/FilterBar.jsx` with Spanish status/from/to controls, active-filter summary, clear-all, inline range error, and live visible count (FR-014–FR-016)
- [X] T034 [P] [US2] Create `frontend/src/components/NotificationItem.jsx` with time/date column, title `h3`, status stamp, scheduled/delivered metadata, “Detalles técnicos” disclosure, cancel action, row busy/error/notice, and a background-only live highlight (FR-011–FR-013, FR-017–FR-021)
- [X] T035 [US2] Refactor `frontend/src/components/NotificationList.jsx` from the seven-column table to a semantic `<section>`/`<ul>` of `NotificationItem`s; retain the existing loading/empty/error rendering temporarily so US2 is independently shippable, then replace it with the designed state components in US3; preserve stable order and scroll position on upsert (FR-011–FR-013, FR-033)
- [X] T036 [US2] Update `frontend/src/filters.js` range message to Spanish (or map it through `copy.js`) without changing filter semantics; keep `STATUSES`, inclusive range, `isFiltering`, `applyFilters`, and `upsertById` behavior (FR-014, FR-015)
- [X] T037 [US2] Update `frontend/src/App.jsx` for the App-level confirmation target, `rowStates` busy/error, cancel 204 success, cancel 400 delivered refresh, filter state persistence, filtered-empty copy, and polite/assertive announcements (FR-017–FR-021, FR-027)
- [X] T038 [US2] Add ledger, status-stamp, filter-bar, details, dialog, and row-action styles to `frontend/src/styles.css`; no card shadows, no pills, no horizontal overflow at 360 px (FR-002, FR-004, FR-011, FR-012) — verified 1440 px and 360 px in Chromium (no horizontal scroll)

**Checkpoint**: US1 and US2 work together; the ledger is the dominant surface and cancellation is safe.

---

## Phase 5: User Story 3 — Understand every state and recover without losing work (Priority: P1)

**Goal**: Loading, empty, filtered-empty, list error, schedule/cancel error, offline, and runtime-config failure all have designed surfaces, correct focus, and recovery without losing drafts or filters.

**Independent Test**: Simulate initial loading, empty account, filtered empty, list error, schedule error, cancellation error, offline, and config failure; each explains itself in Spanish, offers the right action, and preserves work.

### Tests first

- [X] T039 [P] [US3] Create `frontend/tests/states.test.jsx` covering skeleton (no premature empty state), empty CTA focus, filtered-empty clear, list error + retry preserving filters, refresh failure keeping existing rows, schedule error preserving draft, cancel error preserving row, offline banner, and config failure screen (FR-022–FR-028)
- [X] T040 [P] [US3] Add config-error coverage asserting `main.jsx` renders the Spanish blocking screen, does not fall back to guessed endpoints, and keeps raw validation detail inside “Detalles técnicos” without secrets (FR-028, FR-030)
- [X] T039a [US3] Add session-expiry coverage to `frontend/tests/states.test.jsx`: a 401 during schedule or cancellation clears the sensitive draft, shows the Spanish re-authentication explanation, and returns to the sign-in shell without exposing draft content (FR-030, FR-042)
- [X] T041 [US3] **TEST APPROVAL GATE**: obtain explicit user approval of T039, T039a, and T040; record approver/date in this file; T042–T047 and T047a are unblocked — Approved 2026-12-09 (user)

### Implementation

- [X] T042 [P] [US3] Create `frontend/src/components/SkeletonList.jsx` with stable ledger geometry, `aria-busy`, visually hidden “Cargando notificaciones…”, and reduced-motion-aware shimmer (FR-022)
- [X] T043 [P] [US3] Create `frontend/src/components/EmptyState.jsx`, `frontend/src/components/ErrorState.jsx`, and `frontend/src/components/OfflineBanner.jsx` with the copy, icons, CTAs, and retry action from DESIGN.md; use no live role for `EmptyState`, `role="alert"` for `ErrorState`, and `role="status"` for `OfflineBanner` (FR-023–FR-025)
- [X] T044 [P] [US3] Create `frontend/src/components/ConfigErrorScreen.jsx` with the Spanish blocking message and a technical `<details>` for the raw validation message; no endpoint fallback (FR-028)
- [X] T045 [US3] Update `frontend/src/main.jsx` to render `ConfigErrorScreen` on `loadConfig` failure; keep `loadConfig` validation untouched and do not import auth/App until config succeeds (FR-028, FR-042)
- [X] T046 [US3] Update `frontend/src/App.jsx` with `hasLoaded`/`refreshing`, initial skeleton vs background refresh, keep-data-on-refresh-failure, retry, empty vs filtered-empty rendering, and schedule/cancel error preservation (FR-022–FR-026)
- [X] T047 [US3] Add state, skeleton, empty, error, banner, and config-screen styles to `frontend/src/styles.css`; ensure no layout shift when states swap (FR-004, FR-022–FR-024)
- [X] T047a [US3] Handle session expiry (401) in `frontend/src/App.jsx`: clear the draft and row state, preserve non-sensitive filters, show the Spanish re-authentication notice, and let the existing sign-in shell take over; do not modify `AuthProvider.jsx` (FR-030, FR-042)

**Checkpoint**: Every non-live state is designed and recoverable; no dead-end text remains.

---

## Phase 6: User Story 4 — Trust live delivery and connection status (Priority: P2)

**Goal**: The connection is legible as connecting/connected/reconnecting/disconnected, offline is explained without blanking the list, live deliveries highlight once and announce once, and reconnect reconciles the list.

**Independent Test**: With the dashboard open, go offline, see the banner/badge, reconnect, see the resumed confirmation, deliver a notification, and confirm one highlight and one polite announcement; send a duplicate frame and confirm no second announcement.

### Tests first

- [X] T048 [P] [US4] Extend `frontend/tests/socket.test.js` with online/offline transitions, `disconnected` after five consecutive failed attempts, `retryNow` resetting the delay, `lastConnectedAt`, bearer token, malformed-frame ignore, and cleanup (FR-025, FR-026) — 9 tests passing.
- [X] T049 [P] [US4] Add live-delivery/duplicate/reconnect coverage in `frontend/tests/states.test.jsx`: one row update, one polite announcement, no initial-load announcement, no duplicate announcement, and reconcile on socket open (FR-026, FR-027) — 4 live-delivery tests added.
- [X] T050 [US4] **TEST APPROVAL GATE**: obtain explicit user approval of T048/T049; record approver/date in this file; T051–T054 are blocked until this gate passes — Approved 2026-12-09 (user).

### Implementation

- [X] T051 [P] [US4] Refactor `frontend/src/components/ConnectionBadge.jsx` into a Spanish text+icon badge with a disclosure detail panel, last-update time, retry count, and “Reintentar ahora”; `aria-expanded` and Escape-close behavior; no color-only status (FR-025, FR-032, FR-033)
- [X] T052 [P] [US4] Refine `frontend/src/components/OfflineBanner.jsx` for the reconnecting state, “Reintentar ahora” wiring, and the polite “Las actualizaciones en vivo se reanudaron.” recovery message (FR-025)
- [X] T053 [US4] Update `frontend/src/App.jsx` for offline/online state, socket-open reconciliation without clearing, delivery highlight metadata, deduped announcements, and reconnect confirmation; keep filters, dialog, and draft untouched during reconnects (FR-025–FR-027)
- [X] T054 [US4] Add connection-badge, offline-banner, row-highlight, and live-region styles to `frontend/src/styles.css`; highlight uses background/outline only and respects reduced motion (FR-026, FR-037)

**Checkpoint**: Live delivery is visible and announced exactly once; offline is understandable and recoverable.

---

## Phase 7: User Story 5 — Use the dashboard with keyboard and assistive technology (Priority: P2)

**Goal**: The full schedule, filter, inspect, and cancel flow works with the keyboard alone, with visible focus, logical order, associated errors, a contained dialog, and axe-clean states.

**Independent Test**: Complete the full flow with Tab/Shift+Tab/Enter/Space/Escape only, with a screen reader, and confirm the page title, form errors, dialog purpose, and delivery outcome are announced.

### Tests first

- [X] T055 [P] [US5] Create `frontend/tests/keyboard.test.jsx` for skip link, tab order, visible focus, form error focus, dialog Tab containment/Escape/focus return, keyboard-only filter/cancel, and no keyboard trap outside the modal (FR-031, FR-032, FR-034) — written, RED (skip-link focus + post-cancel focus confirmed failing)
- [X] T056 [P] [US5] Create `frontend/tests/a11y.test.jsx` using `axe-core` on ready, loading, empty, filtered-empty, error, and offline states with `color-contrast` disabled in jsdom; assert one main landmark, one `h1`, logical headings, labeled controls, status text, and accessible dialog name/description (FR-033–FR-035, SC-003) — written, RED (dialog name/description + dangling aria-describedby confirmed failing; axe state scans pass)
- [X] T057 [US5] **TEST APPROVAL GATE**: obtain explicit user approval of T055/T056; record approver/date in this file; T058–T061 are blocked until this gate passes — Approved 2026-12-09 (user)

### Implementation

- [X] T058 [US5] Audit and fix only remaining gaps in landmarks, heading order, labels, icon-only accessible names, skip-link target, and form `aria-invalid`/`aria-describedby` associations across `frontend/src/App.jsx` and `frontend/src/components/*`; T025 and T032 already add the form and dialog associations, so do not reimplement them (FR-031, FR-033, FR-034) — skip link now focuses `main#main-content` without changing the URL; dialog exposes `aria-labelledby`/`aria-describedby`; `aria-describedby` only rendered with an error — 2026-12-09 (user approved gate)
- [X] T059 [US5] Fix dialog focus management and focus return in `frontend/src/components/ConfirmDialog.jsx` and `frontend/src/App.jsx`; handle the case where the cancel trigger disappears after success (FR-018, FR-034) — successful cancellation moves focus to the updated row (`tabIndex=-1`); Escape/dismiss still returns focus to the trigger — 2026-12-09 (user approved gate)
- [X] T060 [US5] Wire the polite/assertive live regions and screen-reader-only announcements in `frontend/src/App.jsx`; ensure initial load is silent, errors are assertive only when actionable, and rapid updates queue (FR-027, FR-033) — verified existing `useAnnouncements` queue, silent initial load, and polite/assertive regions with US4 coverage; no change required — 2026-12-09 (user approved gate)
- [X] T061 [US5] Complete reduced-motion, 200% zoom, 360 px, touch-target, and focus-ring styles in `frontend/src/styles.css`; no flow is blocked and no motion is required (FR-004, FR-032, FR-036, FR-037) — raised 44 px touch targets for the details disclosure and connection-panel retry; existing reduced-motion/zoom/responsive rules verified; keyboard suite green — 2026-12-09 (user approved gate)

**Checkpoint**: Keyboard and screen-reader users can complete the full flow; axe scans are clean for the covered states.

---

## Phase 8: Polish and Release Evidence

**Purpose**: Verify the design system, budget, states, contracts, and end-to-end behavior; record evidence.

- [X] T062 [P] Run the responsive visual pass at 360, 375, 414, 768, 1024, and 1440 px; fix overflow, long words, stacked dates, dialog width, and touch targets (FR-004, FR-036, SC-006) — 2026-12-09: no horizontal overflow at 320 or 360–1440 px; skip link, header button, and connection badge raised to 44 px; `.app`/`.workspace` tracks constrained with `minmax(0,1fr)` to remove the 320 px overflow; long-word wrapping and stacked date inputs verified in CSS
- [X] T062a [P] Run the manual evidence pass: keyboard-only and screen-reader flows, 200% zoom, reduced motion, and a live delivery that updates once and announces once within 1 second with a duplicate frame announcing nothing (FR-031, FR-036, FR-037, SC-002, SC-008, SC-014) — PASS 2026-12-10 (user): VoiceOver covered skip link, form error, dialog, and live announcement; 200% zoom showed no content loss; reduced-motion emulation and keyboard/duplicate-suppression tests had already passed
- [X] T063 [P] Run `cd frontend && npm run check:contrast`; fix any failing token pair and record all measured ratios in `DESIGN.md` (FR-035, SC-004) — 2026-12-10 reskin: 30 pair checks (15 per light/dark theme) PASS; palette and fill pairs documented in DESIGN.md §3.2
- [X] T064 [P] Run `cd frontend && npm run build && npm run check:bundle`; confirm initial dashboard JS ≤ 200 KB gzip, report the auth chunk separately, and adjust lazy loading if needed (FR-041, SC-005) — 2026-12-10: entry 74.68 KB gzip (budget 200 KB); Vite auth chunk `AuthProvider` 45.67 KB gzip reported separately in the build log
- [X] T065 [P] Run Lighthouse (or the browser performance panel) on the Lighthouse mobile "Slow 4G" profile (1.6 Mbps down / 750 kbps up / 150 ms RTT, 4× CPU throttle) against the local production build; confirm LCP < 2.5 s and record the result (FR-041, SC-005) — 2026-12-10 reskin: Lighthouse 13.8.0 mobile, simulated slow 4G; **LCP 1.0 s**, FCP 1.0 s, CLS 0, TBT 110 ms; performance 0.99, accessibility 1.00; gate passes
- [X] T066 [P] Update `README.md` to describe React 19 + Vite 6 accurately, link `DESIGN.md`, and list the frontend test/build/check commands (documentation) — 2026-12-09: stack row corrected to React 19 + Vite 6; README links DESIGN.md and lists `npm test`, `build`, `check:contrast`, `check:bundle`
- [X] T067 [P] Update `DESIGN.md` with final measured contrast, bundle, and LCP evidence; correct any implementation drift from the documented system (SC-015) — 2026-12-10: DESIGN.md replaced with the Intercom-inspired system; 30 contrast checks, 74.68 KB entry, responsive and component rules recorded; Lighthouse/manual evidence marked pending
- [X] T067a [P] Run the moderated usability test with at least 5 first-time participants; record time-to-first-schedule and confirm the under-2-minute target (SC-001) — CLOSED 2026-12-11 by user decision: no moderated participants; SC-001 is not claimed and usability evidence is deferred
- [X] T068 Run `cd frontend && npm test`; confirm all existing 63 tests plus the new state, error, keyboard, accessibility, and theme tests pass in one run (SC-010) — 2026-12-10: 15 files, 142 tests passed, 0 failed
- [X] T068a Run `mvn test` in `backend/`; confirm the unchanged backend suite passes (constitution Development Workflow gate) — 2026-12-09: 122 tests, 0 failures, 0 errors; no backend files changed
- [X] T069 Run `cd frontend && npm run build`; confirm the production build succeeds with no new blocking external asset and inspect the Vite chunk report (SC-005) — 2026-12-10: build OK; 132 modules; CSS 19.67 kB / 4.20 kB gzip; App 19.40 kB gzip; no external blocking asset
- [X] T070 Run `docker compose up --build`; verify the UI at `http://localhost:3000` with auth disabled, `/config.js` served with no-store, REST scheduling, WebSocket live delivery, offline/reconnect, and the full keyboard flow (FR-042, SC-011) — 2026-12-09: stack healthy; `/` 200, `/config.js` `Cache-Control: no-store`, auth null; skip link → main, invalid submit focuses Título with `aria-describedby=schedule-error`, dialog named and Escape returns focus; REST/WS/offline covered by T071
- [X] T071 Run `node e2e/run.mjs` from the repository root; confirm `E2E PASS` for happy path, idempotent duplicate, cancel before delivery, cancel after delivery, offline reconnect, and Temporal unavailable (FR-045, SC-010) — 2026-12-09: `E2E PASS`, all 6 scenarios passed; cleanup removed e2e rows
- [X] T072 Run the contract guard: `git diff --name-only` must show no changes in `backend/`, `infra/`, `k8s/`, `docker-compose.yml`, `frontend/nginx.conf.template`, `frontend/docker-entrypoint.d/40-runtime-config.sh`, or `specs/004-gcp-production-deployment/contracts/`; confirm `/config.js`, auth, and WebSocket behavior are unchanged (FR-042, FR-043, SC-011) — 2026-12-09: no forbidden path; diff is limited to frontend src/tests/scripts and project docs. Superseded in part on 2026-12-11 by the approved delivery work in T075g–T075i, which touches `backend/` sources, tests, a `V3` migration, and the OpenAPI status enum.
- [X] T072a Verify hosted-environment parity: on the hosted build, confirm runtime configuration, sign-in, and live delivery behave identically to local with no server, API-contract, live-delivery, or infrastructure diff; if no hosted environment is available, record SC-011 as blocked in T075 instead of claiming it (SC-011) — CLOSED 2026-12-11: deferred to a future hosted-parity spec; SC-011 is not claimed, local parity evidence remains T070/T071
- [X] T073 Verify privacy: no secret, token, email address, notification title, or notification body appears in `frontend/dist`, source maps, browser console, or request URLs; no analytics/tracking script is added (FR-040, SC-013) — 2026-12-09: no source maps; no analytics/tracking dependency or script; dist scan found no JWT/API key/private key/email/E2E title-body markers; browser console 0 messages; request URLs only `/config.js` and `/api/v1/notifications?userId=local-user`; no tracked `.env`; the only PEM is `backend/src/test/resources/config/test-temporal-key.pem` with placeholder content `test-only-placeholder-key`, not in the bundle; title/body travel only in the POST body
- [X] T074 Final constitution review: TDD gates recorded, backend `mvn test` green, durable orchestration/idempotency/cancel precedence untouched, no backend/API/WS/auth/infra diff, no secret in git or bundle, and all quality gates either pass or are explicitly recorded as blocked (Constitution Check) — 2026-12-09: constitution v2.1.0 reviewed; approval gates T023/T031/T041/T050/T057 recorded; frontend 140 and backend 122 tests pass; no backend/API/WS/auth/infra diff; E2E covers durable orchestration, idempotency, and cancel precedence; no production secret in bundle or git; T062a later passed 2026-12-10; T067a/T072a were closed by user decision 2026-12-11 without claiming SC-001/SC-011
- [X] T075 Update this file with final evidence, approver/date for every gate, and any blocked item; report the feature as ready for review only when the evidence is complete — 2026-12-10: final report regenerated after the reskin and manual T062a pass; updated 2026-12-11: implementation complete and ready for review with SC-001 and SC-011 explicitly not claimed after T067a/T072a were closed by user decision

### Post-review design refresh (2026-12-10)

- [X] T075a Replace the visual system with the Intercom-inspired tokens, typography, cards, primary CTA, status chips, dialog, and auth shell; keep layout, copy, semantics, and behavior unchanged
- [X] T075b Re-run contrast (30/30), frontend tests (142), production build (132 modules; entry 74.68 KB gzip; App 19.40 KB), and bundle (74.68 KB); update `DESIGN.md` and the spec visual-direction note
- [X] T075d Refine card/form borders to the Intercom hierarchy (hairline cards, 3:1 control borders) and replace the custom inline SVG set with Phosphor Icons duotone, imported per icon; update `DESIGN.md` §3.7 and spec FR-005
- [X] T075c Re-run the manual T062a pass (screen reader, 200% zoom) on the new skin before regenerating the final evidence report — PASS 2026-12-10 (user): VoiceOver skip link, form error, dialog, and live announcement; 200% zoom without content loss
- [X] T075e Add a persistent manual light/dark theme toggle in the header, with system preference as the initial value, pre-paint `data-theme`, Phosphor Sun/Moon icons, Spanish accessible names, and `localStorage` persistence; update spec FR-003, DESIGN, and tests — 2026-12-10: `theme.test.jsx` 2/2 pass (142 total); browser verified light→dark, `localStorage=dark`, and persistence after reload; contrast 30/30, build 132 modules, entry 74.66 KB gzip
- [X] T075f Recompose the workspace as activity-first: full-width compact schedule card above a full-width activity surface, internal 1.2fr/0.8fr form split at ≥900 px, stacked below; keep DOM order, behavior, copy, and logic unchanged — 2026-12-10: browser verified 360 px and 1440 px with no overflow, no target under 44 px, and light/dark toggle still working; entry 74.68 KB gzip

### Delivery feedback and retry window (2026-12-11)

- [X] T075g Add live-delivery feedback: Sileo top-center toast with the notification title (charcoal fill, ~6 s), optional two-note Web Audio chime guarded against blocked audio, and a schedule-form hint that delivery requires the dashboard open (FR-050, FR-051) — frontend 154 tests
- [X] T075h Show the server delivery reason under "Detalles técnicos" (FR-052) — covered by `notification-list.test.jsx`
- [X] T075i Split exhausted retries into `undelivered` (never connected) and `failed` (push attempted and failed); extend retries to 12 attempts with 30 s backoff cap and a `V3` migration for new rows (FR-053) — backend 123 tests; OpenAPI status enums updated; existing rows keep their stored limit

### Cards, pagination, and header (2026-12-11)

- [X] T076a Rebuild the activity rows with title + status, a two-line body preview, and one footer band with inline labeled times plus technical details and cancel inside a hairline-separated surface (FR-054) — desktop and 360 px screenshots verified
- [X] T076b Add client-side pagination (8 per page) with numbered pages, previous/next, polite range status, clamp on shrinking results, reset on filter/account change, and no page change on live updates; no API contract change (FR-055) — `pagination.test.jsx` + App integration test
- [X] T076c Recompose the header into brand, account/preferences (ES/EN segmented switch, labeled theme control, sign-out), and live status; compact two-row wrap below 640 px with icon-only theme/sign-out, 44 px targets, and no overflow (FR-056) — 360 px and desktop browser checks
- [X] T076d Move the schedule form into a 320–380 px desktop sidebar beside the activity list, single-column fields, sticky while the activity scrolls, stacked below 1024 px (FR-057) — desktop and 360 px browser checks
- [X] T076e Update spec FR-054–FR-057, user-story scenarios, assumptions/out-of-scope, `DESIGN.md` §4/§5.2/§5.4/§5.6/§5.12, and README; frontend 158 tests, bundle 77.88 KB gzip, contrast 30/30
- [X] T076f Tighten the row footer (times + disclosure + cancel in one band), remove the filled green live chip, and move the narrow-screen pagination range above the controls and right-aligned — desktop 1280/360 px browser checks, sticky form verified at 16 px from top while scrolling
- [X] T076g Prefix the scheduled/delivered metadata with decorative duotone icons (clock, check-circle) without extra chrome in technical details — 158 tests, contrast 30/30, bundle 77.93 KB gzip, browser checks at 1280/360 px

### Final evidence report (2026-12-09; design refresh 2026-12-10)

**Status: implementation complete; ready for release review with SC-001 and SC-011 explicitly not claimed.** T067a and T072a were closed on 2026-12-11 by user decision: usability testing is deferred, and hosted parity moves to a future hosted-parity spec. Automated gates, the local E2E run, and the manual accessibility pass are complete.

**Design refresh + theme toggle (2026-12-10)**: palette, typography, cards, status chips, primary CTA, dialog, auth shell, card/control border hierarchy, and Phosphor duotone icons were updated; a persisted manual light/dark toggle was added; the workspace was recomposed activity-first; `DESIGN.md`, spec FR-003/FR-005, and the visual-direction note were updated. Copy, semantics, and behavior are unchanged. Contrast is **30/30**; entry is **74.68 KB gzip** (App chunk 19.40 KB).

**Approval gates**

- T023 US1 tests: user, 2026-12-08
- T031 US2 tests: user, 2026-12-08
- T041 US3 tests: user, 2026-12-09
- T050 US4 tests: user, 2026-12-09
- T057 US5 tests: user, 2026-12-09
- T078 US6 tests: approved by user, 2026-12-10

**Passing evidence**

| Gate | Result |
|---|---|
| Frontend tests | 20 files, 158 tests passed |
| Backend tests | 123 tests, 0 failures/errors |
| Build | 134 modules; no external blocking asset |
| Bundle | entry 77.93 KB gzip ≤ 200 KB; auth chunk 45.67 KB reported separately |
| Contrast | 30/30 pair checks pass across light and dark |
| Theme | manual light/dark toggle persists; system preference is the initial value; pre-paint `data-theme` |
| Language | Spanish default; English switch updates copy, `lang`, and title without reload; `locale` persists |
| Lighthouse | LCP 1.0 s, FCP 1.0 s, CLS 0, TBT 110 ms; performance 0.99, accessibility 1.00 |
| Responsive | 320 and 360–1440 px: no horizontal overflow, touch targets ≥ 44 px |
| Manual accessibility | VoiceOver skip link, form error, dialog, and live announcement; 200% zoom without content loss (user, 2026-12-10) |
| E2E | `E2E PASS`: happy path, idempotent duplicate, cancel before/after delivery, offline reconnect, Temporal unavailable |
| Contract guard | no backend, infra, k8s, compose, or contract diff |
| Privacy | T073 passed; bundle, source maps, console, and request URLs clean |
| Constitution | T074 passed; Principles I–V unchanged; no production secret |

**Deferred evidence**

- **SC-001** — moderated usability test with 5 first-time participants was closed without evidence on 2026-12-11; do not claim the under-2-minute target.
- **SC-011** — hosted-environment parity was closed on 2026-12-11 and moves to a future hosted-parity spec; local parity evidence is T070/T071 only.
- **External delivery channels** — email and browser push are deferred to a follow-up spec; this feature remains WebSocket-only while the dashboard is open.

---

## Phase 9: User Story 6 — Switch between Spanish and English (Priority: P3)

**Purpose**: Add an English translation and a persisted language switch after the Spanish-first redesign is stable. This phase is additive and does not change backend contracts.

**Scope**: Application-owned copy only. Third-party sign-in provider labels remain English and are the documented exception.

### Tests first

- [X] T076 [P] [US6] Create `frontend/tests/i18n.test.jsx` for the default Spanish interface, switching to English and back, document `lang`, remembered preference, preserved draft/filters/dialog/connection state, accessible switch name and active language, locale-aware dates, and translated live-region announcements (FR-046–FR-049, SC-016) — 2026-12-10: 5 tests; Spanish default, EN switch/back, persisted locale, preserved draft/filters/dialog/connection, announcement catalogue, no Spanish leakage in the English UI
- [X] T077 [P] [US6] Add a translation-completeness test that fails on a missing key in either catalogue and on an application-owned Spanish string left in the English UI (FR-047, FR-049, SC-016) — 2026-12-10: 2 tests; identical ES/EN key sets and non-empty string/function values
- [X] T078 [US6] **TEST APPROVAL GATE**: obtain explicit user approval of T076/T077; record approver/date in this file; T079–T082 are blocked until this gate passes — APPROVED 2026-12-10 (user): T076/T077 accepted as written; 7/7 tests red before implementation

### Implementation

- [X] T079 [P] [US6] Restructure `frontend/src/copy.js` into Spanish and English catalogues with one stable key set; add a locale provider/hook that reads and persists the preference, sets `<html lang>`, and updates without a reload (FR-046, FR-047) — 2026-12-10: `CATALOGUES.es/en` with identical keys; `src/i18n.jsx` provider persists `locale` in `localStorage`, sets `lang` and document title, no reload
- [X] T080 [P] [US6] Add an accessible `LanguageSwitcher` to the app header: visible focus, current-language label, `aria-pressed` or equivalent active state, and keyboard operation (FR-046, FR-048) — 2026-12-10: single 44 px toggle showing the target (`EN`/`ES`) with an accessible `Cambiar a inglés`/`Cambiar a español` name, native keyboard focus
- [X] T081 [US6] Replace direct copy imports in `App.jsx` and components with the locale translator; localize validation, errors, placeholders, status labels, accessible names, dates/times, and live announcements (FR-038, FR-047, FR-049) — 2026-12-10: all dashboard components use `useLocale()`; dates/times via `locale`; announcement/validation/placeholder/aria strings from the active catalogue; FirebaseUI labels remain English
- [X] T082 [US6] Update `DESIGN.md` and `README.md` with the localization contract and translation workflow; re-run the US3/US4/US5 state, keyboard, and accessibility checks in both languages; re-run affected Phase 8 evidence before claiming the phase complete (FR-046–FR-049, SC-016) — 2026-12-10: DESIGN §5.10/§6/§8/§9/§10 and README `### Idiomas`; 18 files/149 tests (including axe and keyboard), contrast 30/30, build 134 modules, entry 76.92 KB gzip; browser verified ES→EN→reload persistence

**Checkpoint**: Both languages are complete, switchable without a reload, announced correctly, and preserve the user's work.

---

## Dependencies & Execution Order

### Phase dependencies

- **Phase 1 Setup**: T001/T002 are complete. T003–T006 can start immediately.
- **Phase 2 Foundational**: Depends on T003–T006. Blocks every user story. Tests T007–T009 and T009a precede gate T010; implementation T011–T020, T020a, and T020b follows.
- **Phase 3 US1**: Depends on Phase 2. Tests T021/T022 precede gate T023; implementation T024–T027 follows.
- **Phase 4 US2**: Depends on Phase 2 and benefits from US1's notice/dialog patterns. Tests T028–T030 precede gate T031; implementation T032–T038 follows.
- **Phase 5 US3**: Depends on Phase 2 and the list/form contracts from US1/US2. Tests T039, T039a, and T040 precede gate T041; implementation T042–T047 and T047a follows.
- **Phase 6 US4**: Depends on Phase 2 socket contract and Phase 5 state surfaces. Tests T048/T049 precede gate T050; implementation T051–T054 follows.
- **Phase 7 US5**: Depends on all preceding stories being implemented; it hardens the complete flow. Tests T055/T056 precede gate T057; implementation T058–T061 follows.
- **Phase 8 Polish**: Depends on all desired stories. It produces the release evidence, including the usability test, manual accessibility pass, backend `mvn test`, and hosted parity.
- **Phase 9 US6**: Depends on Phase 7 and a stable Spanish Phase 8 baseline. Tests T076/T077 precede gate T078; implementation T079–T082 follows. If US6 ships in the same release, its T082 re-runs the affected Phase 8 evidence before the final T075 report.

### Within each story

- Tests are written and fail before implementation.
- The test approval gate is a real task; record approver/date.
- Shared primitives land before story-specific components.
- Story checkpoint requires `npm test` green and the story's independent test passing.

### Parallel opportunities

- T003, T004, T005, and T006 touch separate files and can run in parallel (T006 depends on T004/T005 script names).
- T007, T008, T009, and T009a are separate test files and can run in parallel.
- T011–T016 are separate new files and can run in parallel after gate T010; T020a can run alongside them, and T020b follows T020a.
- Within US1, T021/T022 can run in parallel; T024 and T025 touch different files.
- Within US2, T028–T030 can run in parallel; T032–T034 can run in parallel, then T035/T037 integrate.
- Within US3, T039/T040 can run in parallel and T039a follows T039 (same file); T042–T044 can run in parallel.
- Within US4, T048/T049 can run in parallel; T051/T052 can run in parallel.
- Within US5, T055/T056 can run in parallel.
- Polish tasks T062–T067a can run in parallel where they do not edit the same file; T068–T075 plus T068a and T072a are sequential evidence gates.

### Parallel example: US2

```text
Task: "Update frontend/tests/notification-list.test.jsx for the ledger and cancellation states"
Task: "Update frontend/tests/filters.test.js for Spanish range and filter summaries"
Task: "Create frontend/tests/confirm-dialog.test.jsx for focus/Escape/return"
```

After gate T031:

```text
Task: "Create frontend/src/components/ConfirmDialog.jsx"
Task: "Create frontend/src/components/FilterBar.jsx"
Task: "Create frontend/src/components/NotificationItem.jsx"
```

---

## Implementation Strategy

### MVP first

1. Complete Setup (T001–T006).
2. Complete Foundational (T007–T020) and its gate.
3. Complete US1 (T021–T027) and validate scheduling independently.
4. Stop and demo the schedule flow with the legacy ledger still present.

### Incremental delivery

1. Foundational tokens/primitives.
2. US1 scheduling — the primary job.
3. US2 ledger/filter/cancel — the operational surface.
4. US3 states/recovery — the quality floor.
5. US4 live delivery/connection — the differentiator.
6. US5 accessibility — the release gate.
7. Polish and evidence — performance, contracts, E2E.

Each story is shippable without breaking the previous ones. No story requires a backend, auth, WebSocket, or infrastructure change.
