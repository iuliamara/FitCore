# Task 07 implementation and verification — 2 December 2026

## Task 07.1 follow-up

The original Task 07 results below are historical evidence. Manual sandbox work
subsequently reported working WSL CLI/mirrored networking, account/API validation,
Product/Price provisioning, offer mapping and Customer creation. Checkout creation
then failed on Endive's removed payment_method_types input. No actual hosted
payment, signed payment webhook or paid membership fulfillment is yet verified.

Task 07.1 replaces that creation filter with allowed_payment_method_types, retains
the response's payment_method_types field, tests encoded SDK recovery without
rotating keys, and adds private local environment/startup scripts. The current
setup uses WSL --latest with an exact manual readiness-version check, preserves
the saved CLI profile and does not change account API defaults. It supersedes the
old setup instructions; no login/reprovisioning is needed for existing resources.

See [current setup/recovery](stripe-checkout.md#exact-local-sandbox-setup-manual-milestone)
and [Task 07.1 verification](task071-verification.md) for updated files/counts,
persistent configuration, database preservation and remaining manual milestones.

Task 07 is implemented. Automated tests, compilation, lint, packaging, supported
database upgrade and offline browser checks passed. **Actual end-to-end Stripe
sandbox payment verification remains pending.** No real or external sandbox
payment was executed, and no Stripe account resources were created in this session.

The repository started clean at a296a7c (Task 06). Work is confined to Task 07;
no Task 08/09 implementation, Git initialization, commit or push was performed.

## 1. Initial architecture findings

Reviewed README, database/security/frontend/membership documentation, Stripe plan,
Task 06 verification, entities, services, repositories, transaction boundaries,
constraints, security contracts, AuthProvider/API client and membership/admin UI.
Task 06 already supplied exact RON bani, immutable snapshots, shared capture,
eligibility/history and overlap protection. Billing therefore calls a private
verified fulfillment transaction using those same rules, rather than a second
access model or a public activation endpoint.

## 2. SDK, API and toolchain

Official stripe-java **34.2.0** is the only new application dependency. SDK API
constant and every request/snapshot webhook are pinned to **2026-11-18.endive**.
Hosted subscription Checkout needs no Stripe.js. The real SDK transport test
checks version/idempotency headers and form encoding; SDK HMAC validates test
webhooks. Official sources and schema rationale are in [stripe-checkout.md](stripe-checkout.md).

Verified toolchain: Microsoft OpenJDK 21.0.9+10, Gradle wrapper 8.14, Spring Boot
3.2.5, Node 24.21.0, npm 11.21.0, React 19.2.4, Vite 8.0.3, Router 7.18.7 and
Vitest 5.1.2. No unrelated dependency or lockfile upgrade was made.

## 3. Sandbox configuration and secrets

Stripe defaults off. Enabled mode requires private test key, endpoint signing
secret, expected account ID and trusted same-origin return URLs. Startup verifies
the canonical account and balance test mode, rather than relying only on prefixes.
Retrieved objects must explicitly be test mode. Live/Connect/mismatched-version
events fail before intake. No real credentials were written, printed or searched
for in unrelated applications. .env.example contains blank placeholders only;
existing ignore protections and required wrapper JAR inclusion remain intact.

## 4. Offer-to-Price strategy

ADMIN explicitly verifies active Product and recurring per-unit licensed Price:
RON, exact integer amount, quantity one and matching fixed-day/week interval.
No calendar-month/year conversion or automatic startup synchronization exists.
Full captured offer terms are hashed; changed terms invalidate current readiness.
Old attempts/memberships retain their snapshot/Price. No mapping or mismatched/
archived resources prevent purchase, without changing historical access.

## 5. Customer persistence

One durable association/operation per authenticated member and account:test scope.
Persisted UUID keys make Customer creation recoverable and idempotent. Customer
is reused across attempts and restart; browser-selected Customer IDs and email-only
identification are unavailable. Only operation/scope metadata is sent, without
fitness profile data. DB uniqueness guards local concurrent associations.

## 6. Checkout lifecycle

CREATING, OPEN, CONFIRMING, PAYMENT_FAILED, EXPIRED, COMPLETED and
RECONCILIATION_REQUIRED have explicit behavior. Pending state grants no access.
One partial unique pending attempt per member/scope, valid/future membership
checks and existing subscription association checks prevent conflicting initial
purchases. Terms, amount, interval, owner and provider references survive restart.

## 7. Checkout creation

CLIENT sends only offerId with session and CSRF. Canonical Price/Product validation
precedes durable intent; Customer and Session operations use stable persisted keys.
Checkout is subscription mode, one recurring item, quantity one and card only,
with server return URLs and correlation metadata. No trials/coupons/tax/adjustable
quantity is enabled. Both sides validate the hosted URL. External calls run
outside SQLite write transactions; creation alone does not grant membership.

## 8. Webhook security

Only exact POST /api/billing/webhooks/stripe is anonymous/CSRF-exempt. SDK signature
verification uses the unmodified body and default timestamp tolerance. Invalid,
missing, modified, expired, malformed, live or incompatible events return 400.
Ordinary role/ownership/CSRF/closed-input safeguards remain. Safe errors omit
provider exceptions and secrets; retryable intake/processing failures return 503.

## 9. Initial payment verification

Canonical Session, active nontrial Subscription, subscription_create paid Invoice,
single expected nonprorated line, default paid InvoicePayment, succeeded
PaymentIntent and captured card Charge must agree on Customer/subscription,
Price/quantity, exact positive RON amount and scope. No out-of-band, zero amount,
tax/discount/credit/balance adjustment or unrelated/later invoice can grant access.
Browser returns and metadata alone are insufficient proof.

## 10. Membership transaction

Private fulfillInitial rechecks history/overlap and uses existing
AbonamentClient.capture, recognized benefits and immutable terms. It atomically
saves the VERIFIED_BILLING period/entitlements, SANDBOX_PAID initial payment and
completed attempt. Access uses canonical invoice-line start/end instants. A paid
conflict preserves payment plus reconciliation without overlapping access.

## 11. Idempotency and event ordering

Unique receipts store minimal event/scope/type/object/recovery facts. Grant
uniqueness also protects against distinct/concurrent events for the same invoice.
Receipts complete only after fulfillment commits. Rollback and crash/acknowledgment
retry are safe. Invoice-before-Session-binding can recover a unique canonical
Session. Stale failure/expiration cannot undo success. Later invoices/subscription
events are durably deferred rather than extending access.

## 12. Payment records

Initial verified facts retain attempt/member/scope, Customer/Subscription/Invoice/
PaymentIntent, integer amount/currency, paid timestamp and covered period with
SANDBOX_PAID status. They remain separate from entitlement snapshots and production
revenue. No card data, payment-method secret or fictitious historical payment is stored.

## 13. Failure and recovery

Same-attempt refresh and stable-key retries recover ambiguous creation and
transient failures. Creation stops at 23 hours to avoid a new resource after
provider idempotency expiry. Stripe redelivery, member canonical refresh and
ADMIN retained-event retry are supported. Unsafe ambiguity or paid conflicts keep
a reconciliation hold; no generic release/refund/reassociation tool is provided.
The guide specifies operator review without deleting audit rows or granting free
access. No scheduler or automatic mutation retry loop was added.

## 14. Legacy access

Existing local/demo/legacy periods and captured conditions are preserved. Valid
or future periods prevent initial Checkout; expired history alone does not.
There is no retroactive Stripe association or automatic recurring conversion.
When Stripe is enabled, all local free acquire/replace/renew/end paths and the
old alias are disabled server-side even if the demo flag is true.

## 15. Migration and constraints

V4 adds five focused billing tables, owner/recovery indexes, FKs, state/currency/
integer money checks and unique Customer/Session/Subscription/invoice/payment/
event/attempt grants. It extends membership source validation with VERIFIED_BILLING
while preserving membership/entitlement rows, self-predecessors, sequence, triggers
and indexes. V1–V3 hashes are unchanged. Fresh/repeated migration, Hibernate
validation, supported upgrade, rollback and restart persistence are tested.

An actual supported V3 demo copy was upgraded with the packaged application,
without a seed password. All 15 existing domain/metadata tables had identical
ordered row digests before/after: 8 users, 5 clients, 9 membership periods, 21
captured entitlements, 5 offers, 30 classes and 44 reservations, among other
preserved rows. Source copy SHA-256 remained
4B950E926F36360CFCFB55FA8C0D37B35A25AA56DB1B239EF6E6927471BCFBAC.
Migrations advanced 1,2,3→1,2,3,4; five new billing tables were empty.
PRAGMA quick_check=ok and foreign_key_check returned zero violations. Temporary
application processes were stopped.

## 16. API contracts

Under /api/billing: authenticated GET /catalog; CLIENT POST /checkout with only
offerId; CLIENT-owner GET /attempts/{uuid} and CSRF POST /refresh; ADMIN CSRF POST
/offers/{id}/mapping with only productId/priceId/interval/intervalCount; ADMIN CSRF
POST /events/{id}/retry; exact signed POST /webhooks/stripe. Safe owned status is
attemptId/state/membershipId/reason/sandbox and resumable private checkoutUrl.
Full request/response and error details are in [the API table](stripe-checkout.md#api-contracts).

## 17. Member interface

Existing shell/provider/routing remain. Membership offers show exact recurring
price/interval, sandbox labels and availability. Pending UI disables duplicates
and links the existing attempt. The protected return page checks ownership, has
explicit refresh, unmount read cancellation, failure/expiry/reconciliation/network
feedback and freshly loads membership only after server confirmation. Cancel
return is not asserted as proof of nonpayment. Disabled Stripe preserves demo UI.

## 18. Administrator interface

A minimal mapping form verifies IDs and explicit fixed-day/week interval. It
distinguishes configured readiness, existing mapping requiring review and absent
mapping, shows Product/Price/interval/last verification, and refreshes after local
offer edits. No credentials, refund/payment admin or financial dashboard is exposed.

## 19. Backend automated coverage

All original **168** tests remain; only four existing Flyway version/count
expectations advance to V4. New coverage: **46** Checkout integration cases,
**15** SDK/configuration cases and **4** migration/offline/restart cases = **65**.
Tests use actual temporary SQLite files, real services/transactions/security and
only a controlled Stripe HTTP boundary. Additional SDK tests use real form
transport and signature verification without credentials or network. Concurrent
Checkout/webhook cases, ambiguous Customer/Session creation, payment mismatches,
rollback/retry, ownership and later-invoice deferral are exercised.

## 20. Frontend automated coverage

All original **99** tests remain. **20** Checkout/provider/router/admin cases and
**7** hosted navigation cases add **27**. HTTP adapter/navigation boundaries are
controlled; real AuthProvider, router, shared UI and API interceptors run. No
frontend tests use Stripe connectivity or an actual card.

## 21. Actual test results

| Suite | Tests | Failures | Errors | Skips |
| --- | ---: | ---: | ---: | ---: |
| Backend JUnit | 233 | 0 | 0 | 0 |
| Frontend Vitest | 126 | 0 | 0 | 0 |

The final runs passed. Earlier development failures (an invalid fixture event ID,
a component constant export and a missing Stripe-enabled simulation UI guard)
were corrected and rechecked; no assertions/rules were disabled. Generated reports
are ignored at backend/build/test-results/test and frontend/test-results/frontend.xml.

## 22. Build, lint and offline browser results

Commands executed from C:\ISS\gym-app with JAVA_HOME pointing to JDK 21:

~~~powershell
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
~~~

Backend tests and executable JAR packaging passed; the wrapper supplied Gradle.
Frontend strict lint passed with zero warnings and no suppression added. Vite
production build passed (110 modules): HTML 0.45 kB, CSS 10.99 kB, JS 358.25 kB
(gzip 109.62 kB). The backend build reports the existing Gradle 9 deprecation
notice; supported Gradle remains 8.14. A transient Maven DNS failure retrieving
the pinned SDK was resolved; it is not a remaining execution blocker.

Actual headless Edge verification used disposable demo data with Stripe disabled:
member simulation, exact price/history, duplicate conflict, classes/cancellation,
benefit denial/allowed coaching, expired denial, admin create/edit/archive/reactivate,
snapshot preservation, adjacent renewal, trainer navigation and same-database
restart without seed password all passed. Sessions reset on restart, local
simulation disabled afterward, refresh/logout worked. 176 JSON responses scanned:
zero leaks, zero unreadable responses, zero JavaScript errors, clean browser storage.
All temporary browser/frontend/backend processes were stopped. This was an
offline regression check, not Stripe-hosted payment verification.

## 23. Actual Stripe sandbox milestone — pending

No FitCore-specific key, signing secret or account ID was configured in process,
user or machine variables. Only those specific names were checked; unrelated apps
and UntoldFestivalApp credentials were not searched or reused.

The installed npm CLI wrapper 1.55.1 could not execute. Official Windows x64 CLI
1.55.1 was downloaded into ignored build tools, with published ZIP SHA-256 verified:
BD7C2EDAD89007765EE78B6756EDE63F2EF6FA83EC03146F28D6D04DEE8447D3.
Windows Application Control then blocked the native executable, including the
approved execution attempt. No policy bypass was attempted. An approved working
CLI plus FitCore sandbox configuration/account interaction is required.

Consequently no real Customer/Product/Price/Session/Subscription/Invoice, hosted
test-card payment, real provider webhook forwarding/replay or provider cleanup was
performed. Deterministic API/SDK verification is explicitly separate from this
unexecuted milestone. External compatibility and end-to-end payment success are
not claimed.

## 24. Exact manual setup and verification

[stripe-checkout.md](stripe-checkout.md#exact-local-sandbox-setup-manual-milestone)
contains complete PowerShell 7 commands: approved CLI installation/login, sandbox
default snapshot API version, exact forwarding event list/URL, private Read-Host
key prompts, unique absolute demo DB path, JAR/frontend startup, explicit 1999-bani/
30-day Product/Price provisioning and ADMIN mapping. It also supplies success
(4242424242424242), decline (4000000000009995), cancel, duplicate event retry,
ownership, restart, simulation-disabled and test-resource cleanup checks. These
commands are documented manual steps, not claims of external execution.

## 25. Protected historical databases and migrations

These original database files were only hashed, never used as application,
migration, test or SQLite inspection targets. Their lengths and SHA-256 values
match before and after the task:

| Absolute file | Bytes | Before SHA-256 | After SHA-256 |
| --- | ---: | --- | --- |
| C:\ISS\gym-app\fitcore.db | 102400 | EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF | EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF |
| C:\ISS\gym-app\backend\fitcore.db | 110592 | 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F | 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F |

V1 unchanged: CBDAEE10B1371C196DF000364F3784A6337D31E05CFFDC9BB1EFEA8074426E24.
V2 unchanged: 4C2EA767E5DA0252C55F63F9FBBB0F65A127A2B5A266330706E7BAF56D01B5B2.
V3 unchanged: B86BD9161234A4D7DC1BD90896DC3873275A22079B522A8B8E6A210969DA0B0C.
No existing project data was deleted. Runtime targets were isolated disposable
databases and a copy of the supported Task 06 demo fixture.

## 26. Complete file inventory and Git status

Existing Git repository: C:\ISS\gym-app, HEAD a296a7c. The initial tree was clean;
final work is uncommitted. No new repository, branch, commit or push was created.
.gitignore was already sufficient and remains unchanged; databases/sidecars,
environment secrets, distributions/tools, dependencies and outputs are ignored,
while the required Gradle wrapper JAR remains included.

Modified (18 files):

- C:\ISS\gym-app\.env.example
- C:\ISS\gym-app\README.md
- C:\ISS\gym-app\backend\build.gradle
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\config\BusinessWebConfiguration.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\controller\BusinessExceptionHandler.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\membership\LocalMembershipPolicy.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\model\AbonamentClient.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\security\SecurityConfiguration.java
- C:\ISS\gym-app\backend\src\main\resources\application.properties
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\database\DatabaseInfrastructureTest.java
- C:\ISS\gym-app\docs\database-development.md
- C:\ISS\gym-app\docs\frontend-architecture.md
- C:\ISS\gym-app\docs\membership-lifecycle.md
- C:\ISS\gym-app\docs\security.md
- C:\ISS\gym-app\docs\stripe-integration-plan.md
- C:\ISS\gym-app\frontend\src\app\routing\AppRoutes.jsx
- C:\ISS\gym-app\frontend\src\pages\AdminSubscriptions.jsx
- C:\ISS\gym-app\frontend\src\pages\Subscription.jsx

Created (19 files):

- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingConfiguration.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingController.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingFailure.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingService.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingWebhooks.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\StripeApi.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\StripeSdkApi.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\StripeSettings.java
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\database\migration\V4__stripe_checkout.java
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\billing\CheckoutIntegrationTest.java
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\billing\StripeSdkConfigurationTest.java
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\database\StripeMigrationTest.java
- C:\ISS\gym-app\frontend\src\billing\AdminStripeMapping.jsx
- C:\ISS\gym-app\frontend\src\billing\Checkout.test.jsx
- C:\ISS\gym-app\frontend\src\billing\CheckoutReturn.jsx
- C:\ISS\gym-app\frontend\src\billing\checkoutNavigation.js
- C:\ISS\gym-app\frontend\src\billing\checkoutNavigation.test.js
- C:\ISS\gym-app\docs\stripe-checkout.md
- C:\ISS\gym-app\docs\task07-verification.md

Ignored local verification material includes C:\ISS\gym-app\.build-env\task07-runtime.ps1,
task07-browser.mjs, task07-vite.config.mjs, task07-upgrade.ps1 and
task07-upgrade-check.py in that same tools directory; upgrade evidence under
C:\ISS\gym-app\.build-env\task07-upgrade-fixture; browser/restart evidence under
C:\ISS\gym-app\.build-env\task07-runtime-725e35e6a00b4b369be0c76b3c4ba4dc;
the exact SDK retrieval artifact C:\ISS\gym-app\.build-env\stripe-java-34.2.0.jar;
and the official CLI ZIP/checksum/binary under
C:\ISS\gym-app\.build-env\stripe-cli-1.55.1. These are local tools/evidence, not
application dependencies committed into source. Generated Gradle/npm reports and
bundles remain ignored. No real secrets are present in these reports.

## 27. Remaining limitations

External sandbox compatibility/payment success is unverified until the manual
milestone runs. There is no background event worker, automatic post-window
reassociation or general reconciliation UI. Later subscription status remains
deferred and may intentionally block another initial purchase. Current readiness
is last verified local configuration, with canonical checks on Checkout creation.
Session authentication remains process-local; backend restart requires login.
Known prior class capacity/concurrency, coaching replay and unrelated admin/workout
limitations remain outside scope. No production billing readiness is claimed.

## 28. Deferred Tasks 08 and 09

Complete renewal/cancellation/failure/grace/change handling, proration/schedules,
legacy conversion, Portal, invoice history and financial/refund/dispute/tax policy
remain later work according to the actual next specifications. Deferred signed
events preserve provider references without granting additional initial access.
No Task 08 or Task 09 implementation was started.

## 29. Money and cleanup

No real money, real cards or live credentials were used. No external sandbox
payments or resources were created, so no remote test subscription needed cleanup.
Only owned temporary local verification processes were stopped. Existing data,
original databases and unrelated resources were preserved.

## 30. Suggested commit message

feat(billing): add sandbox Stripe Checkout and verified initial membership payment

This is a suggestion only; no commit or push was performed.
