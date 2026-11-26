# Authentication and account security (Task 03)

FitCore uses Spring Security with server-side HTTP sessions. A database-loaded
principal supplies the account ID and CLIENT, ANTRENOR or ADMIN authority.
Browser role selectors, entity IDs and cached objects are never authentication
evidence. Sessions suit this single browser application without introducing JWT
issuance, browser token storage or token revocation machinery.

## Implementation and credentials

Spring Boot 3.2.5 manages the added security, validation and security-test
dependencies. SecurityConfiguration enumerates methods and paths, disables unused
form/basic login, retains CSRF and security response headers, and denies every
unmatched request. ResourceAccess and controller method checks enforce ownership
before existing business methods execute. The maintenance sync endpoint is denied.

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
membership/reservation entities retain the serialization guard for nested users.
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

App restores /me before rendering protected pages. Account state lives in module
memory, populated by server responses. Legacy localStorage user/userId entries
are removed on load; no account, password, hash or session ID is persisted there.
Role-specific navigation uses the server role, while backend filters remain the
authority. All duplicated logout buttons call the same App navigation handler,
which performs server logout. 401 clears stale UI identity; 403 presents permission
feedback. The login role selector was removed. Trainer identity reads now use the
same verified account instead of the obsolete userId storage key. Existing
dashboards and business transitions remain in place; no Router/context redesign.

## Role and ownership matrix

| Endpoint group | Permitted operations |
| --- | --- |
| Offer list, class timetable (including trainer filter), trainer discovery | Any authenticated role; discovery returns ID/name/specialization |
| Offer creation/update/activation/archive | ADMIN only |
| Membership read/activation | CLIENT, own client ID; mutation actor derived from principal; conflicting claims rejected |
| Reservation list/create/cancel | CLIENT, own client/list/reservation; creation actor derived from principal |
| Coaching request/current/pending-trainer IDs | CLIENT, own account; requested trainer remains a target, not actor |
| Trainer coaching lists/dashboard/upcoming/today | ANTRENOR, own trainer ID |
| Coaching accept/reject | ANTRENOR who owns that coaching request |
| Class creation/update/delete | ANTRENOR, own trainer/class; cannot create with supplied existing class ID or transfer ownership |
| Plan creation/list | ANTRENOR, own trainer ID; existing service also requires accepted coaching for target client |
| Active client plan | CLIENT, own client ID |
| POST /api/admin/sync-antrenori | Denied to everyone, including ADMIN; unsafe legacy repair routine is not an application workflow |
| Every unmatched path/method | Denied |

An administrator has no implicit access to private member/trainer resources.
Unknown/not-owned resource IDs both fail ownership checks. Application identity
cannot be supplied in profile JSON; actor claims in older business requests are
validated and then replaced with the principal ID. Service business algorithms
were not redesigned.

Task 04 remains responsible for deeper domain policy, state-transition rules,
transactional ownership enforcement if resources become transferable, and any
new cross-role capabilities. Existing booking races/membership eligibility,
flag-based expiration, class capacity updates, coaching replay/multiple requests,
multiple active plans, trainer today's-class date conversion and mock admin
dashboard/users/report/notification data remain outside this task. Every current
endpoint already has authentication plus its baseline role/ownership restriction
or explicit denial; deferral is not an anonymous/cross-account access allowance.

## Run and verify

Use the existing JDK 21, pinned Gradle 8.14 wrapper, Node 24.21.0/npm 11.21.0.
From the project root:

~~~powershell
npm.cmd ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
.\backend\gradlew.bat -p backend compileJava --no-daemon --console=plain
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
# Optional focused security/migration tests:
.\backend\gradlew.bat -p backend test --tests 'com.fitcore.security.*' --no-daemon --console=plain
~~~

No frontend unit-test runner exists. Tests use explicit temporary SQLite paths,
including a real Spring Security/MockMvc filter chain; no historical database is
a test target. Test fixture passwords are generated per process, never committed.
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
