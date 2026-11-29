# Task 05 verification — frontend architecture, routing and layouts

Verified on **2026-11-29** in `C:\ISS\gym-app`. Task 05 is implemented; no Task 06 work was started. The working tree was clean at the start, at commit `c453c72` (`fix(authz): harden business API contracts and service ownership checks`).

## 1. Initial architecture findings

The frontend had 18 existing pages, a component-state page selector in App, navigation callbacks rather than browser URLs, an API-module current-user cache plus page-local account copies, repeated member/trainer/admin shells and logout markup, console-only or ambiguous empty/error handling, and five scoped lint exceptions. It had no frontend test runner. Administrator dashboard/users/notifications/reports already used mock data/actions; subscription administration was operational.

README, database-development, security and Task 03/04 verification documents were reviewed first. The recursive source/configuration review included all page components, Sidebar, App/main, API, stylesheets, Vite/ESLint and package/lock files. Existing visual/business markup was retained where practical.

## 2. Implemented architecture

One BrowserRouter, one AuthProvider and nested AppRoutes replace the old page selector. PublicLayout and a role-configured AppShell own shared containers/navigation. Authenticated page content reads context; page-local business data uses cancellable resource loading and common feedback. No global state/UI library or speculative feature structure was added.

See [frontend architecture](frontend-architecture.md) for the implementation boundaries and hosting requirements.

## 3. Complete route inventory

| Route | Page / behavior |
| --- | --- |
| / | Login or trusted-role dashboard redirect |
| /login | Login, anonymous only |
| /signup | SignUp, anonymous only |
| /member/dashboard | Dashboard |
| /member/profile | Profile and registration completion |
| /member/membership | Subscription |
| /member/classes | Schedule |
| /member/bookings | Bookings |
| /member/trainers | Trainers |
| /member/workout | Workout |
| /trainer/dashboard | TrainerDashboard |
| /trainer/clients | TrainerClients |
| /trainer/plans | TrainerPlans |
| /trainer/classes | TrainerClasses |
| /admin/dashboard | AdminDashboard — existing mock |
| /admin/users | AdminUsers — existing mock |
| /admin/subscriptions | AdminSubscriptions — live offers |
| /admin/notifications | AdminNotifications — existing mock |
| /admin/reports | AdminReports — existing mock |
| /member, /trainer, /admin | Own guarded group-dashboard redirect |
| /forbidden | Authenticated access-denied page, own-dashboard link |
| Any unmatched URL | NotFound, safe dashboard/login link |

CLIENT, ANTRENOR and ADMIN respectively own the three route groups; no administrator bypass exists. All 18 original pages remain accessible. No future-feature route was created.

## 4. Authentication provider

AuthProvider owns the only current-account state and derived role. It implements /me initialization, separate loading/anonymous/error states, login, registration, logout, current-account refresh, profile synchronization and notices. Account HTTP work is serialized; generations/read sequence numbers and abort/cleanup checks reject stale identity responses.

Registration has an explicit one-use profile transition, consumed by Profile. Known-account network failures retain identity; unavailable initialization remains distinguishable from a genuine 401. Logout clears state only after server confirmation, retaining feedback on network failure. Legacy storage keys are removed; credentials/account evidence are never persisted.

## 5. API integration

The existing single Axios instance remains at /api with cookies and in-memory CSRF. Its account cache and DOM custom events were replaced with a small unsubscribable transport-event interface. Interceptors remain module-level, installed once. Transport revisions reject stale-session errors or unsafe requests waiting across account changes.

Confirmed current-session 401 invalidates UI identity; ordinary 403 preserves it. Only CSRF_INVALID retries once with a refreshed token. Ordinary failed mutations do not retry. The Task 04 endpoint, request-field, response-minimization and cookie contracts remain intact. No backend security or API implementation changed.

## 6. Guards

RequireAuth, RequireRole and PublicOnly cover distinct concerns. Initialization withholds protected content. Wrong-role routes lead to forbidden feedback and an own-dashboard link. Login/registration/root redirect to fixed authorized destinations; no return-to input or open redirect mechanism was implemented. Backend authorization remains authoritative.

## 7. Shared layouts

PublicLayout preserves authentication branding/container. AppShell supplies the shared Sidebar, main outlet, skip link, account/session notices and explicit mock-admin notice. The shell remounts protected page state on account-ID changes. All roles use the same shell with role navigation metadata.

## 8. Navigation changes

All obsolete onNavigate props, page-selection logic and duplicated sidebars were removed after migration. Sidebar and page CTAs use Link/NavLink; account mutations use buttons. Active URLs expose aria-current. Shared server logout redirects to login; history cannot remount protected data after logout.

## 9. Reusable components

LoadingState, EmptyState, InlineAlert and ErrorState supply status/alert semantics, readable messages and retry controls. Forbidden and NotFound provide real route feedback. useAsyncResource owns only local business loading/data/error state, cancellation and reload; useFeedback owns only local operation notices. Forms have associated labels. Existing page styling remains with small additions for links, focus, account details and feedback.

## 10. Directory changes

Added app/routing, auth, components/layout, components/feedback, hooks and test modules under frontend/src. The original 18 pages stay in frontend/src/pages. No files moved or removed; no empty future-feature folders were created.

## 11. Dependencies and verified toolchain

| Tool/package | Verified version |
| --- | --- |
| Java | Microsoft OpenJDK 21.0.9+10 LTS |
| Gradle wrapper / Spring Boot | Existing 8.14 / 3.2.5 |
| Node.js / npm | 24.21.0 / 11.21.0 |
| React / React DOM / Vite / Axios | Existing 19.2.4 / 19.2.4 / 8.0.3 / 1.16.0 |
| react-router | Added exact 7.18.7 |
| vitest | Added exact 5.1.2 |
| @testing-library/react / dom | Added exact 16.3.3 / 10.4.2 |
| @testing-library/jest-dom / user-event | Added exact 8.0.0 / 14.6.13 |
| jsdom | Added exact 31.0.1 |

Package metadata was checked before installation. Router 7 fits existing React; Router 8 would require an unnecessary React upgrade. Vitest 5 supports Vite 8/Node 24; jsdom 31's Node 24.15 minimum is satisfied. Existing direct production package resolutions were preserved. Three existing dev/build transitives refreshed with npm resolution: @jridgewell/sourcemap-codec 1.5.5→1.6.0, picomatch 4.0.4→4.0.7 and tinyglobby 0.2.15→0.2.17.

The architecture document explains dependency purposes and links compatibility sources. No payment, state-management, component-library or production authentication dependency was added.

## 12. Existing page functionality

Existing cards/tables/forms, filters, dates and business targets remain. Representative real-backend operations passed for member membership/booking/coaching, trainer decisions/plans/classes and administrator offer management. Trainer greeting now uses the authenticated account, as required. Profile fields are editable drafts; membership is no longer attached to a second cached account object. Mock administrator functionality is explicitly labelled rather than made operational.

## 13. Frontend test configuration and exact commands

Vite config establishes jsdom, authored test discovery and setup/cleanup. HTTP adapter fixtures control the existing Axios instance, preserving actual provider, router, guards, page logic and interceptors. Frontend tests do not start Java or open SQLite. No snapshots or artificial count-only tests were added.

Run from the root, with JAVA_HOME pointing to JDK 21:

~~~powershell
# Installation, one-shot tests, watch and CI:
npm.cmd ci
npm.cmd test
npm.cmd run test:watch
npm.cmd run test:ci

# Strict lint and production compilation/bundle:
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build

# Local development or production-bundle preview (backend on 8081):
npm.cmd run dev -- --port 5173 --strictPort
npm.cmd run preview -- --port 5173 --strictPort

# Backend compilation, full tests and clean build:
.\backend\gradlew.bat -p backend compileJava --no-daemon --console=plain
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
~~~

test and test:ci exit after one run; test:watch is interactive. test:ci writes ignored frontend/test-results/frontend.xml. Backend dependency resolution/build uses the pinned wrapper, not external Gradle. No backend lint task exists.

## 14. Frontend tests created

| File | Cases | Coverage |
| --- | ---: | --- |
| src/auth/AuthProvider.test.jsx | 13 | Loading, /me success/401/network recovery, server-derived login, registration, profile, logout/network failure, 401 vs 403, refresh/network, stale initialization, serialized account switch, stale prior-session 401, StrictMode cleanup |
| src/test/api.test.js | 8 | CSRF renewal once/no loop, no ordinary mutation retry (400/403/409/500), unsubscribe, cancellation vs auth failure |
| src/app/routing/AppRoutes.test.jsx | 45 | All 18 pages, role nav/active links, all six role crossings, anonymous redirects, no protected flash, role/root redirects, signup profile workflow, shared profile state, back/forward/logout history, not found, mock notices, error/empty retry and unavailable initialization recovery |

The fixtures do not mock AuthProvider in tests verifying it.

## 15. Actual frontend test results

**3 files, 66 tests passed; 0 failed, 0 errors, 0 skipped.** Both npm test and npm run test:ci were executed; the final CI run produced JUnit results.

The initial full test run found a genuine post-registration dashboard/profile redirect race and an ambiguous status-role query in the test probe. The implementation now makes the one-use onboarding transition explicit; the probe query was corrected. The final run passes both cases. No test or lint rule was disabled to obtain success.

## 16. Backend regression results

Both required commands executed. The first test invocation reused successful up-to-date outputs; the subsequent clean build actually recompiled and reran the entire suite:

| Suite | Tests | Failures | Errors | Skips |
| --- | ---: | ---: | ---: | ---: |
| DatabasePathPolicyTest | 9 | 0 | 0 | 0 |
| DatabaseInfrastructureTest | 6 | 0 | 0 | 0 |
| DemoDatabaseTest | 5 | 0 | 0 | 0 |
| AuthenticationIntegrationTest | 34 | 0 | 0 | 0 |
| AuthorizationContractTest | 54 | 0 | 0 | 0 |
| CredentialMigrationTest | 5 | 0 | 0 | 0 |
| **Total** | **113** | **0** | **0** | **0** |

Evidence: backend/build/test-results/test/TEST-*.xml and backend/build/reports/tests/test/index.html (ignored generated outputs). All 94 tracked backend file hashes match the pre-task baseline. No backend source, test, dependency, wrapper, security, schema or migration file was edited.

## 17. Actual browser verification

Headless Microsoft Edge through Playwright exercised the **production bundle**, served by Vite preview at http://localhost:15175. A temporary proxy targeted backend 18085. The backend used only a new explicit demo database:

`.build-env/task05-runtime-aeb0c329902b4259a7223f74fa396619/fitcore-demo.db`

The demo password was generated per run, passed through process environment only and not logged. Browser errors/action logs that could contain fill values were not printed. No historical database was an application/test target.

| Check | Observed result |
| --- | --- |
| Anonymous root and protected direct URL | Login; protected shell absent |
| Member login and all seven pages | Correct URLs, active links, successful data loading |
| Trainer login and all four pages | Correct URLs, active links, trusted account identity |
| Administrator login and all five pages | Correct URLs; four mock notices, live offers unmarked |
| All roles direct protected URL + refresh | Requested path restored after /me |
| Browser back/forward | Member profile/bookings history works |
| Every wrong-role group crossing | Forbidden page then own-dashboard return |
| Authenticated /login and /signup | Correct dashboard; external returnTo query ignored |
| Profile update | Sidebar/dashboard synchronize; saved values survive refresh/restart |
| Shared logout for all roles + back | Login; no protected shell; /me is 401 |
| Registration | 201 CLIENT session, direct profile completion, saved fitness values; one-use transition consumed |
| Member business | Offer browsing, Full activation, future booking, cancellation, trainer discovery/request, assigned workout table |
| Trainer business | Pending request acceptance, separate trainer rejection, plan creation/list retrieval, own class creation/deletion |
| Administrator business | Zero-price offer creation, modification, archive and reactivation |
| Mutation request fields | Exact Task 04 editable/target fields; no actor/owner overposting |
| Response contracts | Safe account and minimal membership/reservation/business DTOs |
| Cookies | HttpOnly, SameSite=Lax, local HTTP Secure=false; rotation; JSESSIONID not readable through document.cookie |
| Browser storage | localStorage/sessionStorage empty after legacy cleanup and workflows; no account/credential/session-ID storage |
| Unknown route | Real not-found page with safe return link |
| Backend unavailable during authenticated navigation | Error/retry display; known account/shell retained; no false login redirect |
| Full refresh while backend unavailable | Distinct initialization error at requested URL; no protected shell |
| Backend restart on same disposable DB, without seed password | Seed retained, old session invalid; retry reaches login, relogin succeeds, profile persists |
| Account switching | Original member profile differs correctly from newly registered account; previous draft/data not retained |
| JavaScript exceptions | **0 pageerror events** |
| Visual inspection | Member workout and administrator offers screenshots reviewed; shared layout and existing page styling intact |

All business mutations above used real cookie/CSRF-protected backend communication. Unit tests separately exercise the API client's ordinary 403 and synthetic stale-CSRF retry paths; the browser also observed real server denial without privileged access.

The response audit inspected **121 available JSON bodies**, finding no password/hash/session-ID/internal-credential fields; **10 rapid-navigation response bodies were unavailable** after the browser discarded them and are not claimed as inspected. Business mutation/current-account bodies were also checked directly. All browser response assertions completed without a credential-scan failure.

The first local runtime attempt could not open a Java loopback socket under restricted execution, so the temporary services were rerun with permission. An initial browser helper run stopped when trying to audit a discarded navigation response; the helper now records unavailable bodies safely. The final full run passed. These were verification-environment/helper issues, not application failures.

Sanitized evidence remains ignored under that runtime directory: browser.json, runtime.json, browser logs and two screenshots. The ignored task05-runtime.ps1, task05-browser.mjs and task05-vite.config.mjs are local verification helpers, not new package dependencies or production deployment files.

Only processes started by the verifier were stopped. Temporary backend, frontend and browser processes are stopped; neither verification port remains listening.

After shutdown, only the disposable DB was checkpointed/inspected: quick_check=ok, foreign_key_check=0 violations, successful migrations [1,2], one seed-history record, all eight accounts encoded with BCrypt. It contains five clients, two trainers, one administrator, five offers, six memberships, 732 classes, 1097 reservations, five collaborations, three plans and seven exercises. No fixture reset occurred on restart.

## 18. Frontend lint and production build

Strict ESLint passed with **0 errors and 0 warnings**, including unused-disable reporting. No authored-source suppressions remain. Generated bundles, dependencies and test results are excluded.

Production build passed with Vite 8.0.3: 106 modules; index HTML 0.45 kB (gzip 0.29), CSS 10.71 kB (gzip 2.59), JS 344.83 kB (gzip 104.86). Output is frontend/dist. No build/lint errors remain.

## 19. Backend build

The required clean build passed, **9 tasks executed**, including all 113 isolated tests. Executable Boot JAR was produced at backend/build/libs/fitcore-backend-0.0.1-SNAPSHOT.jar. Existing Gradle deprecation warnings concern a future Gradle 9 upgrade; pinned Gradle 8.14 remains successful. The JVM class-sharing warning during tests did not fail a check. No unnecessary dependency upgrade was performed.

## 20. Historical database and migration preservation

Only byte/hash reads were performed on the originals; neither was opened through SQLite, Spring or test code. Before and after results are identical:

| Original path | Bytes before → after | SHA-256 before = after |
| --- | --- | --- |
| C:\ISS\gym-app\fitcore.db | 102400 → 102400 | EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF |
| C:\ISS\gym-app\backend\fitcore.db | 110592 → 110592 | 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F |

Neither original has WAL/SHM/journal sidecars. V1 and V2 are also unchanged:

| Migration | SHA-256 before = after |
| --- | --- |
| backend/src/main/resources/db/migration/V1__initial_schema.sql | CBDAEE10B1371C196DF000364F3784A6337D31E05CFFDC9BB1EFEA8074426E24 |
| backend/src/main/java/com/fitcore/database/migration/V2__secure_passwords.java | 4C2EA767E5DA0252C55F63F9FBBB0F65A127A2B5A266330706E7BAF56D01B5B2 |

All 94 tracked backend files additionally match their captured baseline hashes. No project data was deleted.

## 21. Complete file manifest and Git status

**30 modified tracked files, 20 new intended source/document files; no moved or deleted files.** All paths below are relative to C:\ISS\gym-app.

Modified:

- `.gitignore`
- `README.md`
- `docs/security.md`
- `eslint.config.js`
- `frontend/api.js`
- `frontend/src/App.jsx`
- `frontend/src/components/Sidebar.jsx`
- `frontend/src/index.css`
- `frontend/src/main.jsx`
- `frontend/src/pages/AdminDashboard.jsx`
- `frontend/src/pages/AdminNotifications.jsx`
- `frontend/src/pages/AdminReports.jsx`
- `frontend/src/pages/AdminSubscriptions.jsx`
- `frontend/src/pages/AdminUsers.jsx`
- `frontend/src/pages/Bookings.jsx`
- `frontend/src/pages/Dashboard.jsx`
- `frontend/src/pages/Login.jsx`
- `frontend/src/pages/Profile.jsx`
- `frontend/src/pages/Schedule.jsx`
- `frontend/src/pages/SignUp.jsx`
- `frontend/src/pages/Subscription.jsx`
- `frontend/src/pages/TrainerClasses.jsx`
- `frontend/src/pages/TrainerClients.jsx`
- `frontend/src/pages/TrainerDashboard.jsx`
- `frontend/src/pages/TrainerPlans.jsx`
- `frontend/src/pages/Trainers.jsx`
- `frontend/src/pages/Workout.jsx`
- `package-lock.json`
- `package.json`
- `vite.config.js`

Created:

- `docs/frontend-architecture.md`
- `docs/task05-verification.md`
- `frontend/src/app/routing/AppRoutes.jsx`
- `frontend/src/app/routing/AppRoutes.test.jsx`
- `frontend/src/app/routing/navigation.js`
- `frontend/src/auth/AuthContext.js`
- `frontend/src/auth/AuthProvider.jsx`
- `frontend/src/auth/AuthProvider.test.jsx`
- `frontend/src/auth/RouteGuards.jsx`
- `frontend/src/auth/useAuth.js`
- `frontend/src/components/feedback/Feedback.jsx`
- `frontend/src/components/layout/AppShell.jsx`
- `frontend/src/components/layout/PublicLayout.jsx`
- `frontend/src/hooks/useAsyncResource.js`
- `frontend/src/hooks/useFeedback.js`
- `frontend/src/pages/Forbidden.jsx`
- `frontend/src/pages/NotFound.jsx`
- `frontend/src/test/api.test.js`
- `frontend/src/test/mockApi.js`
- `frontend/src/test/setup.js`

Generated/local files (node_modules, dist, test-results, backend build output, disposable DBs/logs/screenshots/helpers) remain ignored. Git check-ignore confirmed the frontend JUnit/bundle/helpers are ignored and the required Gradle wrapper JAR is not ignored.

The project belongs to the existing repository rooted at **C:\ISS\gym-app**, rather than merely a parent repository. No repository or branch was initialized. No staging, commit or push was performed. The existing HEAD remains c453c72; changes are available for review in the working tree.

## 22. Remaining frontend limitations / blockers

No Task 05 execution blocker remains. Production hosting still needs the documented same-origin API proxy, HTTPS cookie settings and browser-history document fallback. Vite preview is not a production host. Test infrastructure is local/CI-ready but no hosted CI service or permanent browser E2E dependency was introduced.

Existing mock admin pages and nonfunctional generic-plan/detail/export/notification controls remain nonfunctional and are not promoted by routing. No offline mode, global query cache or lazy route chunks were added. Single-process sessions still expire on backend restart. The response-audit visibility limit is recorded above.

## 23. Deferred business defects

Unchanged: membership activation/lifecycle and flag-only expiration; booking eligibility/concurrency and cancellation policy; existing class capacity-update algorithm; coaching replay/deduplication/atomicity; multiple active plans/date ties; trainer today's-class SQLite integer-date conversion; backend hardcoded totalPlans count; mock administrator reporting/users/notifications. The required trainer greeting synchronization is a frontend identity correction, not a business algorithm change.

No new blocking backend integration defect was found. These known limitations remain for later scoped tasks.

## 24. Scope confirmation

No Stripe/payment/billing, exercise/equipment catalog, workout-session/logging/history/progress, financial reporting, notification delivery, administrator account management, PWA/offline, TypeScript, Redux, visual redesign or backend architecture/security/business change was implemented. All historical data, backend contracts and Flyway migrations remain intact. Work stops at Task 05.

## 25. Suggested commit message

`refactor(frontend): add protected routing and shared authenticated layouts`

Suggestion only; no commit or push was made.

