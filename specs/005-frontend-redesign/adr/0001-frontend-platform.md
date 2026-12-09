# ADR 0001: Frontend Platform for the Dashboard Redesign

- **Status**: Accepted
- **Date**: 2026-12-08
- **Feature**: `005-frontend-redesign`
- **Decision**: Keep React 19 + Vite 6 and redesign the dashboard in place. Do not migrate the dashboard to Astro.

## Context

The notification dashboard is a private, authenticated, real-time operational surface. A signed-in user schedules notifications, filters and inspects existing ones, and cancels before delivery. Live delivery arrives over an authenticated WebSocket. The application is served as a static SPA by nginx on Cloud Run, and it reads deployment-specific settings from a runtime `/config.js` file before the React bundle starts.

The redesign request is visual and interactional: stronger hierarchy, a designed system, complete states, responsive behavior, keyboard support, WCAG AA contrast, Spanish copy, and measurable performance. The backend, OpenAPI, authentication, WebSocket protocol, runtime configuration contract, and infrastructure are explicitly out of scope.

Two platform options were evaluated:

1. Redesign the existing React 19 + Vite 6 application in place.
2. Migrate to Astro with React islands.

## Decision

**Option 1 is accepted.** The dashboard remains a React 19 + Vite 6 SPA. The redesign is delivered as an incremental, reversible refactor of components, styles, and frontend tests. No framework migration, no server-side rendering, no new hosting surface, and no new runtime dependency.

**Option 2 is rejected for this dashboard.** Astro is a strong fit for content-first, public, SEO-sensitive sites. This surface has none of those needs: it is private, authenticated, real-time, and task-oriented. Astro's islands would add a second rendering model around code that must share one authentication session, one WebSocket connection, one runtime configuration object, and one focus/announcement model. That complexity buys no user-visible benefit for a dashboard and increases the regression surface across `/config.js`, auth, WebSocket, nginx, and Cloud Run.

Astro is not rejected for the product forever. If a public landing page, documentation portal, or content surface appears later, Astro should be evaluated **for that separate surface only**, with its own build and deployment path. It should not absorb the dashboard.

## Options and Criteria

| Criterion | Option 1: React/Vite in place | Option 2: Astro + React islands | Assessment |
|---|---|---|---|
| Real SEO/content need | None; the dashboard is private and authenticated | Astro's main advantage does not apply | Option 1 |
| Operational complexity | Existing build, nginx, Cloud Run, and `/config.js` unchanged | New framework, new build output, new routing/rendering model, likely new nginx/Cloud Run assumptions | Option 1 |
| nginx / Cloud Run compatibility | Proven by the current deployment | Requires re-validating static output, fallback routing, headers, and runtime config injection | Option 1 |
| Runtime `/config.js` compatibility | Already loaded before the bundle; unchanged | Must preserve the external script before hydration and ensure islands do not race config/auth | Option 1 |
| Auth and WebSocket sharing | One React tree, one provider, one socket hook | Islands must share auth/socket state across hydration boundaries or accept duplication | Option 1 |
| Incremental effort | Component/token refactor; each story is independently shippable | Migration plus redesign; higher upfront cost and a larger rollback surface | Option 1 |
| Performance | 193.73 KB gzip baseline; lazy-load FirebaseUI to create headroom | Astro could ship less JS for content pages, but the dashboard's interactive surface still needs React and the real-time client | Option 1 for this surface |
| Regression risk | Contained to frontend presentation and tests | Cross-cutting migration risk across auth, config, WebSocket, deployment | Option 1 |
| Reversibility | Revert frontend commits; no infrastructure rollback | Reverting a migration is a second migration | Option 1 |

## Consequences

### Positive

- The redesign can ship story by story without touching deployment or authentication.
- `/config.js`, Identity Platform, FirebaseUI, the REST client, and the WebSocket subprotocol keep their current behavior and tests.
- The performance budget is addressable inside the existing bundle: no new runtime dependency, system fonts, inline SVG, and a lazy FirebaseUI chunk for the authenticated dashboard.
- Rollback is a frontend revert, not an infrastructure or framework rollback.
- The team keeps one mental model for state, focus, and live announcements.

### Negative / Accepted trade-offs

- The existing Vite SPA does not provide Astro's content-authoring or static HTML advantages. This is acceptable because the dashboard has no public content.
- The FirebaseUI widget remains a third-party English-labeled surface in an otherwise Spanish UI. The npm build does not support runtime localization; replacing it would be an authentication-UI change and is outside this feature. App-owned sign-in copy is Spanish and the widget container is restyled.
- The dashboard remains a client-rendered SPA. LCP depends on the initial JS/CSS payload and the runtime config fetch; the plan addresses this with a strict budget and a lazy auth chunk.

### Follow-ups

- If a public product site or documentation portal is funded, evaluate Astro as a separate surface with its own SEO, content, and deployment requirements.
- If localizing the sign-in widget becomes mandatory, evaluate a custom Firebase Auth UI or a localized FirebaseUI build as a separate authentication feature. Do not smuggle that change into this redesign.
- Revisit the platform decision if the dashboard gains public, indexable content or a server-rendered requirement that React/Vite cannot meet without disproportionate complexity.

## Migration Strategy

The chosen migration is **in-place and incremental**:

1. Land design tokens and shared presentation primitives without changing the data path.
2. Replace one region at a time (schedule form, activity ledger, states, connection, accessibility).
3. Keep `frontend/src/api.js`, `frontend/src/config.js`, `frontend/src/auth/AuthProvider.jsx`, and the WebSocket wire contract unchanged.
4. Keep the existing tests green at every slice; update assertions only where copy or presentation intentionally changes.
5. Verify `/config.js`, auth-disabled local mode, hosted auth, and WebSocket behavior in local and Cloud Run environments.
6. If the feature must be rolled back, revert the frontend commits; no server, config, or infrastructure rollback is required.

**Reversibility**: the feature adds no server contract, no database migration, no infrastructure resource, and no auth configuration. The only durable external artifact is documentation (`DESIGN.md` and this ADR).

## Compliance

- No backend, OpenAPI, WebSocket server, authentication provider, database, Terraform, Kubernetes, Cloud Run, nginx, or Docker change.
- No new runtime dependency.
- No secret, token, email address, or notification content in the bundle, logs, or URLs.
- The existing 63 tests remain behaviorally covered; the E2E scenarios remain unchanged.
