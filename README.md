# FitCore development and build environment

FitCore contains a React frontend in frontend/ and a Java Spring Boot backend in
backend/. Run the commands below from the project root. The root package.json
manages the frontend dependencies.

## Docker Compose development

Start Docker Desktop in Linux container mode. From the project root in PowerShell:

~~~powershell
$env:COMPOSE_DISABLE_ENV_FILE = '1'
docker compose up -d --build
docker compose ps
~~~

Open the frontend at [http://localhost:5173](http://localhost:5173). The backend
uses [http://localhost:8081](http://localhost:8081) and the dedicated Compose
SQLite volume. The default `dev` profile starts with an empty database. See the
[Docker development guide](docs/docker-development.md) for demo accounts, hot
reload, privacy settings, verification, and backups. The native toolchain and
commands below are also supported.

Stripe sandbox verification is off by default. To enable it, set the three
`FITCORE_STRIPE_*` variables in your private `.env.docker` and run
`docker compose --env-file .env.docker up -d --build --wait`. The backend checks
the credential's account and balance mode before it becomes ready. See the
[sandbox verification procedure](docs/docker-development.md#verify-the-stripe-sandbox)
for the settings and an isolated verification command.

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
frontend/dist/. Native Vite proxies /api to 127.0.0.1:8081 by default. ESLint excludes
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
development. With Stripe disabled, the demo profile opts in and
`FITCORE_LOCAL_MEMBERSHIPS_ENABLED=false` turns it off. Stripe mode always blocks
local simulation. New administrator offers can create a sandbox Product and
recurring Price, and administrators can map existing offers in place. V4 stores
the mapping and provisioning state. See [existing offer provisioning](docs/docker-development.md#provision-existing-membership-offers).
Members can select a mapped offer and open Stripe Hosted Checkout. V5 records
the Checkout attempt. V6 records the first verified sandbox card payment and its
membership period. See [Hosted Checkout verification](docs/docker-development.md#verify-stripe-hosted-checkout)
and [initial fulfillment with the Compose listener](docs/docker-development.md#verify-initial-stripe-fulfillment).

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
