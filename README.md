# FitCore development and build environment

FitCore contains a React frontend in frontend/ and a Java Spring Boot backend in
backend/. Run the commands below from the project root. The root package.json
manages the frontend dependencies.

## Supported toolchain

| Tool | Project requirement | Verified local version |
| --- | --- | --- |
| JDK | Java 21, including javac | Microsoft OpenJDK 21.0.9+10 LTS |
| Gradle | 8.14, automatically supplied by the backend wrapper | 8.14 |
| Node.js | 24.21.0 or later in the 24.x line | 24.21.0 |
| npm | 11.21.0 or later in the 11.x line | 11.21.0 |

The backend retains Spring Boot 3.2.5 and the existing application dependencies.
Its Gradle toolchain selects Java 21; production compilation uses --release 21.
Gradle 8.14 supports Java 21 and is in Spring Boot 3.2.5's supported Gradle 8.x
line. See the [Gradle compatibility matrix](https://docs.gradle.org/current/userguide/compatibility.html)
and [Spring Boot 3.2.5 requirements](https://docs.spring.io/spring-boot/docs/3.2.5/reference/html/getting-started.html#getting-started.system-requirements).

Set JAVA_HOME to your JDK 21 installation. The wrapper checks JAVA_HOME before
PATH; an Oracle Java shim earlier on PATH may otherwise select a different JDK.
Verify the selected tools in PowerShell:

~~~powershell
# Replace this example directory with your own JDK 21 installation.
$env:JAVA_HOME = 'C:\path\to\jdk-21'
& "$env:JAVA_HOME\bin\java.exe" -version
& "$env:JAVA_HOME\bin\javac.exe" -version
node --version
npm.cmd --version
~~~

The .nvmrc file pins Node 24.21.0 for compatible version managers. package.json
declares the supported Node/npm ranges and records npm 11.21.0 as packageManager.
The .npmrc file enables engine-strict checks. Select compatible tools instead of
bypassing those checks. package-lock.json fixes frontend dependency versions.

If npm is outside the supported range, select Node 24.21.0 first, then install the
reference npm version with npm install --global npm@11.21.0. This was unnecessary
on the verified local setup.

## Frontend installation, tests, lint and build

PowerShell examples use npm.cmd to avoid execution-policy restrictions on
npm.ps1. On other shells, use npm with the same arguments.

~~~powershell
# Install the exact locked dependency versions.
npm.cmd ci

# Lint authored JavaScript/JSX without automatic fixes.
npm.cmd run lint

# Run isolated frontend tests once (non-interactive).
npm.cmd test

# CI run with JUnit output in frontend/test-results/frontend.xml.
npm.cmd run test:ci

# Optional interactive frontend test watcher.
npm.cmd run test:watch

# Compile and bundle the frontend.
npm.cmd run build

# Optional frontend-only development server, normally localhost:5173.
npm.cmd run dev

# Optional preview of an existing production frontend build.
npm.cmd run preview
~~~

Vite's root is frontend/, its entry is frontend/index.html, and its output is
frontend/dist/. Vite proxies /api to the backend on 127.0.0.1:8081. ESLint excludes
dependency directories, generated frontend/Java output, coverage, Gradle caches
and bundled/local build tools.

Vitest and React Testing Library exercise the real authentication provider,
router, layouts and API interceptors with controlled HTTP responses in jsdom.
Frontend tests do not start the backend or access SQLite. Strict verification is
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives.

The frontend uses browser-history routing with public, member, trainer and
administrator URLs. One React authentication provider restores the server session
before rendering protected content. One shared shell derives navigation from the
server role. See [frontend architecture](docs/frontend-architecture.md) for every
route, state/API boundaries, dependency compatibility and production SPA fallback
requirements; [Task 05 verification](docs/task05-verification.md) records tests,
browser workflows and database integrity evidence.

## Backend wrapper and build commands

No globally installed Gradle or bundled gradle-dist/ directory is required.
A fresh clone must include all four wrapper files:

- backend/gradlew
- backend/gradlew.bat
- backend/gradle/wrapper/gradle-wrapper.jar
- backend/gradle/wrapper/gradle-wrapper.properties

The wrapper downloads Gradle 8.14 from the official HTTPS distribution URL and
verifies the SHA-256 pinned in its properties. First use requires access to the
distribution host and its redirects; building also requires the Gradle Plugin
Portal and Maven Central. Later builds reuse the cache. No separate backend
dependency installation is needed: Gradle resolves dependencies during builds.

~~~powershell
# Download/verify the pinned Gradle distribution and print JVM/version details.
.\backend\gradlew.bat -p backend --version

# Compile production sources without starting Spring or opening SQLite.
.\backend\gradlew.bat -p backend compileJava --no-daemon

# Compile test sources without executing tests.
.\backend\gradlew.bat -p backend compileTestJava --no-daemon

# Clean, compile and package; explicitly exclude test execution.
.\backend\gradlew.bat -p backend clean build -x test --no-daemon
~~~

The fixed project name in backend/settings.gradle is fitcore-backend.
The executable artifact is backend/build/libs/fitcore-backend-0.0.1-SNAPSHOT.jar.
The additional -plain.jar is not the Spring Boot executable archive.
The assemble and bootJar tasks can also be used for packaging only.
There is no configured backend lint/static-analysis task.

On macOS/Linux, use the same wrapper through sh. This also works when an archive
or checkout has not preserved the script's executable permission:

~~~sh
sh backend/gradlew -p backend --version
sh backend/gradlew -p backend compileJava --no-daemon
sh backend/gradlew -p backend compileTestJava --no-daemon
sh backend/gradlew -p backend clean build -x test --no-daemon
~~~

## Tests and database safety

Database and security integration tests run with filters enabled. Every context
uses an explicit temporary SQLite path; no historical database is a test target.

~~~powershell
.\backend\gradlew.bat -p backend test --no-daemon
~~~

The full backend build now safely runs these isolated tests. Use build -x test
only when intentionally requesting compilation/packaging without test execution.
Neither compilation nor packaging calls application main.

## Database profiles and startup

Task 02 uses Flyway versioned migrations and Hibernate schema validation. The
default development database is user home/.fitcore/development/fitcore-dev.db;
the explicit demo profile uses user home/.fitcore/demo/fitcore-demo.db. An absolute
FITCORE_DB_PATH can choose another directory with the matching profile filename.
The test profile requires an explicit temporary path. Historical fitcore.db files
are never startup targets. Normal development startup does not create demo users.

See [database development](docs/database-development.md) for exact PowerShell
startup commands, all environment variables, synthetic account identifiers,
fixed-reference fixtures, safe fresh-demo instructions, migration conventions,
constraint decisions, and current security limitations. [.env.example](.env.example)
is a reference template, not automatically loaded configuration. See
[authentication and security](docs/security.md) for session/CSRF API contracts,
role and ownership restrictions, BCrypt migration and local account recovery.
Task 04 business contracts accept target IDs/editable fields only and return
minimal DTOs; the complete endpoint and test matrices are in that document and
[Task 04 verification](docs/task04-verification.md).
Keep the development/demo server local; future HTTPS requirements are documented there.

## Membership domain (Task 06)

Offers use exact integer RON bani and structured entitlements. Acquired access
periods snapshot their conditions; validity uses start/expiration and lifecycle,
with preserved history. V3 upgrades supported versioned databases without editing
V1/V2. See [membership lifecycle](docs/membership-lifecycle.md) for the current API,
time/eligibility rules and local simulation boundary, [Stripe preparation](docs/stripe-integration-plan.md)
for future billing decisions, and [Task 06 verification](docs/task06-verification.md)
for actual tests, browser workflows, upgrade evidence and protected-file hashes.

Payment-free acquisition/renewal/replacement/ending is disabled by default in
development. The explicit demo profile opts in; FITCORE_LOCAL_MEMBERSHIPS_ENABLED=false
disables it there too. The UI labels enabled actions as simulations, without
payment confirmations. Optional sandbox Stripe Checkout is now available as
described below. Real payment processing remains disabled and unsupported.

## Initial Stripe Checkout (Task 07)

Stripe defaults to disabled. The backend pins the official stripe-java 34.2.0
SDK and API version 2026-11-18.endive. Subscription-mode hosted Checkout supports
one initial card purchase in an explicitly verified sandbox account. Members
receive access only after canonical initial invoice, subscription and card
payment verification. V4 adds durable customer, mapping, attempt, payment and
webhook records; V1–V3 remain unchanged.

See [Stripe Checkout](docs/stripe-checkout.md) for private environment setup,
fixed-day recurring Price mappings, exact startup/API commands, webhook forwarding,
recovery and manual sandbox checks. [Task 07 verification](docs/task07-verification.md)
separates deterministic tests, offline browser/upgrade results and pending actual
Stripe verification. No real sandbox payment was executed in this session.

When Stripe is enabled, every payment-free local acquisition/replacement/renewal/
ending operation is disabled on the server, including the compatibility alias.
Existing local memberships retain their original access and history. Later
renewals and subscription changes are retained as deferred events, without new
access grants. This initial integration is not ready for production billing;
Tasks 08 and 09 remain deferred.

Run the complete checks from the root using JDK 21:

~~~powershell
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
~~~

These tests use temporary SQLite databases and a controlled Stripe HTTP boundary;
they require no Stripe credentials or Stripe connectivity. Dependency installation
still needs the ordinary Gradle/npm registries on first use.

## Persistent local startup (Task 07.1)

Use PowerShell 7 on Windows and Ubuntu WSL for the Stripe listener. The private
root .env is loaded only by the backend/listener launchers. It is never executed
as shell code or read by the frontend. Process variables override file values;
application defaults apply last. Direct Java/Gradle deployment and CI remain
environment-only. The shared allowlist is scripts/environment-variables.txt.

For a fresh checkout, create .env without overwriting an existing file:

~~~powershell
.\scripts\init-local-env.ps1
~~~

Edit .env privately: JDK 21, selected dev/demo profile, absolute matching database
path and optional sandbox credentials. Keep existing sandbox database paths across
restarts. An existing seeded demo needs no demo password. New files get a private
Windows ACL; existing files are preserved. Plaintext credentials still require
private local filesystem access. Never copy .env or listener readiness secrets
into Git, screenshots or chat.

Daily startup, each in its own terminal:

~~~bash
# Ubuntu WSL; mirrored networking is required for 127.0.0.1 forwarding.
cd /mnt/c/ISS/gym-app
bash scripts/start-stripe.sh
~~~

~~~powershell
cd C:\ISS\gym-app
.\scripts\start-backend.ps1
~~~

~~~powershell
cd C:\ISS\gym-app
.\scripts\start-frontend.ps1
~~~

Copy the listener's current whsec_ privately into .env before starting the backend.
Its --latest readiness must report exactly 2026-11-18.endive; stop if it differs.
The listener verifies account/test mode using the configured test key via
STRIPE_API_KEY and never changes the saved CLI login or account API defaults.
Frontend binds localhost:5173 strictly; its existing proxy stays 127.0.0.1:8081.

After backend source changes, stop the backend (Ctrl+C), then rebuild/start:

~~~powershell
.\scripts\start-backend.ps1 -Rebuild
# Or rebuild separately and use normal startup afterward:
.\backend\gradlew.bat -p backend bootJar --no-daemon --console=plain
# Optional checks without starting servers:
.\scripts\start-backend.ps1 -Check
.\scripts\start-frontend.ps1 -Check
~~~

Normal startup builds only if the JAR is missing. Launchers resolve the repository
from their own location, preserve the database and return child exit codes without
changing the caller's environment. -NoEnvFile bypasses local configuration for the
backend; the WSL listener has --no-env-file. See [the full setup and recovery guide](docs/stripe-checkout.md#exact-local-sandbox-setup-manual-milestone)
and [Task 07.1 verification](docs/task071-verification.md).

Task 07.1 corrects the Endive creation parameter to allowed_payment_method_types;
the response field remains payment_method_types. Existing failed attempts keep
their Customer, UUID, snapshot and key. Never delete or rotate an ambiguous
attempt. Actual sandbox payment/webhook/fulfillment verification remains pending.

Additional offline startup/security tests (no new test libraries):

~~~powershell
.\scripts\tests\startup.tests.ps1 -Jdk21 $env:JAVA_HOME
node --test scripts/tests/frontend-env.test.mjs
~~~

~~~bash
python3 -m unittest discover -s scripts/tests -p listener_test.py -v
~~~

Record and compare both original database files before and after verification:

~~~powershell
Get-FileHash -Algorithm SHA256 -LiteralPath 'fitcore.db', 'backend\fitcore.db'
~~~

## Scope of frontend architecture changes

Task 05 removes obsolete page-switching callbacks, duplicate shells and the API
module's account cache. Shared asynchronous loaders distinguish loading, empty
and failed requests. All original pages remain in place, with existing business
transitions preserved. The authored frontend has no ESLint suppression directives;
rules remain enabled project-wide. Existing mock administrator pages are clearly
labelled, and backend authorization remains authoritative.

## Local files and Git

The .gitignore file covers local databases and sidecars, environment/credential
files, dependencies, generated bundles and Java output, Gradle distributions and
caches, logs, IDE state and personal configuration. It explicitly includes the
required wrapper JAR. Sanitized .env.example files may be shared; real credentials
must remain local. Ignore rules do not remove files already tracked by Git.

The supplied project was not inside a Git repository, including its parent
directories, when Task 01 was performed. No Git repository was initialized.
No changes were committed or pushed.

Task 02 found an existing Git repository at the project root. It did not initialize
a repository, commit changes or push anything.

Task 05 also found the existing repository at C:\ISS\gym-app, with a clean initial
working tree. It did not initialize a repository, commit or push changes.
