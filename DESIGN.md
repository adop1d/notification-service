# DESIGN.md — Notification Dispatch Ledger

**Status**: Approved design direction for `005-frontend-redesign`  
**Date**: 2026-12-08  
**Scope**: The private notification dashboard served by nginx on Cloud Run.  
**Out of scope**: Backend, OpenAPI, authentication providers, WebSocket server, database, Terraform, Kubernetes, Cloud Run, nginx, and the runtime `/config.js` contract.

This document is the durable design reference for the product. It records the audit, the directions considered, the selected system, component behavior, states, accessibility rules, copy, performance constraints, and the QA gate. Implementation must use the named tokens; ad-hoc colors, fonts, spacing, radii, shadows, or motion values are not allowed.

---

## 0. Pre-flight and audit

### Pre-flight findings

| Signal | Finding |
|---|---|
| Framework | React 19.1 + Vite 6.4.6 SPA, served by nginx; no SSR. |
| Font stack | `system-ui` only; the auth card falls back to `Inter, system-ui`. No external font is loaded. |
| Palette | `color-scheme: light dark`, but only three ad-hoc variables (`#d0d7de`, `#57606a`, `#0969da`) plus Canvas/CanvasText. No semantic scale. |
| Motion | None defined; no motion library. |
| Spacing | No token scale; values are written per rule. |
| Design system | None. No `DESIGN.md`, no token file, no component state matrix. |
| Visual evidence | Source audit only; there are no committed visual-regression goldens. The implementation phase must verify the rendered result at the sizes it ships at. |

### Audit of the current dashboard

The UI works and the data path is sound, but it reads as unstyled browser defaults rather than a product.

1. **No product identity or page hierarchy.** There is no page `h1`; section headings are about 1.1 rem and carry equal weight. The user bar, form, filters, and table compete without a clear primary task.
2. **Table-first activity.** Seven columns — Status, Title, Attempts, Scheduled, Delivered, Workflow, Actions — put status before title, expose technical fields, and force horizontal overflow at 360 px. The most important content, the notification title, is third.
3. **States are plain text.** Loading, empty, filtered-empty, and error are single muted paragraphs. There is no skeleton, no empty-state action, no offline banner, and no designed recovery surface.
4. **Live delivery is silent.** No `aria-live` region announces a new or updated notification. New rows appear without focus or announcement.
5. **Cancellation has no confirmation.** A single button cancels immediately. There is no dialog, no safe default, no focus return, and no way to verify which notification is being cancelled.
6. **Form errors arrive late and in English.** Validation runs on submit, messages are generic, fields have no `aria-invalid` or `aria-describedby`, there is no character count, and the success message exposes the raw notification ID, status, and Temporal workflow ID.
7. **Copy is mixed.** The dashboard is English with backend jargon; dates have no timezone indication beyond “(local)”.
8. **Dark mode is declared but not designed.** Hardcoded light colors and saturated status pills do not adapt coherently.
9. **The auth screen is a separate visual world.** A white 420 px card with Inter and a shadow sits in front of a dashboard with no identity.
10. **Accessibility is incidental.** Native focus rings only, no skip link, no landmarks beyond `<main>`, no labeled icon-only controls, and status is largely color-coded.

The redesign keeps the data path and replaces the presentation layer.

---

## 1. Design mode and principles

The dashboard is an **Operate** surface: the visitor completes a task, not a persuasion or reading task. Success is speed, confidence, scanability, and recovery. Brand lives in precise details, not in decoration.

**Principles**

1. **Time is the spine.** Scheduling and delivery are temporal. Timestamps, chronological order, and “what happens next” drive the layout.
2. **One primary action.** Scheduling is the product's core job. The form is visually primary; filters and details are secondary.
3. **State is content.** Loading, empty, filtered-empty, error, offline, reconnecting, and live delivery are designed surfaces, not fallback text.
4. **Editorial restraint.** Warm paper, dark ink, one green accent, fine rules, serif display, mono time. No decorative noise.
5. **Accessible by construction.** Focus, contrast, labels, announcements, and keyboard order are part of the component contract, not a cleanup pass.
6. **Calm under failure.** Errors explain what happened, what to do next, and whether the draft or filters survived. Nothing blocks the primary flow.

**Anti-references** — none of these are allowed:

- Purple/blue AI gradients, glassmorphism, glowing cards, or gradient text.
- Identical rounded cards for every section.
- Decorative emoji, emoji icons, or sticker-like badges.
- Fake browser chrome, fake phone frames, or fake code windows.
- Gratuitous animation, parallax, confetti, bouncing, or looping motion.
- External blocking fonts, icon fonts, or heavy UI kits.
- Raw backend identifiers, stack traces, or English server text in the primary view.

---

## 2. Directions evaluated

### Direction A — Dispatch Ledger (selected)

**Idea**: A well-kept operational logbook. Warm paper, near-black ink, a deep green accent, editorial serif headings, system-sans UI text, mono timestamps. Desktop is a two-column dispatch desk: a scheduling slip on the left, a chronological ledger on the right. Rows are hairline-separated entries, not identical cards. Technical metadata is folded into “Detalles técnicos”.

**Why it fits**: Scheduling is time-based and operational. The direction gives the product a precise, calm identity without images, external fonts, or a new brand name. It supports scanability, status legibility, and a clear primary task. It is budget-friendly: system fonts, inline SVG, CSS only.

**References**: Swiss timetable and ledger typography; railway departure boards; paper dispatch slips; operational logbooks.

**Risks**: Editorial serif can read as “marketing” if overused. Keep it to the wordmark, page title, and section titles; body remains system sans. Avoid faux-paper textures, sepia tint, or vintage ornament.

**Verdict**: Selected.

### Direction B — Signal Room

**Idea**: A dark graphite console with a phosphor green accent, a live signal indicator, and a single-column feed. The connection is the hero; delivery events feel like telemetry.

**Why it could fit**: The product's differentiator is live delivery. A console aesthetic makes the socket state tangible.

**Risks**: Dark-first contrast is harder to verify across all states; the look is a well-worn developer-tool cliché; it weakens the form-first scheduling task; it can read as “monitoring dashboard” rather than “calendar of messages”. It also makes the auth screen and error states harder to integrate.

**Verdict**: Rejected for this redesign. Keep the signal idea as a future dark variant inspiration, not the primary system.

### Direction C — Calm Schedule

**Idea**: A soft light productivity app: generous whitespace, grouped agenda by day, pastel status chips, rounded cards, friendly illustrations.

**Why it could fit**: It lowers anxiety around scheduling and feels approachable.

**Risks**: It collapses into a generic productivity template; day-grouping adds logic and edge cases to the activity list; pastel chips weaken contrast; it has less identity than the ledger direction. It also encourages identical cards, which is explicitly avoided.

**Verdict**: Rejected: generic, more complex, and weaker at the operational job.

### Selection rationale

Direction A wins because it is specific to the product's temporal, operational nature, supports the required states and accessibility, and can be built with the existing stack and budget. It is distinctive without being decorative, and it scales from 360 px to 1440 px without a second layout language.

---

## 3. Visual system

### 3.1 Color tokens

Light is the default. Dark is automatic via `prefers-color-scheme: dark`; there is no manual theme control. All component colors must reference these tokens.

| Token | Light | Dark | Role |
|---|---|---|---|
| `--color-paper` | `#F6F3EC` | `#161512` | page background |
| `--color-surface` | `#FFFDF8` | `#1E1C18` | panels, ledger surface |
| `--color-surface-raised` | `#FFFFFF` | `#26231E` | dialog, raised control |
| `--color-ink` | `#1E1C18` | `#F2EEE5` | primary text |
| `--color-ink-muted` | `#625D53` | `#B8B1A3` | secondary text |
| `--color-ink-subtle` | `#7A7468` | `#948C7D` | tertiary metadata, placeholders |
| `--color-line` | `#D9D2C3` | `#3A362F` | hairline borders |
| `--color-line-strong` | `#B8AE9C` | `#5A5348` | emphasis borders, input borders |
| `--color-accent` | `#1F5C4A` | `#8FD3B8` | primary action, focus, live signal |
| `--color-accent-hover` | `#174A3B` | `#A8E3CB` | primary hover |
| `--color-accent-soft` | `#E3EFE9` | `#243B32` | selected/soft accent, row highlight |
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

**Contrast rule**: use `--color-paper` as the foreground on solid accent and solid danger. In light, the accent is dark green and the paper is near-white; in dark, the accent is light green and the paper is near-black. This keeps both themes readable without a second “on-accent” token.

### 3.2 Measured contrast

Ratios below use the WCAG 2.1 relative-luminance formula. Normal text requires 4.5:1; large text and UI/focus indicators require 3:1.

**Light**

| Pair | Ratio |
|---|---|
| ink / paper | 15.35 |
| ink / surface | 16.73 |
| ink-muted / paper | 5.90 |
| ink-muted / surface | 6.44 |
| accent / surface | 7.69 |
| accent / paper | 7.05 |
| paper / accent (solid button) | 7.69 |
| danger / surface | 7.07 |
| danger / danger-soft | 5.87 |
| warning / warning-soft | 6.11 |
| info / info-soft | 7.38 |
| success / success-soft | 6.62 |
| ink-muted / neutral-soft | 5.35 |
| focus / paper | 7.05 |

**Dark**

| Pair | Ratio |
|---|---|
| ink / paper | 15.77 |
| ink / surface | 14.69 |
| ink-muted / surface | 7.98 |
| accent / surface | 9.86 |
| paper / accent (solid button) | 10.59 |
| danger / danger-soft | 7.06 |
| warning / warning-soft | 7.78 |
| info / info-soft | 7.14 |
| success / success-soft | 6.97 |
| ink-muted / neutral-soft | 6.87 |
| focus / paper | 10.59 |

The implementation must run `npm run check:contrast` and record any new pair in this document. A color pair that is not measured is not approved.

### 3.3 Status color mapping

Status is always text + icon + tint. Color alone never carries meaning.

| Status | Spanish label | Text token | Tint | Icon |
|---|---|---|---|---|
| `scheduled` | Programada | `--color-info` | `--color-info-soft` | clock |
| `sending` | Enviando | `--color-warning` | `--color-warning-soft` | arrow-up-right |
| `delivered` | Entregada | `--color-success` | `--color-success-soft` | check |
| `failed` | Fallida | `--color-danger` | `--color-danger-soft` | alert-triangle |
| `cancelled` | Cancelada | `--color-ink-muted` | `--color-neutral-soft` | slash-circle |
| unknown | Estado desconocido | `--color-ink-muted` | `--color-neutral-soft` | help-circle |

The filter uses the same labels plus “Todas”. The technical details disclosure may show the raw status only as a secondary field; the primary stamp is always the Spanish label.

### 3.4 Typography

**Families**

- `--font-display`: `ui-serif, Georgia, "Times New Roman", serif`
- `--font-ui`: `system-ui, -apple-system, "Segoe UI", sans-serif`
- `--font-mono`: `ui-monospace, SFMono-Regular, Menlo, Consolas, monospace`

No external font request. Display type is roman only; italic headings are forbidden. Italic survives only as body-copy emphasis inside running prose.

**Scale**

| Token | Size | Line height | Use |
|---|---|---|---|
| `--text-xs` | 0.75 rem / 12 px | 1.4 | status stamps, helper labels, technical metadata |
| `--text-sm` | 0.875 rem / 14 px | 1.45 | secondary text, table-like metadata, form hints |
| `--text-base` | 1 rem / 16 px | 1.55 | body, inputs, buttons |
| `--text-lg` | 1.125 rem / 18 px | 1.5 | lead paragraph, item titles on mobile |
| `--text-xl` | 1.375 rem / 22 px | 1.35 | section titles |
| `--text-2xl` | 1.75 rem / 28 px | 1.25 | page title on mobile |
| `--text-3xl` | 2.25 rem / 36 px | 1.15 | page title on desktop |

**Rules**

- Page `h1`: 2.25 rem desktop, 1.75 rem below 640 px. Serif, weight 600, normal style, max 20 characters per line where practical.
- Section `h2`: 1.375 rem serif, weight 600.
- Item `h3`: 1.125 rem UI sans, weight 600.
- Body measure: 60–68 characters. Long notification titles break with `overflow-wrap: anywhere`; they never force horizontal scroll.
- Labels: 0.875 rem UI sans, weight 600, sentence case.
- Timestamps and counts: `--font-mono`, `font-variant-numeric: tabular-nums`.
- Eyebrow: 0.75 rem, weight 600, letter-spacing 0.08em, uppercase, `--color-ink-muted`. Used once above the page title, not on every section.

### 3.5 Space, radii, borders, shadows

**Space scale** (4 pt): 4, 8, 12, 16, 20, 24, 32, 40, 48, 64 px.

| Token | Value |
|---|---|
| `--space-1` | 4 px |
| `--space-2` | 8 px |
| `--space-3` | 12 px |
| `--space-4` | 16 px |
| `--space-5` | 20 px |
| `--space-6` | 24 px |
| `--space-8` | 32 px |
| `--space-10` | 40 px |
| `--space-12` | 48 px |
| `--space-16` | 64 px |

**Radii**: `--radius-xs: 2px` (status stamps), `--radius-sm: 4px` (inputs, buttons, panels), `--radius-md: 8px` (dialog only). No pill-shaped cards; only small circular status dots may use 50%.

**Borders**: 1 px. `--color-line` for separators; `--color-line-strong` for input borders. No thick decorative borders.

**Shadows**: only the dialog uses `--shadow-dialog` (`0 24px 64px rgba(30, 28, 24, 0.24)` in light; `0 24px 64px rgba(0, 0, 0, 0.55)` in dark). Panels and rows have no shadow.

### 3.6 Motion

| Token | Value | Use |
|---|---|---|
| `--motion-fast` | 120 ms | hover, color changes |
| `--motion-base` | 160 ms | dialog enter/exit, disclosure |
| `--motion-slow` | 200 ms | larger surface transitions |
| `--motion-row` | 600 ms | live-delivery highlight fade |
| `--ease-out` | `cubic-bezier(0.2, 0, 0, 1)` | all standard transitions |

Rules:

- Motion confirms state; it never blocks scheduling, filtering, or cancellation.
- No looping animation except a discreet connection indicator while connecting/reconnecting, and only when reduced motion is not requested.
- No parallax, bounce, confetti, or animated gradients.
- `prefers-reduced-motion: reduce` removes row highlights, skeleton shimmer, dialog scale, and connection pulse. State changes remain immediate and legible.

### 3.7 Iconography

- Inline SVG only. Sizes: 16, 20, 24 px. Stroke 1.5 px, `currentColor`, round caps.
- Icons are paired with text except where the icon is the sole control label; then the control needs an accessible name.
- Status icons: clock, arrow-up-right, check, alert-triangle, slash-circle, help-circle.
- Utility icons: chevron-down, x, refresh, wifi-off, user, log-out, calendar, filter, inbox, alert-circle, spinner.
- No emoji, no icon font, no third-party icon package.

### 3.8 Focus

- Focus ring: 2 px solid `--color-focus`, 2 px offset, radius follows the control.
- Focus is never removed without an equivalent visible replacement.
- The ring must remain visible on accent, danger, surface, and paper backgrounds; the measured focus/paper ratios are 7.05 (light) and 10.59 (dark).
- `:focus-visible` is the default; pointer-only focus may be subtler, but keyboard focus is always obvious.

---

## 4. Layout and responsive behavior

### 4.1 Shell

```text
┌──────────────────────────────────────────────────────────────┐
│  Notificaciones                         account · live · out │  header
├──────────────────────────────────────────────────────────────┤
│  Registro de envíos                                          │  page intro
│  Programa un envío y sigue su entrega en tiempo real.        │
│                                                              │
│  ┌──────────────────────┐  ┌───────────────────────────────┐ │
│  │ Programar            │  │ Actividad                     │ │
│  │ notificación         │  │ filters                       │ │
│  │                      │  │ ───────────────────────────── │ │
│  │ title                │  │ 09:00  Título      Programada │ │
│  │ body                 │  │ ───────────────────────────── │ │
│  │ date/time            │  │ 12:30  Título      Entregada  │ │
│  │ [Programar]          │  │ ───────────────────────────── │ │
│  └──────────────────────┘  └───────────────────────────────┘ │
└──────────────────────────────────────────────────────────────┘
```

- Max content width: 1280 px, centered.
- Header: minimum 64 px, hairline bottom border, 24 px horizontal padding on desktop, 16 px on mobile.
- Page intro: eyebrow, `h1`, one-sentence lead. It is not a hero; keep it compact.
- Workspace: CSS Grid, `minmax(320px, 380px) minmax(0, 1fr)`, gap 32–48 px, align start.
- The form is a “dispatch slip”: surface, 1 px border, 4 px radius, 24 px padding. It is the only panel with a strong top rule (2 px accent) to mark the primary action.
- The ledger is a surface panel with a 1 px border and no shadow. Its rows are separated by hairlines, not cards.
- Header and page intro are full-width; the workspace is the only two-column area.

### 4.2 Breakpoints

| Width | Layout |
|---|---|
| 360–639 px | one column; 16 px page padding; form first, ledger second; header wraps account/live into a second line; date inputs stack; no horizontal scroll. |
| 640–1023 px | one column; 24 px page padding; date inputs may sit side by side; ledger rows keep time + content in two columns. |
| 1024–1279 px | two columns; 24 px gap; form 320–360 px; ledger flexible. |
| 1280–1440 px | two columns; 48 px gap; max 1280 px; comfortable whitespace. |

### 4.3 Responsive rules

- No horizontal scrolling in the primary flow at any supported width.
- Long titles, emails, IDs, and workflow names use `overflow-wrap: anywhere; min-width: 0`.
- Touch targets: 44 × 44 px minimum for buttons and controls where the platform allows.
- The ledger row becomes a stacked block below 640 px: time/date first, title and status next, actions last.
- Filters: status full width; “Desde” and “Hasta” stack below 480 px; the clear action remains visible.
- The dialog is `min(480px, calc(100vw - 32px))`; actions stack on small screens with the safe action first.
- At 200% zoom, the layout may switch to the single-column breakpoint; content must remain reachable and not clipped.
- Dark mode uses the same geometry; only tokens change.

---

## 5. Components

### 5.1 Skip link

- First focusable element: “Saltar al contenido principal”.
- Visually hidden until focused; on focus, a small surface panel appears at the top-left with a focus ring.
- Target: `<main id="main-content" tabindex="-1">`.
- Activating it moves focus to main without changing the URL.

### 5.2 App header

**Anatomy**: wordmark (“Notificaciones”, serif, 1.25 rem), account email (truncated, `title` attribute for full value), “Cerrar sesión” ghost button, connection badge.

**Rules**:

- The email is secondary text; it never dominates the header. On mobile, it truncates to one line and the sign-out action remains reachable.
- The wordmark is not a link; there is only one page.
- Header border: 1 px `--color-line`; background `--color-paper`.
- The connection badge is the only live-status affordance in the header.

### 5.3 Connection badge

**Anatomy**: status dot/icon + Spanish label + optional disclosure panel with last-update time and “Reintentar ahora”.

**States**:

| State | Label | Visual | Behavior |
|---|---|---|---|
| `connecting` | Conectando… | hollow dot + subtle pulse (motion allowed) | no retry action; panel explains “Estableciendo conexión en tiempo real.” |
| `connected` | En vivo | filled accent dot + check | panel shows last update and “Las actualizaciones están activas.” |
| `reconnecting` | Reconectando… | rotating refresh icon or hollow dot | panel shows retry count and “Reintentar ahora”. |
| `disconnected` | Sin conexión | slash/wifi-off icon | panel explains what is affected and offers retry. |

- Text always accompanies the icon; color is never the only signal.
- The badge is a button with `aria-expanded` when the detail panel is open.
- The detail panel is not a modal; Escape closes it and returns focus to the badge.
- The offline banner in the main content repeats the critical message; the badge is the compact status, not the only explanation.

### 5.4 Schedule form

**Anatomy**: section heading “Programar notificación”; helper “Se enviará a la hora que elijas.”; title field with counter; message field; date/time field with local-time hint; primary submit; inline success/error notice.

**Fields**:

- **Título**: label + input, `maxlength="200"`, counter `0/200` in mono. Error below the field.
- **Mensaje**: label + textarea, 4 rows, resizable vertically.
- **Fecha y hora (tu hora local)**: `datetime-local`, `min` set to now, hint with the resolved timezone name when available. No seconds; local time is explicit.
- Required fields are marked in the label text (“Título” is implicitly required; add “(obligatorio)” only in the error, not as visual noise).

**States**:

- Default: surface input, 1 px line-strong border, 4 px radius.
- Focus: 2 px focus ring, no border color change required.
- Invalid: danger border + inline message + `aria-invalid="true"` + `aria-describedby`.
- Disabled/busy: submit disabled, label “Programando…”, spinner; fields remain readable but not editable? Keep editable? To preserve draft, disable submit only; fields may stay editable but changes clear the idempotency key. Simpler: disable submit and keep fields enabled; if the user edits mid-flight, the key is cleared and the in-flight response still upserts. Avoid complexity: disable the whole fieldset during submit, then re-enable; the draft is preserved. Busy state should prevent duplicate submission.
- Success: form clears; a `role="status"` confirmation names title and local time; focus moves to the confirmation or the new ledger item. No raw ID, status code, or workflow ID.
- Error: `role="alert"` notice above the submit; draft preserved; retry reuses the same idempotency key.

**Validation** (Spanish, inline):

| Condition | Message |
|---|---|
| Empty title | “Escribe un título.” |
| Title > 200 | “El título no puede superar los 200 caracteres.” |
| Empty message | “Escribe un mensaje.” |
| Empty date/time | “Elige una fecha y hora.” |
| Date/time not in the future | “Elige una fecha y hora futuras.” |
| Invalid range (filters) | “La fecha de inicio debe ser anterior a la fecha de fin.” |

- Submit moves focus to the first invalid field.
- The counter turns danger only when over the limit; otherwise it is muted.
- The form never sends while invalid; no request is made.

### 5.5 Filter bar

**Anatomy**: section heading “Actividad” with a live count; status select; from/to date inputs; active-filter summary; “Limpiar filtros” text button.

**Rules**:

- Status options: Todas, Programada, Enviando, Entregada, Fallida, Cancelada.
- Date range is inclusive and uses the local timezone.
- Invalid range shows an inline message and does not silently empty the list.
- Active filters are summarized in text: “Filtrando: Programadas · 8–14 dic”. The summary is not a substitute for the controls.
- “Limpiar filtros” is a text button with an icon; it is disabled when no filter is active.
- The count reflects the visible list and updates live. Use singular/plural correctly: “1 notificación”, “3 notificaciones”.
- The filter bar participates in keyboard order before the ledger.

### 5.6 Ledger list

**Anatomy**: `<section aria-labelledby="activity-heading">`, a `<ul>` of `<li>` items, each containing an `<article>` with an `h3`.

**Order**: nearest upcoming scheduled notification first; then past notifications by scheduled time descending; delivered/cancelled items remain visible. The list must be predictable and stable; live upserts replace in place without reordering the user's current scroll position.

**Rules**:

- No table. A table forces seven columns and horizontal overflow; the ledger is a list of records.
- Status is the first visual signal after the time; title is the primary text.
- Delivered time is shown only when present; otherwise “Sin entregar”.
- Attempts and workflow metadata live in “Detalles técnicos”.
- The list has no card shadows and no identical floating cards. Rows are hairline-separated.
- Loading, empty, filtered-empty, and error states replace the list body but keep the section heading and filter bar stable.

### 5.7 Notification item

**Desktop anatomy**:

```text
09:00        Título de la notificación              [Programada]   Cancelar
12 dic       Programada para el 12 dic, 09:00
             ▸ Detalles técnicos
```

- **Time column**: mono, tabular numerals, 72–88 px. Date on a second line in muted text.
- **Content**: title `h3`, then a metadata line: “Programada para el {fecha} a las {hora}” or “Entregada el {fecha} a las {hora}”.
- **Status**: stamp with icon + label.
- **Actions**: “Cancelar” only for `scheduled` and `sending`. Busy state “Cancelando…”. No action for delivered, failed, or cancelled.
- **Details**: `<details>` summary “Detalles técnicos”; inside a two-column definition list: Intentos (`2/3` or “Sin intentos”), Entregada (“Sin entregar” or timestamp), Flujo de trabajo (“No disponible” or value, mono, breakable), Identificador (mono, breakable). No raw JSON, no stack traces.
- **Row error**: inline danger text below the metadata; the row remains in place.
- **Row notice**: inline success text after a cancellation; announced once.
- **Highlight**: a live update sets a temporary `--color-accent-soft` background that fades over 600 ms; no size, margin, or position change. Under reduced motion, the highlight is a static 1 px accent outline or no highlight, and the announcement still occurs.

**Mobile anatomy**: time/date line, title, status, metadata, actions stacked; details full width. The cancel button remains at least 44 px tall.

### 5.8 Status stamp

- Inline-flex, 2 px radius, 1 px padding block, 8 px padding inline.
- 0.75 rem, weight 600, uppercase, letter-spacing 0.04em.
- Icon 14 px + 6 px gap + label.
- Background tint and text token from the status mapping.
- No pill radius; the stamp is a small rectangular mark, like a ledger stamp.
- The accessible text is the Spanish label; the icon is `aria-hidden="true"`.

### 5.9 Confirm dialog

**Anatomy**: native `<dialog>`; title “Cancelar notificación”; description naming the title and scheduled time; safe action “Conservar”; destructive action “Sí, cancelar”.

**Behavior**:

- `showModal()`; `aria-labelledby` and `aria-describedby`.
- Initial focus on “Conservar”.
- Tab cycles inside; Shift+Tab reverses; no focus escapes.
- Escape closes without cancelling; focus returns to the cancel trigger.
- The destructive action is never the default and is visually distinct: solid `--color-danger` background with `--color-paper` text.
- While the cancellation request is in flight, both actions are disabled and the destructive action shows “Cancelando…”. The dialog may close after success; focus returns to the updated item or its heading.
- Clicking the backdrop is not a cancel shortcut; the explicit safe action and Escape are the exits.

### 5.10 Skeleton list

- 3 placeholder rows matching the final ledger geometry: time block, title block, metadata block, status block.
- `aria-busy="true"` on the list; visually hidden “Cargando notificaciones…”.
- Static tinted blocks; a subtle shimmer is allowed only when reduced motion is not requested.
- Never show the empty state before the first load resolves.
- The filter bar may render in a disabled/read-only state during initial load; the form remains usable.

### 5.11 Empty state

- Ledger icon, `h2` “Aún no hay notificaciones”, body “Programa la primera y aparecerá aquí.”
- Primary button “Programar una notificación” moves focus to the title field.
- The form remains visible and usable; the empty state does not cover it.
- No illustration, no emoji.

### 5.12 Filtered-empty state

- `h2` “Ninguna notificación coincide con los filtros.”
- Body “Prueba otro estado o rango de fechas.”
- Secondary button “Limpiar filtros”; activating it clears the filters and keeps focus on the filter bar.
- No error styling; this is a valid empty result, not a failure.

### 5.13 Error state

- Alert icon, `h2` “No pudimos cargar las notificaciones.”
- Body “Revisa tu conexión e inténtalo de nuevo. Tus filtros se mantienen.”
- Primary button “Reintentar”; retry preserves filters and the current draft.
- `role="alert"`; the error is also announced assertively.
- If notifications were already loaded, keep them visible and show a non-blocking inline error instead of replacing the list.

### 5.14 Offline banner

- Full-width within main, `--color-warning-soft` background, 1 px warning border, 12–16 px padding.
- Icon + text “Sin conexión en tiempo real. Los cambios se actualizarán al reconectar.”
- “Reintentar ahora” text button.
- While reconnecting: “Reconectando…” with a static or subtle refresh icon.
- On reconnect: banner disappears; polite announcement “Las actualizaciones en vivo se reanudaron.”
- The existing list stays readable; no blanking, no modal.

### 5.15 Inline notice

- Success: `--color-accent-soft` background, accent text/icon, `role="status"`.
- Error: `--color-danger-soft` background, danger text/icon, `role="alert"`.
- Information: `--color-info-soft` background, info text/icon.
- Padding 12–16 px, 4 px radius, 1 px border of the matching tint, icon 16–20 px.
- No auto-dismiss; the message remains until the next action or navigation.
- No close button unless a message can be safely dismissed; avoid adding one for errors.

### 5.16 Live region

- Two visually hidden regions rendered at app root:
  - polite: `aria-live="polite" aria-atomic="true"` for deliveries, cancellation success, reconnect.
  - assertive: `aria-live="assertive" aria-atomic="true"` for actionable errors.
- Announcements are deduped by `notificationId:status` and queued so rapid frames do not overwrite each other.
- Initial list load is never announced as a new delivery.
- Message examples:
  - “«Informe mensual» se entregó.”
  - “«Informe mensual» fue cancelada.”
  - “No se pudo cancelar «Informe mensual»: ya se entregó.”
  - “Las actualizaciones en vivo se reanudaron.”

### 5.17 Auth shell

- Full-page `--color-paper`, centered column, max 420 px.
- Wordmark “Notificaciones” in serif; `h1` “Inicia sesión”; body “Para programar y seguir tus notificaciones.”
- FirebaseUI container restyled to match the system: provider buttons 44 px, 4 px radius, 1 px line-strong border, surface background, system sans, focus ring. Remove the FirebaseUI card shadow and rounded card.
- App-owned loading: “Preparando el inicio de sesión…”.
- App-owned error: “No pudimos iniciar sesión. Inténtalo de nuevo.”
- The third-party provider labels remain English because the npm FirebaseUI build does not support runtime localization. This is a documented limitation; replacing FirebaseUI is out of scope for this feature.
- Auth behavior, providers, popup flow, and local disabled mode are unchanged.

### 5.18 Config error screen

- Full-page paper, centered, max 560 px.
- Wordmark, `h1` “No pudimos iniciar la aplicación”, body “La aplicación no está configurada correctamente. Contacta con quien la administra.”
- `<details>` “Detalles técnicos” contains the raw configuration validation message for operators; no secrets, no endpoint fallback.
- No dashboard shell, no guessed endpoints, no insecure defaults.
- `role="alert"` on the message.

### 5.19 Primitives

**Buttons**

| Variant | Default | Hover | Active | Disabled |
|---|---|---|---|---|
| Primary | accent bg, paper text | accent-hover bg | translateY(1px) | opacity 0.55, not-allowed |
| Secondary | surface bg, ink text, 1 px line-strong | neutral-soft bg | translateY(1px) | opacity 0.55 |
| Ghost | transparent, ink-muted | neutral-soft bg | translateY(1px) | opacity 0.55 |
| Destructive | danger bg, paper text | danger bg, slight brightness | translateY(1px) | opacity 0.55 |

- Min height 44 px; padding 12 px 16 px; radius 4 px; font UI 0.9375 rem, weight 600.
- Loading: spinner 16 px + “Programando…” / “Cancelando…”, disabled.
- Focus ring always visible.

**Inputs and selects**

- Min height 44 px; surface background; 1 px line-strong border; 4 px radius; padding 12 px.
- Text `--color-ink`; placeholder `--color-ink-subtle`.
- Focus ring; invalid border danger + message; disabled neutral-soft.
- Select keeps native keyboard behavior; do not replace it with a custom listbox.
- Date/time inputs keep native pickers; no custom calendar.

**Details disclosure**

- `<summary>` “Detalles técnicos” with a chevron that rotates 90° on open; 160 ms.
- Summary is focusable and has a visible focus ring.
- Content uses a two-column definition list on desktop, one column on mobile.
- No nested interactive controls inside the summary.

---

## 6. State matrix

| State | User sees | Live region | Focus | Recovery |
|---|---|---|---|---|
| Initial loading | Skeleton ledger, stable layout, form usable | none | none stolen | wait |
| Ready | Ledger rows, filters, form | none | normal order | — |
| Empty | Empty state + “Programar una notificación” | none | CTA moves focus to title | schedule |
| Filtered empty | “Ninguna notificación coincide…” + “Limpiar filtros” | none | clear action | clear filters |
| List error | Error state + “Reintentar”; filters preserved | assertive | retry available, focus not stolen | retry |
| Background refresh | Existing rows + subtle progress | none | preserved | wait |
| Schedule validation error | Inline field messages | none (focus moves) | first invalid field | correct field |
| Schedule request error | Inline alert; draft preserved | assertive | stays on form / alert | retry with same key |
| Schedule success | Confirmation with title/time; form cleared | polite | confirmation or new item | — |
| Cancel confirmation | Modal dialog | none | “Conservar” | Escape / safe action |
| Cancel in flight | Dialog busy, actions disabled | none | dialog | wait |
| Cancel success | Row becomes Cancelada | polite | item heading | — |
| Cancel rejected (delivered) | Row refreshes; explanatory notice | assertive | item heading | none; delivery final |
| Offline | Warning banner; list readable | polite once | not stolen | auto retry / manual retry |
| Reconnecting | Badge/banner “Reconectando…” | none until resumed | not stolen | auto retry |
| Reconnected | Banner gone | polite “se reanudaron” | not stolen | — |
| Live delivery | Row highlight + updated state | polite once | not stolen | — |
| Duplicate/malformed frame | No visual change | none | preserved | — |
| Runtime config error | Blocking config screen | assertive | error heading | contact operator |
| Auth loading | Auth shell loading text | none | none | wait |

---

## 7. Interaction rules

- Hover changes color/background only; it never moves layout.
- Active state may translate 1 px; no scale beyond 1.0.
- Focus is immediate; do not animate the ring.
- Disclosure and dialog may animate opacity/transform over 160 ms; reduced motion removes it.
- Row highlight is background-only and fades over 600 ms; no size or position change.
- No animation may delay a request, block a click, or prevent Escape.
- Loading states disable the triggering action only; unrelated controls remain usable.
- Errors do not clear the draft, filters, or the existing list.
- The primary flow has no more than one modal at a time.
- The app never reloads the page for a live delivery or a cancellation.

---

## 8. Accessibility contract

### Standards

- WCAG 2.1 AA for text, large text, UI components, focus indicators, and non-text contrast.
- The full schedule, filter, inspect, and cancel flow works with the keyboard alone.
- Screen-reader announcements are purposeful: polite for non-critical updates, assertive for actionable errors.
- Reduced motion is respected.
- 200% zoom and 360 px width remain usable without clipping or horizontal scrolling.

### Landmarks and headings

- One `<header>` for the app header.
- One `<main id="main-content" tabindex="-1">`.
- One `h1`: “Registro de envíos”.
- `h2`: “Programar notificación”, “Actividad”.
- `h3`: each notification title.
- The form has an accessible name via `aria-labelledby`; the activity list has `aria-labelledby`.
- No heading level skips.

### Keyboard map

| Key | Behavior |
|---|---|
| Tab / Shift+Tab | Move through skip link, header actions, form, filters, ledger details, cancel actions. |
| Enter / Space | Activate buttons, submit, toggle disclosure, open dialog. |
| Escape | Close the connection detail, close the dialog, return focus. |
| Arrow keys | Native select and date/time behavior; no custom interception. |
| Tab inside dialog | Cycle within the dialog only. |

- No positive `tabindex`.
- No keyboard trap outside the intentional modal.
- Skip link is the first focusable element.

### Forms

- Every input has a visible `<label>`; no placeholder-only labels.
- `aria-invalid` and `aria-describedby` connect errors to fields.
- Character count is associated with the title field via `aria-describedby`.
- Submit moves focus to the first invalid field.
- Error text is specific and actionable; no “Invalid input”.

### Status and color

- Status stamp includes text and icon; the icon is `aria-hidden`.
- Connection badge includes text and icon; color is supplemental.
- Focus ring contrast is at least 3:1.
- Disabled controls remain readable; do not rely on opacity alone for meaning.

### Live regions

- The polite region exists from first render, before any update.
- Initial list data is not announced.
- Dedupe by id + status; queue rapid updates.
- Errors use the assertive region only when immediate attention is required; not every toast.
- The live region is visually hidden but not `display: none`.

### Dialog

- Native `<dialog>` with `showModal()`.
- Accessible name and description.
- Safe action first and focused.
- Escape closes; focus returns to the trigger.
- If the trigger disappears after success, focus moves to the updated item heading.

### Testing

- `axe-core` scans on ready, loading, empty, filtered-empty, error, and offline states; `color-contrast` disabled in jsdom.
- `keyboard.test.jsx` covers skip link, tab order, form focus, dialog trap/Escape/return, and keyboard-only cancel/filter.
- `check-contrast.mjs` verifies the token pairs; results are recorded here.
- Manual screen-reader pass: page title, h1, form errors, dialog name/description, delivery announcement.
- Manual 360 px and 200% zoom pass.

---

## 9. Copy system

### Voice

- Spanish, direct, calm, and specific. Second person (“tú”) consistently.
- Verbs first for actions: “Programar”, “Cancelar”, “Reintentar”, “Limpiar filtros”.
- No backend jargon in the primary view: no “workflow”, “Temporal”, “idempotency”, “payload”, “socket”, “WebSocket”, “status code”.
- Technical details may use “Flujo de trabajo”, “Identificador”, “Intentos” inside the disclosure.
- Dates and times are local and explicit: “12 dic, 09:00” + “tu hora local”.
- Errors state what happened, what to do, and whether the draft/filters survived.
- Confirmations state the effect and are not cute or vague.

### Status vocabulary

| Internal | Spanish |
|---|---|
| all | Todas |
| scheduled | Programada |
| sending | Enviando |
| delivered | Entregada |
| failed | Fallida |
| cancelled | Cancelada |
| unknown | Estado desconocido |

### Core strings

| Context | Copy |
|---|---|
| Browser title | `Notificaciones — Registro de envíos` |
| Wordmark | `Notificaciones` |
| Eyebrow | `Registro de envíos` |
| Page title | `Registro de envíos` |
| Page lead | `Programa un envío y sigue su entrega en tiempo real.` |
| Form title | `Programar notificación` |
| Form helper | `Se enviará a la hora que elijas.` |
| Title label | `Título` |
| Message label | `Mensaje` |
| Date label | `Fecha y hora (tu hora local)` |
| Submit | `Programar` |
| Busy | `Programando…` |
| Success | `Notificación programada para el {fecha} a las {hora}.` |
| Activity title | `Actividad` |
| Filter status | `Estado` |
| From | `Desde` |
| To | `Hasta` |
| Clear filters | `Limpiar filtros` |
| Filter summary | `Filtrando: {resumen}` |
| Empty title | `Aún no hay notificaciones` |
| Empty body | `Programa la primera y aparecerá aquí.` |
| Empty CTA | `Programar una notificación` |
| Filtered empty | `Ninguna notificación coincide con los filtros.` |
| Filtered empty body | `Prueba otro estado o rango de fechas.` |
| Load error | `No pudimos cargar las notificaciones.` |
| Load error body | `Revisa tu conexión e inténtalo de nuevo. Tus filtros se mantienen.` |
| Retry | `Reintentar` |
| Offline | `Sin conexión en tiempo real. Los cambios se actualizarán al reconectar.` |
| Reconnecting | `Reconectando…` |
| Live | `En vivo` |
| Disconnected | `Sin conexión` |
| Cancel | `Cancelar` |
| Cancel busy | `Cancelando…` |
| Dialog title | `Cancelar notificación` |
| Dialog body | `¿Cancelar «{título}»? Estaba programada para el {fecha} a las {hora}. Esta acción no se puede deshacer.` |
| Safe action | `Conservar` |
| Destructive action | `Sí, cancelar` |
| Delivered rejection | `Esta notificación ya se entregó y no se puede cancelar.` |
| Details | `Detalles técnicos` |
| Attempts | `Intentos` |
| Delivered at | `Entregada` |
| Workflow | `Flujo de trabajo` |
| Identifier | `Identificador` |
| No delivered time | `Sin entregar` |
| No attempts | `Sin intentos` |
| No workflow | `No disponible` |
| Sign out | `Cerrar sesión` |
| Skip link | `Saltar al contenido principal` |
| Auth title | `Inicia sesión` |
| Auth body | `Para programar y seguir tus notificaciones.` |
| Auth loading | `Preparando el inicio de sesión…` |
| Auth error | `No pudimos iniciar sesión. Inténtalo de nuevo.` |
| Config title | `No pudimos iniciar la aplicación` |
| Config body | `La aplicación no está configurada correctamente. Contacta con quien la administra.` |
| Config details | `Detalles técnicos` |

### Error mapping

| Situation | Primary message |
|---|---|
| Network / status 0 | `No pudimos conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.` |
| 401 / expired session | `Tu sesión ha caducado. Vuelve a iniciar sesión.` |
| 403 | `No tienes permiso para realizar esta acción.` |
| 404 | `No encontramos esa notificación. Actualiza la lista.` |
| 400 cancel / delivered | `Esta notificación ya se entregó y no se puede cancelar.` |
| 429 | `Demasiadas solicitudes. Espera un momento y vuelve a intentarlo.` |
| 5xx | `El servicio no está disponible ahora mismo. Inténtalo de nuevo en unos segundos.` |
| Unknown | `Algo no salió como esperábamos. Inténtalo de nuevo.` |

Raw server text, stack traces, internal delivery names, and internal IDs are never the primary message. Technical details show only safe fields and never tokens, emails, or notification bodies.

### FirebaseUI exception

The existing FirebaseUI 6.1.0 npm package ships English provider labels and does not expose runtime localization. The redesign:

- Translates all app-owned auth copy.
- Restyles the FirebaseUI container and provider buttons to match the system.
- Keeps the provider labels as delivered by the third-party widget.
- Does not replace the authentication widget in this feature.

Replacing FirebaseUI with a localized custom sign-in UI is a separate authentication change. It is recorded as a follow-up, not silently absorbed into this redesign.

---

## 10. Performance contract

**Budget**: initial dashboard JavaScript ≤ 200 KB gzip; LCP < 2.5 s on a simulated 4G connection; no external blocking fonts.

**Baseline** (verified 2026-12-08):

- CSS: 41.59 kB raw / 8.23 kB gzip.
- JS: 725.18 kB raw / 193.73 kB gzip.
- Build: 76 modules; Vite warns about a chunk over 500 kB.

The baseline leaves about 6.27 kB gzip of headroom. The redesign must not rely on that margin.

**Strategy**:

1. **Lazy-load FirebaseUI.** `SignInGate` dynamically imports `frontend/src/auth/firebaseui.js`, which imports FirebaseUI and its CSS. Authenticated dashboard users do not download the widget. The auth screen loads it only when needed.
2. **No new runtime dependency.** `axe-core` is dev-only.
3. **No external fonts or icon fonts.** System serif/sans/mono; inline SVG.
4. **No CSS framework.** Tokens plus component CSS in the existing `styles.css`; keep the CSS payload small.
5. **No animation library.** CSS transitions only.
6. **Stable geometry.** Skeleton rows match final rows; highlights use background/outline; live updates do not shift layout.
7. **Measure in the gate.** `npm run build && npm run check:bundle` sums entry scripts and preloads from `dist/index.html`, gzip, and fails above 200 KB. The auth chunk is reported separately; it must not be hidden inside the dashboard budget.
8. **LCP discipline.** No hero image, no font blocking, no large synchronous work before first paint. The runtime config script is tiny and already external to the bundle.
9. **If the budget fails**: reduce first-load work (defer details, split non-critical UI) before adding a dependency or changing framework.

**Reporting**: record the measured initial JS, CSS, auth chunk, and LCP in the feature evidence. Do not claim the budget without the command output.

---

## 11. Security and privacy

- No new network origin, endpoint, or storage.
- No token, email address, notification title, or notification body in the bundle, source maps, browser console, or request URLs.
- The signed-in email may be displayed because the current UI already does; it must not be logged.
- Error mapping never renders raw server bodies, stack traces, or internal identifiers as the primary message.
- Technical details show only safe fields: status code, attempts, workflow label, notification ID. No tokens, no email, no body.
- The config error screen shows a generic Spanish message; raw validation detail is in a technical disclosure and contains no secrets.
- No analytics, tracking, advertising, or experimentation script.
- Existing nginx security headers, CSP, and Cloud Run configuration remain untouched.

---

## 12. QA checklist

### Design system

- [ ] Every color, font family, spacing, radius, shadow, and motion value maps to a named token.
- [ ] No ad-hoc hex, `rgb()`, `hsl()`, or font-family declaration outside `tokens.css`.
- [ ] No gradients, glassmorphism, identical cards, decorative emoji, fake chrome, or gratuitous animation.
- [ ] Display headings are roman; no italic headings.

### States

- [ ] Loading, ready, empty, filtered-empty, list error, schedule error, cancel error, offline, reconnecting, reconnected, live delivery, duplicate frame, config error, and auth loading are all reachable.
- [ ] Initial load never shows the empty state prematurely.
- [ ] Refresh failure preserves existing rows and filters.
- [ ] Duplicate/malformed frames cause no visual change and no announcement.
- [ ] Live delivery highlights once and announces once.

### Accessibility

- [ ] One main landmark, one `h1`, logical headings, labeled controls.
- [ ] Skip link is first and works.
- [ ] Full schedule/filter/inspect/cancel flow is keyboard-only.
- [ ] Focus visible at 3:1 or better; no focus removal.
- [ ] Dialog traps focus, Escape closes, focus returns.
- [ ] Form errors are programmatically associated; submit focuses the first invalid field.
- [ ] Status is text + icon, not color-only.
- [ ] Polite and assertive live regions behave as specified.
- [ ] axe-core reports zero critical/serious issues on all scanned states.
- [ ] Contrast check passes for every token pair in both themes.
- [ ] 200% zoom and 360 px width remain usable.
- [ ] Reduced motion removes non-essential transitions and blocks nothing.

### Responsive

- [ ] No horizontal scroll at 360, 375, 414, 768, 1024, 1440 px.
- [ ] Long titles, emails, IDs, and workflow names wrap without clipping.
- [ ] Touch targets are at least 44 × 44 px where applicable.
- [ ] Date inputs stack cleanly on small screens.
- [ ] Dialog fits the viewport and actions stack safely.

### Performance

- [ ] Initial dashboard JS ≤ 200 KB gzip.
- [ ] Auth chunk reported separately.
- [ ] LCP < 2.5 s on simulated 4G.
- [ ] No external fonts; no blocking third-party stylesheet.
- [ ] No layout shift from live updates.

### Contracts and privacy

- [ ] `/config.js` shape and HTTPS validation unchanged.
- [ ] Auth behavior, providers, and auth-disabled local mode unchanged.
- [ ] REST payloads and `Idempotency-Key` behavior unchanged.
- [ ] WebSocket URL and bearer subprotocol unchanged.
- [ ] No backend, OpenAPI, WebSocket server, database, Terraform, Kubernetes, Cloud Run, nginx, or Docker diff.
- [ ] No secret, token, email, notification title, or body in bundle, logs, or URLs.
- [ ] Existing 63 tests plus new tests pass.
- [ ] `node e2e/run.mjs` reports `E2E PASS` for every scenario.

### Evidence

- [ ] `npm test` output recorded.
- [ ] `npm run build && npm run check:bundle` output recorded.
- [ ] `npm run check:contrast` output recorded.
- [ ] Lighthouse LCP evidence recorded.
- [ ] Keyboard, screen-reader, 360 px, 200% zoom, and reduced-motion notes recorded.
- [ ] Contract guard output recorded.

---

## 13. Implementation map

| Concern | File |
|---|---|
| Tokens | `frontend/src/styles/tokens.css` |
| Base, layout, components, states | `frontend/src/styles.css` |
| Spanish copy, status labels, announcements | `frontend/src/copy.js` |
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

## 14. Follow-ups

1. **Localize or replace FirebaseUI** if the product requires 100% Spanish provider labels. This is an authentication change, not a dashboard redesign, and needs its own scope, tests, and risk review.
2. **Public content surface**: if a landing page, docs portal, or SEO content appears, evaluate Astro for that separate surface only. Do not migrate the dashboard.
3. **Visual regression**: add screenshot goldens for the six primary states once the redesign stabilizes; the current repository has none.
4. **Theme toggle**: only if user research shows a need. The current design uses automatic dark mode and no manual control.
