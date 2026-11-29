# FitCore Task 04 — verification report

Date: 2026-11-28 (Europe/Chisinau). Initial Git status: clean. Existing repository:
C:/ISS/gym-app. No repository initialization, commit or push was performed.

1. **Authorization audit findings.** Task 03's HTTP role/ownership boundaries were
   already effective. No remote cross-account escalation was found in its
   controllers. Remaining issues were unsafe/broad business binding, insufficient
   structural validation, unnecessary nested account information, inconsistent
   error handling and service entry points that lacked their own access guards.
   These are distinguished from existing business eligibility/lifecycle defects.

2. **Endpoints reviewed.** 35 explicit application method/path routes: 34 controller
   mappings plus the session logout filter. Four verbs: GET 16, POST 10, PUT 7,
   DELETE 2. The count includes the permanently denied legacy synchronization
   route. Framework /error routes remain denied and are not product endpoints.
   Unsupported HEAD/OPTIONS/PATCH and alternative methods remain denied.

3. **Complete role/endpoint matrix.** The authoritative
   [35-row matrix](security.md#task-04-authorization-audit-and-endpoint-matrix)
   records every method/path, role, acting identity, target, ownership/relationship,
   request/response and enforcement location. CLIENT owns member resources;
   ANTRENOR owns trainer resources; ADMIN manages offers without inheriting private
   member/trainer access. Shared timetable, offer catalog and minimal trainer
   discovery remain available to all authenticated roles.

4. **Existing protections retained.** Spring Security filter allowlist/default
   denial, trusted database principal/roles, BCrypt, strict account DTOs,
   session rotation/restoration/logout, CSRF, cookie settings, password JsonIgnore
   guards and disabled synchronization endpoint. SecurityConfiguration,
   FitCorePrincipal, DatabaseUserDetailsService and password configuration were
   not changed. No role hierarchy or administrator bypass was added.

5. **Actual gaps discovered.** Entity-bound offers allowed caller IDs to turn a
   create into an update and accepted lifecycle flags; these callers already had
   ADMIN update privileges, so this was a contract flaw, not role escalation.
   Class binding accepted internal/generated fields even when ignored/overridden.
   Broad membership/reservation/coaching maps accepted unnecessary actor/unknown
   input. Nested plans/exercises lacked complete validation and strict scalar types.
   Membership/reservation responses embedded complete own-client profiles.
   Business catch blocks echoed exception text or returned inconsistent statuses.
   Direct calls to sensitive services bypassed controller-only checks. Mutable
   coaching authorization and plan persistence were separate transactions.

6. **Authorization improvements.** ResourceAccess now supplies reusable principal,
   exact-role and ownership checks inside services before reads/writes. Mutation
   services authorize the same loaded class/reservation/coaching object they use.
   Public trainer lookup internals were narrowed to package scope. Legacy sync
   also denies direct service calls. Owners cannot be transferred through current
   APIs; no speculative ownership-lock framework was added. Plan creation alone
   now wraps its accepted-coaching check and save in one transaction, closing the
   confirmed relationship-check/save gap. A real SQLite revocation race test proves
   a stale authorization snapshot cannot create a new plan.

7. **Request DTOs.** Added MembershipActivationRequest, ReservationRequest,
   CoachingRequest, OfferRequest, ClassRequest and an empty BusinessRequest contract
   for bodyless mutations. PlanAntrenamentRequest and ExercitiuRequest now have closed,
   nested validated contracts. StrictScalars enforces actual numeric/string/local
   datetime types rather than silent coercion. BusinessRequests validates in
   services after access checks, including non-HTTP calls. No new business
   eligibility, scheduling or entitlement policy was introduced.

8. **Response DTOs.** Added OfferResponse, ClassResponse, MembershipResponse and
   ReservationResponse. Memberships no longer embed Client/User; reservations no
   longer embed Client/User. Required tip/clasa/date/status/UI fields remain.
   Existing minimal discovery, coaching, plan and dashboard maps were already
   appropriate and were retained. Auth/profile account responses remain unchanged.

9. **API contract changes.** Paths and successful workflow statuses are preserved.
   The contract table below lists all changed bodies. Protected actor/generated-ID/
   owner/lifecycle fields now produce 403 ACCESS_DENIED; ordinary unknown/malformed
   fields produce 400 INVALID_REQUEST. Conflicting query actors cannot override
   principal identity. The only business query parameter is one positive trainerId
   on GET /api/clase. Missing and non-owned private IDs both return 403. Public
   catalog target absence is 404 NOT_FOUND; database constraints are 409
   RESOURCE_CONFLICT; unsupported media is 415; unexpected errors are generic 500.
   SQLite constraint code 19 is recognized even when wrapped by JpaSystemException.
   CSRF_INVALID and Task 03 authentication errors remain distinguishable/unchanged.
   No exception message, SQL, rejected value or stack trace is echoed.

10. **Frontend consumers.** Shared api.js and Subscription, Schedule, Trainers,
    TrainerClasses, TrainerPlans and AdminSubscriptions were updated only for
    payloads/error feedback. Actor IDs/counters/activation flags are no longer
    submitted. A small shared helper translates safe business error codes into
    user-facing Romanian messages. The Axios session/CSRF infrastructure, App
    navigation, role interfaces, auth restoration/logout, layout and styles remain.

11. **New automated tests.** AuthorizationContractTest adds 54 executed cases over
    16 test methods (including parameterized cases), real MockMvc/Security filters
    and isolated temporary SQLite data. Authentication/authorization are not mocked.
    The revocation test uses a timing hook only at persistence, commits revocation
    through a separate actual SQLite connection, and attempts actual JPA persistence
    on the transaction-bound EntityManager; no identity/relationship decision is
    stubbed.

12. **Coverage matrix.** The endpoint-group table below links retained Task 03
    tests to new positive/negative coverage. Already adequate auth/session,
    same-role ownership and privileged-write tests were retained rather than
    duplicated. New tests cover previously unverified boundaries and changed DTOs.

13. **Previous/new counts.** Previous: 59. Added: 54. Final total: **113**.
    The 34 AuthenticationIntegrationTest cases and their assertions remain; its
    positive offer fixture only drops the newly protected esteActiv property.
    The original 20 database tests and five CredentialMigrationTest cases are
    unchanged. No test/security filter was disabled or assertion weakened.

14. **Actual automated results.** Final clean build executed all 113 tests with
    zero failures, errors or skips. Suite breakdown: DatabasePathPolicyTest 9;
    DatabaseInfrastructureTest 6; DemoDatabaseTest 5;
    AuthenticationIntegrationTest 34; AuthorizationContractTest 54;
    CredentialMigrationTest 5. The complete test command also passed. Rejected
    overposting/malformed requests assert no domain writes, and private missing/
    unauthorized targets return identical errors.

15. **Actual browser results.** Headless Edge passed member/trainer/admin login,
    role navigation and representative APIs, refresh/session restoration, signup,
    profile editing/persistence, logout/post-logout 401 and incorrect credentials.
    Changed-contract workflows passed: Full membership activation; future class
    reservation and cancellation; trainer request; trainer plan creation and own
    class creation/deletion; admin zero-price offer creation/edit/archive/reactivate.
    Captured outgoing JSON contains exactly the allowed fields. Response scans
    found no credentials/hashes; membership/reservation responses omit clients;
    legacy localStorage was purged and remained empty. Zero page JavaScript errors.
    Auth workflows passed again after restart without a seed password. Port 5173
    was occupied, so verification used isolated 18081/15174 with an ignored Vite
    target-port override; the existing server was not stopped. All temporary
    Java/Vite/Edge processes stopped; both temporary ports are free.

16. **Frontend checks.** Strict lint passed with zero errors/warnings/unused
    suppressions. Production build passed: 87 modules; JS 301.21 kB / 88.20 kB gzip;
    CSS 9.87 kB / 2.37 kB gzip. Exact commands:
    `npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives`
    and `npm.cmd run build`. No frontend test runner was introduced.

17. **Backend build.** `.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain`
    passed, including compilation, packaging and all 113 tests. The requested
    `.\backend\gradlew.bat -p backend test --no-daemon --console=plain` passed.
    Verified local tools remain Java 21.0.9+10, wrapper Gradle 8.14,
    Node 24.21.0/npm 11.21.0; Boot stays 3.2.5. No dependency or migration was added.
    Existing Gradle deprecation notices about future Gradle 9 remain non-blocking.

18. **Historical integrity.** SHA-256 was read before implementation and after
    runtime verification; both files remain byte-identical, with no WAL/SHM/journal
    sidecars. No application, migration, test or SQLite inspector opened either
    historical file. The hashes and migration hashes are recorded below.

19. **Files created/modified.** Full inventory below: 18 new files (including this
    report) and 26 modified files. No existing data or unrelated source was deleted.
    Ignored verification tools, logs, reports and disposable databases remain under
    .build-env. Existing .gitignore coverage was sufficient and retained.

20. **Remaining security limitations.** In-memory single-process sessions, login-time
    role capture until expiration/logout and offline recovery requiring server
    shutdown remain from Task 03. HTTPS deployment must enable Secure cookies and
    trusted same-origin routing/proxy handling. Rate limiting/production credential
    revocation and future cross-role capabilities remain deployment/future work.
    A concurrent stale-authorization write fails closed with a safe generic error;
    no automatic retry feature was added. No execution blocker remains.

21. **Deferred business defects.** Booking concurrency, membership eligibility,
    expiration flags and activation lifecycle, cancellation deadlines, class
    capacity update logic, coaching replay/deduplication/atomic transitions, multiple
    active plans/date ties, today's-class integer-date conversion, hardcoded trainer
    greeting/plan count and mock admin data remain. Authorization is separate from
    these rules. Plan transaction scope is the sole narrow consistency change,
    justified by its mutable authorization relationship and tested directly.

22. **Scope confirmation.** No payments/Stripe, catalogs, multi-day programs,
    workout tracking, progress analytics, admin account management, notification
    delivery, Router/auth-context redesign, schema changes or unrelated feature
    was implemented. V1/V2, SQLite, demo initialization/restart and existing auth
    architecture are preserved. Task 05 was not started. No commit/push occurred.

23. **Suggested commit message.**
    `fix(authz): harden business API contracts and service ownership checks`

## Changed business contracts

All paths start with /api. Protected fields are rejected even if they claim the
current actor; target IDs remain legitimate only where declared below.

| Operation | Previous broad body | Supported body now |
| --- | --- | --- |
| POST /abonamente/activeaza | clientId plus tipId/tipAbonamentId; query fallback | {tipId} only; principal is actor |
| POST /rezervari | utilizatorId,clasaId map | {clasaId} only |
| POST /colaborari/solicita | clientId,trainerId map | {trainerId} target only |
| POST/PUT /clase[/{id}] | Full class entity | {tip,dataOra,capacitateMaxima}; ID/owner/available places not bindable |
| POST/PUT /abonamente[/{id}] | Full offer entity | {denumire,pret,durataZile,beneficii}; ID/activation flag not bindable |
| POST /plans | clientId,trainerId,tipPlan,unvalidated exercises | {clientId,tipPlan,exercitii:[{nume,serii,repetari}]} |
| Accept/reject, archive/reactivate, deletes | Body fields silently ignored | Omitted body or empty object only |

Offer activation state changes use the existing dedicated ADMIN endpoints.
Class capacity allocation and reservation algorithms themselves are unchanged.
Zero prices and past class dates remain valid where previously supported.

## Positive and negative authorization coverage

T3 = retained AuthenticationIntegrationTest; C = AuthorizationContractTest.
Each named method runs the real HTTP filter chain unless explicitly testing a
direct service call. Account/database/migration suites are retained separately.

| Endpoint group (route count) | Positive coverage | Negative / contract coverage |
| --- | --- | --- |
| Auth/session/profile (6) | T3 signupCreatesOnlyNewClient..., loginUsesDatabaseIdentityForEveryRole..., profileUpdatesOnlyAuthenticatedClient..., logoutInvalidatesSession...; browser all roles | T3 invalid credentials/email/password/role claims/CSRF/session tests; C directServiceEntryPointsCannotBypassRolesOrOwnership |
| Offers/catalog (5) | T3 permittedTrainerAndAdministratorWritesStillWork; C sharedDiscoveryAndTimetableFilteringRemainAvailableToEveryRole; browser create/edit/archive/reactivate | T3 rolesHaveOnlyExplicitPrivileges...; C protectedAndNestedOverposting..., malformedPayloads..., businessMutationsRetainCsrfEnforcement, publicTargetErrorsAndDatabaseConflictsNeverExposeSql |
| Memberships (2) | C memberWritesDeriveActorAndReturnMinimalDtos (204, activation, principal DB owner); T3 nestedMembership...; browser activation | T3 membersCannotReadOrModifyOtherAccountsResources; C queryClaims..., protectedAndNestedOverposting..., malformedPayloads..., remainingCrossRolePrivateReadsAreDenied, minimal response scan |
| Classes/timetable (4) | T3 permittedTrainerAndAdministratorWritesStillWork; C sharedDiscoveryAndTimetableFilteringRemainAvailableToEveryRole; browser create/delete | T3 trainersCannotModifyOtherTrainersResourcesOrClaimTheirIdentity; C overposting/types/query/role/missing-private/FK conflict/CSRF/unsupported-method tests |
| Reservations (3) | C memberWritesDeriveActorAndReturnMinimalDtos (create/cancel/counter restoration); browser reserve/cancel | T3 member-to-member cancellation denial; C overposting/malformed/query/private absence/role/CSRF/direct-service tests and recursive response minimization |
| Trainer discovery (1) | C sharedDiscoveryAndTimetableFilteringRemainAvailableToEveryRole, businessResponsesExposeOnlyNeededDataIncludingPublicDiscovery; browser trainer request | T3 anonymousAndInvalidSessionRejected...; C exact field set and recursive private-data scan |
| Coaching (7) | C memberWritesDeriveActorAndReturnMinimalDtos, owningTrainerCanAcceptAndRejectRequestsWithNoCallerControlledState; T3 nested response reads; browser request | T3 same-member/same-trainer isolation; C overposting/nested query/role/missing-private/direct-service/CSRF/privacy tests |
| Trainer dashboard/class summaries (3) | C owningTrainerCanReadAllExistingDashboardEndpoints; browser trainer dashboard/API | T3 trainer-to-trainer rejection; C remainingCrossRolePrivateReadsAreDenied, recursive private-data scan |
| Plans (3) | C trainerPlanCreationRequiresAcceptedRelationshipAndUsesOnlyServerIdentity; T3 owner response reads; browser plan creation | C unrelated/pending/missing target denial, nested validation/overposting, relationshipRevokedBetweenCheckAndSaveCannotAuthorizeANewPlan, role/direct-service/CSRF tests; T3 owner isolation |
| Legacy sync (1) | Deliberately no success path | T3 all-role denial; C direct-service denial |
| Unmatched/alternative methods | Existing sessions remain usable after rejected methods | T3 unmatched route denial; C unsupportedMethodsStayDeniedWithoutInvalidatingAnExistingSession (PATCH/HEAD/OPTIONS, GET logout, DELETE login) |

## Database and migration integrity

| File | Bytes | SHA-256 before = after |
| --- | ---: | --- |
| C:/ISS/gym-app/fitcore.db | 102400 | EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF |
| C:/ISS/gym-app/backend/fitcore.db | 110592 | 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F |
| V1__initial_schema.sql | 6535 | CBDAEE10B1371C196DF000364F3784A6337D31E05CFFDC9BB1EFEA8074426E24 |
| V2__secure_passwords.java | 3480 | 4C2EA767E5DA0252C55F63F9FBBB0F65A127A2B5A266330706E7BAF56D01B5B2 |

Disposable runtime DB after browser workflows/restart: quick_check=ok; no FK
violations; Flyway versions exactly 1,2; nine encoded accounts, one seed-history
entry. Expected workflow changes: offers 5, memberships 6, classes 732,
reservations 1097 after cancellation, coaching 5, plans 3, exercises 7.
Only this new disposable database was checkpointed after stopping its processes.

## File inventory

Created:

- backend/src/main/java/com/fitcore/config/BusinessWebConfiguration.java
- backend/src/main/java/com/fitcore/controller/BusinessExceptionHandler.java
- backend/src/main/java/com/fitcore/dto/business/BusinessRequest.java
- backend/src/main/java/com/fitcore/dto/business/ClassRequest.java
- backend/src/main/java/com/fitcore/dto/business/ClassResponse.java
- backend/src/main/java/com/fitcore/dto/business/CoachingRequest.java
- backend/src/main/java/com/fitcore/dto/business/MembershipActivationRequest.java
- backend/src/main/java/com/fitcore/dto/business/MembershipResponse.java
- backend/src/main/java/com/fitcore/dto/business/OfferRequest.java
- backend/src/main/java/com/fitcore/dto/business/OfferResponse.java
- backend/src/main/java/com/fitcore/dto/business/ReservationRequest.java
- backend/src/main/java/com/fitcore/dto/business/ReservationResponse.java
- backend/src/main/java/com/fitcore/dto/business/StrictScalars.java
- backend/src/main/java/com/fitcore/security/BusinessRequests.java
- backend/src/main/java/com/fitcore/service/BusinessRuleException.java
- backend/src/main/java/com/fitcore/service/TargetNotFoundException.java
- backend/src/test/java/com/fitcore/security/AuthorizationContractTest.java
- docs/task04-verification.md

Modified:

- README.md
- backend/src/main/java/com/fitcore/controller/AbonamentController.java
- backend/src/main/java/com/fitcore/controller/ClasaGroupController.java
- backend/src/main/java/com/fitcore/controller/ColaborareController.java
- backend/src/main/java/com/fitcore/controller/PlanAntrenamentController.java
- backend/src/main/java/com/fitcore/controller/RezervareController.java
- backend/src/main/java/com/fitcore/dto/ExercitiuRequest.java
- backend/src/main/java/com/fitcore/dto/PlanAntrenamentRequest.java
- backend/src/main/java/com/fitcore/security/ResourceAccess.java
- backend/src/main/java/com/fitcore/service/AbonamentService.java
- backend/src/main/java/com/fitcore/service/AntrenorService.java
- backend/src/main/java/com/fitcore/service/AuthService.java
- backend/src/main/java/com/fitcore/service/ClasaGroupService.java
- backend/src/main/java/com/fitcore/service/ColaborareService.java
- backend/src/main/java/com/fitcore/service/PlanAntrenamentService.java
- backend/src/main/java/com/fitcore/service/RezervareService.java
- backend/src/test/java/com/fitcore/security/AuthenticationIntegrationTest.java
- docs/database-development.md
- docs/security.md
- frontend/api.js
- frontend/src/pages/AdminSubscriptions.jsx
- frontend/src/pages/Schedule.jsx
- frontend/src/pages/Subscription.jsx
- frontend/src/pages/TrainerClasses.jsx
- frontend/src/pages/TrainerPlans.jsx
- frontend/src/pages/Trainers.jsx

Private verification evidence (ignored; no credentials in these reports):

- .build-env/task04-runtime-98b1ffc5ca2748eabe11143a29a4bc59/browser.json
- .build-env/task04-runtime-98b1ffc5ca2748eabe11143a29a4bc59/browser-restart.json
- .build-env/task04-runtime-98b1ffc5ca2748eabe11143a29a4bc59/runtime.json
- backend/build/test-results/test/TEST-com.fitcore.security.AuthorizationContractTest.xml
- backend/build/reports/tests/test/index.html

