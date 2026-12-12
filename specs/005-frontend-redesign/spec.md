# Feature Specification: Frontend Redesign and Modernization

**Feature Branch**: `005-frontend-redesign`

**Created**: 2026-12-08

**Status**: Draft

**Input**: User description: "Redesign and modernize the notification-system frontend. The dashboard works but looks generic, has weak hierarchy, careless states, and improvable accessibility. Deliver a UI with its own identity, precision, and usability, not an AI-generated template. Preserve the existing backend, runtime configuration, authentication, REST and WebSocket contracts, and local/Cloud Run behavior."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Schedule a notification with confidence (Priority: P1)

A signed-in user opens the dashboard, understands what the product does, and schedules a notification by entering a title, a message, and a local date and time. The interface validates the draft before sending it, confirms what was scheduled in plain language, and shows the new notification in the activity view without exposing internal identifiers.

**Why this priority**: Scheduling is the product's core job. A redesign that does not make the primary task faster, clearer, and safer delivers no value.

**Independent Test**: Starting from an empty dashboard, a first-time user can schedule a notification using only the visible interface. The confirmation names the notification and its local scheduled time, and the notification appears in the activity view with a scheduled status.

**Acceptance Scenarios**:

1. **Given** a signed-in user on the dashboard, **When** the page finishes loading, **Then** a single page title and a clearly primary "Programar una notificación" area explain the task in Spanish.
2. **Given** an empty form, **When** the user submits, **Then** each missing or invalid field shows an inline Spanish message, focus moves to the first invalid field, and no request is sent.
3. **Given** a title longer than 200 characters or a scheduled time in the past, **When** the user submits, **Then** the specific limit is explained next to the field and the draft is preserved.
4. **Given** a valid draft, **When** the user submits, **Then** the primary action shows a busy state, duplicate submission is prevented, and an idempotent retry cannot create a second notification.
5. **Given** a successful schedule, **When** the response arrives, **Then** the interface confirms the notification title and local scheduled time, clears the form, moves focus to the confirmation or the new activity item, and never makes an internal identifier the focus of the message.
6. **Given** a failed schedule, **When** the error is shown, **Then** the draft and its retry identity are preserved and the message states what happened and what the user can do next.

---

### User Story 2 - Find, inspect, and cancel notifications safely (Priority: P1)

A user reviews scheduled and past notifications, filters them by status and date, opens technical details only when needed, and cancels a notification after an explicit confirmation that names the notification and its scheduled time.

**Why this priority**: Users must be able to correct a mistake without accidentally cancelling the wrong notification or losing trust in the list.

**Independent Test**: With several notifications in different states, a user filters to scheduled items, opens one item's details, starts a cancellation, dismisses the confirmation with Escape, then confirms a cancellation and sees the row update to cancelled with an announcement.

**Acceptance Scenarios**:

1. **Given** a populated dashboard, **When** the user scans the activity view, **Then** each item leads with its title and state, shows the scheduled time, and exposes attempts and delivery metadata only inside an optional "Detalles técnicos" disclosure.
2. **Given** multiple statuses, **When** the user selects a status or a date range, **Then** the list updates, the active filters are visible, and a "Limpiar filtros" action restores the full list.
3. **Given** a date range with the start after the end, **When** the user applies it, **Then** an inline Spanish message explains the invalid range and the list is not silently emptied.
4. **Given** filters that match no notifications, **When** the list renders, **Then** the empty state explains that no notifications match and offers to clear the filters.
5. **Given** a cancellable notification, **When** the user chooses "Cancelar", **Then** an accessible confirmation names the notification and its scheduled time, the safe action receives initial focus, and Escape closes the dialog without cancelling.
6. **Given** a confirmed cancellation, **When** the request is in flight, **Then** the action shows a busy state and cannot be repeated; on success the item becomes cancelled and the outcome is announced.
7. **Given** a notification that was already delivered, **When** cancellation is rejected, **Then** the interface explains that delivery is final, refreshes the item's state, and does not show a false success.
8. **Given** a notification with no delivered time or zero attempts, **When** it is displayed, **Then** the interface uses an explicit Spanish placeholder rather than an empty cell or a misleading zero.
9. **Given** more notifications than fit on one page, **When** the activity view renders, **Then** it shows one page at a time with a visible page indicator, previous/next actions, and an exact item range, and it does not require endless scrolling to reach older items.

---

### User Story 3 - Understand every state and recover without losing work (Priority: P1)

A user always knows whether the dashboard is loading, empty, filtered to nothing, offline, or showing an error, and can recover with one clear action without retyping a draft or reselecting filters.

**Why this priority**: Most perceived quality in an operational dashboard comes from its weakest state. Silent failures and dead ends turn a working product into an untrustworthy one.

**Independent Test**: Simulate initial loading, an empty account, a filtered empty list, a list error, a schedule error, a cancellation error, and a lost connection. Each state explains itself in Spanish, offers the correct next action, and preserves any draft or filter the user had set.

**Acceptance Scenarios**:

1. **Given** the dashboard is loading its first data, **When** the page renders, **Then** a stable skeleton or placeholder preserves the final layout and does not show an empty-state message prematurely.
2. **Given** an account with no notifications, **When** loading completes, **Then** the empty state explains what will appear there and offers an action that moves focus to the scheduling form.
3. **Given** the notification list fails to load, **When** the error is shown, **Then** the message is actionable in Spanish, a retry action is available, and the current filters remain selected.
4. **Given** the user is offline or reconnecting, **When** the connection drops, **Then** a banner explains the condition, the existing list remains readable, and reconnection is attempted automatically with a manual retry option.
5. **Given** a live delivery arrives, **When** it updates the list, **Then** the item is visibly highlighted without shifting the layout and the update is announced once without reloading the page.
6. **Given** a runtime configuration error, **When** the application starts, **Then** a blocking Spanish error screen explains that the application is not configured correctly and does not fall back to guessed endpoints.
7. **Given** a backend error, **When** the user sees it, **Then** no raw server text or technical jargon is the primary message; technical detail is available only on request and never includes sensitive data.

---

### User Story 4 - Trust live delivery and connection status (Priority: P2)

A user can tell at a glance whether live updates are connected, reconnecting, or unavailable, and receives a discreet, accessible notification when a delivery arrives.

**Why this priority**: The product's differentiator is live delivery. If the connection state is ambiguous or deliveries appear silently, the user cannot tell whether the system is working.

**Independent Test**: With the dashboard open, disconnect the network, observe the reconnecting banner, restore the network, observe the connected state, then deliver a notification and confirm one visual update and one screen-reader announcement.

**Acceptance Scenarios**:

1. **Given** the dashboard is open, **When** the live connection is connecting, connected, reconnecting, or disconnected, **Then** the status is shown with text and an icon, not color alone, in Spanish.
2. **Given** the connection is degraded, **When** the user opens the status detail, **Then** the interface explains what is affected, when the last update occurred, and whether a retry is in progress.
3. **Given** a delivery arrives while the list is visible, **When** the item is inserted or updated, **Then** it is announced once in a polite live region with its title and new state, a brief top toast repeats the title, and a short chime plays when the browser permits audio.
4. **Given** the initial list load, **When** existing notifications render, **Then** they are not announced as new deliveries.
5. **Given** a duplicate or malformed live message, **When** it is received, **Then** the list is not duplicated and the live region is not spammed.
6. **Given** the connection returns after an interruption, **When** the socket reopens, **Then** the list reconciles to the current state and the user sees a brief confirmation that live updates resumed.
7. **Given** the schedule form, **When** it renders, **Then** it explains that delivery is live and requires the dashboard to stay open.
8. **Given** a notification that exhausted its retries, **When** the user reads its status, **Then** "No entregada" means no live connection was ever available and "Fallida" means a push was attempted but failed, and the technical details show the server-provided reason.

---

### User Story 5 - Use the dashboard with keyboard and assistive technology (Priority: P2)

A keyboard-only user or screen-reader user can complete scheduling, filtering, inspection, and cancellation without a mouse and without losing context.

**Why this priority**: Accessibility is a quality gate, not an enhancement. A dashboard used for operational work must be operable by every user who can sign in.

**Independent Test**: Complete the full schedule-filter-cancel flow using only the keyboard, with focus visible at every step and the screen reader announcing the page title, form errors, dialog purpose, and delivery outcome.

**Acceptance Scenarios**:

1. **Given** the dashboard loads, **When** the user presses Tab from the start, **Then** a skip link reaches the main content, focus order follows the visual order, and every interactive control shows a visible focus indicator with at least 3:1 contrast.
2. **Given** a form submission with errors, **When** focus moves, **Then** the first invalid field is focused and its message is associated with the field for assistive technology.
3. **Given** the cancellation confirmation is open, **When** the user presses Tab, **Then** focus remains inside the dialog; Escape closes it and returns focus to the trigger.
4. **Given** the activity view, **When** the screen reader reads it, **Then** the page exposes one main landmark, a logical heading order, labeled controls, and a table or list structure that identifies each notification and its state.
5. **Given** a delivery or cancellation outcome, **When** it is announced, **Then** the live region is polite for non-critical updates and assertive only for errors that need immediate attention.
6. **Given** a 360 px viewport or 200% zoom, **When** the dashboard renders, **Then** no content is clipped, no horizontal scrolling is required for the primary flow, and all actions remain reachable.
7. **Given** the user prefers reduced motion, **When** the dashboard animates a state change, **Then** non-essential motion is removed and no flow is blocked.
8. **Given** a 360 px viewport, **When** the header renders, **Then** the product name, account, language and theme controls, and live status remain visible or reachable without horizontal scrolling, and every control keeps a 44 px touch target.

### User Story 6 - Switch between Spanish and English (Priority: P3)

A user can read and operate the dashboard in Spanish or English and switch language without losing their draft, filters, or current view.

**Why this priority**: Spanish remains the default for the current audience, but an English interface makes the product usable for international operators and reviewers. It is deliberately sequenced after the Spanish-first redesign so translation does not destabilize the visual and accessibility work.

**Independent Test**: Load the dashboard in Spanish, switch to English, complete a schedule-filter-cancel flow, switch back, and confirm every application-owned string, status label, validation message, announcement, and accessible name follows the selected language with no page reload and no lost draft or filters.

**Acceptance Scenarios**:

1. **Given** a first visit with no saved preference, **When** the dashboard loads, **Then** the interface is Spanish and the document language is `es`.
2. **Given** the dashboard is open, **When** the user selects English from the language switch, **Then** all application-owned copy updates immediately without a page reload, the document language becomes `en`, and the preference is remembered for the next visit.
3. **Given** a draft, active filters, an open confirmation dialog, or an active live connection, **When** the language changes, **Then** the draft text, filter values, dialog state, and connection state are preserved.
4. **Given** English is selected, **When** a validation error, cancellation outcome, live delivery, or connection change occurs, **Then** its visible text, accessible name, and live-region announcement are English, with dates and times formatted for the selected language.
5. **Given** the language switch, **When** it is operated with a keyboard or screen reader, **Then** it has a visible focus indicator, an accessible name in the current language, and exposes the active language.
6. **Given** translation coverage is checked, **When** either language is selected, **Then** no application-owned key is missing, no mixed-language fallback is shown, and third-party sign-in provider labels remain the documented exception.

### Edge Cases

- A notification title is exactly 200 characters, contains unbroken text, or includes leading and trailing whitespace.
- A scheduled time is exactly now, in the past by one minute, or crosses a daylight-saving transition.
- The user submits twice quickly, retries after a timeout, or loses the network after the server accepted the schedule.
- Cancellation races with delivery: the server rejects the cancellation as already delivered while the row is still shown as scheduled.
- The list contains an unknown future status, a missing delivered time, zero attempts, or a missing delivery identifier.
- The account has dozens of notifications, a very long title or body inside a ledger row, or filters that leave exactly one page, zero pages, or a page that no longer exists after a filter change.
- The live connection reconnects while the user is mid-filter or mid-cancellation; filters and the confirmation state must not be lost.
- The session expires during a schedule or cancellation; the user returns to sign-in with a clear explanation and no sensitive draft content is exposed.
- The runtime configuration is missing, malformed, or points to an insecure endpoint on an HTTPS page.
- The user has a very long notification body, a small screen, a large font setting, or a screen reader that announces live updates.
- Dark mode is active and status colors, focus rings, or disabled controls lose contrast.

## Requirements *(mandatory)*

### Functional Requirements

**Workspace, identity, and design system**

- **FR-001**: The dashboard MUST present a recognizable product identity, one page-level heading, and clearly distinct regions for scheduling, filtering, and notification activity.
- **FR-002**: The interface MUST use a documented design system for color, typography, spacing, radii, borders, shadows, iconography, and motion; ad-hoc values MUST NOT bypass those tokens.
- **FR-003**: The interface MUST be light-first and MUST default to the operating system's dark preference on first visit; it MUST provide a manual light/dark toggle in the header that persists the user's choice across reloads. Both themes MUST meet the same contrast and state requirements.
- **FR-004**: The layout MUST work from 360 px to 1440 px without horizontal scrolling in the primary flow, with touch targets of at least 44 by 44 pixels for buttons, links, and form controls; inline text links inside prose are exempt.
- **FR-005**: The interface MUST use locally available or system typography and locally bundled vector icons (Phosphor Icons, duotone); it MUST NOT block rendering on an external font, icon font, CDN, or require decorative emoji.

**Scheduling**

- **FR-006**: The scheduling form MUST collect a title, a body message, and a local date and time, with Spanish labels, a visible local-time indication, and a live character count for the title.
- **FR-007**: The form MUST validate required fields, the 200-character title limit, and a future scheduled time before sending; each error MUST be specific, inline, associated with its field, and focus MUST move to the first invalid field.
- **FR-008**: The primary submit action MUST show a busy state while a request is pending, MUST prevent duplicate submission, and MUST preserve the existing idempotent retry behavior.
- **FR-009**: A successful schedule MUST confirm the notification title and local scheduled time, clear the form, and move focus to the confirmation or the new activity item; internal identifiers and delivery names MUST NOT be part of the primary confirmation.
- **FR-010**: A failed schedule MUST preserve the draft and its retry identity, explain the failure in actionable Spanish, and allow a retry that cannot create a duplicate notification.

**Activity list and filters**

- **FR-011**: Each notification MUST lead with its title and state, show the scheduled time, show the delivered time when present, and offer its actions; attempts, delivery metadata, and identifiers MUST live in an optional "Detalles técnicos" disclosure.
- **FR-012**: Status MUST be conveyed by text and an icon or shape in addition to color; Spanish status labels MUST be consistent across the form, list, filters, and live announcements.
- **FR-013**: The activity list MUST use a predictable chronological order with the nearest upcoming notification first, and live updates MUST NOT cause disruptive layout shifts.
- **FR-014**: Users MUST be able to filter by status and by a start and end date, see which filters are active, and clear all filters with one action.
- **FR-015**: An invalid date range MUST produce an inline Spanish explanation and MUST NOT silently empty the list.
- **FR-016**: When filters match nothing, the list MUST show a filtered-empty state that explains the condition and offers to clear the filters.
- **FR-017**: Cancellation MUST be offered only for notifications the user can cancel and MUST require an accessible confirmation that names the notification and its scheduled time.
- **FR-018**: The cancellation confirmation MUST default to the safe action, close on Escape, return focus to the trigger, and prevent the destructive action from being the accidental default.
- **FR-019**: A confirmed cancellation MUST show a busy state, prevent repeated requests, update the item on success, and announce the outcome.
- **FR-020**: If cancellation is rejected because delivery is final, the interface MUST explain that outcome accurately and refresh the item's state rather than showing a false success.
- **FR-021**: Missing optional values such as a delivered time or attempt count MUST display an explicit Spanish placeholder, not an empty cell or a misleading zero.

**States and recovery**

- **FR-022**: The initial loading state MUST preserve the final layout with a skeleton or equivalent placeholder and MUST NOT show an empty-state message before data has loaded.
- **FR-023**: The empty state MUST explain what will appear in the activity view and offer an action that moves focus to the scheduling form.
- **FR-024**: A list-load failure MUST show an actionable Spanish message, a retry action, and the current filters unchanged.
- **FR-025**: An offline or reconnecting state MUST show a banner, keep existing content readable, attempt reconnection automatically, and offer a manual retry.
- **FR-026**: Live deliveries MUST update the list without a page reload, highlight the changed item discreetly, and reconcile the full list when the connection returns.
- **FR-027**: A polite live region MUST announce a delivery or cancellation outcome once, with its title and new state; initial page data MUST NOT be announced as a new delivery, and duplicate or malformed messages MUST NOT cause duplicate announcements.
- **FR-028**: A runtime configuration failure MUST block the application with a clear Spanish explanation and MUST NOT fall back to guessed endpoints or insecure defaults.
- **FR-029**: Application-owned sign-in shell, loading, and sign-in error states MUST use the same design system and Spanish copy as the dashboard; third-party provider labels are exempt only where the existing authentication widget cannot be localized without replacing it. The existing authentication behavior and the local development opt-out MUST remain unchanged.
- **FR-030**: Server or network errors MUST be translated into user-facing Spanish; raw server text, stack traces, internal delivery names, and internal identifiers MUST NOT be the primary message.

**Accessibility**

- **FR-031**: The complete schedule, filter, inspect, and cancel flow MUST be operable with the keyboard alone, in a logical focus order, with a skip link to the main content and no keyboard traps outside an intentional modal.
- **FR-032**: Every interactive control MUST have a visible focus indicator with at least 3:1 contrast against its adjacent colors; focus MUST NOT be removed without an equivalent replacement.
- **FR-033**: The page MUST expose one main landmark, a logical heading order, labeled controls, accessible names for icon-only actions, and a table or list structure that associates each notification with its state and actions.
- **FR-034**: Form errors MUST be programmatically associated with their fields, invalid fields MUST be identified to assistive technology, and the cancellation dialog MUST have an accessible name and description.
- **FR-035**: Text and essential icons MUST meet WCAG 2.1 AA contrast: at least 4.5:1 for normal text, 3:1 for large text, and 3:1 for user-interface components, in every supported theme. Focus-indicator contrast is governed by FR-032.
- **FR-036**: The primary flow MUST remain usable at 200% zoom without loss of content or clipping; the 360 px viewport requirement is defined by FR-004.
- **FR-037**: The interface MUST respect the user's reduced-motion preference; non-essential animation MUST be removed, and no animation may block scheduling, filtering, or cancellation.

**Copy and language**

- **FR-038**: All application-owned user-facing copy MUST be available in Spanish (default) and English, use a consistent voice in each language, avoid backend jargon, and describe dates and times in the user's local time zone with an explicit indication.
- **FR-039**: Error messages MUST state what happened, what the user can do, and whether their draft or filters were preserved; destructive confirmations MUST state the effect of the action.
- **FR-040**: Technical details MUST be available on request but MUST NOT dominate the primary view, and no sensitive notification content, email address, token, or identifier may be written to the browser console or included in a URL.

**Delivery feedback and outcomes**

- **FR-050**: A live delivery MUST also show a brief top-centered toast naming the notification's title; the toast MUST be dismissible or expire within a few seconds and MUST NOT block the list. A short chime MAY play, MUST be silent when audio is unavailable or blocked, and MUST NOT be the only signal.
- **FR-051**: The scheduling surface MUST state that delivery is live and that the dashboard must stay open to receive the notification.
- **FR-052**: When the server reports a delivery failure reason, the item's technical details MUST display it; the primary status must stay human-readable.
- **FR-053**: Terminal delivery outcomes MUST distinguish `undelivered` (no live connection during the whole retry window) from `failed` (a connection existed and the push failed); both labels MUST use text, icon, and color, and the status filter MUST offer both.

**Activity cards, pagination, and header**

- **FR-054**: Each activity item MUST render as one ledger row with a clear hierarchy: title and status together, the message body as a short optional preview, and one footer band carrying the labeled scheduled/delivered times plus the technical disclosure and cancel action. The scheduled and delivered labels MUST carry small decorative duotone icons (clock and check-circle) so the metadata scans without reading every label. Rows MUST share a single white surface separated by 1 px hairlines (no floating cards or inter-row gap) and scan in one pass at 360 px and at desktop widths.
- **FR-055**: The activity list MUST paginate the filtered results instead of scrolling endlessly. It MUST show the current page, total pages, exact visible item range, and previous/next actions; changing filters or the signed-in user MUST return to the first page; a live update MUST NOT move the user to another page; pagination controls MUST be keyboard operable and announce the new page politely. Below 480 px the range MAY move above the centered controls and align right so it does not read as an orphan below the buttons.
- **FR-056**: The header MUST present, in one coherent bar, the product name, the account, an explicit Spanish/English switch showing both options, a labeled theme control, the sign-out action when authentication is enabled, and the live-connection status. The order MUST read brand, account and preferences, live status; the healthy live state MUST read without a filled colored chip, and on narrow screens the controls MAY wrap, with theme and sign-out MAY become icon-only with accessible names, but the header MUST NOT overflow or shrink below 44 px touch targets.
- **FR-057**: On desktop (≥1024 px) the schedule form MUST sit in a compact 320–380 px sidebar beside the activity list instead of spanning the workspace width; the sidebar MUST stay in view while the activity scrolls, with internal scrolling only when the viewport is shorter than the form. Below that width the two regions stack with the form first, and every field keeps its 44 px target.

**Localization**

- **FR-046**: The interface MUST default to Spanish, offer an explicit Spanish/English language switch, update without a page reload, set the document `lang` attribute, and remember the selected language across visits.
- **FR-047**: Every application-owned string MUST come from a translation catalogue, including headings, controls, validation and error messages, status labels, placeholders, confirmation copy, accessible names, and live-region announcements. Third-party sign-in provider labels are the only documented exception.
- **FR-048**: Changing language MUST preserve the current draft, filter values, open dialog, scroll position where practical, and connection state; the switch MUST be keyboard operable with a visible focus indicator and expose the active language to assistive technology.
- **FR-049**: Dates, times, numbers, and announcements MUST follow the selected language while remaining in the user's local time zone; a translation-completeness test MUST fail when either catalogue is missing a key.

**Performance, compatibility, and contracts**

- **FR-041**: The initial client code required to render the dashboard MUST remain at or below 200 KB gzip-compressed, and the main content MUST appear in under 2.5 seconds on a simulated 4G connection (Lighthouse mobile "Slow 4G" profile), unless a documented justification is approved.
- **FR-042**: The dashboard MUST preserve the existing runtime configuration mechanism and its secure-endpoint validation, sign-in behavior, request behavior, live-delivery authentication, and local/hosted parity.
- **FR-043**: Except for the approved `undelivered` terminal status and the retry-window change described below, the feature MUST NOT change server endpoints, payloads, authentication, the live-delivery protocol, infrastructure, or the database.
- **FR-044**: The existing automated tests MUST remain green, and new tests MUST cover loading, empty, filtered-empty, error, offline, live-delivery, cancellation-confirmation, keyboard, and accessibility behavior.
- **FR-045**: The existing end-to-end flow MUST keep passing locally, including the idempotent duplicate, cancellation before and after delivery, offline reconnection, and Temporal-unavailable scenarios.

### Key Entities *(include if data involved)*

- **Notification**: An existing scheduled message with a title, body, state, scheduled time, delivered time when present, attempt count, and delivery metadata. The redesign changes how it is presented, not what is stored or returned.
- **Schedule Draft**: The user's in-progress title, message, local date and time, validation state, and retry identity. It exists only in the browser and must survive recoverable errors.
- **Filter State**: The selected status, start date, end date, and whether the list is currently filtered. It must survive errors and reconnections.
- **Connection State**: Whether live updates are connecting, connected, reconnecting, or disconnected, plus the last update time and retry status shown to the user.
- **User Session**: The signed-in identity used by the existing authentication flow. The redesign may display the account and a sign-out action but must not expose tokens or unnecessary personal data.

## Delivery model and roadmap

Delivery is live-only: a notification reaches the browser through the authenticated WebSocket only while the dashboard is open. This is stated in the schedule form so the outcome is predictable.

- **Short term (implemented)**: live delivery updates the list, announces once to assistive technology, shows a top-centered toast with the notification title, and plays a short optional chime. The toast uses the Sileo library (`sileo@0.1.6`) mounted once at the app root. The schedule form explains the dashboard requirement, and technical details show the server's failure reason.
- **Medium term (implemented)**: exhausted retries are split into `undelivered` when no live connection was ever available and `failed` when a push was attempted. Retries run up to 12 attempts with exponential backoff capped at 30 seconds, roughly a four-minute window. Existing rows keep their stored attempt limit; new rows use the new default.
- **Long term (deferred to a follow-up spec)**: email or browser push delivery when the dashboard is closed. Candidate implementations are Resend for transactional email and a GCP service for browser push or transport; both integrations may exist, but exactly one transport is active per deployment through configuration, so a notification is never delivered twice. This requires a channel contract, provider credentials, consent handling, Terraform resources, and delivery-status semantics, and is not implemented in this feature.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A first-time user can schedule a notification from an empty dashboard in under 2 minutes, measured in a moderated usability test with at least 5 participants.
- **SC-002**: 100% of the schedule, filter, inspect, and cancel flow can be completed with the keyboard alone, verified by an automated keyboard test and a manual pass.
- **SC-003**: Automated accessibility scans report zero critical or serious violations on the dashboard's ready, loading, empty, filtered-empty, error, and offline states.
- **SC-004**: Every text, icon, control, and focus indicator meets WCAG 2.1 AA contrast in both supported themes, verified by an automated contrast check with recorded ratios.
- **SC-005**: The production build stays at or below 200 KB of gzip-compressed initial client code and shows its main content in under 2.5 seconds on a simulated 4G connection (Lighthouse mobile "Slow 4G" profile).
- **SC-006**: The primary flow has no horizontal scroll and no clipped content at 360, 375, 414, 768, 1024, and 1440 px, and at 200% zoom.
- **SC-007**: All six required states — loading, empty, filtered-empty, error, offline, and live delivery — are reachable in a demo and covered by an automated or scripted check.
- **SC-008**: A live delivery produces exactly one visible update and one polite screen-reader announcement within 1 second of arrival, with no duplicate announcement for a duplicate message.
- **SC-009**: 100% of cancellation attempts in the test suite require an explicit confirmation, and no test can cancel a notification by activating the destructive action as the default.
- **SC-010**: The existing 63 tests plus the new state, error, keyboard, and accessibility tests pass in one run; the local end-to-end suite reports `E2E PASS` for every existing scenario.
- **SC-011**: Runtime configuration, sign-in, and live delivery behave identically in local development and in the hosted environment, with no server, API-contract, live-delivery, or infrastructure diff.
- **SC-012**: 100% of primary application-owned user-facing copy is Spanish by default and English when selected, and contains no raw server jargon, stack trace, internal delivery name, or internal identifier in the primary view.
- **SC-013**: No secret, token, email address, notification body, or notification title appears in the production bundle, source maps, browser console, or request URLs during the verification flow.
- **SC-014**: Reduced-motion mode removes all non-essential transitions and still completes the primary flow without delay.
- **SC-015**: The design system is documented and every implemented color, type, spacing, radius, shadow, and motion value maps to a named token.
- **SC-016**: Switching between Spanish and English updates 100% of application-owned copy, accessible names, announcements, and date formatting without a reload, with no missing keys or mixed-language fallback, and preserves the draft and filters.

## Assumptions

- The dashboard is private and authenticated; it has no public SEO, landing-page, or content-marketing need. A content-first platform is therefore not justified for this surface.
- The current frontend platform remains in place, and the redesign is delivered as an incremental, reversible in-place refactor that preserves the existing runtime configuration, authentication, request, and live-delivery behavior.
- The existing server response shapes are sufficient for the redesign. No new endpoint or response field is required; the only server changes are the `undelivered` status and the retry-window default documented in "Delivery model and roadmap".
- Activity pagination runs in the browser over the existing list response, keeping the endpoint, payload, and chronological ordering unchanged; the page size is a presentation constant.
- The existing 63 tests describe behavior that must be preserved; tests may be updated only where presentation or copy intentionally changes, and the original behavioral coverage must remain.
- The dashboard follows the operating system theme on first visit and persists an explicit light or dark choice made through the header toggle.
- Spanish is the default interface language and English is available through an explicit switch (User Story 6). Date, time, number, and status formatting follows the selected language while using the user's local time zone.
- The existing third-party sign-in widget does not support runtime localization without being replaced. It remains in place, its container is restyled, and all application-owned sign-in copy is Spanish; replacing the widget is a separate future decision outside this feature.
- System or locally bundled typography is sufficient. No external font, icon font, or blocking third-party stylesheet is required.
- The visual system is Intercom-inspired as documented in `DESIGN.md`: warm cream canvas, white surfaces, charcoal sans typography, hairline row separators, controlled Fin-orange accent, and Phosphor Icons in the duotone weight. The workspace places a compact schedule sidebar beside the activity surface on desktop and stacks them on narrow screens. This is a visual and composition refresh; semantics, copy, behavior, and the 44 px/contrast requirements are unchanged. Control boundaries use the documented 3:1 `line` token instead of the decorative hairline so inputs remain perceivable.
- Modern evergreen browsers are supported; the dashboard requires client-side scripting and does not need a no-script fallback.
- No analytics, tracking, advertising, or experimentation script is added.
- The existing local stack, authentication-disabled local mode, and hosted environment remain the reference environments.

## Out of Scope

- Server behavior, endpoints, payloads, API contract, and error codes, except the approved `undelivered` status and retry-window default in "Delivery model and roadmap".
- Authentication providers, identity configuration, token issuance, and authorization rules.
- Live-delivery protocol, server-side fan-out, and durable orchestration, except the retry-window and terminal-status changes above.
- Infrastructure, deployment configuration, containers, edge serving, and CI/CD.
- Server-side pagination, search, and full-text querying; pagination is a client-side presentation of the existing list.
- Database schema, migrations, retention, and operational runbooks.
- A public marketing site, blog, documentation portal, or SEO strategy.
- A native mobile application or a desktop wrapper.
