# Authentication, authorization and membership eligibility (Tasks 03–06)

FitCore uses Spring Security with server-side HTTP sessions. A database-loaded
principal supplies the account ID and CLIENT, ANTRENOR or ADMIN authority.
Browser role selectors, entity IDs and cached objects are never authentication
evidence. Sessions suit this single browser application without introducing JWT
issuance, browser token storage or token revocation machinery.

## Implementation and credentials

Spring Boot 3.2.5 manages the added security, validation and security-test
dependencies. SecurityConfiguration enumerates methods and paths, disables unused
form/basic login, retains CSRF and security response headers, and denies every
unmatched request. ResourceAccess enforces role and ownership checks inside business services
before reads/mutations, alongside the existing HTTP filter rules. The maintenance sync endpoint is denied.

DatabaseUserDetailsService loads the normalized email from UserRepository. A
DaoAuthenticationProvider verifies with PasswordEncoder.matches; there is no
password query or plaintext fallback. Disabled/reset-required accounts and unknown
accounts return the same login failure. The session principal erases its encoded
credential after authentication. No password DTO generates a toString method.

BCryptPasswordEncoder generates an independent random salt per encoding.
FITCORE_BCRYPT_STRENGTH defaults to 12 and accepts 10 through 14; benchmark before
changing it. Newly registered/demo passwords require at least 12 Unicode code
points and at most **72 UTF-8 bytes**. Login accepts existing shorter V1 passwords
but applies the same byte ceiling. Passwords are not trimmed or normalized.
Only registration, fresh demo initialization, migration and explicit offline reset
encode passwords. Ordinary profile updates/restarts never hash a stored hash.

User.parola, passwordEncoding and passwordResetRequired have JsonIgnore guards,
inherited by role subtypes. Passwords are excluded from generated User toString
and equality methods. Authentication/profile APIs return AccountResponse, not
entities. Coaching, discovery and workout APIs already use selected response maps;
Task 04 membership/reservation DTOs omit nested users entirely.
Regression tests recursively scan these representative responses. SQL bind logging
stays off. Account error responses never echo submitted/rejected values or SQL.

## Supported V1 upgrade and recovery

V1__initial_schema.sql is unchanged. The transactional Java Flyway migration
V2__secure_passwords is registered as a JavaMigration bean, independent of JPA.
Java is necessary to use Spring's BCrypt implementation with fresh salts, rather
than attempting cryptography in SQLite SQL. V2 has an explicit checksum; treat
it as immutable after applying it and introduce a new version for future changes.

V1's contract is plaintext. V2 encodes **every V1 value as a literal**, including
values that happen to resemble a BCrypt prefix. No prefix guessing determines
whether conversion is needed. Flyway history explicitly records completion;
password_encoding=BCRYPT records the post-migration storage contract. New write
guards reject obvious plaintext values; their structural prefix/length checks
are validation of the declared format, not legacy format detection.

V2 preserves IDs, role subtype rows, memberships, bookings, coaching, classes,
plans, exercises and demo seed history. Emails are stripped/lowercased consistently
with new account creation. Normalization collisions fail before conversion and
roll back the migration; resolve the supported local accounts offline and retry.
The application never baselines a populated unversioned/historical database.

Legacy passwords longer than 72 UTF-8 bytes cannot safely be represented by BCrypt.
Only those accounts receive an unusable random encoded value and
password_reset_required=1. Their identities and relationships remain intact;
login fails generically until an explicit local reset. This flag never leaks in
account API responses. Inspect only IDs/flags in a supported local database if
recovery is needed; never print credentials or hashes.

For explicit recovery of an owned **local dev/demo** account, stop its server
first. Point FITCORE_DB_PATH at its supported absolute fitcore-dev.db or
fitcore-demo.db path. Supply the new password privately, never in arguments:

~~~powershell
$env:FITCORE_RESET_EMAIL = Read-Host 'Local account email'
$resetSecret = Read-Host 'New password (12+ characters, <=72 UTF-8 bytes)' -AsSecureString
$env:FITCORE_RESET_PASSWORD = [System.Net.NetworkCredential]::new('', $resetSecret).Password
try {
    & "$env:JAVA_HOME\bin\java.exe" -jar backend\build\libs\fitcore-backend-0.0.1-SNAPSHOT.jar `
        --spring.profiles.active=demo --spring.main.web-application-type=none `
        --fitcore.demo.enabled=false --fitcore.security.local-reset.enabled=true
} finally {
    Remove-Item Env:FITCORE_RESET_PASSWORD, Env:FITCORE_RESET_EMAIL -ErrorAction SilentlyContinue
    $resetSecret = $null
}
~~~

Select dev instead of demo for a dev database. The runner requires a non-web
context and disabled demo seeding, updates exactly one existing account in a
transaction, clears the reset flag and closes the application. It is disabled by
default, unavailable for the test profile, and exposes no HTTP reset endpoint.
Stopping the original server also discards its in-memory sessions. It does not
create accounts, alter roles, reseed fixtures or change domain records.

Historical root/backend fitcore.db files are never opened by startup, migrations,
tests or recovery. Only their SHA-256 hashes are read during task verification.

## Authentication API

All paths below begin with /api/auth. JSON property names are exact. Protected
extras/unknown properties in account requests are rejected with 400.

| Method/path | Request | Success / access |
| --- | --- | --- |
| GET /csrf | None | 200 {token, headerName}; public; creates a CSRF session |
| POST /signup | {nume,email,password} | 201 safe account; public with CSRF; creates CLIENT and authenticates |
| POST /login | {email,password} | 200 safe account; public with CSRF; role comes from DB |
| GET /me | None | 200 safe account; authenticated |
| PUT /update-profile | {nume,greutate,inaltime,obiectiv} | 200 safe account; CLIENT's own profile only |
| POST /logout | None | 204; CSRF required; invalidates session and deletes cookie |

Safe account fields: id, nume, email, rol, greutate, inaltime, obiectiv (profile
fields are null for other roles). No password, hash, session identifier or internal
authentication state is returned. Registration still leads directly to profile
completion with the previous zero measurement placeholders.

Name is required (maximum 255 characters); email is stripped/lowercased, validated
and limited to 255. Duplicate normalized email returns 409 EMAIL_UNAVAILABLE.
Registration cannot supply IDs, roles, hashes or fitness values. Profile editing
requires positive weight <=500 kg and height <=300 cm, plus a nonblank goal <=255
characters. It cannot change ID, role, email or password. Existing associations
are retained.

Wrong/unknown/reset-required credentials: 401 INVALID_CREDENTIALS. Missing or
expired identity: 401 UNAUTHENTICATED. Insufficient role/ownership: 403
ACCESS_DENIED. Missing/stale CSRF: 403 CSRF_INVALID, including anonymous unsafe
requests (CSRF is checked before endpoint authorization). Invalid account JSON or
validation: 400 INVALID_ACCOUNT_DATA. Requests with valid CSRF but no identity
still receive 401 on protected endpoints.

## Session, cookies and frontend

Login and signup invoke ChangeSessionIdAuthenticationStrategy and
CsrfAuthenticationStrategy, then explicitly save the SecurityContext in the HTTP
session. Old CSRF tokens become invalid. The default session idle timeout is
30 minutes (FITCORE_SESSION_TIMEOUT); process restart discards sessions. Cookies
are HttpOnly, SameSite=Lax, session-only, cookie tracking only. No session ID is
returned in JSON or exposed to JavaScript.

GET /csrf exposes Spring's masked CSRF token for the current session; send it in
the returned headerName for every POST/PUT/DELETE. Keep it in memory and fetch a
fresh token after login/logout. Spring retains its default XOR/BREACH handling.
The frontend API client caches the token only in memory, retries a CSRF_INVALID
request once with a fresh token, and never retries ordinary authorization failures.
Logout is POST with CSRF, clears authentication, invalidates the session and
deletes JSESSIONID. An invalidated session cannot authenticate further requests.

All frontend requests use one Axios instance with /api and withCredentials. Vite
dev/preview proxy /api to http://127.0.0.1:8081. Open the UI consistently at
**http://localhost:5173**, rather than mixing hostnames or calling port 8081
directly from the browser. The browser sees one origin; controller CORS overrides
were removed. No wildcard credentialed CORS is configured.

AuthProvider restores /me before protected routes render and is the sole owner of
the in-memory account. Legacy user/userId entries are removed from localStorage
and sessionStorage; neither stores account evidence, passwords, hashes or session
IDs. React Router guards and the shared sidebar use the server role; backend
filters/services remain authoritative. The shared logout control performs server
logout. Current-session 401 clears stale identity; ordinary 403 shows permission
feedback while retaining the account. Network failures remain distinct from 401.
The API module retains only CSRF and transport revision state, suppressing stale
session errors; provider generations/serialization prevent late identity updates.
No credentials or caller-controlled role selector were introduced. See
[frontend architecture](frontend-architecture.md) for Task 05's routing, provider,
cleanup and testing design. Existing business transitions remain unchanged.

## Task 04 authorization audit and endpoint matrix

The original audit below covered 35 routes. Task 06 adds six owner/role-protected
membership routes (41 current application routes total) and changes membership
terms/eligibility contracts as described in the current membership section below.
The original method/path allowlist, session, CSRF and ownership principles remain.

The audit reviewed **35 explicit method/path application routes**: 34 controller
mappings and the Security logout filter. There are four supported HTTP verbs:
16 GET, 10 POST, 7 PUT and 2 DELETE routes. Framework /error mappings do not grant
application access. HEAD/OPTIONS/PATCH, alternative methods and unmatched paths
remain denied by the existing filter allowlist. All non-public operations require
a valid server session; unsafe operations additionally require CSRF.

F = existing SecurityFilterChain role/path rule. S = service check through
ResourceAccess (Task 04); V = service Bean Validation through BusinessRequests
after authorization. Every private ID must belong to the authenticated account,
even when calling a service directly. C = existing strict account DTO validation.
No role hierarchy or administrator bypass exists.

| Method | Path (prefix /api) | Role / actor and target policy | Request → response | Enforcement |
| --- | --- | --- | --- | --- |
| GET | /auth/csrf | Public | None → token/headerName | F, Spring CSRF |
| POST | /auth/signup | Public; new CLIENT forced by server | nume,email,password → safe account, 201/session | F,C,AuthService |
| POST | /auth/login | Public; identity/role loaded from DB | email,password → safe account/session | F,C,provider |
| GET | /auth/me | Authenticated; current principal ID | None → own safe account | F,AuthService.current/S |
| PUT | /auth/update-profile | CLIENT; own principal ID | Editable fitness profile only → safe account | F,C,AuthService.updateProfile/S |
| POST | /auth/logout | Public with valid CSRF; invalidate supplied session | None → 204 | F,Security logout filter |
| GET | /abonamente/tipuri | Authenticated; ADMIN sees all, others only available offers | None → OfferResponse[] | F,AbonamentService/S |
| GET | /abonamente/client/{clientId}/activ | CLIENT; path ID must equal principal | None → MembershipResponse or 204 | F,AbonamentService/S |
| POST | /abonamente/activeaza | CLIENT actor; local simulation only, compatibility alias | tipId → MembershipResponse | F,AbonamentService/S,V,local guard |
| POST | /abonamente | ADMIN; new server-generated offer ID, active=true | OfferRequest → OfferResponse | F,AbonamentService/S,V |
| PUT | /abonamente/{id} | ADMIN; target catalog offer | OfferRequest → OfferResponse, activation flag preserved | F,AbonamentService/S,V |
| PUT | /abonamente/{id}/activeaza | ADMIN; target catalog offer | None/empty object → OfferResponse | F,AbonamentService/S |
| PUT | /abonamente/{id}/arhiveaza | ADMIN; target catalog offer | None/empty object → OfferResponse | F,AbonamentService/S |
| GET | /clase | Any authenticated role; shared timetable, optional positive trainerId filter | None → ClassResponse[] | F,ClasaGroupService/S,V |
| POST | /clase | ANTRENOR actor from principal; new class owned by actor | ClassRequest → ClassResponse | F,ClasaGroupService/S,V |
| PUT | /clase/{id} | ANTRENOR; existing class owner must equal principal | ClassRequest → ClassResponse; owner/counter not bindable | F,ClasaGroupService/S,V |
| DELETE | /clase/{id} | ANTRENOR; existing class owner must equal principal | None/empty object → 200 | F,ClasaGroupService/S |
| GET | /rezervari/user/{userId} | CLIENT; path ID must equal principal | None → ReservationResponse[] | F,RezervareService/S |
| POST | /rezervari | CLIENT actor from principal; target timetable class | clasaId → ReservationResponse | F,RezervareService/S,V |
| DELETE | /rezervari/{id} | CLIENT; reservation's client must equal principal | None/empty object → 200 | F,RezervareService/S |
| POST | /admin/sync-antrenori | Denied to every role and direct service callers | No supported payload/response | F deny, existing controller denyAll, AntrenorService/S deny |
| GET | /utilizatori/antrenori | Any authenticated role; public discovery fields only | None → id,nume,specializare[] | F,AntrenorService/S |
| POST | /colaborari/solicita | CLIENT actor from principal; target discoverable trainerId | trainerId → id,message | F,ColaborareService/S,V |
| GET | /colaborari/activ/{clientId} | CLIENT; own path ID | None → trainerId,numeAntrenor,specializare or null | F,ColaborareService/S |
| GET | /colaborari/client/{clientId}/pending-trainers | CLIENT; own path ID | None → pending/accepted trainer IDs[] | F,ColaborareService/S |
| GET | /colaborari/trainer/{trainerId}/pending | ANTRENOR; own path ID and own pending requests | None → id,clientId,clientName,clientGoal[] | F,ColaborareService/S |
| GET | /colaborari/trainer/{trainerId}/accepted | ANTRENOR; own path ID and accepted clients | None → id,clientId,clientName,clientGoal[] | F,ColaborareService/S |
| PUT | /colaborari/{colaborareId}/accept | ANTRENOR; request's trainer must equal principal | None/empty object → message | F,ColaborareService/S |
| PUT | /colaborari/{colaborareId}/reject | ANTRENOR; request's trainer must equal principal | None/empty object → message | F,ColaborareService/S |
| GET | /trainer/{trainerId}/dashboard-stats | ANTRENOR; own path ID | None → existing selected counts | F,ColaborareService + ClasaGroupService/S |
| GET | /trainer/{trainerId}/upcoming-classes | ANTRENOR; own path ID | None → existing selected class summaries | F,ClasaGroupService/S |
| GET | /trainer/{trainerId}/classes-today | ANTRENOR; own path ID | None → existing selected class summaries | F,ClasaGroupService/S |
| POST | /plans | ANTRENOR actor from principal; target clientId must have accepted coaching with actor | clientId,tipPlan,exercitii → id,message | F,PlanAntrenamentService/S,V,transaction |
| GET | /plans/trainer/{trainerId} | ANTRENOR; own path ID, own plans (including historical assignments) | None → existing selected plan summaries | F,PlanAntrenamentService/S |
| GET | /plans/client/{clientId}/active | CLIENT; own path ID | None → existing selected plan/exercise details or message | F,PlanAntrenamentService/S |

The Path column omits only the common leading **/api**, not any other prefix.
Shared class filtering is timetable discovery, not access to a trainer's private
dashboard. Pending-client goals are existing request context for the receiving
trainer; no email, measurements or complete client profile is added. Reading an
owned historic plan does not require a new active coaching relationship; creation
continues to require an accepted relationship. No new trainer progress/profile
access or administrator access to private accounts was introduced.

### What changed in Task 04

Task 03 already supplied the correct filter allowlist, roles, trusted principal,
session/CSRF architecture, owner restrictions and password serialization guard.
These protections remain. No remote cross-account privilege bypass was found in
the audited Task 03 controllers. The actual remaining issues were broad entity/
map binding, ignored protected input, unvalidated nested/typed input, unnecessary
nested client data, inconsistent exception responses, and unguarded service entry
points that another server caller could bypass. Offer entity binding could also
turn a nominal create into an update using a supplied ID; the caller already had
ADMIN offer-update rights, so this was a contract flaw rather than role escalation.

ResourceAccess is now a small reusable identity/role/ownership policy. Services
apply it before reads or writes, including direct Java calls. Controllers no
longer perform a separate ownership lookup and then call an unguarded mutation.
Mutation services load and authorize the same class/reservation/coaching object
they use. Class/reservation/coaching owners have no reassignment API, so there is
no demonstrated owner-transfer race in these operations; adding booking locks or
rewriting lifecycle transactions would be unrelated work.

Accepted coaching can change through existing requests. Plan creation alone now
uses one transaction for the relationship authorization read and plan persistence.
With SQLite WAL, a concurrent committed revocation makes a stale read snapshot
unable to become a writer, failing closed without a new plan. This is a narrow
authorization consistency boundary, not booking/concurrency or coaching lifecycle
redesign. The real-database race test injects timing only at persistence: it does
not mock identity, role or relationship authorization.

### Business request boundaries

BusinessRequest closes each DTO with a JsonAnySetter. Unrecognized protected
actor/generated-ID/owner/lifecycle/relationship fields return 403 ACCESS_DENIED;
ordinary unknown fields return 400 INVALID_REQUEST. Even a matching actor ID is
unnecessary and rejected. A field legitimately declared as a target (trainerId
for coaching, clientId for plans) remains allowed and validated.

| Request | Allowed fields |
| --- | --- |
| MembershipActivationRequest | tipId: positive integer |
| ReservationRequest | clasaId: positive integer |
| CoachingRequest | trainerId: positive integer target |
| OfferRequest (create/update) | denumire: nonblank <=255; pretBani: integer 1..999999999999; moneda: RON; durataZile: positive integer; optional beneficii <=255; nonempty recognized entitlements |
| ClassRequest (create/update) | tip: nonblank <=255; dataOra: ISO local datetime string; capacitateMaxima: positive integer |
| PlanAntrenamentRequest | positive clientId target; nonblank tipPlan <=255; nonempty exercitii, each nonnull and validated |
| ExercitiuRequest | nonblank nume <=255; positive integer serii/repetari |
| Decisions, archive/reactivate, deletes | No body or empty object; no fields |

Scalar deserializers reject coerced numeric strings, fractional/overflowing IDs
or counts, non-string text/date input, invalid local datetimes and non-finite
prices. Task 06 requires positive exact prices on new/edited offers; legacy zero
offers are preserved but archived for review. Past class dates and arbitrary
existing goal/plan/class text remain allowed; scheduling policy is unchanged.
Validation occurs explicitly in services after role/ownership checks. This keeps
an invalid body from turning a private-resource denial into a controller-only
validation outcome, and protects non-HTTP callers too.

Business routes reject unsupported query parameters. The only query contract is
one positive trainerId on GET /api/clase. Membership activation no longer supports
query parameters, actor IDs or the old tipAbonamentId alias. Decisions and deletes
do not silently ignore overposted JSON. Malformed numeric path/query IDs return
400; valid numeric missing/not-owned private resource IDs both return the same
403 without confirming existence.

### Business response boundaries and errors

OfferResponse and ClassResponse explicitly retain only their existing UI fields.
Task 06 MembershipResponse exposes snapshotted tip conditions, period instants,
derived validity, lifecycle/source/term certainty and ending/predecessor details.
It never embeds the live mutable offer as historical purchase conditions.
ReservationResponse exposes id, clasa (ClassResponse) and status.
Neither embeds a Client/User, email, measurements, role or unrelated relationships.
The existing narrow discovery/coaching/workout/dashboard maps were already
appropriate and are retained. Account responses and inherited credential JsonIgnore
guards remain unchanged as defense in depth.

BusinessExceptionHandler is scoped to the five business controllers. It returns
only an error code: malformed JSON/validation/unknown ordinary fields or IDs →400
INVALID_REQUEST; protected fields/role/ownership/relationship failures →403
ACCESS_DENIED; absent public catalog targets →404 NOT_FOUND; constraint conflicts
→409 RESOURCE_CONFLICT; unsupported media →415 INVALID_CONTENT_TYPE. Existing
booking failures use 400 RESERVATION_ALREADY_EXISTS or CLASS_FULL. Unexpected
infrastructure failures return 500 INTERNAL_ERROR, never exception text. SQLite
primary constraint code 19 is recognized even when Hibernate wraps an FK failure
as JpaSystemException. A stale-authorization write failure remains a safe generic
server error and requires a fresh request; automatic retries are not introduced.

Task 03 authentication errors and filter CSRF_INVALID/UNAUTHENTICATED errors are
unchanged. The shared Axios client's cookie, CSRF, refresh and logout behavior is
unchanged. Its affected consumers now send targets/editable fields only;
Schedule/Trainers also consume the safe business error object as text.

### Test coverage and deferred behavior

AuthenticationIntegrationTest retains all 34 cases and assertions; only its
positive offer fixture drops the now-protected esteActiv property.
CredentialMigrationTest's five cases remain unchanged. Task 06 updates the 20
existing database cases only for V3 schema/count/fixture expectations and retains
their coverage; its complete expectation-change list is in Task 06 verification.
AuthorizationContractTest adds overposting/nested/type/query checks, remaining
cross-role reads, private existence masking, direct-service guards, safe/minimal
responses, business CSRF/method denial and successful member/coaching/plan flows.
Its separate-connection race case verifies revocation between authorization and
save cannot create a plan. See [Task 04 verification](task04-verification.md) for
the endpoint-group coverage matrix, actual counts, commands and browser evidence.

Task 06 resolves membership validity, acquisition/replacement/renewal, historical
terms and entitlement checks. Deferred defects remain: booking concurrency and
cancellation policy, existing class capacity update algorithm,
coaching replay/deduplication/atomic transitions, multiple active
plans/date ties, today's-class integer-date conversion, backend hardcoded plan
count and mock administrator data. Task 05 explicitly replaces the hardcoded
frontend trainer greeting with the authenticated account, as required by its
identity synchronization scope; those business defects remain unchanged. No payment,
catalog, progress, logging, admin-account-management or future product feature
was implemented.

## Run and verify

Use the existing JDK 21, pinned Gradle 8.14 wrapper, Node 24.21.0/npm 11.21.0.
From the project root:

~~~powershell
npm.cmd ci
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
.\backend\gradlew.bat -p backend compileJava --no-daemon --console=plain
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
# Optional focused security/migration tests:
.\backend\gradlew.bat -p backend test --tests 'com.fitcore.security.*' --no-daemon --console=plain
~~~

Frontend tests use Vitest/React Testing Library with controlled HTTP responses and
no database access. Backend tests use explicit temporary SQLite paths, including a
real Spring Security/MockMvc filter chain; no historical database is a test target.
Test fixture passwords are generated per process, never committed.
The prior 20 database cases remain, adjusted for V2 and encoded fixtures. Test-only
migration probes moved to V90/V91 to avoid colliding with the new real V2.

For development/demo startup and private environment password input, use
[database development commands](database-development.md#powershell-startup-commands).
Start the backend on 8081, then npm.cmd run dev -- --port 5173 --strictPort in a
second terminal. Demo initialization remains explicit, transactional and one-time;
restart never replaces a changed password or existing seed history.

## Future deployment

Local HTTP uses FITCORE_COOKIE_SECURE=false. An HTTPS deployment must set it to
true, terminate HTTPS for both UI/API on the same trusted origin, serve the built
frontend through that origin and restrict any trusted proxy/forwarded headers.
The Vite dev server is not a production host. Keep HTTP session cookies and CSRF
protection; never put credentials in URLs, logs or browser storage. Current
sessions are in-memory, single-process and carry the role at login until expiry
or logout; local maintenance requires stopping the server. Rate limiting,
production credential lifecycle/revocation and infrastructure hardening remain
future deployment work, not new Task 03 product features.

References: Spring's [password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html),
[CSRF lifecycle](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html),
and [session authentication persistence](https://docs.spring.io/spring-security/reference/6.5/servlet/authentication/session-management.html).
The implementation uses the APIs available in Boot 3.2.5's managed Security 6.2
line and is integration-tested against those actual resolved dependencies.

## Current membership boundary (Task 06)

Membership eligibility is a business rule, not an authentication role. The six
new routes retain explicit filter roles and service ownership checks:

| Method / path (prefix /api/abonamente) | Protection |
| --- | --- |
| GET /client/{clientId}/istoric | CLIENT, own ID |
| GET /client/{clientId}/eligibilitate | CLIENT, own ID |
| POST /local/acquire | CLIENT, CSRF, explicit local simulation capability |
| POST /local/replace | CLIENT, CSRF, owned membership, local capability |
| POST /local/renew | CLIENT, CSRF, owned membership, local capability |
| POST /local/end | CLIENT, CSRF, owned membership, local capability |

The old POST /activeaza alias has the identical local-only guard and is temporary.
FITCORE_LOCAL_MEMBERSHIPS_ENABLED defaults false in ordinary development/test;
the explicitly selected demo profile opts in by default and can be disabled with
false. Task 07 additionally forces the guard off whenever Stripe is enabled.
No caller can mark a period as paid or supply its price, benefits or lifecycle
timestamps. Offer mutation remains ADMIN-only and uses exact integer bani/RON
and recognized structured benefits. The old pret floating-point input is rejected.

422 MEMBERSHIP_REQUIRED/EXPIRED/NOT_STARTED/ENDED and ENTITLEMENT_REQUIRED are safe
eligibility failures, distinct from 401 and 403. The API client displays them
without invalidating identity or retrying mutations. Booking and coaching creation
and assigned personalized-plan access use centralized date/entitlement checks.
Owned cancellation and historical relationship/data retention are preserved.

New membership transitions are transactional, with immutable snapshots and tested
SQLite interval conflicts. No new authentication mechanism, role hierarchy,
password behavior, session/CORS policy or security bypass was introduced. See
[membership lifecycle](membership-lifecycle.md) for current contracts and
[Task 06 verification](task06-verification.md) for coverage and runtime results.

## Task 07 billing security

POST /api/billing/checkout and POST /attempts/{id}/refresh require CLIENT and
CSRF; GET /attempts/{id} is CLIENT-owner-only. Private missing and not-owned
attempts both return 403. Catalog is authenticated and minimizes nonadmin mapping
data. Mapping writes and retained event retry are ADMIN-only with CSRF. Closed
DTOs reject caller-selected account/Customer/Price/amount/redirect/payment flags;
ordinary billing APIs use the existing strict query guard and safe errors.

Only exact POST /api/billing/webhooks/stripe is anonymous and exempt from CSRF.
The official SDK verifies the original body/signature with its default 300-second
tolerance. Live events, Connect context and nonmatching snapshot API versions are
rejected before persistence. Canonical objects are retrieved under an account-
verified sandbox key; object test mode, Customer, attempt, subscription, invoice,
Price, quantity, money and captured card proof must match before access. Metadata
alone and browser redirects never authorize activation.

Trusted return URLs are server configured. Both frontend and backend validate
hosted Checkout URLs. Secrets are process-only, never API/browser/database fields;
raw event payloads and provider exception messages are not retained/exposed.
Existing session, password, role and cookie/CORS policies remain unchanged.
See [Stripe Checkout](stripe-checkout.md) for account/secret setup, event recovery
and explicit restrictions; [Task 07 verification](task07-verification.md) records
the actual tests and pending external verification.
