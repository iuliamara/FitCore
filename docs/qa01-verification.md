# QA.01 — Release-candidate verification

Date: 2026-12-10 (Europe/Chisinau). Branch: `feature/ui-modernization`.
The current working tree, including the uncommitted ARCH.04 and ADMIN.01 changes,
was tested. QA changed no application code or dependencies. No commit, push,
vulnerability scan or persistent-stack restart was performed.

## Final results

| Check | Exact result |
| --- | --- |
| Complete backend regression suite | **272 passed**, 18 suites; 0 failures, 0 errors, 0 skipped |
| Complete frontend regression suite, one worker | **160 passed**, 10 files; 0 failures, 0 errors, 0 skipped |
| Compose Stripe credential-isolation test | **1 passed**, 0 failed |
| Browser runtime checks | **23 passed**, 0 final failures; six independent accounts across two retained stages |
| Strict ESLint | Passed with `--max-warnings=0`; 0 warnings |
| Frontend production build | Passed; 2,745 modules; main JS 496.37 kB / gzip 159.68 kB |
| Backend executable JAR | Rebuilt successfully with all tasks rerun |
| Git whitespace check | Passed |

Executed commands:

```powershell
$env:GRADLE_USER_HOME = 'C:\ISS\gym-app\.gradle-user-home'
.\backend\gradlew.bat -p backend test bootJar --rerun-tasks --offline --no-daemon --console=plain
npm run test:ci -- --maxWorkers=1
npm run lint -- --max-warnings=0
npm run build
node --test tests/stripe-compose.test.mjs
```

The backend total includes **77 Stripe regression tests**, signed webhook/payment
verification, initial fulfillment, renewals, retries/idempotency and rollback.
ARCH.04/ADMIN.01 coverage includes real HTTP/SSE with independent cookie stores,
post-commit publication, transaction rollback, recipient isolation, competing
coaching decisions, capacity integrity, same-day plan selection and administrator
payment-history/month-boundary calculations.

## Docker and migrations

Docker Engine 29.5.2 and Compose 5.1.4 were used. Images were built from the existing
pinned Dockerfiles; cached layers were reused. No dependency or image pins were
changed, and a clean-cache build was not attempted.

Three isolated Compose projects used new volumes and separate names:
`fitcore-qa01-c5fac1b5`, its `-dev` probe and its `-stripe` probe. The demo stack used
loopback ports 18293/15293 and a disposable password. The other probes published
no ports. None mounted the existing `fitcore-v2_sqlite-v2` volume.

- Fresh demo startup and a second fresh-volume startup both reached healthy backend/frontend states.
- Fresh default `dev` startup reached healthy state with zero accounts.
- Fresh sandbox-enabled `dev` startup reached healthy state and verified the real
  configured Stripe account/balance read-only using SDK API `2026-11-18.endive`.
- All fresh databases applied exactly **10 successful migrations**, versions 1–10.
  There were 0 failed migrations, `quick_check=ok`, and 0 foreign-key violations.
- Runtime users were `10001:10001` for the backend and `node` for the frontend.
- Recreating the demo containers while retaining their disposable volume preserved
  every table's logical digest, all account credentials and dashboard totals.
  Migration history remained at 10 and seed history at exactly 1: no reseed occurred.
- All three disposable projects, containers, networks and volumes were removed.
  Build-cache images and ignored verification artifacts were retained.

## Browser workflow coverage

The 23 retained checks covered anonymous/invalid-login denial, six separate login
cookie stores, role/ownership/CSRF denial, all-role administrator listing,
case-insensitive search combined with role filtering, reservation creation and
last-seat synchronization, cancellation, capacity/class modification, class
ownership and FK denial, unreserved deletion, coaching creation/rejection,
acceptance and competing-request removal, accepted-collaboration rejection,
administrator count refresh, same-day plan assignment, native SSE reconnection,
recipient isolation, one active stream per page, all six dashboard totals,
sandbox/simulated-payment exclusion and logout cleanup. There were **0 browser
JavaScript errors**.

Most checks ran through the disposable Docker frontend. The reconnect check used
the actual production bundle served by an isolated test proxy whose API requests
still traversed the Docker frontend/backend. Existing SSE HTTP streams were ended
and temporarily rejected while another authenticated account created a plan.
Native EventSource reopened without a page reload, and the member and author
refetched the missed assignment. Backend sessions were retained.

## Failed or inconclusive intermediate checks

There were **0 final application failures**. Three preliminary browser-harness
attempts did not complete and were replaced by valid checks:

1. Calendar selection advanced before the asynchronous timetable load finished;
   the harness was corrected to await the dataset.
2. Browser offline emulation did not disconnect an existing SSE stream, so it
   could not establish the intended reconnect condition.
3. Restarting Vite triggered its own page reload and reset connection counters,
   making that attempt unsuitable as native SSE reconnect evidence.

The final controlled HTTP interruption avoided both the offline-emulation and HMR
limitations. No application change was needed to make these checks pass.

## Persistent data preservation

Five local database/main-WAL files retained their original SHA-256 fingerprints.
The original backend, frontend and Stripe-listener container IDs, start times and
restart counts were unchanged. QA did not write or mount the persistent volume.

The initial raw-hash comparison of the actively running Docker SQLite volume was
**inconclusive**: its nonempty WAL became empty and the main-file hash changed,
consistent with a checkpoint. Physical byte identity over the entire run therefore
cannot be claimed for that live volume. Read-only copies taken after this change
and after final cleanup had identical logical contents across every table
(`74f0b969f9685a81d0a68d8b06b435ec9ee5be95da7be996d9fc901079ee1321`),
`quick_check=ok`, 10 successful migrations and 0 foreign-key violations. The
separate disposable recreation check also retained an identical complete logical
digest (`f5f995ca14f0de629ce58ae1a0ea3e782cc6afc8202ebdac7e16019a194c0e7d`).

## Publication assessment and coverage boundary

No application regression, startup, migration, authorization, ARCH.04 or ADMIN.01
publication blocker was found in the executed checks.

A **new external hosted Stripe Checkout payment and webhook round trip was not
executed**. Payment/renewal behavior was covered by the 77 automated Stripe tests,
while real provider connectivity/mode/account identity were checked read-only.
If a freshly executed provider payment is a publication requirement, that remains
an open acceptance check; this report does not claim that external round trip.
The application retains its existing sandbox-only billing scope.

Evidence is retained under `.build-env/fitcore-qa01-c5fac1b5/`: structured regression,
browser, migration, recreation, preservation and summary JSON, sanitized startup
logs and a dashboard screenshot. Backend JUnit XML remains in
`backend/build/test-results/test/`; frontend JUnit XML is
`frontend/test-results/frontend.xml`. Private disposable runtime configuration is
also ignored under the evidence directory and must not be published.
