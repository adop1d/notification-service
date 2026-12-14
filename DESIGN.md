# DESIGN.md — Notification Dispatch

**Feature**: `005-frontend-redesign`
**Status**: implemented and verified 2026-12-10
**Scope**: dashboard UI only. Backend, API, WebSocket contract, auth flow, and infrastructure are unchanged.

This document is the visual source of truth. Tokens live in `frontend/src/styles/tokens.css`; component CSS lives in `frontend/src/styles.css`. No component may introduce an ad-hoc color, font, spacing, radius, shadow, or duration.

---

## 1. Design intent

**Who**: a person scheduling and tracking notification deliveries. They open the dashboard briefly, often between other tasks, and need to know what is queued, what was delivered, and what failed.

**Job**: schedule a notification, scan the ledger, and cancel a pending send without ambiguity.

**Feel**: calm, warm, and editorial — closer to a well-set product page than an admin template. The interface should feel quiet until status or an error needs attention.

**Focal point**: the scheduling form on the left at desktop, or the first screenful on mobile. The ledger is the secondary surface; status chips and cancellation are the only strong color moments.

### Principles

1. **Structure through space and hairlines**, not heavy borders or shadows.
2. **One accent**: Fin orange marks identity and live energy. It is never body text in light mode.
3. **Charcoal carries action**: primary buttons and focus rings are charcoal in light, warm cream in dark.
4. **Readable first**: every pair is measured; no color pair ships without a ratio.
5. **Motion confirms**, never delays. Reduced motion removes movement and keeps state legible.

---

## 2. Direction

### Selected — Dispatch Desk

An Intercom-inspired reskin of the existing Dispatch Ledger:

- Cream canvas, white floating cards, charcoal typography.
- Sans display and UI type, weight 500, slightly negative tracking.
- Fin-orange dot before the wordmark; orange reserved for identity and the live highlight.
- 8 px controls, 12 px cards, 16 px dialog. Borders only; no card shadows.
- Existing layout, copy, semantics, and behavior stay intact.

### Considered and rejected

| Direction | Why not |
|---|---|
| Original Dispatch Ledger (serif + green) | Warmer than a generic admin panel, but the serif display and green CTA read heavy and dated. |
| Generic SaaS (purple, gradients, pill cards, drop shadows) | Exactly the default look this refresh is meant to avoid; weak hierarchy and decorative color. |
| Literal Intercom marketing system | Built for heroes and product screenshots: 40 px targets, proprietary Saans, no dark mode, and orange text fails contrast. |
| High-contrast terminal | Strong for operators, wrong for occasional schedulers; too dense and cold. |

### Source material

`intercom/DESIGN.md` informed the palette, type posture, card treatment, and restrained accent. It is not copied literally. The accessibility adaptations are documented below.

---

## 3. Visual system

### 3.1 Color tokens

| Token | Light | Dark | Use |
|---|---|---|---|
| `--color-paper` | `#F5F1EC` | `#0F0F0E` | page canvas |
| `--color-surface` | `#FFFFFF` | `#171716` | cards, inputs, rows |
| `--color-surface-raised` | `#FFFFFF` | `#1F1E1B` | dialog, skip link |
| `--color-ink` | `#111111` | `#F5F1EC` | primary text |
| `--color-ink-muted` | `#626260` | `#B8B1A3` | secondary text, metadata |
| `--color-ink-subtle` | `#6F6A63` | `#948C7D` | placeholders |
| `--color-hairline` | `#D3CEC6` | `#2E2C28` | decorative card and row edges only |
| `--color-line` | `#8A8477` | `#7A7468` | structural separators |
| `--color-line-strong` | `#7A7468` | `#8A8477` | input and secondary-button borders |
| `--color-accent` | `#FF5600` | `#FF7A45` | Fin-orange identity dot and live highlight |
| `--color-accent-hover` | `#E64D00` | `#FF9466` | accent hover |
| `--color-accent-soft` | `#FFF0E9` | `#3A2117` | live-row highlight |
| `--color-on-accent` | `#111111` | `#111111` | text on an orange fill |
| `--color-primary` | `#111111` | `#F5F1EC` | primary CTA |
| `--color-primary-hover` | `#000000` | `#FFFFFF` | primary CTA hover |
| `--color-on-primary` | `#FFFFFF` | `#111111` | text on primary CTA |
| `--color-danger` | `#B42318` | `#FF9B9B` | destructive text |
| `--color-danger-soft` | `#FCE8E6` | `#3A1D1D` | destructive tint |
| `--color-warning` | `#7A5200` | `#F2C94C` | sending / warning |
| `--color-warning-soft` | `#FBF0D5` | `#3A3020` | warning tint |
| `--color-info` | `#1E4E79` | `#9CC4E8` | scheduled |
| `--color-info-soft` | `#E4EEF7` | `#243241` | scheduled tint |
| `--color-success` | `#0F6B3F` | `#7EE2B8` | delivered |
| `--color-success-soft` | `#E6F4EC` | `#1E3B2E` | delivered tint |
| `--color-neutral-soft` | `#ECE7DF` | `#2A2722` | neutral chip, hover |
| `--color-focus` | `#111111` | `#FF7A45` | focus ring |
| `--color-backdrop` | `rgba(17,17,17,0.45)` | `rgba(0,0,0,0.65)` | dialog backdrop |

Hairline is decorative. It is not an input boundary and does not need 3:1. Inputs and secondary buttons use `--color-line-strong`.

### 3.2 Measured contrast (2026-12-10)

`npm run check:contrast` checks 15 pairs per theme. **All 30 pass.**

**Light**

| Pair | Ratio | Use |
|---|---|---|
| ink / paper | 16.79 | body |
| ink / surface | 18.88 | card body |
| ink-muted / paper | 5.44 | intro, metadata |
| ink-muted / surface | 6.11 | card metadata |
| danger / surface | 6.57 | error text |
| warning / surface | 6.92 | warning text |
| info / surface | 8.67 | scheduled text |
| success / surface | 6.57 | delivered text |
| on-accent / accent | 5.92 | text on orange fill |
| on-primary / primary | 18.88 | text on charcoal CTA |
| on-danger / danger | 6.57 | text on danger fill |
| focus / paper | 16.79 | focus ring |
| focus / surface | 18.88 | focus ring on cards |
| line / paper | 3.31 | separators |
| strong border / paper | 4.13 | inputs |

**Dark**

| Pair | Ratio | Use |
|---|---|---|
| ink / paper | 17.06 | body |
| ink / surface | 15.95 | card body |
| ink-muted / paper | 9.00 | intro, metadata |
| ink-muted / surface | 8.42 | card metadata |
| danger / surface | 8.90 | error text |
| warning / surface | 11.31 | warning text |
| info / surface | 9.80 | scheduled text |
| success / surface | 11.50 | delivered text |
| on-accent / accent | 7.30 | text on orange fill |
| on-primary / primary | 16.79 | text on cream CTA |
| on-danger / danger | 9.36 | text on danger fill |
| focus / paper | 7.42 | focus ring |
| focus / surface | 6.94 | focus ring on cards |
| line / paper | 4.13 | separators |
| strong border / paper | 5.16 | inputs |

**Status tint pairs** (same WCAG formula): light danger/danger-soft 5.58, warning/warning-soft 6.11, info/info-soft 7.38, success/success-soft 5.80, muted/neutral-soft 4.97. Dark danger/danger-soft 7.58, warning/warning-soft 8.15, info/info-soft 7.14, success/success-soft 7.82, muted/neutral-soft 6.98.

**Rules**

- Orange is never body text on paper or surface in light mode: `#FF5600` on white is 3.19:1.
- Orange is never the light-mode focus ring: use charcoal.
- Status tint pairs (`danger/danger-soft`, `warning/warning-soft`, etc.) are measured separately with the same WCAG formula; they are not substitutes for the checks above.
- A pair that is not measured is not approved.

### 3.3 Status mapping

| Status | Background | Text/icon | Notes |
|---|---|---|---|
| `scheduled` | `--color-info-soft` | `--color-info` | clock icon |
| `sending` | `--color-warning-soft` | `--color-warning` | spinner/arrow icon |
| `delivered` | `--color-success-soft` | `--color-success` | check icon |
| `failed` | `--color-danger-soft` | `--color-danger` | alert icon; push attempted but failed |
| `undelivered` | `--color-danger-soft` | `--color-danger` | alert icon; no live connection during the retry window |
| `cancelled` | `--color-neutral-soft` | `--color-ink-muted` | slash icon |
| `unknown` | `--color-neutral-soft` | `--color-ink-muted` | help icon |

The label is always present in text next to the icon. Labels use sentence case, 12 px, weight 500. Color is never the only signal.

### 3.4 Typography

| Role | Size | Weight | Tracking | Notes |
|---|---|---|---|---|
| Page title | 40 px desktop / 32 px mobile | 500 | −0.03em | sans display |
| Section title | 22 px | 500 | −0.02em | `h2` |
| Row title | 17 px | 500 | −0.01em | `h3` |
| Body / intro | 16–17 px | 400 | normal | 1.5 line-height |
| Label / button | 14–15 px | 500 | normal | controls |
| Meta / status | 12 px | 500 | normal | mono for timestamps and IDs |

- Font stack: `Inter, "Söhne", ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif`. No external font request; if Inter is absent the system sans is used.
- Headings use `text-wrap: balance`; body uses normal wrapping.
- No serif display, no all-caps labels, no more than two weights per view.

### 3.5 Space, radii, depth

- 4 px spacing scale: 4, 8, 12, 16, 20, 24, 32, 40, 48, 64.
- Radii: 4 px chips, 6 px small controls, 8 px inputs/buttons, 12 px cards, 16 px dialog.
- Depth strategy: **borders only**. Cards and rows use `--color-hairline`; inputs and secondary buttons use `--color-line-strong`. No card shadows, no gradients.
- Dialog uses the only shadow: `0 24px 64px rgba(17,17,17,0.18)` in light, deeper in dark.
- Nested radii: card 12 px with 16–24 px padding; dialog 16 px.

### 3.6 Motion

| Token | Value | Use |
|---|---|---|
| `--motion-fast` | 120 ms | hover, color |
| `--motion-base` | 160 ms | disclosure, dialog |
| `--motion-slow` | 200 ms | larger surfaces |
| `--motion-row` | 600 ms | live-delivery highlight fade |
| `--ease-out` | `cubic-bezier(0.23,1,0.32,1)` | entering and interactive |

- No looping animation except the connection pulse while connecting/reconnecting.
- `prefers-reduced-motion: reduce` sets animations and transitions to 0.01 ms, removes the row fade, and leaves a static 1 px outline for the live highlight.
- No parallax, bounce, confetti, or animated gradients.

### 3.7 Iconography

- Phosphor Icons React, `duotone` weight, imported per icon and bundled locally; no icon font, CDN, or runtime fetch.
- 16/20/24 px; `currentColor`; `aria-hidden="true"` by default. The duotone backplate is decorative; the primary glyph carries the meaning.
- Status icons: Clock, ArrowUpRight, Check, Warning, Prohibit, Question.
- Utility icons: CaretDown, X, ArrowsClockwise, WifiSlash, User, SignOut, CalendarBlank, FunnelSimple, Tray, WarningCircle, Info, CircleNotch.
- Icons are paired with text except when the icon is the sole control label; then the control has an accessible name.

### 3.8 Focus

- 2 px solid `--color-focus`, 2 px offset, radius follows the control.
- Light mode focus is charcoal; dark mode focus is orange (`7.42:1` on paper).
- `:focus-visible` is the default. Keyboard focus is never removed.
- Focus remains visible on paper, surface, accent, and danger fills.

---

## 4. Layout and responsive behavior

### 4.1 Shell

- Max content width 1280 px, centered.
- Header: 64 px, hairline bottom border, 16 px horizontal padding on mobile, 24 px on desktop.
- Theme toggle: 44 px square in the header user bar; Sun/Moon duotone icon; accessible Spanish name announces the target theme; choice persists in `localStorage` and is applied before paint via `data-theme`.
- Page intro: 40 px title, one muted sentence, 32 px below.
- Workspace: one column below 1024 px; at ≥1024 px a 320–380 px schedule sidebar sits beside the activity surface, gap 32 px, align start.
- The schedule form is compact in the sidebar and stacks its fields; between 900 and 1023 px it sits full width above the activity and splits into `minmax(0,1.2fr) minmax(260px,0.8fr)`.
- Activity (filters + ledger) fills the remaining width. The DOM order stays scheduling first, activity second.

### 4.2 Breakpoints

| Width | Behavior |
|---|---|
| < 640 px | single column; 16 px page padding; row padding 16 px; title 32 px; compact two-row header |
| 640–899 px | single column; 24 px page padding; filter fields two-up; form fields stacked |
| ≥ 900 px | schedule fields split into details/when columns; activity still full width |
| ≥ 1024 px | schedule form becomes a compact 320–380 px sidebar beside the activity; its fields stack again |
| ≥ 1200 px | filter bar: status 160 px + two date fields + clear action |

### 4.3 Responsive rules

- No horizontal overflow at 320, 360, 375, 414, 768, 1024, or 1440 px.
- `.app` and `.workspace` use `minmax(0, 1fr)` so long content cannot force the grid wider than the viewport.
- Long titles wrap with `overflow-wrap: anywhere`.
- Date inputs stack before they squeeze; no field is narrower than 44 px.
- All interactive targets are at least 44 × 44 px.
- Dialog width is `min(480px, calc(100vw - 32px))`; actions wrap.

---

## 5. Components

### 5.1 Skip link

- First focusable element; 44 px; white surface; charcoal text.
- On activation moves focus to `<main id="main-content">` without changing the URL hash.

### 5.2 Header and connection

- One bar: Fin-orange 8 px dot and wordmark on the leading edge; account and preference controls grouped at the trailing edge; live status last.
- Account label truncates at 220 px on desktop; on narrow screens it takes the remaining row width and truncates instead of pushing controls out.
- Language switch: two 44 px options `ES` / `EN` in a hairline segmented group. Visible abbreviations are paired with the full accessible name (`Español` / `English`) and `aria-pressed` exposes the active language.
- Theme control: 44 px button with Sun/Moon duotone icon plus the short target-mode label (`Oscuro` in light, `Claro` in dark); its accessible name announces the target theme. Below 640 px the label is hidden and the icon carries the accessible name.
- Sign-out is a text button on desktop and an icon-only 44 px button with the accessible name `Cerrar sesión` / `Sign out` below 640 px.
- Connection badge: 44 px; icon and text. The healthy state is unfilled — green icon and label without a colored chip — while connecting/reconnecting/disconnected keep their tinted chip. It opens a white 12 px panel with hairline border when activated and stays in the header at every width.
- Below 640 px the bar uses two compact rows: 17 px wordmark and live status first; account and preferences second. No control drops below 44 px and no horizontal scrolling appears.
- No uppercase, no letter-spacing on badges.

### 5.3 Page intro

- One `h1`, one muted sentence. No eyebrow, no hero, no decorative illustration.

### 5.4 Schedule form

- White card, 12 px radius, 24 px padding, hairline border.
- At ≥1024 px the form is a 320–380 px sticky sidebar beside the activity list with 20 px padding; its fields stack in one column so it stays compact instead of spanning the workspace. It stays 16 px from the viewport top while the activity scrolls and scrolls internally only when the viewport is shorter than the form. Below that width it sits above the list and may use two columns from 900 px.
- Labels 14 px/500; inputs 44 px, 8 px radius, `line` border (3:1); card edges use the decorative hairline.
- Helper text and character count in muted 12 px.
- Submit is full width, charcoal, white text, 44 px.
- Validation: red border + red text + `aria-describedby`; first invalid field receives focus.
- A delivery-channel select appears only when the user has an active external destination; otherwise the form schedules `websocket` and explains that delivery needs the panel open.

### 5.4a Delivery preferences

- Sits above the schedule form as a compact card with one heading, a muted intro, and one row per channel.
- Each row shows the channel name, the masked destination (`a***@example.com`, `***last6`), and a single 44 px enable/disable button; disabled buttons carry the reason in helper text or `title`.
- Email opt-in requires the verified identity and is never a free-form recipient field. Push opt-in explains the browser permission prompt and stays disabled when the deployment has no public FCM config.
- Failures use the same red inline alert and stable copy as the rest of the form; no raw provider response or full address is rendered.

### 5.5 Filters

- White card, 12 px radius, hairline border, 16 px padding.
- Fields 44 px; labels 14 px/500; clear action is an underlined charcoal text button, 44 px high.
- Filter errors are red text beneath the relevant field.

### 5.6 Ledger rows

- The activity region is one white surface on the paper canvas, 12 px radius, hairline border, with rows separated by 1 px hairlines. This is a hairline-separated list, not a grid of floating cards.
- Row anatomy, top to bottom:
  1. Title and status chip on one row (status chip trailing; wraps under the title only when needed).
  2. Optional body preview: two-line clamp, muted, never the full body on the row.
  3. One footer band above a hairline: metadata on the leading edge and actions on the trailing edge.
  4. Metadata starts with the channel label, then inline labeled values: a small duotone clock before "Programada para" plus local date/time; a duotone check-circle before "Entregada el" plus local date/time when present. Mono, tabular numerals; icons are decorative and must not replace the labels.
  5. Actions are the "Detalles técnicos" disclosure followed by cancel; they wrap below the metadata on narrow screens.
- Padding 16 px (20 px at ≥640 px); row minimum content width 0; long unbroken titles and bodies wrap instead of scrolling.
- Cancel is a red ghost button with `danger-soft` hover; it remains 44 px.
- Live highlight uses `accent-soft` with a 3 px inset leading edge; reduced motion uses a static orange outline.
- Attempts, identifiers, and error reasons stay inside the disclosure; disclosure summary is 44 px and metadata uses a two-column `dl` with mono values.

### 5.7 Dialog

- Native `<dialog>`; white/raised surface; 16 px radius; max 480 px; backdrop.
- Accessible name and description; focus moves to the safe action; Tab is contained; Escape closes; focus returns to the trigger.
- Confirm action is red; cancel is a secondary outline button.

### 5.8 States

- Loading: skeleton card, hairline rows, no shimmer under reduced motion.
- Empty: icon, title, explanation, charcoal primary action.
- Filtered empty: no action, guidance only.
- Error: danger tint and red heading; retry is a secondary button.
- Offline: inline notice with warning tint; no layout shift.

### 5.9 Auth shell

- White card, 16 px radius, hairline border, no shadow.
- Inter/system sans, charcoal heading, muted copy.
- FirebaseUI labels may remain English until localization is scoped separately.

### 5.10 Localization

- Spanish is the default; English is available through the header toggle with no reload.
- `frontend/src/copy.js` holds `CATALOGUES.es` and `CATALOGUES.en` with identical keys; every application-owned string, status label, placeholder, validation message, accessible name, and live announcement comes from the active catalogue.
- The choice persists in `localStorage` under `locale`; the provider updates `<html lang>` and the document title.
- Switching preserves the draft, filters, open dialog, connection state, and focus position.
- Dates and times use the active locale (`es` / `en`) with the user's local time zone.
- Third-party FirebaseUI provider labels remain English; the application-owned auth shell stays Spanish and is documented as an exception.

### 5.11 Live delivery feedback

- A live delivery updates the ledger row in place, announces once in the polite live region, and shows a top-centered toast for about 6 seconds with the localized "Notificación entregada" title and the notification title as its description.
- Toast fill is charcoal `#111111` with light text in both themes; it must not cover the header controls and must be dismissible.
- A two-note Web Audio chime (880 Hz and 1174.66 Hz, about 0.18 s each) plays when the browser permits audio. Blocked or unavailable audio is ignored; the toast and live region remain the primary signals.
- The schedule card states that delivery is live and requires the dashboard to stay open.
- Terminal failures expose the server reason under "Detalles técnicos": `undelivered` means no live connection for the whole retry window, `failed` means a push was attempted and failed.
- Implementation: toasts use the Sileo library (`sileo@0.1.6`), mounted as `<Toaster>` once in `App.jsx`; it is the only new UI dependency for this feature. Sileo's default white fill is overridden with `fill: '#111111'` at the call site and the text color is fixed light `#f5f1ec` in `styles.css`.

### 5.12 Pagination

- Page size is 8 filtered notifications.
- Controls sit directly under the card grid: previous icon button, numbered page buttons, next icon button, and a polite status line "Página X de Y · A–B de N".
- Numbered buttons collapse to first, current neighbours, and last with ellipsis when the filtered result exceeds 7 pages.
- Current page uses the charcoal primary fill; other pages are outline buttons; disabled previous/next stay visible and are not focusable.
- Buttons are at least 44 px. Below 480 px the range moves above the centered controls and aligns right, so it reads as a caption instead of an orphan below the buttons. Changing filters or account resets to page 1; the page is clamped when results shrink; live updates never change the page.
- Pagination is client-side over the existing list response; no server contract changes.

---

## 6. Accessibility contract

- One `<main>`, one `h1`, logical heading order, list semantics for the ledger.
- Skip link first; logical focus order; visible focus ring on every control.
- All inputs have labels; errors are associated with `aria-describedby`; first invalid field is focused.
- Dialog: accessible name/description, focus trap, Escape, focus return.
- Politeness: routine updates are `polite`; errors are `assertive`; duplicate frames announce nothing.
- Live delivery announces once within 1 second; duplicate frames do not announce. The toast is supplementary and uses `aria-live="polite"`; the chime is optional.
- Reduced motion is honored.
- No horizontal scroll at 320 px or at 200% zoom.
- Status has a text label and icon; color is supplementary.
- Language switch is a labeled group with `aria-pressed`; `lang` and the document title follow the active language.
- Pagination exposes a named navigation region, disables only the unavailable direction, marks the current page, and announces the page change once.
- Switching language announces nothing implicitly and preserves focus, draft, filters, and any open dialog.

---

## 7. Privacy

- No secret, token, email, notification title, body, user id, or workflow id in the bundle, source maps, logs, or request URLs.
- Notification content travels only in the REST body; the socket URL carries only the user id.
- No analytics or tracking script.
- No source maps in production.

---

## 8. Performance

- Entry budget: 200 KB gzip. Current entry: **76.92 KB gzip** (index JS 72.69 + CSS 4.13 + runtime config 0.10). Vite reports CSS as 4.23 KB; `check:bundle` is the gate value.
- App chunk: **19.53 KB gzip** (theme toggle, language switch, Phosphor icons).
- Auth chunk: **45.67 KB gzip**, lazy and reported separately.
- Build: 134 modules; no external blocking asset.
- Fonts: system/Inter fallback; no network request.
- Lighthouse (2026-12-10, mobile slow 4G): **LCP 1.0 s**, FCP 1.0 s, CLS 0, TBT 110 ms; performance 0.99 and accessibility 1.00 on the reskin. Gate passes.

---

## 9. QA checklist

- [X] No backend, OpenAPI, WebSocket server, database, Terraform, Kubernetes, Cloud Run, nginx, or Docker diff.
- [X] No secret, token, email, notification title, or body in bundle, logs, or URLs.
- [X] Frontend tests pass (18 files, 149 tests).
- [X] `node e2e/run.mjs` reports `E2E PASS` for every scenario after the reskin.
- [X] Contrast: 30/30 pair checks pass.
- [X] Build: 134 modules; entry within budget.
- [X] Responsive: 320–1440 px, no overflow; targets ≥ 44 px.
- [X] Keyboard and accessibility tests pass.
- [X] Reduced-motion emulation passes.
- [X] Lighthouse re-run after the reskin: LCP 1.0 s, TBT 110 ms, accessibility 1.00.
- [X] Manual screen-reader and 200% zoom pass after the reskin (T062a): VoiceOver covered skip link, form error, dialog, and live announcement; 200% zoom showed no content loss (user, 2026-12-10).
- [ ] Moderated usability test with 5 participants (T067a).
- [ ] Hosted-environment parity (T072a).

---

## 10. Implementation map

| Concern | File |
|---|---|
| Tokens | `frontend/src/styles/tokens.css` |
| Base, layout, components, states | `frontend/src/styles.css` |
| Spanish and English copy catalogues | `frontend/src/copy.js` |
| Locale provider, persistence, document lang/title | `frontend/src/i18n.jsx` |
| Language switch | `frontend/src/components/LanguageSwitcher.jsx` |
| Date/time, placeholders, filter summary | `frontend/src/format.js` |
| Error mapping | `frontend/src/errors.js` |
| Announcement queue/dedupe | `frontend/src/useAnnouncements.js` |
| Socket status/retry contract | `frontend/src/useNotificationSocket.js` |
| Header and connection | `frontend/src/components/AppHeader.jsx`, `ConnectionBadge.jsx` |
| Scheduling | `frontend/src/components/ScheduleForm.jsx` |
| Filters | `frontend/src/components/FilterBar.jsx` |
| Ledger | `frontend/src/components/NotificationList.jsx`, `NotificationItem.jsx` |
| Dialog | `frontend/src/components/ConfirmDialog.jsx` |
| States | `SkeletonList.jsx`, `EmptyState.jsx`, `ErrorState.jsx`, `InlineNotice.jsx` |
| Config failure | `frontend/src/components/ConfigErrorScreen.jsx` |
| Icons | `frontend/src/components/icons.jsx` |
| Auth shell | `frontend/src/auth/SignInGate.jsx`, `firebaseui.js`, `firebaseui-theme.css` |
| Bundle budget | `frontend/scripts/check-bundle-budget.mjs` |
| Contrast | `frontend/scripts/check-contrast.mjs` |
| Tests | `frontend/tests/*` |

---

## 11. Follow-ups

1. Run the moderated usability test and hosted-parity check before claiming release evidence; the reskin and manual accessibility pass are complete.
2. Localize or replace FirebaseUI if provider labels must be Spanish; separate auth scope.
3. Add screenshot goldens once the visual system stabilizes.
4. Theme toggle is implemented: header control, persisted preference, system default, and pre-paint application.
5. If marketing pages appear later, evaluate Astro for that separate surface only.
6. Composition pass: revisit page hierarchy and workspace proportions only with a separate scope, tests, and accessibility evidence.
