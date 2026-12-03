# Frontend architecture (Task 05)

FitCore uses React 19.2.4, Vite 8.0.3 and JavaScript. Task 05 replaces component-state page switching with React Router and consolidates account state and layouts. It preserves all 18 existing pages and the Task 04 backend API contracts. Backend authorization remains the security boundary.

## Routing and page inventory

`main.jsx` mounts one `BrowserRouter`. `App.jsx` mounts one `AuthProvider` and `AppRoutes`. Routes use browser history, nested layouts and `Outlet`; navigation never depends on a page-selection state variable.

| URL | Existing page / purpose | Access |
| --- | --- | --- |
| / | Redirect to login or the server-derived role dashboard | All |
| /login | Login | Anonymous only |
| /signup | SignUp | Anonymous only |
| /member/dashboard | Dashboard | CLIENT |
| /member/profile | Profile, including post-signup completion | CLIENT |
| /member/membership | Subscription offers and activation | CLIENT |
| /member/classes | Schedule | CLIENT |
| /member/bookings | Bookings and cancellation | CLIENT |
| /member/trainers | Trainers and coaching requests | CLIENT |
| /member/workout | Workout: assigned plan and existing generic-plan display | CLIENT |
| /trainer/dashboard | TrainerDashboard | ANTRENOR |
| /trainer/clients | TrainerClients, pending decisions and accepted clients | ANTRENOR |
| /trainer/plans | TrainerPlans, creation and retrieval | ANTRENOR |
| /trainer/classes | TrainerClasses, own class management | ANTRENOR |
| /admin/dashboard | AdminDashboard, existing mock data | ADMIN |
| /admin/users | AdminUsers, existing mock display/actions | ADMIN |
| /admin/subscriptions | AdminSubscriptions, live offer management | ADMIN |
| /admin/notifications | AdminNotifications, existing mock controls | ADMIN |
| /admin/reports | AdminReports, existing mock reports | ADMIN |
| /forbidden | Access-denied feedback and own-dashboard link | Authenticated |
| Any unmatched URL | NotFound and login/own-dashboard link | All |

The group URLs `/member`, `/trainer` and `/admin` redirect through their role guard to the corresponding dashboard. There are no payment, exercise-library, equipment, progress or other future-feature routes.

`RequireAuth` withholds protected contents while initialization is pending. A confirmed 401 redirects to `/login`; an unavailable backend shows an explicit retryable initialization error at the requested URL. `RequireRole` requires the exact trusted server role. ADMIN has no member/trainer bypass. `PublicOnly` redirects authenticated visitors to their role dashboard. Registration alone carries a one-use, in-memory transition to `/member/profile`, consumed when Profile mounts.

Login uses fixed role dashboard destinations. No return-to URL is implemented or trusted; query parameters cannot supply external destinations. Wrong-role access uses `/forbidden` with a fixed authorized-dashboard link. Unknown routes do not create speculative pages.

## Account state and asynchronous operations

`auth/AuthProvider.jsx` is the sole frontend owner of the current account. Its context exposes:

- `account`, derived `role` and `authenticated`;
- `status` (`loading`, `authenticated`, `anonymous`, `error`), `pending`, initialization error and a dismissible notice;
- `login`, `register`, `logout`, `refreshAccount`, `updateProfile` and notice/onboarding completion helpers.

`useAuth` reads this context and rejects use outside its provider. Account objects only enter through successful server account responses. Startup restores `GET /api/auth/me`; the HttpOnly server session remains authoritative. Legacy `user`/`userId` keys are removed from both browser storage areas. No account, role, credential, token or session identifier is written to browser storage.

Account HTTP operations are serialized, preventing an older login from reaching the server after a requested logout/new login. Generations, account-read sequence numbers, cancellation and mounted checks prevent late responses from restoring an old identity or replacing a later profile response. A queued logout is honored even if a newer login intent exists. Cleanup aborts initialization and removes the API subscription, including React StrictMode's setup/cleanup cycle.

A successful profile response updates the provider, sidebar and dashboard together. Form fields remain local editable drafts, not an independent authenticated account. Business datasets remain page-local. The shell's account key remounts protected page state when the account changes.

A network failure does not prove logout: known identity remains with feedback; failed initial restoration uses the separate error state. Failed server logout retains the known account and a retryable message. Confirmed current-session 401 invalidates account state. Ordinary 403 shows permission feedback without clearing identity.

## One API client, session cookies and CSRF

`frontend/api.js` retains one Axios instance, `baseURL: '/api'` and `withCredentials: true`. It does not own an account cache or import React/provider code. `subscribeToApiEvents` exposes unauthenticated/forbidden notifications with an unsubscribe function. Interceptors are installed once at module initialization, not per component mount.

Transport-only session revision numbers suppress stale-session errors and cancel unsafe requests waiting for CSRF after an account change. CSRF tokens remain in memory. The existing CSRF endpoint and header contract are retained; login/logout/account changes clear cached CSRF state. Only `403 CSRF_INVALID` retries once with a renewed token. Ordinary failed mutations do not automatically retry. Abort/stale responses do not emit authentication failures.

Account responses remain safe DTOs; booking sends `{clasaId}`, coaching sends target `{trainerId}` and plans send `{clientId,tipPlan,exercitii}`. Task 06 replaces floating offer prices with integer `pretBani`, `moneda: 'RON'` and structured entitlements. Local acquisition sends only `{tipId}` to `/abonamente/local/acquire`; renewal/replacement/ending use explicit local-only contracts. Actor identity, terms and timestamps come from the server. See [membership lifecycle](membership-lifecycle.md) for the current contracts and migration from Task 04's membership API.

The Vite dev and preview proxy retains the endpoint boundary `^/api(?:/|$)` and local backend target `http://127.0.0.1:8081`. This boundary also prevents the existing frontend `/api.js` module from being treated as an API endpoint.

## Shared layout, navigation and feedback

`PublicLayout` preserves the authentication container and branding. `AppShell` supplies one sidebar, main content, skip link, session notices and route outlet for all roles. `navigation.js` defines only the actual role paths, original labels, role names and mock-admin indicators.

Sidebar uses semantic `Link`/`NavLink`, active styling and `aria-current="page"`, server account name/role, and one server-backed logout handler. Buttons are used for actions. Existing page cards, tables, controls, colors and styling remain; small global additions support anchor semantics, focus, feedback and skip navigation.

The four existing mock administrator pages carry an explicit demonstrative-page notice. Live subscription management does not carry this notice. Routing does not make placeholder actions operational.

Shared feedback consists of `LoadingState`, `EmptyState`, `InlineAlert` and `ErrorState`. Loading/success use status semantics; failures use alert semantics. Errors are human-readable and retryable where appropriate; a failed dataset is never rendered as a successful empty result.

`useAsyncResource` handles page-local loading/data/error state, reload, cancellation and stale-read protection. `useFeedback` manages local mutation success/error notices. These hooks are not global stores or business caches. Existing business algorithms and mutation targets are preserved.

## Organization

All 18 existing business/authentication pages remain at their original paths in `src/pages`; no file moves were necessary. Added responsibilities are scoped as follows:

~~~text
frontend/
  api.js
  src/
    app/routing/  AppRoutes.jsx, navigation.js, AppRoutes.test.jsx
    auth/         AuthContext.js, AuthProvider.jsx, useAuth.js, RouteGuards.jsx,
                  AuthProvider.test.jsx
    components/   Sidebar.jsx
      layout/     PublicLayout.jsx, AppShell.jsx
      feedback/   Feedback.jsx
    hooks/        useAsyncResource.js, useFeedback.js
    pages/        Existing 18 pages; Forbidden.jsx, NotFound.jsx
    test/         setup.js, mockApi.js, api.test.js
~~~

No unused placeholder directories, additional state library or UI library were introduced. Obsolete navigation callbacks, duplicated shells, module account cache and lint suppressions were removed.

## Dependencies and tests

New direct dependencies are pinned exactly and recorded in the lockfile:

| Package | Version | Purpose |
| --- | --- | --- |
| react-router | 7.18.7 | Browser URL routing and nested guards/layouts |
| vitest | 5.1.2 | Vite-compatible test runner and CI reporting |
| @testing-library/react | 16.3.3 | Render real React provider/routes/pages |
| @testing-library/dom | 10.4.2 | Required DOM testing peer |
| @testing-library/jest-dom | 8.0.0 | Accessible DOM assertions, Vitest 5 peer |
| @testing-library/user-event | 14.6.13 | Realistic form/navigation interactions |
| jsdom | 31.0.1 | DOM environment |

React Router 7 supports React >=18 and Node >=20. Router 8 would require upgrading existing React 19.2.4, so it was not selected. Vitest 5 supports Vite 8 and Node 24; jsdom 31 requires Node >=24.15 in the 24.x line. The project's supported Node 24.21.0/npm 11.21.0 meets these requirements. Existing production package resolutions remain unchanged. Installation refreshed only three existing build-tool transitives (`sourcemap-codec`, `picomatch`, `tinyglobby`) in addition to the new dependency graphs.

Compatibility references: [React Router upgrade requirements](https://reactrouter.com/upgrading/v6), [React Router changelog](https://reactrouter.com/changelog), [Vitest guide](https://vitest.dev/guide/), [Testing Library setup](https://testing-library.com/docs/react-testing-library/setup/). The installed package manifests and actual tests/build confirm compatibility on this toolchain.

Vite config supplies jsdom, a shared setup file, authored test discovery and mock cleanup. Setup installs DOM assertions, cleans rendered components and clears test browser storage. The HTTP adapter fixture controls the existing Axios transport; it does not replace AuthProvider, guards or interceptors. Tests cannot start Spring or access SQLite.

From the project root:

~~~powershell
npm.cmd ci
npm.cmd test
npm.cmd run test:watch
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
npm.cmd run dev -- --port 5173 --strictPort
npm.cmd run preview -- --port 5173 --strictPort
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
~~~

`test` and `test:ci` are noninteractive. CI writes ignored `frontend/test-results/frontend.xml`; `test:watch` is interactive. ESLint and Git ignore test reports, dependencies and generated artifacts. There are no rule suppressions in the authored frontend.

Three test files cover provider lifecycle/races, API CSRF/error handling, every original page route, every role crossing, shell/navigation/history, signup onboarding, profile synchronization and loading/error/empty recovery. Actual counts and browser/regression evidence are in [Task 05 verification](task05-verification.md).

## Hosting and remaining limits

Vite dev and preview support browser-history fallback; preview is for verification, not production hosting. Future production hosting must serve `frontend/dist` and proxy `/api` to Spring on the same HTTPS origin. For known non-file frontend paths (including direct role URLs), return `index.html` so React Router can resolve the page. Preserve real API responses, API 401/403/404 statuses and static asset 404s; do not rewrite `/api` or missing asset requests to HTML. A typical host routes API first, serves existing static files, then falls back to index for document navigation. The backend currently does not host the SPA. No security/CORS or deployment configuration was changed.

Server sessions remain process-local and are discarded on backend restart. No offline behavior, global data cache, route-level code splitting or full E2E CI service is added. Browser smoke verification uses disposable demo data and is separate from isolated unit/integration tests.

Existing mock admin functionality, generic-plan/detail controls and deferred membership/booking/coaching/workout lifecycle defects remain. Task 05 changes the trainer greeting to the authenticated account as required; the backend's hardcoded plan count and SQLite today's-class date query remain deferred. No next-task functionality was implemented.


## Task 06 membership consumers

Subscription now loads available offers, current access, history and the server's
eligibility/local-simulation capability. It renders immutable period terms,
structured benefits, UTC boundaries and clearly labelled local simulation
actions. When the server disables simulation, there are no acquisition actions
and the UI states that paid acquisition is unavailable when Stripe is disabled.

AdminSubscriptions accepts exact decimal text, converts to integer bani using
BigInt and edits structured benefit checkboxes. Editing an offer affects future
conditions; it never updates another account object or old period snapshot.
Membership utilities are in src/utils/membership.js. Existing shared layouts,
routing, AuthProvider and Axios/CSRF architecture remain unchanged.

422 membership eligibility failures have safe business messages and do not clear
authentication. Assigned personalized-plan access is gated by the backend;
the existing static generic-plan display remains visible. No future general
registered-member feature is implemented or paywalled by this work.

Task 06 adds 18 page/integration cases and 15 exact-money utility cases to the
original 66 frontend tests. See [Task 06 verification](task06-verification.md).

## Task 07 Checkout consumers

The protected CLIENT route /member/checkout uses the existing AuthProvider and
AppShell. Attempt IDs/return flags in a URL are untrusted; every GET/POST checks
ownership on the backend. The page has an explicit Verifică plata action, no
automatic polling, request cancellation on unmount, clear pending/failure/expired/
reconciliation states and a fresh Subscription mount after confirmed completion.
Returning through cancel does not assert that payment failed.

Subscription reads /billing/catalog alongside membership resources. Stripe-enabled
offers show recurring interval, exact price, sandbox labels and readiness. One
pending request disables duplicate purchase actions; an existing attempt is
resumed. The controlled checkoutNavigation boundary validates the Stripe hosted
URL before navigation and is replaced only at that boundary in UI tests. No
Stripe.js, frontend secret or custom card collection is added.

AdminSubscriptions mounts a small ADMIN mapping form for Product/Price identifiers
and explicit day/week terms. It displays verified/readiness/review state and safe
errors; it does not expose credentials or introduce a payment dashboard.

Stripe enabled hides every simulation action, even with a stale local capability
response. Stripe disabled preserves prior authorized demo actions and labels.
Twenty page tests and seven navigation tests extend the original 99 cases; the
HTTP adapter and navigation boundary are controlled while the real provider,
router and components run. See [Stripe Checkout](stripe-checkout.md) and
[Task 07 verification](task07-verification.md).
