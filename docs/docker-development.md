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
| `FITCORE_DOCKER_LOCAL_MEMBERSHIPS_ENABLED` | Enables payment-free membership simulation in either Compose profile when Stripe is disabled. | `false` |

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

## Verify Stripe offer provisioning

Keep the verified sandbox settings in your private `.env.docker`. If you use a
restricted key, it needs Products and Prices write access for provisioning, plus
the read permissions used at startup. Set `FITCORE_DOCKER_PROFILE=demo` and use
the disposable password for your demo volume. [Stripe API keys](https://docs.stripe.com/keys)

1. Rebuild and wait for the Docker backend.

   ~~~powershell
   docker compose --env-file .env.docker up -d --build --wait backend
   docker compose --env-file .env.docker up -d --build --wait frontend
   ~~~

2. Sign in at [http://localhost:5173](http://localhost:5173) as
   `admin@example.test`. Open **Abonamente**, select **Adaugă tip nou**, and
   enter a unique name such as `FitCore V2 30 zile <timestamp>`. Enter `19,99`
   RON, `30` days, a description, and at least one benefit. Submit and confirm
   the offer appears in the FitCore administrator catalog.
3. In the intended Stripe sandbox, open **Product catalogue** and search for
   that exact name. Open its default Price and verify currency `RON`, unit
   amount `1999` bani, interval `day`, and interval count `30`. Product and
   Price metadata both identify the same `fitcore_operation` UUID. Record the
   Product and Price IDs for the restart check.
4. Restart the backend, sign in again, and verify the same offer still appears.

   ~~~powershell
   docker compose --env-file .env.docker restart backend
   docker compose --env-file .env.docker up -d --wait
   ~~~

5. To verify the stored IDs directly, copy the **Compose V2 data directory**
   while its backend is stopped, then query the demo copy with Python. Compare the
   returned Product and Price IDs with Step 3. Use a fresh copy path for each run.

   ~~~powershell
   $offerName = Read-Host 'Exact offer name'
   $copyDirectory = Join-Path $env:TEMP ('fitcore-v2-demo-' + [guid]::NewGuid().ToString('N'))
   New-Item -ItemType Directory -Path $copyDirectory -ErrorAction Stop | Out-Null
   $copy = Join-Path $copyDirectory 'fitcore-demo.db'
   $container = docker compose --env-file .env.docker ps --all --quiet backend
   if ($LASTEXITCODE -ne 0 -or -not $container) { throw 'Backend container not found.' }
   docker compose --env-file .env.docker stop backend
   if ($LASTEXITCODE -ne 0) { throw 'Backend did not stop.' }
   try {
       docker cp "${container}:/var/lib/fitcore/data/." $copyDirectory
       if ($LASTEXITCODE -ne 0) { throw 'Database copy failed.' }
       @'
   import sqlite3, sys
   from pathlib import Path
   with sqlite3.connect(Path(sys.argv[1]).as_uri() + '?mode=ro', uri=True) as db:
       row = db.execute('''SELECT o.denumire, p.state, p.stripe_product_id, p.stripe_price_id,
           o.pret_bani, o.durata_zile
           FROM stripe_offer_provisioning p JOIN tipuri_abonament o ON o.id = p.offer_id
           WHERE o.denumire = ?''', (sys.argv[2],)).fetchone()
       assert row and row[1] == 'READY', 'No ready mapping found'
       print(row)
   '@ | python - $copy $offerName
       if ($LASTEXITCODE -ne 0) { throw 'Mapping verification failed.' }
   } finally {
       docker compose --env-file .env.docker up -d --wait
   }
   ~~~

FitCore sends one Product-create request with `default_price_data`, allowing
the Product description and a recurring default Price in the same request.
Stripe offers accept 1-1095 fixed days. Stripe mode disables payment-free
membership mutations. The existing administrator actions synchronize mapped
offers with their sandbox account. [Stripe Product creation](https://docs.stripe.com/api/products/create)

V4 keeps failed or interrupted attempts in `PENDING` without publishing an
offer. Keep the same tab and submit the same offer terms to retry. The browser
reuses the operation UUID, and the backend reuses the Stripe idempotency key.
The offer and its mapping become visible together after the local transaction
commits. A lost response can be replayed and returns the original offer.
After 23 hours an unfinished operation requires manual reconciliation. Stripe
can cache a server error for the same key, so persistent errors also require
checking the sandbox using the `fitcore_operation` UUID before starting a new
attempt. The `Idempotency-Key` request header in DevTools contains that UUID.
Save database copies in a private location and dispose of them when
the verification is complete. [Stripe idempotent requests](https://docs.stripe.com/api/idempotent_requests)

## Provision existing membership offers

Use the Compose profile and volume that already contain your offers. Set
`FITCORE_STRIPE_ENABLED=true` in the existing private `.env.docker`.

~~~powershell
docker compose --env-file .env.docker config --quiet
docker compose --env-file .env.docker up -d --build --wait backend frontend
~~~

Sign in as an administrator at [http://localhost:5173](http://localhost:5173).
In the browser's developer console on that FitCore tab, run the following to
map the three existing demo offers in place.

~~~javascript
await (async () => {
  const offers = await fetch('/api/abonamente/tipuri').then(response => response.json())
  const targets = ['Basic', 'Full', 'VIP Annual'].map(name => {
    const matches = offers.filter(offer => offer.denumire === name && offer.disponibil)
    if (matches.length !== 1) throw new Error('Expected one available offer named ' + name)
    return matches[0]
  })
  const { headerName, token } = await fetch('/api/auth/csrf').then(response => response.json())
  for (const offer of targets) {
    const response = await fetch('/api/abonamente/' + offer.id + '/stripe/provision', {
      method: 'POST',
      headers: { [headerName]: token },
    })
    const result = await response.json()
    if (!response.ok) throw new Error(offer.denumire + ': ' + (result.error ?? response.status))
    if (result.id !== offer.id) throw new Error('Unexpected offer ID for ' + offer.denumire)
    console.log(result.id, result.denumire, result.pretBani, result.durataZile)
  }
})()
~~~

Rerunning the same commands returns existing mappings or retries their original
operations. A pending mapping reserves the existing offer's terms and uses its
original Stripe idempotency key. A pending operation older than 23 hours
returns `OFFER_PROVISIONING_REVIEW` for manual reconciliation in the sandbox.

Sign in as a member without an active or unresolved subscription. Open
**Abonament** and confirm the three plans have paid selection controls and the
local simulation controls are absent. If the demo terms are unchanged, the
periods are 30, 90, and 365 days. In Stripe, verify that rerunning provisioning
keeps the existing Product and Price mappings.

## Verify administrator changes to mapped offers

Use the existing Compose volume and private sandbox configuration with
`FITCORE_STRIPE_ENABLED=true`.

~~~powershell
Set-Location C:\ISS\gym-app
docker compose --env-file .env.docker config --quiet
docker compose --env-file .env.docker up -d --build --wait backend frontend
~~~

1. Sign in as an administrator at [http://localhost:5173](http://localhost:5173).
   Open **Gestionare abonamente** and choose a mapped sandbox offer whose
   Checkout attempts are closed or fulfilled. Note its current Product and
   default Price in Stripe.
2. Edit the name and description. Verify the same Product and default Price
   in Stripe. Edit the price or duration and check that Stripe now shows a
   new recurring default Price with the exact RON amount and day count. Find
   the old Price by its original ID and verify it is archived.
3. Change a structured benefit. Verify the member catalogue shows the updated
   benefit and existing memberships still show their purchased benefits.
4. Archive and reactivate the offer. Confirm the Product changes availability
   in Stripe and the member catalogue follows it. The current Price is reused
   and existing subscriptions retain their original Price.
5. To verify the guard, leave a sandbox Checkout open for that offer and try
   another admin change. Close the Session through FitCore and retry the change.

V7 records Stripe edit operations and previous and resulting Price IDs. A
partially completed change blocks new Checkout for the offer until the same
change succeeds. Retry the original action and values in the same browser
profile so the admin page can reuse the saved operation key. Pending changes
older than 23 hours need reconciliation before proceeding. Check the sandbox
Product, default Price and replacement Price metadata using the operation
ID reported by the backend synchronization diagnostic.

## Verify Stripe Hosted Checkout

Keep the verified sandbox settings in your private `.env.docker`. Use
`FITCORE_STRIPE_ENABLED=true`, `FITCORE_DOCKER_PROFILE=demo`, and
`FITCORE_STRIPE_CHECKOUT_ORIGIN=http://localhost:5173`. Open FitCore using that
exact origin so the login cookie is available when Stripe redirects you back.
The only accepted HTTP origins are loopback addresses. A restricted sandbox key
needs Checkout Sessions read and write access in addition to the earlier permissions.

~~~powershell
docker info --format '{{.OSType}} {{.ServerVersion}}'
docker compose --env-file .env.docker config --quiet
docker compose --env-file .env.docker up -d --build --wait backend frontend
docker compose --env-file .env.docker logs backend | Select-String 'version.*5|Stripe sandbox verified'
docker compose --env-file .env.docker ps
~~~

1. Sign in at [http://localhost:5173](http://localhost:5173) as
   `member.none@example.test` with the demo password. Use a member without an
   active or scheduled period and without a completed Checkout attempt.
2. Open **Abonament**, select **FitCore V2 Test 001**, and check that the card
   shows **19,99 RON** every **30 days**. Click **Plătește acum** once.
3. Confirm the browser goes directly to `https://checkout.stripe.com/` and the
   hosted sandbox page shows the exact **19.99 RON every 30 days** recurring terms
   and card payment. Stop there. Leave the card fields empty and use Stripe's
   return-to-FitCore link to test the cancellation message.
4. On the cancellation return, verify that FitCore shows no new access period.
   Before explicitly closing, paying for the same offer again should reopen
   the existing payable Session. Return again and click **Închide sesiunea
   Checkout** to expire it. Requesting the same offer after confirmed expiry
   should create a different Session. Leave payment unsubmitted and close the
   new Session as well.

The backend sends `ui_mode=hosted_page`, uses the Endive
`allowed_payment_method_types` card filter, and disables adaptive pricing to
keep the Price in RON. It sends the stored recurring Price and uses the
attempt UUID for `client_reference_id`, Stripe idempotency, and subscription
metadata. Stripe Checkout creates its Customer when required by subscription
mode. FitCore resolves ownership through the persisted attempt and member ID.
[Stripe Checkout Session creation](https://docs.stripe.com/api/checkout/sessions/create)

V5 keeps one Checkout slot per member. FitCore resumes the original offer
after a transient creation failure using the same operation key. Known Sessions
are checked with Stripe before reuse. An expired Session releases the slot, and
a completed Session keeps it locked through first payment verification. A creation
whose Stripe ID is still unknown after 23 hours needs manual reconciliation.
These guards cover attempts created by FitCore. They do not reconcile external
subscriptions or release a completed attempt after a later cancellation in Stripe.
The browser return displays feedback and reads FitCore's status only. [Stripe Session expiration](https://docs.stripe.com/api/checkout/sessions/expire)

## Verify initial Stripe fulfillment

Use the existing Compose volume, sandbox account/key and demo credentials.
In private `.env.docker`, set `FITCORE_STRIPE_ENABLED=true` and keep
`FITCORE_STRIPE_CHECKOUT_ORIGIN=http://localhost:5173`. Leave
`FITCORE_STRIPE_WEBHOOK_SECRET` blank until you have the listener's secret.

~~~powershell
docker compose --env-file .env.docker --profile stripe-webhooks config --quiet
docker compose --env-file .env.docker up -d --build --wait backend frontend
docker compose --env-file .env.docker --profile stripe-webhooks up -d stripe-cli
docker compose --env-file .env.docker --profile stripe-webhooks logs --tail 20 stripe-cli
~~~

Read the listener output privately. It contains the active `whsec_…` secret.
Confirm it reports `2026-11-18.endive`, and copy the secret into
`FITCORE_STRIPE_WEBHOOK_SECRET` in `.env.docker`. Use the listener secret rather
than a dashboard endpoint secret. The official `stripe/stripe-cli:v1.56.0`
image uses the same sandbox credential as the backend and forwards
`checkout.session.completed` and `invoice.paid` over the Compose network. It publishes no ports.
A restricted sandbox key needs access to Checkout Sessions, Subscriptions,
Invoices, Invoice Payments, PaymentIntents and Charges, and permission to use
the CLI listener. The backend uses the signed event for identity and retrieves
payment evidence through its pinned Endive SDK, independently of event fields.

~~~powershell
docker compose --env-file .env.docker up -d --wait --force-recreate backend
docker compose --env-file .env.docker exec -T backend sh -c 'test -n "$FITCORE_STRIPE_WEBHOOK_SECRET"'
docker compose --env-file .env.docker --profile stripe-webhooks ps
docker compose --env-file .env.docker logs --since 5m backend |
  Select-String 'version.*9|Stripe sandbox verified'
~~~

1. Sign in at [http://localhost:5173](http://localhost:5173) with a demo member
   who has no active or scheduled period and has not already completed Checkout.
2. Select **FitCore V2 Test 001** in **Abonament** and open Checkout. Confirm
   **19.99 RON every 30 days**, then submit one sandbox card payment using
   [Stripe test card details](https://docs.stripe.com/testing).
3. Expect either immediate confirmed activation or a pending message followed
   by an automatic refresh. Verify the dates and benefits against the initial
   invoice's subscription period. A browser refresh or repeated delivery
   should still show exactly one purchased period.
4. Check the listener privately for HTTP `204` on
   `checkout.session.completed`. A signature or payment verification failure
   returns a non-success status and leaves the attempt available for retry or
   reconciliation. If the UI stops polling, use **Verifică din nou starea plății**.

## Verify a recurring Stripe renewal

1. Keep the listener running and use a disposable sandbox member and subscription created
   by the initial Checkout flow above. Leave **Abonament** open.
2. In the Stripe sandbox, open that subscription and choose **Run simulation**
   if it is eligible. Advance past the renewal boundary and allow the renewal invoice
   to finalize and charge. If the subscription cannot run a simulation, use a
   dedicated one-day offer and wait for its real sandbox renewal.
3. Confirm Stripe shows a paid recurring invoice with a captured card payment,
   the original Price and the expected amount. Check the listener privately
   for HTTP `204` on `invoice.paid`.
4. FitCore should show one additional period in **Istoric abonamente** without
   a page reload, with the original terms and the invoice line's dates. When a
   simulation moves Stripe ahead of FitCore's wall clock, the new period appears
   as **Programat** until its start date. Replaying the same event must leave one
   row for the renewal. Use an actual subscription invoice so the payment can
   be matched to the member's original Checkout.
5. To verify cancellation, schedule it before the following renewal. Confirm
   the already-paid period remains in history, then advance beyond its end and
   verify that Stripe terminates the subscription without adding another period.

The CLI forwards development events while it is running. Use durable webhook
delivery and retries for a deployed environment.

~~~powershell
docker compose --env-file .env.docker --profile stripe-webhooks stop stripe-cli
~~~

## Recover and reconcile Stripe billing

Work in the configured Stripe sandbox. Verify the Stripe account and FitCore
environment agree before retrying anything. Record the UTC time, FitCore error
code, and relevant event, Checkout attempt, session, invoice, or offer operation
IDs. Keep raw payloads, hosted Checkout URLs, and credentials out of support
notes. Inspect the local ledger with read-only queries or use a consistent
[database backup](#sqlite-persistence-and-backups) for investigation.

### Failed or missing webhook delivery

1. In Stripe, inspect delivery to the intended endpoint and record its event ID.
   For an invalid signature or an unavailable endpoint, correct the signing
   configuration or routing first. For an evidence or ownership conflict,
   compare the Checkout attempt or original subscription with the actual
   Stripe session and paid invoice. Check the account, Price, RON amount,
   captured payment, and service period.
2. Resend the original event from Stripe's event delivery screen once the cause
   is resolved. If a renewal is waiting for initial fulfillment, recover
   `checkout.session.completed` first, then resend the original `invoice.paid`.
   A local CLI listener forwards events while connected. Use a configured
   sandbox webhook endpoint for Stripe-managed replay.
3. Verify both the delivery and the local outcome. A `204` alone also covers
   events unrelated to FitCore. For a relevant initial payment, confirm one
   row in `stripe_initial_fulfillments` and one matching purchased period. For
   a renewal, confirm one row in `stripe_renewal_fulfillments` for the invoice
   and compare the period in membership history. Check an open owner tab or
   refresh the page if its event stream was disconnected.

See [Stripe webhook retries and manual resends](https://docs.stripe.com/webhooks#manual-retries).

### Checkout attempt that remains open or unverified

Use the member's **Abonament** page for retries and cancellation. The checkout
status endpoint is member-scoped and reports local fulfillment state.

| State or error | Recovery |
| --- | --- |
| `CREATING` or `CHECKOUT_RETRY_ORIGINAL` | Retry the same offer from the same member account within FitCore's 23-hour retry window. FitCore reuses the saved attempt and its Stripe idempotency key. |
| `OPEN` or `CHECKOUT_ALREADY_OPEN` | Resume the same offer, or choose **Închide sesiunea Checkout** if the member wants to abandon it. FitCore closes the local attempt after Stripe confirms expiry. |
| `PENDING` or `CHECKOUT_PENDING_VERIFICATION` | Check the Stripe session and original signed event. Use the webhook procedure above, then confirm **Abonament** shows the purchased period. |
| `CHECKOUT_REVIEW_REQUIRED` | Escalate for manual reconciliation. Compare account IDs and search Stripe for the session ID or the saved attempt ID in `client_reference_id` and `fitcore_checkout_attempt` metadata. An unresolved attempt stays blocked until it can be safely reconciled. |

### Stripe succeeded before the offer operation finished locally

1. Inspect `stripe_offer_provisioning` for a `PENDING` creation or provisioning
   operation. Inspect `stripe_offer_changes` for an edit, archive, or reactivation
   with a null `resulting_price_id`. Record the original operation ID, account,
   requested terms, and previous Price where applicable.
2. In the same Stripe sandbox, compare the Product, default Price and Price
   activity against the saved operation. FitCore tags newly created Products
   and Prices with `fitcore_operation` metadata. For an edit, a
   replacement Price may exist and the previous Price may already be retired.
3. Within FitCore's 23-hour retry window, retry the same operation with the
   original parameters and `Idempotency-Key`. For catalogue actions performed
   in the app, retry from the original browser tab with identical terms and
   leave browser storage intact so the app can reuse the key. To provision an
   existing offer, repeat the same provision action
   for that offer ID so FitCore can recover its saved operation. Confirm the
   final local mapping, catalogue status, and Stripe Product and Price.
4. On `OFFER_PROVISIONING_REVIEW` or an account or terms mismatch, pause and
   escalate with the captured IDs. The app has no administrative override for
   aged or ambiguous operations. Preserve the existing attempts, Stripe
   mappings, and payment evidence for review.

FitCore's review cutoff is shorter than Stripe's minimum idempotency key
retention. See [Stripe idempotent requests](https://docs.stripe.com/api/idempotent_requests).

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
successful migrations V1 through V7 and demo fixture initialization. Both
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
