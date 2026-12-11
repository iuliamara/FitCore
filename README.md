# FitCore

![Java 21](https://img.shields.io/badge/Java-21-007396) ![Spring Boot 4.1.3](https://img.shields.io/badge/Spring_Boot-4.1.3-6DB33F) ![React 19.2.4](https://img.shields.io/badge/React-19.2.4-149ECA) ![SQLite](https://img.shields.io/badge/SQLite-embedded-003B57) ![Stripe sandbox](https://img.shields.io/badge/Stripe-sandbox-635BFF) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED) ![432 backend and frontend tests passed in QA.01](https://img.shields.io/badge/Tests-432%20passed-2EA44F)

A full-stack gym management application for **members, trainers and administrators**, built with React, Spring Boot and SQLite.

FitCore connects membership access, group-class reservations and personal coaching in one application. Its engineering focus is on verified payment fulfillment, concurrent updates, server-enforced ownership and cross-user synchronization. The interface is in Romanian; the documentation is in English.

**Explore the application:** [Shared authentication](#shared-authentication) · [Member experience](#member-experience) · [Trainer experience](#trainer-experience) · [Administrator experience](#administrator-experience)

**Explore the engineering:** [At a glance](#engineering-at-a-glance) · [Technical highlights](#technical-highlights) · [System architecture](#system-architecture-overview) · [Technology stack](#technology-stack) · [Installation](#installation-and-configuration) · [Testing](#testing-and-verification) · [Documentation](#technical-documentation) · [Limitations and future development](#limitations-and-future-development)

The chapters below include all 15 original screenshots. They retain the Romanian interface and show capture-time examples. Displayed Stripe amounts are **sandbox test money**. The [separate gallery](docs/screenshots/README.md) provides a compact index and [screenshot privacy review](docs/screenshots/README.md#privacy-review).

## Engineering at a glance

- **Stripe fulfillment:** provider-verified sandbox payments, captured purchase terms and idempotent access grants.
- **Observer/SSE:** post-commit, scoped refresh hints with shared streams and reconnect reconciliation.
- **Transactional integrity:** atomic reservation/coaching decisions, SQLite writer locks and uniqueness constraints.
- **Authorization:** session cookies, CSRF, role allowlists and server-side ownership checks.
- **Testing:** **432 backend/frontend tests** in QA.01, plus browser and Compose checks; [full results and verification limits](#testing-and-verification).

## Shared authentication

All roles use the same session-login screen and are routed to their authorized dashboard. Public registration creates member accounts, followed by profile completion. Session restoration, account switching and logout coordinate resource cancellation and stream cleanup; passwords use BCrypt and the session cookie is HTTP-only. HTTPS and secure-cookie configuration remain deployment requirements.

![Shared FitCore login screen for members, trainers and administrators](docs/screenshots/login.png)

## Member experience

Members can manage their gym access, reserve classes and work with a trainer through an account-specific workspace.

### Dashboard and fitness profile

The dashboard brings upcoming reservations, profile indicators and quick actions into one overview. A separate Profile page lets members update their name, weight, height and fitness goal; the dashboard reflects the stored profile information.

![Member dashboard with upcoming reservations, profile indicators and quick actions](docs/screenshots/member_dashboard.png)

### Compare memberships and start Checkout

Members can compare exact RON prices, durations and structured benefits before selecting an offer. A provisioned offer opens Stripe sandbox Hosted Checkout. Access is granted only after the backend verifies the payment evidence; the browser's return URL cannot activate a membership.

![Member membership offers with prices, durations, benefits and purchase controls](docs/screenshots/member_subscriptions.png)

### Manage active access and subscription renewal

The membership page shows captured purchase terms, access dates, entitlements and membership history. Members can cancel automatic renewal while retaining already-paid access. Verified renewal invoices create separate paid periods, preserving historical terms and amounts when an administrator later edits an offer.

![Member active membership with captured terms, access dates and automatic-renewal cancellation](docs/screenshots/member_active_subscription.png)

### Find and reserve a class

The schedule supports weekly navigation, selected-day classes, remaining capacity and full-class feedback. Booking requires the relevant membership entitlement. Availability refreshes automatically when another account reserves, cancels or changes a class; transactional capacity checks protect the last available place.

![Member class schedule with availability, full-class state and reservation feedback](docs/screenshots/member_schedule.png)

### Review and cancel reservations

Members can review upcoming bookings and past reservations, then cancel an owned booking from the upcoming list. Cancellation restores capacity in the same transaction, and committed changes refresh other members' schedules and the trainer's class information.

![Member confirmed reservations with class details and cancellation controls](docs/screenshots/member_bookings.png)

### Request personal coaching

Members can browse trainer specializations, send an entitled coaching request and see pending or accepted relationships. Trainer acceptance or rejection updates the member's interface automatically. Acceptance also resolves competing requests so the affected trainers see the new assignment state.

![Member trainer directory with specializations and a pending coaching request](docs/screenshots/member_trainers.png)

### Follow an assigned training plan

Members with the personalized-plan entitlement can view their assigned exercises, sets and repetitions. New assignments refresh automatically, with deterministic latest-plan selection for plans created on the same day. The generic workout cards beneath the assigned plan are static demonstration content.

![Member assigned training plan with exercise prescriptions and generic workout cards](docs/screenshots/member_workout.png)

## Trainer experience

Trainers manage their coaching relationships, group classes and exercise prescriptions within their own authorized workspace.

### Dashboard and daily workload

The dashboard combines active-client and pending-request counts with created/upcoming class totals. Trainers can act on requests and review their upcoming classes from the same page. Class and coaching changes refresh the relevant dashboard resources automatically.

![Trainer dashboard with coaching decisions, activity indicators and upcoming classes](docs/screenshots/trainer_dashboard.png)

### Decide requests and manage active clients

The clients page separates pending requests from accepted clients and provides acceptance/rejection controls. Accepting a request atomically rejects competing requests and replaces any previous accepted assignment. The member and every affected trainer receive scoped refresh hints only after commit.

![Trainer pending coaching requests and active client list](docs/screenshots/trainer_clients.png)

### Create and manage group classes

Trainers can create classes, review dates and capacity, and delete their own unreserved classes. The backend also supports owned class and capacity updates; the captured UI provides creation and deletion controls. Capacity cannot be reduced below occupancy, and database foreign keys prevent deletion of a booked class.

![Trainer group-class creation form and owned class list](docs/screenshots/trainer_classes.png)

### Prescribe exercise plans

Trainers can select an accepted client, choose a plan type and add exercise rows with sets and repetitions. Created-plan summaries remain available below the form. Plan and exercise persistence changes are observed for synchronization; the current API/UI supports plan creation and retrieval, with editing reserved for future development.

![Trainer training-plan creation form with client selection and exercise rows](docs/screenshots/trainer_plans.png)

## Administrator experience

Administrators have dedicated, backend-authorized views for accounts, operational statistics and membership offers.

### Monitor operational and billing statistics

The dashboard displays six backend-derived metrics: total registered users, members with active access, monthly revenue, paid subscription periods this month, upcoming classes and registered trainers. Revenue includes verified Stripe initial payments and renewals within the current calendar month, using historical payment amounts and deduplicated payment identities. Unpaid attempts and simulated access never contribute to revenue; active-access counts follow membership validity rules.

![Administrator dashboard with six operational metrics and clearly labelled sandbox revenue](docs/screenshots/admin_dashboard.png)

### Search accounts across all roles

The Users page lists members, trainers and administrators with names, emails and roles. Members include membership status/type; trainers include active-client and pending-request counts. Case-insensitive name/email search combines with role filtering locally, and scoped events refresh the underlying account data without interval polling.

![Administrator account table with search, role filtering and role-specific membership or activity details](docs/screenshots/admin_users.png)

### Maintain membership offers

Administrators can create and edit offer prices, durations, benefits and entitlements, then archive or reactivate offers. Sandbox provisioning maps offers to Stripe Products and recurring Prices. Changes preserve purchased snapshots and historical payment amounts, while catalogue events refresh member-facing offers. Reports and Notifications remain labelled demonstration pages.

![Administrator membership offer management with pricing, benefits and availability controls](docs/screenshots/admin_memberships.png)

## Technical highlights

- **Verified Stripe fulfillment:** signed webhooks route payment work; SDK reads verify invoice, payment and charge evidence before granting access. Stored snapshots, durable operation records and unique payment identifiers support idempotent fulfillment, renewals and cancellation.
- **Observer pattern and SSE:** committed class, coaching, membership and plan changes invalidate affected resources. Private hints are scoped to authorized recipients. Mounted consumers share one connection per account within a page; native reconnection and open/focus reconciliation recover current state through protected API reads.
- **Transactional integrity:** SQLite writer-lock acquisition, atomic capacity/assignment mutations and unique indexes protect concurrent reservations and coaching decisions. Rollback tests verify that failed changes grant no access and send no outward change notification.
- **Protected resource boundaries:** Spring Security session authentication, CSRF checks, role allowlists and service-level ownership checks enforce access independently of route guards. Strict request DTOs constrain writable fields; response DTOs avoid exposing credential/entity graphs.

## System architecture overview

The React SPA uses a shared Axios client, guarded role routes and abortable resource loaders. Spring MVC controllers delegate to business services, membership/security policies and persistence. JPA repositories and selected JDBC operations share SQLite transactions; post-commit observers send refresh hints rather than private entity payloads.

```mermaid
flowchart LR
    Browser["Browser<br/>React SPA and EventSource"]
    Vite["Vite development server<br/>assets and /api proxy"]
    Backend["Spring Boot<br/>security, services and SSE"]
    DB[("SQLite<br/>JPA, JDBC and Flyway")]
    Stripe["Stripe sandbox<br/>Checkout and subscriptions"]
    CLI["Optional Stripe CLI<br/>webhook forwarding"]
    Browser -->|HTTP and cookies| Vite
    Vite -->|HTTP and SSE proxy| Backend
    Backend -->|transactions| DB
    Backend -->|verified SDK requests| Stripe
    Browser -->|hosted payment| Stripe
    Stripe -->|signed events via listener| CLI
    CLI -->|signed webhook POST| Backend
```

This diagram represents the supplied Compose development environment. The production frontend bundle needs separate hosting. [ARCHITECTURE.md](ARCHITECTURE.md) documents the concrete classes and framework mechanisms, event lifecycle, transaction boundaries, billing sequences and scalability trade-offs.

## Technology stack

Versions reflect the repository lockfiles and packaged backend dependencies.

| Area | Technologies |
| --- | --- |
| Frontend | React **19.2.4**, React Router **7.18.7**, Vite **8.3.8**, Axios **1.21.1** |
| Interface | Custom CSS, Lucide React **1.87.0**, Motion **14.14.0** |
| Backend | Java **21**, Spring Boot **4.1.3**, Spring Security **7.1.3**, embedded Tomcat **11.0.30** |
| Persistence | Spring Data JPA **4.1.3**, Hibernate **7.4.15.Final**, SQLite JDBC **3.53.4.0**, Flyway **12.4.0** |
| Billing | Stripe Java SDK **34.2.0**; optional Stripe CLI **1.56.0** |
| Build and tests | Gradle wrapper **8.14.8**; Node.js **24.21.0** / npm **11.21.0** reference toolchain; Vitest **5.1.2**, React Testing Library **16.3.3**, ESLint **9.39.4**, JUnit Jupiter |

The supported native ranges are Node `>=24.21.0 <25` and npm `>=11.21.0 <12`. Java compilation targets release 21.

<a id="run-locally"></a>

## Installation and configuration

Clone the repository and run the commands from its root. Docker Desktop with Linux containers and Docker Compose is the shortest setup. First builds require network access to the pinned images and dependency registries.

### Docker quickstart — empty development database

```sh
docker compose --env-file .env.example up -d --build --wait
docker compose --env-file .env.example ps
```

Open [http://localhost:5173](http://localhost:5173). The backend listens on [http://localhost:8081](http://localhost:8081). The default `dev` profile starts with an empty database; register a member through the UI. Stripe and payment-free membership simulation are disabled by default in this configuration.

<details>
<summary>Explore all three roles with a separate demo database — PowerShell</summary>

Use a fresh `fitcore-demo` Compose project and a password you choose locally. Ports 5173 and 8081 must be available.

```powershell
$env:FITCORE_DOCKER_PROFILE = 'demo'
$env:FITCORE_DOCKER_DEMO_DAYS = '14'
$env:FITCORE_DOCKER_LOCAL_MEMBERSHIPS_ENABLED = 'true'
$env:FITCORE_STRIPE_ENABLED = 'false'
$demoPassword = Read-Host 'Demo password: at least 12 characters, at most 72 UTF-8 bytes' -AsSecureString
$env:FITCORE_DOCKER_DEMO_PASSWORD = [System.Net.NetworkCredential]::new('', $demoPassword).Password

docker compose --env-file .env.example -p fitcore-demo up -d --build --wait
Remove-Item Env:FITCORE_DOCKER_DEMO_PASSWORD
```

| Role | Synthetic account |
| --- | --- |
| Member | `member.active@example.test` |
| Trainer | `trainer.one@example.test` |
| Administrator | `admin@example.test` |

Use the password supplied above. `member.none@example.test` starts without a membership. Seeding runs once on empty demo data; changing the password variable does not reset existing accounts.

```sh
docker compose --env-file .env.example -p fitcore-demo down
```

The named database volume survives shutdown and container recreation. The project name separates demo storage from the default project; it does not allocate different host ports. See the [Docker guide](docs/docker-development.md) for configuration and backups.

</details>

<details>
<summary>Run the frontend and backend separately</summary>

Install JDK 21, the reference Node/npm toolchain and set `JAVA_HOME` to your JDK. No global Gradle installation is needed.

Backend terminal, PowerShell:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\backend\gradlew.bat -p backend bootRun --no-daemon
```

On macOS/Linux: `SPRING_PROFILES_ACTIVE=dev sh backend/gradlew -p backend bootRun --no-daemon`.

Frontend terminal:

```sh
npm ci
npm run dev
```

On PowerShell, use `npm.cmd` if execution policy blocks `npm.ps1`. Vite proxies `/api` to `127.0.0.1:8081`; builds go to `frontend/dist/`.

</details>

<details>
<summary>Configuration, database safety and Stripe sandbox</summary>

[`.env.example`](.env.example) documents the configuration contract. Native Spring Boot reads process environment variables; it does **not** automatically load `.env` files. Compose uses the explicitly selected `--env-file` and shell variables.

| Setting | Purpose |
| --- | --- |
| `FITCORE_DB_PATH` | Optional native absolute path ending in the selected profile's `fitcore-dev.db` or `fitcore-demo.db`; safe profile-specific defaults exist. |
| `FITCORE_DOCKER_PROFILE` | Docker `dev` or opt-in `demo` profile. |
| `FITCORE_LOCAL_MEMBERSHIPS_ENABLED` | Explicit native simulation opt-in; Compose uses `FITCORE_DOCKER_LOCAL_MEMBERSHIPS_ENABLED`. Stripe mode disables simulation. |
| `FITCORE_STRIPE_ENABLED`, `FITCORE_STRIPE_SECRET_KEY`, `FITCORE_STRIPE_ACCOUNT_ID` | Enable and verify the intended sandbox; keep values in private configuration. |
| `FITCORE_STRIPE_WEBHOOK_SECRET`, `FITCORE_STRIPE_CHECKOUT_ORIGIN` | Active listener signing secret and browser return origin. |

For sandbox billing, follow the [Stripe setup and webhook procedures](docs/docker-development.md#verify-the-stripe-sandbox). Administrators must provision/map an offer to a Stripe Product and recurring Price before Checkout becomes available. The optional `stripe-webhooks` Compose profile forwards `checkout.session.completed` and `invoice.paid`; configure its signing secret before testing fulfillment. Use the same browser origin for login and Checkout return.

The native databases default to `<user-home>/.fitcore/development/fitcore-dev.db` and `<user-home>/.fitcore/demo/fitcore-demo.db`. Compose uses its dedicated `sqlite-v2` named volume. Existing unversioned databases are not silently imported. See [database setup](docs/database-development.md).

</details>

## Testing and verification

The latest recorded release-candidate run, **QA.01 on 10 December 2026**, reported:

| Check | Result |
| --- | --- |
| Backend regression tests | **272 passed** across 18 suites |
| Frontend regression tests | **160 passed**, using **one worker** |
| Browser workflow checks | **23 passed**, covering six independent accounts |
| Compose credential-isolation test | **1 passed** |
| Database migrations | **10 validated**, with no foreign-key violations |
| Strict lint and production builds | **Passed** |

The regression suites reported zero failures, errors or skipped tests. Coverage includes authentication/ownership, concurrent reservations, competing coaching decisions, rollback, scoped SSE delivery/reconnect, administrator statistics and Stripe fulfillment/renewals. Disposable Docker startup and data retention across container recreation were verified.

The run checked real Stripe sandbox account/balance connectivity read-only; it did **not** execute a new hosted payment/webhook round trip. Screenshots are UI examples, not additional payment-verification evidence. These are recorded results; the documentation update did not rerun the suites.

<details>
<summary>Reproduce the automated checks</summary>

To reproduce the automated checks, with Docker's Compose CLI installed for the configuration test:

```powershell
.\backend\gradlew.bat -p backend test bootJar --no-daemon
npm.cmd run test:ci -- --maxWorkers=1
npm.cmd run lint -- --max-warnings=0
npm.cmd run build
node --test tests/stripe-compose.test.mjs
```

Backend integration tests use temporary SQLite paths. Browser checks were a separate release verification exercise; the commands above run the checked-in regression suites and Compose test.

</details>

## Technical documentation

- [Architecture, implemented patterns and sequence diagrams](ARCHITECTURE.md)
- [Frontend architecture and role routing](docs/frontend-architecture.md)
- [Security and API authorization](docs/security.md)
- [Membership lifecycle](docs/membership-lifecycle.md)
- [Observer/SSE synchronization](docs/realtime-synchronization.md)
- [Administrator data and statistics](docs/admin-panel.md)
- [Docker configuration and Stripe setup](docs/docker-development.md)
- [SQLite profiles, migrations and data safety](docs/database-development.md)
- [Screenshot gallery and privacy review](docs/screenshots/README.md)

## Limitations and future development

### Current limitations

Billing supports sandbox-only RON card payments with fixed-day recurring periods. The application uses one backend process with SQLite, in-memory sessions and an in-memory SSE subscriber registry. Events are refresh hints without durable replay. The Compose frontend is a Vite development server; the production bundle needs separate hosting, SPA fallback, HTTPS and suitable SSE proxy settings.

Administrator **Reports** and **Notifications** remain labelled demonstrations, and generic workout cards are static. Training plans support creation/retrieval, with persistence-observed changes but no editing API/UI. Administrator account-editing/suspension controls and public password-reset/email-verification flows are not implemented. Account/resource lists are not paginated.

The screenshots contain test/demo-labelled account names and fitness/membership data. Confirm these are synthetic or approved before public publication; the [gallery privacy review](docs/screenshots/README.md#privacy-review) records the remaining concern. Original captures have not been altered.

### Future development

Planned work includes production deployment and billing acceptance checks, completing plan/coaching lifecycle controls and administrator demonstration pages, server-side pagination, and a database/session/event transport strategy suitable for multiple backend instances. These are roadmap items rather than shipped capabilities.

Additional planned functionality, not yet implemented:

- **Exercise library:** a reusable catalogue of exercise definitions.
- **Workout builder:** library-based workout composition and reusable templates, extending the current trainer plan form.
- **Workout session tracking:** records of completed sessions and exercise performance.
- **Progress analytics:** training-history views and performance trends over time.
