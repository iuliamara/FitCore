# FitCore Docker development

Use Docker Desktop with the Compose plugin and a running Linux container engine.
On Windows, use the WSL 2 backend and allow Docker Desktop to access the checkout
for source bind mounts. Check the client, plugin, and engine from the repository root.

~~~powershell
docker --version
docker compose version
docker info --format '{{.OSType}} {{.ServerVersion}}'
~~~

## Start the stack

In PowerShell, disable Compose's implicit `.env` loading for this terminal.
This leaves the private root file untouched and avoids its Stripe V1 and
Windows-specific settings. On Bash or Zsh, use `export COMPOSE_DISABLE_ENV_FILE=1`.

~~~powershell
$env:COMPOSE_DISABLE_ENV_FILE = '1'
docker compose config --quiet
docker compose up -d --build
docker compose ps
~~~

Open [http://localhost:5173](http://localhost:5173). The backend is published on
`127.0.0.1:8081`. The first build needs registry, Gradle distribution, Maven,
and npm access. The backend builds its own executable JAR with the checksum-pinned
Gradle wrapper in a Java 21 JDK stage. A Java 21 JRE runs the JAR as UID and GID
10001. The frontend image installs the root lockfile with Node 24.21.0 and npm
11.21.0 and runs Vite as the `node` user. Base images are pinned by
multi-platform digest.

The private `application` bridge supports service discovery at `backend:8081`.
The project-scoped `host-access` bridge supports the two loopback port mappings.
Vite starts after the backend readiness check passes. The check returns an empty
200 once Spring accepts traffic, including completion of Flyway and the demo
initializer. It returns 503 while the application refuses traffic and creates no
session. The frontend health check checks Vite and the proxied backend readiness.
A future Stripe CLI service can use an opt-in Compose profile, join the
application network, and use a separate bridge for outbound access.

## Settings and demo accounts

The default profile is `dev`. It starts with an empty account and offer catalog.
You can register a client through the UI. To exercise memberships immediately,
start the `demo` profile with the synthetic accounts and a disposable password.

~~~powershell
$env:COMPOSE_DISABLE_ENV_FILE = '1'
$env:FITCORE_DOCKER_PROFILE = 'demo'
$env:FITCORE_DOCKER_DEMO_DAYS = '14'
$env:FITCORE_DOCKER_LOCAL_MEMBERSHIPS_ENABLED = 'true'
$demoSecret = Read-Host 'Disposable demo password (12–72 ASCII characters)' -AsSecureString
$env:FITCORE_DOCKER_DEMO_PASSWORD = [System.Net.NetworkCredential]::new('', $demoSecret).Password
docker compose up -d --build --wait
Remove-Item Env:FITCORE_DOCKER_DEMO_PASSWORD
~~~

The password is required only when first seeding the demo database. A new
password value does not reset existing accounts. The backend container receives
the seed password through its runtime environment, which anyone with Docker
engine access can inspect. Use a disposable demo credential and keep rendered
Compose configuration and container inspection output private.

| Compose input | Effect | Default |
| --- | --- | --- |
| `FITCORE_DOCKER_PROFILE` | Uses the Spring profile and its matching SQLite file. Use `dev` or `demo` for daily development. | `dev` |
| `FITCORE_DOCKER_DEMO_PASSWORD` | Seeds synthetic demo accounts on first initialization. | Empty |
| `FITCORE_DOCKER_DEMO_DAYS` | Number of fixture days on first seed. | `365` |
| `FITCORE_DOCKER_LOCAL_MEMBERSHIPS_ENABLED` | Enables payment-free membership simulation. Explicit opt-in applies in both Compose profiles. | `false` |

Shell variables take precedence over values from a file specified by `--env-file`,
followed by defaults in `compose.yaml`. You can create a separate ignored
`.env.docker` from the Docker section of `.env.example` and run
`docker compose --env-file .env.docker up -d --build`. Use that same option for
later commands, and provide any demo password privately in the shell.

Compose passes only the settings listed under each service's `environment`.
The backend's address, port, database directory, and foreign-key enforcement
are fixed by Compose. The frontend receives only its Vite proxy target and file
watcher setting. Vite resolves `http://backend:8081` on the server side and proxies
browser requests under `/api` on the frontend origin, including cookies and CSRF
headers. Native Vite continues to use `http://127.0.0.1:8081` by default.

## Verify the Stripe sandbox

Add these lines to your private `.env.docker` in the project root. Keep its
existing settings and replace the placeholders with a key and the account ID
from the intended Stripe sandbox. The verifier accepts `sk_test_` and `rk_test_`
keys. A restricted key needs access to read its own account and balance.
[Stripe API keys](https://docs.stripe.com/keys)

~~~dotenv
FITCORE_STRIPE_ENABLED=true
FITCORE_STRIPE_SECRET_KEY=replace_with_your_sandbox_key
FITCORE_STRIPE_ACCOUNT_ID=replace_with_your_sandbox_account_id
~~~

The pinned Stripe Java SDK is `34.2.0`, which sends API version
`2026-11-18.endive`. On startup the backend retrieves the account authenticated
by the key, compares its ID to the configured one, and requires the balance
response to report `livemode: false`. Both calls are read-only and use HTTPS
from the backend container. An invalid configuration or provider error stops
startup with a sanitized message. The backend makes no Stripe calls when
`FITCORE_STRIPE_ENABLED=false`. [Stripe Java SDK](https://stripe.dev/stripe-java/index.html) · [Stripe balance API](https://docs.stripe.com/api/balance/balance_retrieve)

To verify alongside a running FitCore stack, use a unique Compose project and a
one-off backend container. This uses a fresh SQLite volume and publishes no
host ports. Wait for `Stripe sandbox verified (API 2026-11-18.endive).` in the
terminal, then press Ctrl+C to stop the probe.

~~~powershell
$probe = 'fitcore-v2-stripe-check-' + [guid]::NewGuid().ToString('N')
docker compose --env-file .env.docker -p $probe run --rm --build --no-deps -e SPRING_PROFILES_ACTIVE=dev -e FITCORE_DB_PATH=/var/lib/fitcore/data/fitcore-dev.db backend
~~~

For provider-side confirmation, check successful `GET /v1/account` and
`GET /v1/balance` requests in the intended sandbox's request logs. [Stripe Workbench](https://docs.stripe.com/workbench)

For daily use, start the usual stack with the private file and confirm the same
message in the backend logs. `config --quiet` checks the Compose file without
printing resolved values.

~~~powershell
docker compose --env-file .env.docker config --quiet
docker compose --env-file .env.docker up -d --build --wait
docker compose --env-file .env.docker logs backend | Select-String 'Stripe sandbox verified'
~~~

Compose passes these settings only to the backend runtime. The image build
context excludes `.env.docker`. Docker engine access can reveal runtime values,
so keep rendered Compose output and full container inspection output private.
Run the credential isolation test from the project root. It uses synthetic
values and needs the Compose CLI only.

~~~powershell
node --test tests/stripe-compose.test.mjs
~~~

## Daily workflow

~~~powershell
docker compose up -d
docker compose ps
docker compose logs -f backend frontend
docker compose stop
~~~

The frontend bind-mounts `frontend/src`, `frontend/public`, the HTML and API entry
files, and `vite.config.js`. Polling supports changes made by Windows editors.
React changes under `frontend/src` hot-reload on save. The container keeps its
Linux `node_modules` in the image. Rebuild the frontend after changing the lockfile
or root npm dependencies. Java source changes require a backend rebuild.

~~~powershell
docker compose up -d --build backend
docker compose up -d --build frontend
~~~

For a port conflict, find the listener and inspect it before stopping an existing
dev process. On macOS or Linux, `lsof -nP -iTCP:5173 -iTCP:8081 -sTCP:LISTEN`
shows the listeners. Use `docker compose ps -a` and the service logs to diagnose
startup failures, including a missing first-seed password.

~~~powershell
Get-NetTCPConnection -State Listen -LocalPort 5173,8081 | Select-Object LocalAddress,LocalPort,OwningProcess
~~~

## SQLite persistence and backups

The default project uses the named volume `fitcore-v2_sqlite-v2`, mounted at
`/var/lib/fitcore`. The separate profile paths are
`/var/lib/fitcore/data/fitcore-dev.db` and `/var/lib/fitcore/data/fitcore-demo.db`.
Compose starts with fresh volume data and has no bind mount for host databases.
Changing profiles selects a different database file in the same volume. Changing
the Compose project name selects a different project-scoped volume.

`docker compose stop`, `docker compose down`, and container recreation preserve
the volume. `docker compose down --volumes` deletes the project volume and its
accounts and memberships. Sessions live in the backend process, so sign in again
after a backend restart.

For a consistent backup, stop the backend and copy the full volume directory
from its stopped container. This includes any SQLite WAL and journal sidecars.
Keep the backup private because it contains account data and password hashes.

~~~powershell
$backup = Join-Path (Get-Location) ('.build-env/fitcore-v2-backups/' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
$container = docker compose ps --all --quiet backend
if ($LASTEXITCODE -ne 0 -or -not $container) { throw 'Create the backend container before taking a backup.' }
New-Item -ItemType Directory -Path $backup -ErrorAction Stop | Out-Null
docker compose stop backend
if ($LASTEXITCODE -ne 0) { throw 'Backend did not stop. Backup aborted.' }
docker cp "${container}:/var/lib/fitcore/." $backup
$backupExit = $LASTEXITCODE
docker compose up -d --wait
if ($backupExit -ne 0) { throw 'Backup copy failed.' }
~~~

## Verify the Compose setup

Use the demo startup commands above. On a fresh volume, the log should show
successful migrations V1, V2, and V3 and demo fixture initialization. Both
services should become `healthy`. The two readiness requests should return 200.

~~~powershell
docker compose ps
docker compose logs backend | Select-String 'Migrating schema|Successfully applied|demo fixtures'
curl.exe --fail --silent --show-error --output NUL --write-out '%{http_code}\n' http://localhost:8081/api/health/ready
curl.exe --fail --silent --show-error --output NUL --write-out '%{http_code}\n' http://localhost:5173/api/health/ready
curl.exe --fail --silent --show-error --output NUL --write-out '%{http_code}\n' http://localhost:5173/
docker compose exec -T backend id -u
~~~

1. Sign in at [http://localhost:5173](http://localhost:5173) as `member.none@example.test`
   with the disposable seed password. In **Abonament**, simulate acquiring Full.
   In DevTools Network, check that `/api/auth/login` returns 200,
   `/api/abonamente/local/acquire` returns 201, and both use port 5173.
2. Run `docker compose up -d --force-recreate --wait`. Sign in with the same
   account and verify the active membership and its history still appear.
3. Keep the membership page open. Edit and save the visible heading text in
   `frontend/src/pages/Subscription.jsx`. Look for the changed heading without
   refreshing or rebuilding, then undo only your test edit.

The build context uses a source allowlist and excludes environment files,
credentials, databases, and sidecars. The backend image receives only the JAR
from its build stage. The following checks exit unsuccessfully if the frontend
runtime contains backend settings or its browser bundle contains Compose-only
backend values. Validate the two final image filesystems without printing secrets.

~~~powershell
docker compose exec -T frontend node -e 'if (Object.keys(process.env).some(key => /^(SPRING_|STRIPE_|FITCORE_(DOCKER_|DEMO_|DB_|STRIPE_))/.test(key))) process.exit(1)'
docker compose exec -T frontend npm run build
docker compose exec -T frontend sh -ec 'if grep -REq "FITCORE_(DOCKER_DEMO_PASSWORD|DEMO_PASSWORD|DB_PATH|STRIPE_)|http://backend:8081" frontend/dist; then exit 1; fi'
foreach ($service in @('backend', 'frontend')) {
    $image = docker compose images -q $service
    if ($LASTEXITCODE -ne 0 -or -not $image) { throw "Missing $service image." }
    $imageEnvironment = docker image inspect --format '{{json .Config.Env}}' $image | ConvertFrom-Json
    if ($imageEnvironment -match '^(STRIPE_|FITCORE_(DOCKER_|DEMO_|DB_|STRIPE_))') { throw "Unexpected runtime settings in the $service image." }
    docker run --rm --entrypoint sh $image -ec 'test -z "$(find /app -name node_modules -prune -o \( -name ".env" -o -name ".env.*" -o -name "*.db" -o -name "*.db-*" -o -name "*.sqlite*" \) -print -quit)"'
    if ($LASTEXITCODE -ne 0) { throw "Unexpected private file in the $service image." }
}
~~~
