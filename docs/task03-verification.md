# FitCore Task 03 verification — 2026-11-26

1. **Architecture:** Spring Security server-side HTTP sessions with trusted database identity/roles. No JWT, browser identity claims or plaintext login fallback. This fits the existing same-origin browser application without introducing token storage/revocation mechanisms.

2. **Security implementation:** Boot-managed starter-security, starter-validation and security-test; explicit method/path allowlist, unmatched deny, JSON 401/403 handlers, provider-backed authentication, method ownership checks and credential-erasing session principals. Existing business services were preserved except AuthService, whose insecure account operations were replaced.

3. **Passwords:** BCrypt, independently salted per encoding, default strength 12 (configurable 10–14). New registration/demo/reset passwords: minimum 12 Unicode code points and maximum 72 UTF-8 bytes. Legacy shorter passwords remain usable within login validation. PasswordEncoder.matches verifies credentials; ordinary profile updates and restarts do not encode stored hashes.

4. **Migration:** V1 is byte-identical (SHA-256 CBDAEE10B1371C196DF000364F3784A6337D31E05CFFDC9BB1EFEA8074426E24). Transactional Java V2 uses BCrypt because SQLite cannot perform the required framework encoding. V1 means plaintext by explicit contract, including prefix-looking literals; Flyway history and password_encoding=BCRYPT record conversion. Overlong legacy inputs lock only the affected account with password_reset_required until explicit local recovery. Normalization collisions fail atomically. Automated dev/demo upgrades and startup on a copy of the saved Task 02 demo pass. Its 7 users, 5 memberships, 732 classes, 1097 reservations, 4 coaching relationships, 2 plans and 6 exercises were preserved, along with metadata and seed history. Domain snapshot digest before/after: f68ca00db6230b0a80395041ac6de59069e1ec1221285584462565935140f5a3. The Task 02 source fixture also stayed unchanged.

5. **API contracts:** GET /api/auth/csrf →200; POST /signup {nume,email,password} →201 and authenticated CLIENT session; POST /login {email,password} →200; GET /me →200 authenticated; PUT /update-profile {nume,greutate,inaltime,obiectiv} →200 own CLIENT; POST /logout →204. See security.md for exact errors and CSRF headers. Invalid/unknown credentials return identical generic 401; duplicate email 409, invalid account JSON 400, authorization/CSRF failure 403.

6. **Validation:** Separate strict registration/login/profile DTOs reject protected or unknown fields. Email is stripped/lowercased; registration cannot supply IDs or roles. Profile ID comes from the principal; email, role, password and associations are preserved. Positive weight <=500 kg, height <=300 cm and required bounded name/goal fields retain fitness-profile editing.

7. **Exposure:** Safe account DTOs plus inherited JsonIgnore guards for credentials/internal storage markers, and password exclusions from generated User string/equality methods. Recursive tests cover authentication, profile, membership, reservation, trainer discovery, coaching and workout responses. Submitted values/SQL exceptions are not echoed in account errors. Browser JSON scans found no passwords/hashes/internal credential fields.

8. **Sessions/CSRF:** Session identifier rotates on login/signup; pre-authentication CSRF tokens become invalid. HttpOnly, SameSite=Lax, session-only cookies; cookie tracking only; default idle timeout 30 minutes, configurable. Secure flag configurable for HTTPS, required in deployment. Logout invalidates the server session and deletes JSESSIONID. CSRF remains enabled, including public unsafe auth requests. Browser checks verified local cookie attributes, JavaScript cookie inaccessibility, rotation, refresh and post-logout rejection.

9. **Frontend:** One Axios client sends cookies and in-memory masked CSRF tokens, renews tokens after auth and retries only CSRF_INVALID once. /me restores authoritative account state before protected rendering. Legacy user/userId localStorage is purged; there are no storage writes. All current consumers use the shared client. Role navigation is preserved, login role selection removed, and duplicate logout controls use one server logout handler. Vite proxy regex matches endpoint boundaries so /api.js remains a frontend module. No Router, auth context or dashboard redesign.

10. **Baseline roles:** ADMIN manages offers; CLIENT accesses own profile/membership/reservations/coaching requests/active plan; ANTRENOR accesses own classes/coaching decisions/lists/dashboard/plans. Offer/timetable/trainer-discovery reads require authentication. Mutations derive actors from the principal and reject conflicting IDs. Class creation cannot overwrite an existing ID or transfer ownership. Accepted coaching remains required for plan creation.

11. **Remaining authorization work:** Deeper domain/state-transition policy, future cross-role capabilities and transactional enforcement if ownership becomes transferable remain for Task 04. Current endpoints have baseline role and resource ownership enforcement now; no anonymous/cross-account access was deferred.

12. **Temporarily denied:** POST /api/admin/sync-antrenori is denied to every role. The legacy repair routine is not a safe public application operation under the managed schema. Every unmatched path/method is also denied.

13. **Tests created:** AuthenticationIntegrationTest uses MockMvc with the real SecurityFilterChain and temporary SQLite demo data. CredentialMigrationTest covers dev/demo V1 preservation, ambiguous password literals, repeat migration, overlong-input recovery, collision rollback and plaintext write guards. Existing database tests retain their coverage with encoded fixtures and V2 expectations; test-only migration probes moved to V90/V91.

14. **Actual automated results:** 59 tests passed, zero failures/errors/skips: DatabasePathPolicyTest 9, DatabaseInfrastructureTest 6, DemoDatabaseTest 5, AuthenticationIntegrationTest 34, CredentialMigrationTest 5. All 20 pre-existing database cases pass. This includes permitted trainer/admin writes, rejected cross-account operations, session rotation/invalidation, CSRF, profile protection and nested credential scans.

15. **Browser/runtime results:** Headless Microsoft Edge exercised CLIENT, ANTRENOR and ADMIN login, role navigation/APIs, refresh, real logout and post-logout 401; signup 201 with automatic member session; profile editing/persistence; incorrect credentials 401; anonymous/role/ownership rejection; cookie and legacy-storage checks. All passed on first startup and after restarting without a seed password. No browser JavaScript errors occurred. Fresh post-run database: 9 encoded accounts (7 demo plus 2 browser registrations), one unchanged seed-history entry, integrity check OK and no FK violations. The separate real V1 copy startup/preservation check passed. All verification servers stopped; ports 8081, 8082 and 5173 are free.

16. **Frontend checks:** Strict ESLint passed with zero errors/warnings/unused suppressions. Production build passed: 87 modules, JS 301.05 kB (88.07 kB gzip), CSS 9.87 kB. No frontend unit-test runner exists. Exact commands:
    `npm.cmd ci` (locked installation; existing installed dependencies reused for this task);
    `npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives`;
    `npm.cmd run build`.

17. **Backend checks/toolchain:** Production compilation and complete backend builds passed on Microsoft OpenJDK 21.0.9+10, wrapper Gradle 8.14, Boot 3.2.5; frontend Node 24.21.0/npm 11.21.0/Vite 8.0.3. Only necessary Boot-managed security/validation/test dependencies were added. Exact commands from root:
    `.\backend\gradlew.bat -p backend compileJava --no-daemon --console=plain`;
    `.\backend\gradlew.bat -p backend test --no-daemon --console=plain`;
    `.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain`.
    A final incremental `build --no-daemon --console=plain` also passed with all 59 tests. Gradle reports existing deprecation notices for a future Gradle 9 upgrade; this is not a build failure.

18. **Historical integrity:** Only hash reads were performed on the two historical files. No application, migration, test, inspection query or reset opened them. SHA-256 before and after are identical:
    - Root fitcore.db, 102400 bytes: EF9EAC37EEC6FE09D33DD34F0A280070AF43D2593986E56F3D2B34A401A783EF.
    - Backend fitcore.db, 110592 bytes: 756136150690A55A2FD50A2067EA1395EC9A2380A273247EF72313A999893C8F.
    Neither has WAL, SHM or journal sidecars.

19. **Files:** Complete source/documentation inventory below. Existing .gitignore already covers databases/sidecars, environment secrets, local tooling and generated artifacts, and was retained. Wrapper JAR remains unignored. Private verification scripts, disposable databases and sanitized reports remain under ignored .build-env. Nothing was deleted from existing project data. The two old test migration filenames were renamed, not their contents removed.

20. **Limitations/blockers/Git:** No execution blocker remains. Sessions are single-process/in-memory; roles are captured at login until expiry/logout, and local recovery requires stopping the server. Future HTTPS hosting must explicitly enable Secure cookies and provide trusted same-origin routing. No password-reset email, JWT, new features or broader account administration was added. Existing domain defects (booking concurrency/eligibility, expiration flags, class capacity, coaching lifecycle, multiple active plans, trainer today's-date conversion) and mock admin sections remain out of scope. An existing Git repository is at C:/ISS/gym-app; no repository was initialized and no commit/push occurred. Task 04 was not started.

21. **Suggested commit message:** `feat(auth): secure FitCore accounts with BCrypt and session authentication`.

## File inventory

New files:

- backend/src/main/java/com/fitcore/controller/AccountExceptionHandler.java
- backend/src/main/java/com/fitcore/database/migration/V2__secure_passwords.java
- backend/src/main/java/com/fitcore/dto/account/AccountResponse.java
- backend/src/main/java/com/fitcore/dto/account/LoginRequest.java
- backend/src/main/java/com/fitcore/dto/account/ProfileRequest.java
- backend/src/main/java/com/fitcore/dto/account/RegistrationRequest.java
- backend/src/main/java/com/fitcore/dto/account/StrictRequest.java
- backend/src/main/java/com/fitcore/dto/account/ValidPassword.java
- backend/src/main/java/com/fitcore/security/DatabaseUserDetailsService.java
- backend/src/main/java/com/fitcore/security/FitCorePrincipal.java
- backend/src/main/java/com/fitcore/security/LocalPasswordReset.java
- backend/src/main/java/com/fitcore/security/PasswordConfiguration.java
- backend/src/main/java/com/fitcore/security/ResourceAccess.java
- backend/src/main/java/com/fitcore/security/SecurityConfiguration.java
- backend/src/test/java/com/fitcore/security/AuthenticationIntegrationTest.java
- backend/src/test/java/com/fitcore/security/CredentialMigrationTest.java
- docs/security.md
- docs/task03-verification.md

Modified files:

- .env.example
- README.md
- backend/build.gradle
- backend/src/main/java/com/fitcore/controller/AbonamentController.java
- backend/src/main/java/com/fitcore/controller/AuthController.java
- backend/src/main/java/com/fitcore/controller/ClasaGroupController.java
- backend/src/main/java/com/fitcore/controller/ColaborareController.java
- backend/src/main/java/com/fitcore/controller/PlanAntrenamentController.java
- backend/src/main/java/com/fitcore/controller/RezervareController.java
- backend/src/main/java/com/fitcore/demo/DemoDataInitializer.java
- backend/src/main/java/com/fitcore/model/User.java
- backend/src/main/java/com/fitcore/repository/UserRepository.java
- backend/src/main/java/com/fitcore/service/AuthService.java
- backend/src/main/resources/application.properties
- backend/src/test/java/com/fitcore/database/DatabaseInfrastructureTest.java
- backend/src/test/java/com/fitcore/database/DatabaseTestSupport.java
- backend/src/test/java/com/fitcore/database/DemoDatabaseTest.java
- docs/database-development.md
- frontend/api.js
- frontend/src/App.jsx
- frontend/src/pages/AdminSubscriptions.jsx
- frontend/src/pages/Bookings.jsx
- frontend/src/pages/Dashboard.jsx
- frontend/src/pages/Login.jsx
- frontend/src/pages/Profile.jsx
- frontend/src/pages/Schedule.jsx
- frontend/src/pages/SignUp.jsx
- frontend/src/pages/Subscription.jsx
- frontend/src/pages/TrainerClasses.jsx
- frontend/src/pages/TrainerClients.jsx
- frontend/src/pages/TrainerDashboard.jsx
- frontend/src/pages/TrainerPlans.jsx
- frontend/src/pages/Trainers.jsx
- frontend/src/pages/Workout.jsx
- vite.config.js

Renamed test fixtures (contents unchanged):

- backend/src/test/resources/db/test-upgrade/V2__upgrade_probe.sql → V90__upgrade_probe.sql
- backend/src/test/resources/db/test-failure/V3__rollback_probe.sql → V91__rollback_probe.sql

Private runtime evidence (ignored; no passwords in these reports):

- .build-env/task03-runtime-184e7dcd526543369d1377785884ca4c/browser.json
- .build-env/task03-runtime-184e7dcd526543369d1377785884ca4c/browser-restart.json
- .build-env/task03-runtime-184e7dcd526543369d1377785884ca4c/runtime.json
- .build-env/task03-upgrade-fe45578da4644aa9a1a4e1edcf63d087/upgrade.json

See [security.md](security.md) for the architecture, complete access matrix, API,
local recovery procedure and startup/test commands; [database development](database-development.md)
contains exact local/demo startup examples with private password input.
