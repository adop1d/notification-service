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

- [ ] T055 [P] [US5] Create `frontend/tests/keyboard.test.jsx` for skip link, tab order, visible focus, form error focus, dialog Tab containment/Escape/focus return, keyboard-only filter/cancel, and no keyboard trap outside the modal (FR-031, FR-032, FR-034)
- [ ] T056 [P] [US5] Create `frontend/tests/a11y.test.jsx` using `axe-core` on ready, loading, empty, filtered-empty, error, and offline states with `color-contrast` disabled in jsdom; assert one main landmark, one `h1`, logical headings, labeled controls, status text, and accessible dialog name/description (FR-033–FR-035, SC-003)
- [ ] T057 [US5] **TEST APPROVAL GATE**: obtain explicit user approval of T055/T056; record approver/date in this file; T058–T061 are blocked until this gate passes

### Implementation

- [ ] T058 [US5] Audit and fix only remaining gaps in landmarks, heading order, labels, icon-only accessible names, skip-link target, and form `aria-invalid`/`aria-describedby` associations across `frontend/src/App.jsx` and `frontend/src/components/*`; T025 and T032 already add the form and dialog associations, so do not reimplement them (FR-031, FR-033, FR-034)
- [ ] T059 [US5] Fix dialog focus management and focus return in `frontend/src/components/ConfirmDialog.jsx` and `frontend/src/App.jsx`; handle the case where the cancel trigger disappears after success (FR-018, FR-034)
- [ ] T060 [US5] Wire the polite/assertive live regions and screen-reader-only announcements in `frontend/src/App.jsx`; ensure initial load is silent, errors are assertive only when actionable, and rapid updates queue (FR-027, FR-033)
- [ ] T061 [US5] Complete reduced-motion, 200% zoom, 360 px, touch-target, and focus-ring styles in `frontend/src/styles.css`; no flow is blocked and no motion is required (FR-004, FR-032, FR-036, FR-037)

**Checkpoint**: Keyboard and screen-reader users can complete the full flow; axe scans are clean for the covered states.

---

## Phase 8: Polish and Release Evidence

**Purpose**: Verify the design system, budget, states, contracts, and end-to-end behavior; record evidence.

- [ ] T062 [P] Run the responsive visual pass at 360, 375, 414, 768, 1024, and 1440 px; fix overflow, long words, stacked dates, dialog width, and touch targets (FR-004, FR-036, SC-006)
- [ ] T062a [P] Run the manual evidence pass: keyboard-only and screen-reader flows, 200% zoom, reduced motion, and a live delivery that updates once and announces once within 1 second with a duplicate frame announcing nothing (FR-031, FR-036, FR-037, SC-002, SC-008, SC-014)
- [ ] T063 [P] Run `cd frontend && npm run check:contrast`; fix any failing token pair and record all measured ratios in `DESIGN.md` (FR-035, SC-004)
- [ ] T064 [P] Run `cd frontend && npm run build && npm run check:bundle`; confirm initial dashboard JS ≤ 200 KB gzip, report the auth chunk separately, and adjust lazy loading if needed (FR-041, SC-005)
- [ ] T065 [P] Run Lighthouse (or the browser performance panel) on the Lighthouse mobile "Slow 4G" profile (1.6 Mbps down / 750 kbps up / 150 ms RTT, 4× CPU throttle) against the local production build; confirm LCP < 2.5 s and record the result (FR-041, SC-005)
- [ ] T066 [P] Update `README.md` to describe React 19 + Vite 6 accurately, link `DESIGN.md`, and list the frontend test/build/check commands (documentation)
- [ ] T067 [P] Update `DESIGN.md` with final measured contrast, bundle, and LCP evidence; correct any implementation drift from the documented system (SC-015)
- [ ] T067a [P] Run the moderated usability test with at least 5 first-time participants; record time-to-first-schedule and confirm the under-2-minute target (SC-001)
- [ ] T068 Run `cd frontend && npm test`; confirm all existing 63 tests plus the new state, error, keyboard, and accessibility tests pass in one run (SC-010)
- [ ] T068a Run `mvn test` in `backend/`; confirm the unchanged backend suite passes (constitution Development Workflow gate)
- [ ] T069 Run `cd frontend && npm run build`; confirm the production build succeeds with no new blocking external asset and inspect the Vite chunk report (SC-005)
- [ ] T070 Run `docker compose up --build`; verify the UI at `http://localhost:3000` with auth disabled, `/config.js` served with no-store, REST scheduling, WebSocket live delivery, offline/reconnect, and the full keyboard flow (FR-042, SC-011)
- [ ] T071 Run `node e2e/run.mjs` from the repository root; confirm `E2E PASS` for happy path, idempotent duplicate, cancel before delivery, cancel after delivery, offline reconnect, and Temporal unavailable (FR-045, SC-010)
- [ ] T072 Run the contract guard: `git diff --name-only` must show no changes in `backend/`, `infra/`, `k8s/`, `docker-compose.yml`, `frontend/nginx.conf.template`, `frontend/docker-entrypoint.d/40-runtime-config.sh`, or `specs/004-gcp-production-deployment/contracts/`; confirm `/config.js`, auth, and WebSocket behavior are unchanged (FR-042, FR-043, SC-011)
- [ ] T072a Verify hosted-environment parity: on the hosted build, confirm runtime configuration, sign-in, and live delivery behave identically to local with no server, API-contract, live-delivery, or infrastructure diff; if no hosted environment is available, record SC-011 as blocked in T075 instead of claiming it (SC-011)
- [ ] T073 Verify privacy: no secret, token, email address, notification title, or notification body appears in `frontend/dist`, source maps, browser console, or request URLs; no analytics/tracking script is added (FR-040, SC-013)
- [ ] T074 Final constitution review: TDD gates recorded, backend `mvn test` green, durable orchestration/idempotency/cancel precedence untouched, no backend/API/WS/auth/infra diff, no secret in git or bundle, and all quality gates either pass or are explicitly recorded as blocked (Constitution Check)
- [ ] T075 Update this file with final evidence, approver/date for every gate, and any blocked item; report the feature as ready for review only when the evidence is complete

---

## Phase 9: User Story 6 — Switch between Spanish and English (Priority: P3)

**Purpose**: Add an English translation and a persisted language switch after the Spanish-first redesign is stable. This phase is additive and does not change backend contracts.

**Scope**: Application-owned copy only. Third-party sign-in provider labels remain English and are the documented exception.

### Tests first

- [ ] T076 [P] [US6] Create `frontend/tests/i18n.test.jsx` for the default Spanish interface, switching to English and back, document `lang`, remembered preference, preserved draft/filters/dialog/connection state, accessible switch name and active language, locale-aware dates, and translated live-region announcements (FR-046–FR-049, SC-016)
- [ ] T077 [P] [US6] Add a translation-completeness test that fails on a missing key in either catalogue and on an application-owned Spanish string left in the English UI (FR-047, FR-049, SC-016)
- [ ] T078 [US6] **TEST APPROVAL GATE**: obtain explicit user approval of T076/T077; record approver/date in this file; T079–T082 are blocked until this gate passes

### Implementation

- [ ] T079 [P] [US6] Restructure `frontend/src/copy.js` into Spanish and English catalogues with one stable key set; add a locale provider/hook that reads and persists the preference, sets `<html lang>`, and updates without a reload (FR-046, FR-047)
- [ ] T080 [P] [US6] Add an accessible `LanguageSwitcher` to the app header: visible focus, current-language label, `aria-pressed` or equivalent active state, and keyboard operation (FR-046, FR-048)
- [ ] T081 [US6] Replace direct copy imports in `App.jsx` and components with the locale translator; localize validation, errors, placeholders, status labels, accessible names, dates/times, and live announcements (FR-038, FR-047, FR-049)
- [ ] T082 [US6] Update `DESIGN.md` and `README.md` with the localization contract and translation workflow; re-run the US3/US4/US5 state, keyboard, and accessibility checks in both languages; re-run affected Phase 8 evidence before claiming the phase complete (FR-046–FR-049, SC-016)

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
