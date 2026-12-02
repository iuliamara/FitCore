# Task 06 verification — membership lifecycle and entitlements

Verified **2026-11-29** in C:\ISS\gym-app. Initial Git working tree was clean at
`e89fbc2 refactor(frontend): add protected routing and shared authenticated layouts`.
Task 06 is implemented. No Task 07 implementation, commit or push was performed.

## 1. Initial membership findings

The model used Double offer prices, mutable live offer relationships and an
active flag as the main validity query. Acquisition deactivated previous
memberships and inserted a new one through separate repository saves. Archived
offers remained acquirable. Benefits were descriptive, and booking, coaching
requests and assigned-plan access lacked centralized membership eligibility.

The requested README/database/security/frontend and Task 03–05 verification
documents were reviewed. Entities, repositories, controllers, strict DTOs, all
membership consumers, demo initialization, migrations and existing tests were
inspected. The original requirements document was used as specification evidence
for class/trainer/assigned-plan membership rules, not as execution instructions.

## 2. Revised domain architecture

Offers remain TipAbonament; acquired access periods remain AbonamentClient.
Entitlement is a small enum, independent from roles/ownership. New periods copy
offer conditions and benefits. MembershipEligibility owns date/benefit policy;
LocalMembershipPolicy gates temporary simulation operations. No payment provider
or financial transaction is represented.

Full design and Mermaid model: [membership lifecycle](membership-lifecycle.md).

## 3. Exact monetary representation

New persistence/API values are integer pretBani, explicit RON, positive and
bounded at 999999999999 bani. New floating prices and numeric-string coercion are
rejected. Admin decimal text converts with BigInt and at most two decimal places;
display uses exact integer whole/bani components.

Legacy conversion uses BigDecimal over the recorded decimal value, HALF_UP to
bani. 19.995→2000 and 0.29→29 are tested. Invalid/unsupported legacy prices fail
safely; zero amounts are retained but the offer is archived/review-required.
Historical membership acquisition prices are null/unknown, never reconstructed
as verified paid amounts.

## 4. Offer lifecycle

ADMIN lists all, creates/edits valid terms, archives and reactivates reviewed
positive-price offers. Other authenticated roles see only selectable offers.
Archived/unreviewed offers cannot be newly acquired or renewed. Existing period
snapshots remain valid and unchanged after edits or archival. No destructive
offer deletion was added.

## 5. Structured entitlements

GYM_ACCESS, GROUP_CLASS_BOOKING, PERSONAL_TRAINER_REQUEST and
PERSONALIZED_TRAINING_PROGRAM are stored in constrained offer/period collections.
Administrators configure recognized codes through checkboxes. Unknown, numeric,
null and empty configurations are rejected. Configurable names/free text do not
decide runtime access.

V3's one-time Basic/Full/VIP mapping is explicit legacy compatibility. Unknown
legacy names receive no inferred benefits and require review; the absence of
reliable historical terms remains explicit rather than silently granting access.

## 6. Validity and boundaries

UTC epoch milliseconds and an injected Clock determine validity:
OPEN and start <= now < expiration, plus the required snapshot benefit.
New offer days are fixed 24-hour durations. UI instants explicitly say UTC.
FUTURE, ACTIVE and EXPIRED are derived; ENDED and REPLACED are terminal.
Natural expiration needs no scheduler and does not rewrite history.
Contractual expiration is retained when an effective ending is recorded.

## 7. Lifecycle operations

Initial acquisition refuses any current/future OPEN period and never silently
replaces. Same/different duplicate selection returns a predictable conflict.
Renewal creates a separate adjacent future period with current offer terms.
Replacement explicitly closes the old period and inserts a new snapshot.
Ending is terminal. One successor prevents duplicate/replayed renewal/change.
Future/terminal/incompatible transitions are rejected.

These operations are local simulations only. Proration, paid cancellation,
deferred downgrades, recurring billing and payment-dependent grants remain future
work; they are not presented as complete.

## 8. Temporary local activation restriction

FITCORE_LOCAL_MEMBERSHIPS_ENABLED defaults false in ordinary development/test.
The explicit demo profile opts in; false disables it there as well. Every local
acquire/replace/renew/end route and the old /activeaza compatibility alias invokes
the same backend guard. The UI reads the server capability and hides simulation
actions when disabled. Neither caller prices/benefits nor paid flags are accepted.

Tests cover disabled endpoints/alias. Browser restart explicitly disabled local
simulation: buttons disappeared and direct acquisition returned
409 LOCAL_SIMULATION_DISABLED. Task 07 must remove/disable this temporary HTTP
surface in the payment-backed environment.

## 9. Transactions and invariants

Offer and membership mutations are transactional. A replacement insertion failure
rolls back the already-flushed terminal transition. FKs, code/state/range/money
checks, immutable snapshot/terminal triggers, unique owned predecessor and
overlap triggers protect the model. Adjacent/nonoverlapping future OPEN periods
are allowed; a unique boolean-active constraint was deliberately avoided.

Three actual concurrent MockMvc/SQLite tests race acquisition, replacement and
renewal with separate transactions. Each yields exactly one 201 and one 409,
without overlapping OPEN periods or partial history. Membership SQLite busy/
locked errors map narrowly to safe conflicts; no automatic retry was introduced.
This does not claim distributed Stripe idempotency or reservation concurrency.

## 10. Migration introduced

Java V3__membership_terms is the next production migration. V1 and V2 are
unchanged. V3 transactionally rebuilds only the two membership tables, adds
entitlement tables, removes floating price/active-flag persistence for memberships,
and creates constraints/triggers/indexes.

IDs, offer/member relationships, numeric date instants and AUTOINCREMENT
high-water marks are preserved. Unknown prices/creation/early-ending information
are explicitly uncertain. Conflicting open legacy rows fail for offline review,
rather than selecting an arbitrary winner. Tests verify repeat execution and
DDL/data rollback after a rebuild begins. Fresh Hibernate validation passes.

## 11. Supported existing-data upgrade

A copy of the completed Task 05 versioned demo database was made before edits:

- Source: .build-env/task05-runtime-aeb0c329902b4259a7223f74fa396619/fitcore-demo.db
- Copy: .build-env/task06-upgrade-fixture/fitcore-demo.db
- Source/copy initial SHA-256: E662C3A71710B839B186726E20C2E8F2C5688005B9321770A69A86E52486FD79

Only the copy was started/migrated. It upgraded [1,2]→[1,2,3], passed application
startup and Hibernate validation without a demo password, and preserved its seed
ledger without reseeding.

Before/after comparison confirms all eight accounts (including encoded
credentials), five client relationships, two trainers, one staff account, 732
classes, 1097 reservations, five collaborations, three plans, seven exercises,
seed/environment records and other non-membership values are unchanged.
Non-membership digest both times:
f62c3738cdb44b839edbc2947248cae13f9e39e33d0a052deda8c0f460a049a5.

All five offer IDs and converted amounts, all six membership IDs/relationships/
date instants, and explicitly unknown historical acquisition prices were
verified. quick_check=ok, foreign_key_check=0, all accounts encoded.
Sanitized before/after reports remain in ignored .build-env/task06-upgrade-*.json.

## 12. Eligibility integrations

New reservations require GROUP_CLASS_BOOKING; new trainer requests require
PERSONAL_TRAINER_REQUEST. Personalized plan creation retains accepted-coaching
checks and requires the target member's PERSONALIZED_TRAINING_PROGRAM; assigned
plan access requires that entitlement and current validity (UC-12).

Expired/future/ended/missing/wrong-benefit states are denied with safe 422 reasons,
separate from 401/403. Owner-authorized reservation cancellation remains possible
after expiry. Coaching, reservations and plans are retained; expiration does not
terminate or delete them. Existing generic-plan display stays visible.
Roles, private-resource masking and ownership remain independently enforced.

## 13. API contract changes

OfferRequest replaces pret with pretBani, moneda and entitlements; name, duration
and description remain. Member catalogs exclude unavailable offers.
MembershipResponse.tip is a snapshot, with UTC period/ending, derived validity,
source/term certainty and predecessor information.

New own-member GET routes: /api/abonamente/client/{clientId}/istoric and
/eligibilitate. New CLIENT/CSRF/local-only POST routes:
 /api/abonamente/local/acquire, /replace, /renew, /end.
The old POST /activeaza remains a guarded temporary compatibility alias.
These six additions bring the explicit application route count from 35 to 41.

Acquisition accepts only tipId; replacement accepts membershipId/tipId;
renew/end accept only membershipId. Prices, entitlements and lifecycle fields
cannot be supplied as acquisition claims. Full DTO/error/role matrix is in
[membership lifecycle](membership-lifecycle.md).

## 14. Member interface

The existing /member/membership route/shell displays current access, start/
expiration, approximate remaining days, snapshotted benefits, available exact
prices/durations and full membership history. Expired/future/no-membership and
legacy uncertainty states are explicit. Local actions say Simulează and state
that no payment occurred. Disabled environments advertise no paid checkout.

Existing loading/empty/error/success components and centralized auth/API remain.

## 15. Administrator interface

The existing /admin/subscriptions route supports exact decimal entry→bani,
fixed RON currency, validated duration/name/description and entitlement
checkboxes. Available/archived/review-required offers are visible; create/edit/
archive/reactivate work. The page explains that edits affect future acquisitions
and do not rewrite existing periods or record revenue.

## 16. Demo updates

Fresh demos append member.none@example.test after the original IDs 1..7.
The eight accounts have encoded passwords. Basic, Full, VIP Annual and archived
offers have coherent explicit benefits and integer prices. Five period examples
include current, naturally expired and ended history; the new member has none.

Explicit demo activation, transactional one-time seeding, version-1 seed history
and non-destructive restarts remain. Existing supported demos are upgraded, not
reseeded or supplemented with new accounts.

## 17. Backend tests added and expectations updated

Added 55 meaningful cases:

| New suite | Cases | Main coverage |
| --- | ---: | --- |
| MembershipDomainTest | 43 | Monetary/offer validation, snapshots/archive, half-open lifecycle boundaries, acquisition/renewal/replacement/end, rollback, eligibility, ownership/overposting, three real concurrent races |
| MembershipMigrationTest | 11 | Decimal conversion, V2 upgrade, unknown terms/price, preserved IDs/sequences/relationships, fresh validation, repeatability, conflict refusal, DDL rollback, FK/code/range/overlap/immutability constraints, ordinary dev default disabled |
| LocalAcquisitionDisabledTest | 1 | All four local HTTP operations plus compatibility alias fail closed; server capability false |

All original 113 cases remain, with these explicit compatibility changes:

- DatabaseInfrastructureTest: expected migration version/count 3, successful V90
  total 4, all Java migration beans supplied; positive 10001-bani persistence
  fixture replaces obsolete zero-price creation; raw price constraints use the
  revised columns. Repository/identity/FK/schema-failure/rollback checks remain.
- DemoDatabaseTest: eight users/five clients and eight encoded accounts; current
  membership count uses the test Clock/date policy; restart edit/assertion uses
  ENDED/effective end instead of the removed flag. Other seed/relationship checks remain.
- AuthenticationIntegrationTest: authorized offer fixture uses integer bani,
  explicit RON and benefits. All role/session/ownership assertions remain.
- AuthorizationContractTest: valid offer fixture uses positive exact bani/
  currency/benefits; malformed amounts use the new field. Positive booking/
  coaching fixtures acquire VIP benefits instead of Basic/no membership.
  Member catalog expectation changes 4→3 because archived offers are excluded.
  Private denial, overposting, CSRF, method, minimization and revocation-race checks remain.
- CredentialMigrationTest and DatabasePathPolicyTest are unchanged.

No test was deleted/skipped and no authorization assertion was weakened.

## 18. Frontend tests added

All original 66 tests remain. Added MembershipPages.test.jsx (18 cases) and
utils/membership.test.js (15 cases): exact conversion/display and invalid inputs,
no/current/expired/future states, unknown legacy price, structured benefits,
archived/empty catalog, disabled simulation, acquire/renew feedback/conflicts,
loading/error/retry, eligibility feedback with retained identity, and admin
validation/create/edit/archive/reactivation. Real provider/router/interceptors
are retained; only controlled HTTP adapters are mocked. No new testing framework
or dependency was added.

## 19. Actual automated test results

| Suite | Tests | Failures | Errors | Skips |
| --- | ---: | ---: | ---: | ---: |
| DatabasePathPolicyTest | 9 | 0 | 0 | 0 |
| DatabaseInfrastructureTest | 6 | 0 | 0 | 0 |
| DemoDatabaseTest | 5 | 0 | 0 | 0 |
| MembershipMigrationTest | 11 | 0 | 0 | 0 |
| LocalAcquisitionDisabledTest | 1 | 0 | 0 | 0 |
| MembershipDomainTest | 43 | 0 | 0 | 0 |
| AuthenticationIntegrationTest | 34 | 0 | 0 | 0 |
| AuthorizationContractTest | 54 | 0 | 0 | 0 |
| CredentialMigrationTest | 5 | 0 | 0 | 0 |
| **Backend total** | **168** | **0** | **0** | **0** |
| **Frontend, five files** | **99** | **0** | **0** | **0** |

The required backend test command and final clean build both executed. The final
clean build reran every test. Final frontend CI results are
frontend/test-results/frontend.xml; backend XML/HTML reports are under backend/build.

Earlier failures were resolved: obsolete fixture/catalog expectations, a managed
immutable Set causing offer-update failure (entity collections now mutable),
and un-translated EntityManager SQLite contention returning 500 (now a narrow
membership conflict). New concurrency expectations were retained at 201/409,
rather than loosened. All final checks pass.

## 20. Actual runtime/browser results

Headless Microsoft Edge/Playwright used the production Vite bundle at
http://localhost:15176 and backend 18086, only against a new 14-day demo:

.build-env/task06-runtime-e648952e2d184a3ca3db4462974cc630/fitcore-demo.db

The generated password was passed only through private process environment,
never printed or placed in arguments. Existing ports/processes were not stopped.

| Workflow | Observed result |
| --- | --- |
| Member without membership | Login, no-membership/empty-history states, available offers and exact RON display |
| Local acquisition | Explicit simulation label, 201 period, active view/history, exact target-only body |
| Duplicate acquisition | Real browser API probe returns 409 MEMBERSHIP_ALREADY_EXISTS |
| Group entitlement | Eligible booking/cancellation succeeds |
| Full without personal benefit | Trainer request 422 and readable entitlement feedback; account retained |
| Explicit simulated replacement to VIP | Old row REPLACED, new snapshot, trainer request succeeds |
| Expired member | Expired display; reservation/trainer/assigned-plan calls denied; identity retained |
| Admin create | 19,99 RON becomes exactly 1999 bani; selected structured benefits persisted |
| Acquire before admin edit | New period snapshots the original offer |
| Admin edit | 20.01 becomes 2001 bani; benefit removal and rename affect future conditions |
| Archive | Offer excluded from member cards; direct new acquisition rejects OFFER_UNAVAILABLE |
| Existing acquired conditions | Name/price/benefit snapshot unchanged; class booking still works after archive/benefit removal |
| Reactivate | Edited offer becomes selectable again |
| Renewal | Adjacent FUTURE period uses new 2001-bani/benefit conditions; current period unchanged |
| Trainer/auth/navigation | Existing client page, account switching and logout continue working |
| Backend restart | Same DB, no seed password; sessions reset, relogin/refresh succeeds; history/offer changes unchanged |
| Disable local simulation on restart | All simulation buttons absent; direct acquisition returns LOCAL_SIMULATION_DISABLED |
| Browser storage | Empty localStorage/sessionStorage; JSESSIONID not readable through document.cookie |
| JSON audit | 156 bodies inspected, 0 unavailable, 0 credential/internal-field failures |
| Browser JavaScript | 0 uncaught pageerror exceptions |
| Visual inspection | Member and admin screenshots reviewed; existing shell/card/table styling retained |

The first browser run passed business flows but its restart helper compared
entitlement sets as ordered arrays. The helper now compares sets semantically.
The complete rerun passed with unchanged membership history; no application
behavior was changed to satisfy that helper.

Temporary backend/frontend/browser processes are stopped; verification ports
18086/18087/15176 are no longer listening. Local scripts, logs, sanitized browser
JSON, before/after history and screenshots remain ignored under .build-env.

After shutdown only the disposable DB was checkpointed: quick_check=ok, no FK
violations, migrations [1,2,3], one seed-history record, all eight accounts encoded.
Final counts: five clients, two trainers, one staff, five offers, nine periods,
30 classes, 44 reservations, five collaborations, two plans and six exercises.
No reseed occurred.

## 21. Build, lint, versions and commands

Verified toolchain is unchanged: Java Microsoft 21.0.9+10, wrapper Gradle 8.14,
Spring Boot 3.2.5, Node 24.21.0/npm 11.21.0, React 19.2.4 and Vite 8.0.3.

Final strict lint: **0 errors, 0 warnings**, including unused-disable checks.
Production frontend build: **107 modules**, HTML 0.45 kB (gzip 0.29), CSS 10.99 kB
(gzip 2.67), JS 351.05 kB (gzip 107.33). Backend final clean build:
**BUILD SUCCESSFUL, 9 tasks executed**, executable JAR produced.
Existing Gradle future-9 deprecation/JVM class-sharing warnings remain nonblocking.

Executed from the root, with JAVA_HOME set to JDK 21:

~~~powershell
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
~~~

Supported installation/other commands remain npm.cmd ci, npm.cmd test,
npm.cmd run test:watch, npm.cmd run dev and npm.cmd run preview. Gradle resolves
backend dependencies itself. No dependency/version/lockfile upgrade or new
installation was necessary during Task 06.

## 22. Stripe preparation findings

[Stripe integration plan](stripe-integration-plan.md) covers Product/Price term
versions, account/Customer ownership, pending Checkout intent, subscriptions,
verified invoices/events, payment-dependent grants, renewals/changes/cancellation,
failure policy, history/Portal, durable intents, signatures and idempotency.

Local identity/entitlement definitions remain FitCore facts; verified payment/
billing outcomes must come from Stripe. Price changes need preserved old mappings.
The current local period invariant is not distributed billing idempotency.
No speculative billing tables or generic payment abstraction were introduced.

## 23. Remaining billing decisions

Before Tasks 07–09: recurring vs one-time, calendar intervals/anchors, upgrade/
downgrade timing, grandfathered entitlement versions, tax/display treatment,
charge constraints/methods, grace/retry/refund/dispute policy, cancellation timing,
legacy/demo access migration, reconciliation authority and deployment/API/event
environment policy. Fixed 24-hour demo days do not automatically become calendar
subscription intervals.

## 24. Historical database preservation

Neither original was opened as an application, SQLite, test or migration target.
Before-and-after SHA-256 and byte lengths are identical:

| Original path | Bytes before = after | SHA-256 before = after |
| --- | ---: | --- |
| C:\ISS\gym-app\fitcore.db | 102400 | EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF |
| C:\ISS\gym-app\backend\fitcore.db | 110592 | 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F |

No original WAL/SHM/journal files were created. V1 SHA-256 remains
CBDAEE10B1371C196DF000364F3784A6337D31E05CFFDC9BB1EFEA8074426E24;
V2 remains 4C2EA767E5DA0252C55F63F9FBBB0F65A127A2B5A266330706E7BAF56D01B5B2.
The supported Task 05 source copy's original file was also left unchanged.

## 25. Complete file inventory and Git status

**34 modified tracked files; 19 new source/document files.
No moves or deletions.** Paths are relative to C:\ISS\gym-app.

Modified:

- `.env.example`
- `README.md`
- `backend/src/main/java/com/fitcore/controller/AbonamentController.java`
- `backend/src/main/java/com/fitcore/controller/BusinessExceptionHandler.java`
- `backend/src/main/java/com/fitcore/demo/DemoDataInitializer.java`
- `backend/src/main/java/com/fitcore/dto/business/BusinessRequest.java`
- `backend/src/main/java/com/fitcore/dto/business/MembershipResponse.java`
- `backend/src/main/java/com/fitcore/dto/business/OfferRequest.java`
- `backend/src/main/java/com/fitcore/dto/business/OfferResponse.java`
- `backend/src/main/java/com/fitcore/dto/business/StrictScalars.java`
- `backend/src/main/java/com/fitcore/model/AbonamentClient.java`
- `backend/src/main/java/com/fitcore/model/TipAbonament.java`
- `backend/src/main/java/com/fitcore/repository/AbonamentClientRepository.java`
- `backend/src/main/java/com/fitcore/security/ResourceAccess.java`
- `backend/src/main/java/com/fitcore/security/SecurityConfiguration.java`
- `backend/src/main/java/com/fitcore/service/AbonamentService.java`
- `backend/src/main/java/com/fitcore/service/ColaborareService.java`
- `backend/src/main/java/com/fitcore/service/PlanAntrenamentService.java`
- `backend/src/main/java/com/fitcore/service/RezervareService.java`
- `backend/src/main/resources/application-demo.properties`
- `backend/src/main/resources/application.properties`
- `backend/src/test/java/com/fitcore/database/DatabaseInfrastructureTest.java`
- `backend/src/test/java/com/fitcore/database/DemoDatabaseTest.java`
- `backend/src/test/java/com/fitcore/security/AuthenticationIntegrationTest.java`
- `backend/src/test/java/com/fitcore/security/AuthorizationContractTest.java`
- `docs/database-development.md`
- `docs/frontend-architecture.md`
- `docs/security.md`
- `frontend/api.js`
- `frontend/src/index.css`
- `frontend/src/pages/AdminSubscriptions.jsx`
- `frontend/src/pages/Subscription.jsx`
- `frontend/src/pages/Workout.jsx`
- `frontend/src/test/mockApi.js`

Created:

- `backend/src/main/java/com/fitcore/database/migration/V3__membership_terms.java`
- `backend/src/main/java/com/fitcore/dto/business/EligibilityResponse.java`
- `backend/src/main/java/com/fitcore/dto/business/MembershipReplacementRequest.java`
- `backend/src/main/java/com/fitcore/dto/business/MembershipTransitionRequest.java`
- `backend/src/main/java/com/fitcore/membership/LocalMembershipPolicy.java`
- `backend/src/main/java/com/fitcore/membership/MembershipConfiguration.java`
- `backend/src/main/java/com/fitcore/membership/MembershipEligibility.java`
- `backend/src/main/java/com/fitcore/membership/MembershipException.java`
- `backend/src/main/java/com/fitcore/membership/Money.java`
- `backend/src/main/java/com/fitcore/model/Entitlement.java`
- `backend/src/test/java/com/fitcore/database/MembershipMigrationTest.java`
- `backend/src/test/java/com/fitcore/membership/LocalAcquisitionDisabledTest.java`
- `backend/src/test/java/com/fitcore/membership/MembershipDomainTest.java`
- `docs/membership-lifecycle.md`
- `docs/stripe-integration-plan.md`
- `docs/task06-verification.md`
- `frontend/src/pages/MembershipPages.test.jsx`
- `frontend/src/utils/membership.js`
- `frontend/src/utils/membership.test.js`

Generated builds, test reports, dependencies, temporary database copies, runtime
logs/screenshots and task06 verification scripts remain ignored in existing
locations. Package manifests/lockfile, wrapper, V1/V2 and Task 05 routing/provider/
layout modules are unchanged.

The existing repository root is C:\ISS\gym-app. Initial/final HEAD remains
e89fbc2. No repository initialization, staging, commit or push was performed.

## 26. Deferred defects and limitations

No Task 06 execution blocker remains. Real payment handling, distributed webhook
idempotency, recurring intervals, proration, paid cancellation and billing
history are unimplemented by design. Local transitions refuse scheduled
successor conflicts rather than implementing a billing change scheduler.

Unknown legacy terms/prices cannot be truthfully reconstructed; conservative
review/fail-closed behavior is explicit. Conflicting/invalid legacy periods
require offline correction on a supported copy before migration; automatic
destructive repair is not attempted. UI testing used desktop Edge, not a claim
of comprehensive mobile/cross-browser accessibility certification.

Booking allocation concurrency/cancellation deadlines, class capacity-update
behavior, coaching replay/deduplication/atomic transitions, multiple active
workout-plan selection/date ties, trainer today's-class integer-date conversion,
hardcoded backend plan count and mock admin pages remain deferred. Membership
expiry does not delete or automatically terminate their historical data.
Production hosting/session/deployment limitations documented in Tasks 03–05 remain.

## 27. Scope confirmation

Stripe was **not integrated**. No Stripe SDK/API/payment calls, credentials,
Checkout, webhook, Portal, invoice/payment ledger, proration, recurring billing,
financial reporting, exercise/equipment/progress features, booking concurrency
redesign, coaching state-machine rewrite, PWA or visual redesign were implemented.
Task 01–05 security/frontend/toolchain improvements and all original tests remain.
Historical databases and previous migrations are unchanged. Work stops at Task 06.

## 28. Suggested commit message

`feat(membership): add snapshotted terms, lifecycle and entitlement policies`

Suggestion only; no commit or push was made.
