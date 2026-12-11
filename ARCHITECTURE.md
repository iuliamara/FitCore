# FitCore architecture

[Project overview](README.md) · [Screenshot gallery](docs/screenshots/README.md)

FitCore is a React SPA backed by a Spring Boot application and SQLite. It implements gym memberships, class reservations, coaching assignments and training plans for three roles. Stripe billing is deliberately restricted to sandbox mode. This document describes the current implementation, including its local-development assumptions and limits.

[System](#system-overview) · [Backend](#backend-organization) · [Frontend](#frontend-architecture) · [Patterns](#design-patterns) · [SOLID](#solid-principles-and-design-quality) · [Security](#authentication-and-authorization) · [Transactions](#transactions-and-concurrency) · [SSE](#observer-and-sse-lifecycle) · [Stripe](#stripe-billing) · [Persistence](#sqlite-and-flyway) · [Docker](#docker-infrastructure) · [Trade-offs](#decisions-and-limitations) · [Verification](#verification-and-supporting-documentation)

## System overview

```mermaid
flowchart LR
    Browser["Browser<br/>React SPA and EventSource"]
    Vite["Vite development server<br/>assets and /api proxy"]
    Backend["Spring Boot<br/>session security, services, SSE"]
    DB[("SQLite<br/>JPA and JDBC")]
    Stripe["Stripe sandbox<br/>Checkout, subscriptions, invoices"]
    CLI["Optional Stripe CLI<br/>local webhook forwarding"]
    Browser -->|HTTP and cookies| Vite
    Vite -->|HTTP and SSE proxy| Backend
    Backend -->|transactions| DB
    Backend -->|verified SDK requests| Stripe
    Browser -->|hosted payment| Stripe
    Stripe -->|signed events via listener| CLI
    CLI -->|signed webhook POST| Backend
```

The diagram represents the supplied Compose development environment. The backend is one deployable application, not a collection of microservices. Browser resource reads and writes use authorized HTTP endpoints; SSE sends invalidation hints that cause those resources to be fetched again. The production frontend bundle is generated separately; Compose does not serve it through a production web server.

## Backend organization

The source root is [`backend/src/main/java/com/fitcore`](backend/src/main/java/com/fitcore). Dependencies generally flow from controllers through services to persistence, with security and membership policies shared across services.

| Package | Responsibility and representative classes |
| --- | --- |
| `controller` | HTTP mapping, DTO responses and exception translation: `AuthController`, `ClasaGroupController`, `RezervareController`, `ColaborareController`, `AdminController`, `SynchronizationController`. |
| `service` | Business operations and transaction boundaries: `AuthService`, `AbonamentService`, `ClasaGroupService`, `RezervareService`, `ColaborareService`, `PlanAntrenamentService`, `AdminService`. |
| `security` | Session configuration, principals, password handling, request validation and ownership: `SecurityConfiguration`, `FitCorePrincipal`, `ResourceAccess`, `BusinessRequests`. |
| `dto` | Constrained account/business requests, response records and scalar validation. `BusinessRequest` rejects unknown or protected properties. |
| `model` | JPA entities, membership snapshots and entitlements. `User` uses joined inheritance for `Client`, `Antrenor` and `Staff`. |
| `repository` | Spring Data JPA repositories and selected native mutation queries. |
| `membership` | `MembershipEligibility`, `LocalMembershipPolicy`, `MembershipCatalogueEvents`, `TrainingPlanObserver` and the `Money` conversion utility. |
| `stripe` | Provider gateway, offer provisioning, Checkout, verified fulfillment, cancellation and signed webhook handling. |
| `config` | Validated database location, pool configuration, demo properties and application clock. |
| `database.migration` | Java Flyway migrations; SQL migrations live under [`resources/db/migration`](backend/src/main/resources/db/migration). |
| `demo` | Opt-in, one-time synthetic data initialization through `DemoDataInitializer`. |
| `web` | The shared `BillingRoutes` webhook path used by security and billing. |

Romanian domain names remain in the code: `Abonament` means membership, `ClasaGroup` group class, `Rezervare` reservation, `Colaborare` coaching relationship and `PlanAntrenament` training plan. Billing and administrator aggregation also use `JdbcTemplate` directly. This is a pragmatic layered application, not a strict ports-and-adapters or Clean Architecture implementation.

## Frontend architecture

[`App.jsx`](frontend/src/App.jsx) mounts `AuthProvider` and the route tree. `AuthProvider` restores the session through `/api/auth/me` before protected content is selected. Identity is not trusted from browser storage. The shared [`frontend/api.js`](frontend/api.js) Axios client sends cookies and obtains an in-memory CSRF token for mutations. A session revision prevents responses from an earlier account from replacing current state.

[`AppRoutes.jsx`](frontend/src/app/routing/AppRoutes.jsx) combines `RequireAuth`, `RequireRole`, `PublicOnly` and root redirects. `AppShell` supplies role navigation and styling and is keyed to the authenticated account.

| Route boundary | Pages |
| --- | --- |
| Public | Login and registration; authenticated accounts are redirected to their role dashboard. |
| Member / `CLIENT` | Dashboard, profile, memberships, class schedule, bookings, trainer requests and workouts. |
| Trainer / `ANTRENOR` | Dashboard, clients/requests, training plans and own classes. |
| Administrator / `ADMIN` | Dashboard, users and membership offers; Reports and Notifications are explicitly labelled demonstrations. |
| Fallback | Forbidden and not-found states. |

Pages use [`useAsyncResource`](frontend/src/hooks/useAsyncResource.js) for abortable loading, stale-response protection and queued background refreshes. Initial loading, empty and error states are distinct. [`useResourceEvents`](frontend/src/hooks/useResourceEvents.js) shares an EventSource among mounted consumers for the same identity; the compatibility hook `useCatalogueEvents` delegates to it. State remains page-local; there is no global server-state cache or offline store.

Ordinary resources do not use interval polling. Checkout return verification is a bounded exception: `useCheckoutVerification` makes up to 15 status checks at two-second intervals, with a four-second request timeout, while waiting for verified fulfillment. Role-specific components, custom CSS and Motion implement the interface; generic workout cards remain static examples.

## Design patterns

### Explicit application implementations

| Pattern or technique | Concrete implementation and scope |
| --- | --- |
| **Observer** | `MembershipCatalogueEvents` receives application events and notifies authorized SSE subscribers. `TrainingPlanObserver` observes plan/exercise JPA lifecycle callbacks and coalesces affected member/trainer pairs within a transaction. |
| **Provider gateway / adapter** | `StripeOfferClient` wraps Stripe SDK calls, provider response verification and error translation. It is a concrete Stripe integration, not a pluggable multi-provider strategy hierarchy. |
| **DTO boundary** | Account/business request DTOs, strict scalar deserializers and selected response records constrain writable fields and keep credential/entity graphs out of API responses. |
| **Static factory and snapshots** | `AbonamentClient.capture` captures local membership terms; Stripe fulfillment constructs paid periods from stored offer snapshots. This preserves historical terms. It is not a GoF Factory Method hierarchy. |

### Framework-provided mechanisms

Spring supplies dependency injection, default singleton-scoped beans, MVC dispatch, transaction proxies and application-event dispatch. Spring Data supplies repository implementations; Hibernate supplies ORM and the persistence context. The application configures and uses these mechanisms rather than implementing its own Singleton, Repository generator or transaction manager.

Lifecycle states are represented by fields/enums and conditional rules, not separate State-pattern classes. Stripe workflows use durable local operation records and idempotent external requests; they are not a distributed transaction, outbox or general-purpose Saga engine.

## SOLID principles and design quality

The implementation provides local examples and trade-offs for each principle; these do not establish application-wide SOLID compliance. **Dependency injection** supplies and wires collaborators. **Dependency inversion** concerns dependency direction and abstraction ownership; injecting a concrete infrastructure class does not by itself invert that dependency.

| Principle | Implementation evidence and remaining limits |
| --- | --- |
| **Single Responsibility (SRP)** — cohesive reasons to change | Billing separates attempt orchestration (`StripeCheckoutService`), SDK access (`StripeOfferClient`), payment-evidence verification (`StripePaidPeriod`) and cancellation (`StripeSubscriptionCancellation`). [`ResourceAccess`](backend/src/main/java/com/fitcore/security/ResourceAccess.java) and `BusinessRequests` separate authorization from request validation. Orchestrators still combine workflow, SQL, mapping and validation; `StripeMembershipFulfillment` handles both webhook processing and persistence. Responsibilities are separated pragmatically rather than isolated completely. |
| **Open/Closed (OCP)** — extend behavior through stable seams | A further Spring listener can consume an existing `ClassesChanged` event without changing its publisher, `RezervareService`. [`MembershipCatalogueEvents`](backend/src/main/java/com/fitcore/membership/MembershipCatalogueEvents.java) demonstrates this event-listener seam. New resource event types still require explicit audience/handler changes and frontend event registration in `useResourceEvents`; new payment providers would require changes to the concrete Stripe integration. Extensibility is selective. |
| **Liskov Substitution (LSP)** — preserve the base contract | [`UserRepository`](backend/src/main/java/com/fitcore/repository/UserRepository.java) and `FitCorePrincipal(User)` read shared identity fields from `Client`, `Antrenor` and `Staff` through `User`. This supports the common identity-read contract. JOINED inheritance alone does not prove behavioral substitutability: there is no shared booking/coaching behavior on `User` to assess, and `User.rol` is independently mutable rather than derived from the subtype. Role-specific service preconditions are separate authorization contracts, not evidence that every subtype is interchangeable. |
| **Interface Segregation (ISP)** — contracts sized to their consumers | [`DatabaseUserDetailsService`](backend/src/main/java/com/fitcore/security/DatabaseUserDetailsService.java) implements Spring's one-method `UserDetailsService` contract. The private `SessionRequest` and `CatalogueRequest` functional interfaces in `StripeOfferClient` also expose one callback operation each. Conversely, repositories inherit broad `JpaRepository` CRUD APIs, and the Stripe gateway groups catalogue, Checkout, payment verification and cancellation methods. Consumer-specific persistence/billing ports are not implemented. |
| **Dependency Inversion (DIP)** — policy depends on suitable abstractions | [`AuthService`](backend/src/main/java/com/fitcore/service/AuthService.java) depends on `PasswordEncoder`; `PasswordConfiguration` selects BCrypt. Services also receive `Clock` and `ApplicationEventPublisher` abstractions. However, `AbonamentService` depends directly on `StripeCheckoutService` and `StripeOfferProvisioning`; persistence uses Spring Data/JDBC contracts and SQLite-specific SQL. These framework-based seams improve replaceability/testing, but the application does not define infrastructure-independent domain ports throughout. |

### Dependency cycles and automated protection

ARCH.03 broke these earlier package dependency paths:

- **`service → stripe → service`:** `StripeOfferProvisioning` stopped importing the service-layer `TargetNotFoundException`; its missing-offer path now creates `MembershipException` locally.
- **`security → stripe → security`:** [`BillingRoutes`](backend/src/main/java/com/fitcore/web/BillingRoutes.java) holds the shared webhook path. `SecurityConfiguration` and `StripeWebhookController` both reference it, removing the security configuration's dependency on a Stripe controller while billing retains its authorization checks.
- **`membership → security → stripe → membership`:** member identity resolution moved from `MembershipCatalogueEvents` to `AbonamentController`. The observer receives authorized recipient IDs and retains session-authentication checks without depending on `ResourceAccess`.
- **`config → controller → service → membership → config`:** [`BusinessWebConfiguration`](backend/src/main/java/com/fitcore/controller/BusinessWebConfiguration.java), which references controller classes, moved from `config` to `controller`. `LocalMembershipPolicy` can still use `config.DatabaseLocation` without that controller back-reference.

[`BillingPackageBoundariesTest`](backend/src/test/java/com/fitcore/architecture/BillingPackageBoundariesTest.java) remains in the normal JUnit regression suite. It runs the JDK's `jdeps` over compiled application classes, builds a graph of `com.fitcore` package references and fails if `service`, `stripe` or `security` can reach themselves transitively through other packages. It also checks that all three roots were analyzed.

This protects those compiled package boundaries, not every possible architectural rule. It does not enforce a complete layer allowlist, acyclicity of every package, source-only/inlined-constant references or reflective/runtime bean dependencies. Dependency injection and a passing package-cycle check therefore do not establish full DIP or SOLID compliance.

## Authentication and authorization

- `AuthService` authenticates JSON login credentials with Spring Security's `AuthenticationManager`, changes the session ID, applies the CSRF authentication strategy and explicitly saves the security context in the HTTP session.
- Passwords use BCrypt. Public registration creates members only; administrator/trainer creation is not exposed as public registration.
- The session cookie is HTTP-only, cookie-only and `SameSite=Lax`. The local default is HTTP with `Secure=false` and a 30-minute session timeout. Sessions are held in memory.
- Mutations require the token obtained from `/api/auth/csrf`. The signed Stripe webhook POST is the narrowly scoped CSRF exception.
- `SecurityConfiguration` declares route/role allowlists and denies unmatched requests. `ResourceAccess` independently checks role and resource ownership in service entry points. Browser-supplied member/trainer IDs do not establish authority.
- Business DTO validation follows authorization. Unknown/protected properties are rejected, and response DTOs avoid exposing passwords or unrestricted entity graphs. Anonymous API requests receive 401; authorization and CSRF failures receive 403.
- SSE recipients are derived from authenticated identities and server-side affected records. Captured stream authentication is rechecked against the current session before sending; logout or replacement authentication invalidates old streams.

Role route guards improve navigation but do not replace backend checks. Roles are captured at login; there is no runtime administrator account-editing/suspension system. Local password recovery exists as an explicit offline operation, not a public reset flow. Email verification, public password reset, SSO and application-level rate limiting are not implemented. HTTPS, secure-cookie configuration, secret handling and deployment review are required before public hosting. See [security details](docs/security.md).

## Transactions and concurrency

Service operations group related mutations in Spring-managed transactions. Outbound change notifications depend on successful commit. Database constraints complement application checks rather than relying on a page's last displayed state.

### Classes and reservations

`RezervareService` acquires SQLite's writer lock with a native no-op update before checking membership entitlement, duplicate booking and remaining capacity. Class occupancy considers both stored capacity and actual reservations. Saving capacity and creating the reservation occur in the same transaction. Cancellation locks the owned reservation, restores capacity once and removes the reservation atomically.

`ClasaGroupService` follows the same writer-lock discipline for owned class changes. Capacity cannot be reduced below occupied places. Deleting a booked class is blocked by foreign keys and translated to a conflict response. Migration V10 adds a unique `(client, class)` reservation index. These are SQLite write-serialization measures, **not row-level pessimistic locks**.

```mermaid
sequenceDiagram
    actor A as Member A
    participant API as HTTP API
    participant Service as RezervareService
    participant DB as SQLite
    participant Events as MembershipCatalogueEvents
    participant B as Member B browser
    A->>API: POST reservation with session and CSRF
    API->>Service: Reserve for authenticated member
    Service->>DB: Begin transaction and acquire writer lock
    Service->>DB: Check entitlement, duplicate and capacity
    Service->>DB: Update capacity and insert reservation
    Service->>Events: Publish ClassesChanged inside transaction
    alt Successful commit
        Service->>DB: Commit
        Events-->>B: After-commit classes-changed / refresh
        B->>API: Refetch authorized class/reservation resources
        API-->>B: Committed availability
        API-->>A: Reservation response
    else Validation failure or rollback
        Service->>DB: Roll back
        API-->>A: Error; no SSE change notification
    end
```

The response and SSE delivery can race after commit; their order is not an API guarantee. The refresh is authoritative because it reads through the normal protected APIs.

### Coaching and plans

`ColaborareService` locks the owned request before a decision. Acceptance captures all pending/accepted trainer recipients before rejecting competing requests and accepting the selected request. Migration V10 enforces at most one accepted trainer per member with a partial unique index. Repeating an already accepted/rejected decision without a state change emits no event; attempting to accept a competing request already rejected by another decision produces a conflict.

```mermaid
sequenceDiagram
    actor Trainer as Accepting trainer
    participant API as Coaching API
    participant Service as ColaborareService
    participant DB as SQLite
    participant Events as MembershipCatalogueEvents
    participant Member as Member browser
    participant Other as Other affected trainer browsers
    Trainer->>API: Accept owned pending request
    API->>Service: Decide using authenticated trainer
    Service->>DB: Begin transaction and lock owned request
    Service->>DB: Capture pending and accepted trainer IDs
    Service->>DB: Reject competitors; accept selected request
    Service->>Events: Publish CoachingChanged inside transaction
    alt Successful commit
        Service->>DB: Commit
        Events-->>Member: coaching-changed / refresh
        Events-->>Trainer: coaching-changed / refresh
        Events-->>Other: coaching-changed / refresh
        Note over Events: Separate admin hint goes only to administrators
        Member->>API: Refetch own coaching state
        Other->>API: Refetch own requests and clients
    else Conflict or rollback
        Service->>DB: Roll back
        API-->>Trainer: Error; no SSE change notification
    end
```

Rejection also notifies the affected member and trainer after commit. Capturing recipients before the bulk update preserves competing-request synchronization, including the previous active trainer. Pending requests are not protected by a database uniqueness constraint per member/trainer pair; the current UI hides already-pending targets.

`PlanAntrenamentService` creates a plan only for the trainer's accepted client with the personalized-plan entitlement. Plan/exercise writes are transactional and observed by `TrainingPlanObserver`. Members retrieve their own entitled assignment; latest-plan selection breaks same-day ties by descending ID. Multiple active plan rows can exist. There is no plan-editing API/UI; observing persistence updates does not create one.

## Observer and SSE lifecycle

The central implementation is [`MembershipCatalogueEvents`](backend/src/main/java/com/fitcore/membership/MembershipCatalogueEvents.java).

1. A service mutates the domain and publishes a lightweight application event within its transaction.
2. `@TransactionalEventListener(AFTER_COMMIT)` delivers resource-change hints only after success. A rollback produces no outward event. Catalogue provisioning uses its existing explicit `TransactionSynchronization.afterCommit` publication and an ordinary event listener instead.
3. The observer filters its in-memory subscriber registry by event audience and current session authentication.
4. An SSE message contains only `data: refresh`, with a named event type. It contains no member identifiers, fitness records, payment records or entity payloads.
5. The frontend invalidates relevant loaders and refetches through the existing authorized APIs. `useAsyncResource` aborts stale reads and coalesces refresh bursts.

| SSE event | Audience |
| --- | --- |
| `catalogue-changed` | Members and administrators viewing the offer catalogue. |
| `membership-changed` | The affected member. Administrator statistics use a separate admin hint. |
| `classes-changed` | Authenticated subscribers; class availability is shared data. |
| `coaching-changed` | The affected member and captured pending/accepted trainer set. |
| `plan-changed` | The assigned member and authoring trainer. |
| `admin-changed` | Administrators only. |

[`TrainingPlanObserver`](backend/src/main/java/com/fitcore/membership/TrainingPlanObserver.java) observes `@PostPersist`, `@PostUpdate` and `@PostRemove` callbacks on plans and exercises. It schedules one affected-pair publication per transaction. Native bulk SQL bypassing entity callbacks is not covered; this is not database-wide change-data capture.

The original `/api/abonamente/tipuri/events` keeps its member/administrator contract. `/api/events` provides the shared observer to trainers as well. The frontend selects one endpoint per role, not both, and shares one stream per active identity within the page. Separate browser tabs/sessions have separate connections.

Streams use a five-minute `SseEmitter` timeout. Completion, error, timeout and invalid authentication remove subscribers. Native EventSource reconnect remains enabled; opening/reopening a stream, window focus and visibility restoration trigger reconciliation reads. This recovers current state after missed hints. There are no durable event IDs, replay log, broker or cross-instance fan-out guarantees. See [synchronization details](docs/realtime-synchronization.md).

## Stripe billing

[`StripeSandboxConfiguration`](backend/src/main/java/com/fitcore/stripe/StripeSandboxConfiguration.java) verifies the configured sandbox account and balance and rejects live keys/mode. The Stripe Java SDK is pinned to 34.2.0, using API version `2026-11-18.endive`. Supported offers use RON, card payments and fixed-day recurring periods. Payment-free simulation is separately opt-in and disabled in Stripe mode.

### Offers and Checkout

`StripeOfferProvisioning` records a pending operation, calls `StripeOfferClient` outside the database transaction and stores the verified Product/Price mapping in a subsequent transaction. Changing price/duration creates a replacement Price; purchased snapshots keep their original terms. Persisted operation IDs provide stable provider idempotency keys. Uncertain provisioning operations beyond the retry window require review rather than blind recreation.

`StripeCheckoutService` locks the member's purchase state, checks existing active/future periods and reserves an attempt containing the offer, price and return-origin snapshot. A partial unique index allows only one unresolved purchase slot per member. The external Checkout call runs outside the SQLite transaction with a stable `fitcore-v2-checkout-<attempt>` idempotency key. Only validated Stripe-hosted URLs are returned.

Attempt states distinguish `CREATING`, `OPEN`, `COMPLETE` and `CLOSED`. A complete Checkout Session without verified fulfillment still produces a pending application status. A browser redirect or client-side success message cannot grant membership access.

### Verified fulfillment

```mermaid
sequenceDiagram
    actor Browser as Member browser
    participant API as Billing and membership API
    participant Checkout as StripeCheckoutService
    participant Stripe as Stripe sandbox
    participant Webhook as StripeWebhookController
    participant Fulfillment as StripeMembershipFulfillment
    participant Gateway as StripeOfferClient
    participant DB as SQLite
    participant Events as MembershipCatalogueEvents
    Browser->>API: Create Checkout attempt with session and CSRF
    API->>Checkout: Start for authenticated member
    Checkout->>DB: Reserve attempt and snapshot in transaction
    Checkout->>Stripe: Create session with stable idempotency key
    Stripe-->>Checkout: Hosted URL and session ID
    Checkout->>DB: Record session state in transaction
    API-->>Browser: Validated hosted URL
    Browser->>Stripe: Complete hosted card payment
    Stripe->>Webhook: Signed checkout.session.completed or invoice.paid
    Webhook->>Fulfillment: Pass bounded raw body and signature
    Fulfillment->>Fulfillment: Verify signature and sandbox routing
    Fulfillment->>Gateway: Verify routed payment
    Gateway->>Stripe: SDK-read payment and subscription evidence
    Stripe-->>Gateway: Provider evidence
    Gateway-->>Fulfillment: Verified StripePaidPeriod
    Fulfillment->>DB: Begin transaction; lock and check replay/overlap
    alt New valid payment
        Fulfillment->>DB: Insert paid-period snapshot and unique ledger evidence
        Fulfillment->>Events: Publish MembershipChanged inside transaction
        Fulfillment->>DB: Mark attempt fulfilled and commit
        Events-->>Browser: After-commit membership-changed / refresh
        Note over Events: Separate admin hint refreshes statistics
        Browser->>API: Refetch authorized membership/status resources
    else Duplicate or invalid evidence
        Fulfillment->>DB: No duplicate grant; roll back invalid changes
        Note over Webhook,DB: Safe replay or rejected fulfillment; no new membership
    end
```

The webhook endpoint accepts a bounded raw request body (256 KiB) and verifies `Stripe-Signature` with Stripe's `Webhook.constructEvent`. Signed unrelated event types are ignored. The enabled lifecycle events are `checkout.session.completed` and `invoice.paid`; event payloads route work but are not accepted as sufficient payment evidence.

`StripeOfferClient` reads and validates the Checkout Session, subscription, invoice, InvoicePayment, PaymentIntent and charge as applicable. Checks include sandbox/account ownership, member/attempt linkage, expected amount/currency/recurrence, captured non-refunded card payment and paid-period boundaries. Out-of-band/unpaid evidence does not grant access. The resulting `StripePaidPeriod` is passed to the transactional fulfillment component.

`StripeMembershipFulfillment` checks replay and overlap under the writer lock, inserts captured membership terms and durable payment evidence, and updates the attempt atomically. Unique invoice, invoice-payment, payment-intent, charge and event identities prevent duplicate or cross-member reuse. A failed transaction grants no period and sends no SSE hint. Provider calls and SQLite cannot commit atomically together; recorded operation states and stable keys make uncertain/retried work recoverable within the implemented rules.

### Renewals and cancellation

- A verified `invoice.paid` subscription-cycle invoice creates a separate paid period from the original subscription/offer snapshot. Duplicate invoices do not add another period. Out-of-order valid cycles are supported; unpaid gaps are not filled automatically.
- Cancelling an unpaid Checkout attempt expires the owned provider session. A complete session awaiting payment proof cannot be closed as though it were unpaid.
- `StripeSubscriptionCancellation` requests and verifies `cancel_at_period_end` with a stable idempotency key. Already-paid access is preserved. Scheduled and confirmed cancellation boundaries are stored locally.
- Status/purchase-start reconciliation checks provider cancellation state at relevant boundaries. The purchase slot is released only after the provider confirms the subscription ended and all paid periods expired. A provider failure does not release it speculatively.
- There is no `customer.subscription.deleted` webhook handler, Customer Portal integration or durable background reconciliation worker. Refund/chargeback lifecycle, generalized tax/discount/proration handling and live billing are outside the implemented scope.

### Administrator statistics

`AdminService` aggregates verified Stripe paid-period ledger rows, including renewals, using their captured historical amounts rather than today's offer price. Current-month filters use a half-open calendar-month range in the configured clock zone. Unpaid attempts and simulated memberships contribute no revenue. Paid subscriptions this month count verified paid periods, including renewal periods; they are not a count of distinct people or new recurring agreements.

The active-member total follows current membership validity and can include explicitly simulated access; this is separate from billing totals. Responses label revenue as sandbox. `GET /api/admin/users` and `GET /api/admin/dashboard` require administrator access at both HTTP and service boundaries. The Users page filters the returned account list locally by name/email and role, including members, trainers and administrators, with membership details and trainer client/request counters. See [administrator behavior](docs/admin-panel.md) and [membership lifecycle](docs/membership-lifecycle.md).

## SQLite and Flyway

[`DatabasePathPolicy`](backend/src/main/java/com/fitcore/config/DatabasePathPolicy.java) requires exactly one matching database profile (`dev`, `demo` or `test`) and filename; `dev` is the default profile, while demo seeding requires explicit selection. Native development/demo defaults live beneath the user's `.fitcore` directory, separate from the repository. Test databases use explicit temporary paths. Profile metadata, path checks and read-only preflight inspection reject environment mismatches, unsafe paths and silent adoption of the old unversioned `fitcore.db`.

`DatabaseConfiguration` configures Hikari/SQLite with a default pool size of one (configurable from one to eight), WAL mode, `synchronous=NORMAL`, a five-second busy timeout and per-connection foreign-key enforcement. A larger pool does not remove SQLite's single-writer constraint. Flyway runs before Hibernate schema validation; automatic schema creation, clean and baseline-on-migrate are disabled in normal startup.

| Migration | Purpose |
| --- | --- |
| V1 | Initial relational schema and environment metadata. |
| V2 — Java | Secure password migration. |
| V3 — Java | Membership terms, minor-unit money, snapshots, entitlements and lifecycle data. |
| V4 | Durable Stripe offer provisioning state. |
| V5 | Checkout attempts and unresolved purchase protection. |
| V6 — Java | Stripe membership source and initial payment evidence ledger. |
| V7 | Durable offer-change operations. |
| V8 | Subscription cancellation state and purchase-slot release support. |
| V9 | Recurring payment ledger evolution. |
| V10 | Reservation uniqueness and one accepted coaching assignment per member. |

SQL sources are in [`db/migration`](backend/src/main/resources/db/migration); the three Java migrations are in [`database/migration`](backend/src/main/java/com/fitcore/database/migration). `Money` performs exact `BigDecimal` conversion for legacy amount inputs; it is a utility, not a money value-object model. Captured minor-unit amounts and terms preserve purchase history independently of later offer changes.

Membership and reporting rules use an injected clock/time zone. Some class and plan fields still use local date/time APIs, so time handling is not uniformly centralized across the domain.

The `demo` profile seeds synthetic accounts only when explicitly configured with a locally supplied password and fresh data. Seeding is recorded once; restarting or changing a seed password does not reset existing users. The `dev` profile starts empty. See [database setup and backup guidance](docs/database-development.md).

## Docker infrastructure

[`compose.yaml`](compose.yaml) defines the `fitcore-v2` development project.

| Component | Current setup |
| --- | --- |
| Backend | Multi-stage [`backend/Dockerfile`](backend/Dockerfile), pinned Java 21.0.9 images, Gradle wrapper build and executable Boot JAR. Runtime user is UID 10001. |
| Frontend | [`frontend/Dockerfile`](frontend/Dockerfile), pinned Node 24.21.0 / npm 11.21.0, `npm ci`, non-root `node` user and Vite development server. Source/config bind mounts are read-only. |
| Persistence | Project-scoped `sqlite-v2` named volume mounted at `/var/lib/fitcore`. Normal shutdown/recreation keeps data. Different Compose project names separate volumes, not host ports. |
| Networking and health | Host bindings use `127.0.0.1:5173` and `127.0.0.1:8081`. Internal application and host-access networks connect services. Frontend startup waits for backend readiness after migrations and initialization. |
| Optional webhooks | `stripe-webhooks` profile runs Stripe CLI 1.56.0, forwarding the two implemented events to the backend without a published listener port. |

The Vite polling flag controls filesystem watching inside Docker, not periodic HTTP resource polling. Build-context allowlists in [`.dockerignore`](.dockerignore) exclude local databases, private environment files and audit/build artifacts. Stripe secrets are runtime backend/listener configuration and are not passed into the frontend build. Docker administrators can still inspect container environment variables; this is not a production secret-store design.

Compose provides reproducible local infrastructure, not a production deployment template. It has no production static server, TLS termination, public webhook ingress, replicated session store or load-balancing configuration. Startup/configuration commands and the optional sandbox procedure are in the [README](README.md#run-locally) and [Docker guide](docs/docker-development.md).

## Decisions and limitations

| Decision | Benefit | Trade-off |
| --- | --- | --- |
| One Spring application and SQLite | Simple local startup, explicit relational transactions and disposable test databases. | Writes serialize; horizontal scaling requires database and coordination changes. |
| Session cookies and CSRF | Browser sessions without client-stored bearer tokens. | Sessions are process-local; restart loses sessions and multi-instance hosting needs shared state. |
| SSE refresh hints plus authorized GETs | Reuses API authorization and avoids private entity payloads in event messages. | Additional reads, no replay history and process-local subscribers. |
| Post-commit delivery | Rolled-back business changes never appear as successful notifications. | A process failure after commit can lose a hint; reconnect/focus reconciliation recovers current state, not event history. |
| Stored payment/offer snapshots and idempotent SDK work | Historical accuracy and safe replay without long network-held SQLite transactions. | External failures still require operation-state handling and sometimes manual review. |
| Development-oriented Compose and one-time demo seed | Consistent portfolio demonstration without touching a native database. | Production delivery, secrets, backups and provider acceptance remain separate work. |

Other current limits include unpaginated account/resource lists, no plan editing or complete coaching termination workflow, static generic workouts and demonstration-only administrator Reports/Notifications. The trainer's legacy `totalPlans` statistic remains a placeholder; it should not be read as a complete analytics capability. The generic SSE registry does not propagate changes between backend processes, and native/bulk database changes are not universally observed.

Future work includes production hosting and payment acceptance, completing those lifecycle/UI controls, pagination, and a database/session/event transport strategy suitable for multiple backend instances. These are planned extensions, not implemented guarantees. There is no claim of high availability, complete financial accounting or production payment readiness.

## Verification and supporting documentation

The latest recorded QA.01 run on **10 December 2026** reports **272 backend tests**, **160 frontend tests with one worker**, **23 browser checks**, **one Compose credential-isolation test**, **10 validated migrations**, and successful strict lint and production builds. Regression reports contain no failures, errors or skips. Backend coverage includes 77 Stripe tests alongside security, concurrency, rollback, scoped synchronization and administrator checks.

Disposable Docker startup and persistence across container recreation were verified. Stripe sandbox account/balance connectivity was checked read-only; a fresh external hosted payment/webhook round trip was not executed in that run. Existing screenshots illustrate UI states rather than proving a new live provider interaction. This documentation change does not rerun expensive suites or alter application/data files.

Supporting implementation guides:

- [Security](docs/security.md)
- [Frontend architecture](docs/frontend-architecture.md)
- [Membership lifecycle](docs/membership-lifecycle.md)
- [Real-time synchronization](docs/realtime-synchronization.md)
- [Administrator data and statistics](docs/admin-panel.md)
- [SQLite environments and migrations](docs/database-development.md)
- [Docker and sandbox configuration](docs/docker-development.md)

Private environment files, local databases and raw audit artifacts are not public setup prerequisites and should remain outside published documentation.
