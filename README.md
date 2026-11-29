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

## Frontend installation, lint and build

PowerShell examples use npm.cmd to avoid execution-policy restrictions on
npm.ps1. On other shells, use npm with the same arguments.

~~~powershell
# Install the exact locked dependency versions.
npm.cmd ci

# Lint authored JavaScript/JSX without automatic fixes.
npm.cmd run lint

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

There is no frontend test runner or npm test script. Linting and bundling do not
replace application behavior tests.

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

Record and compare both original database files before and after verification:

~~~powershell
Get-FileHash -Algorithm SHA256 -LiteralPath 'fitcore.db', 'backend\fitcore.db'
~~~

## Scope of lint cleanup

Line-scoped React set-state-in-effect exceptions retain existing initialization
timing for asynchronous loaders and the server-verified, in-memory identity cache.
Rules remain enabled project-wide. Task 03 adds secure authentication and resource
access checks while preserving membership, booking, coaching and workout transitions.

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
