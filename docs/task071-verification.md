# Task 07.1 — compatibility and persistent local startup

Implemented and verified on 2 December 2026. **Actual sandbox Checkout payment,
signed payment webhook delivery and paid membership fulfillment remain pending.**
The user's prior manual provisioning/account/Customer results are context, not
claims that this follow-up executed an external payment.

## 1. Root cause

Endive removed payment_method_types from POST /v1/checkout/sessions creation.
The reported req_Or8HEyQwtDOxYM returned invalid_request_error/HTTP 400 before
execution. The official migration confirms that the returned Session still uses
payment_method_types. The original implementation's mocked parameter assertion
missed this versioned input/output distinction.
[Stripe migration](https://docs.stripe.com/changelog/endive/2026-09-30/remove-payment-method-types-checkout-sessions)

## 2. Exact correction and retained payment controls

The encoded creation form now contains allowed_payment_method_types[0]=card and
does not contain payment_method_types creation fields. SDK 34.2.0 and API
2026-11-18.endive remain pinned. Subscription mode, one recurring Price, quantity
one, authenticated Customer, trusted URLs, stable keys, correlation metadata,
no trials/coupons/tax and all canonical payment/fulfillment checks remain.

Session validation retains the response field payment_method_types and now
requires exactly card plus ui_mode=hosted_page. It does not rename response fields.
No new schema migration or change to V1–V4 was needed.

## 3. Other compatibility review

Reviewed mode, customer, client_reference_id, line_items/quantity, promotion flag,
automatic_tax.enabled, billing_address_collection, success/cancel URLs and
Session/Subscription metadata against the pinned creation contract. No other
unsupported creation field was found. Hosted-page default is supported.
allowed_payment_method_types filters dynamically eligible methods; card must
still be enabled/eligible in the intended sandbox. No API/SDK downgrade or
payment-validation relaxation was introduced.
[Pinned creation contract](https://docs.stripe.com/api/checkout/sessions/create)

## 4. File inventory

Modified relative to the completed Task 07 working tree:

- C:\ISS\gym-app\.env.example — generic settings, grammar/precedence and safety comments.
- C:\ISS\gym-app\.gitattributes — retained all original rules and added LF for WSL helpers.
- C:\ISS\gym-app\.gitignore — retained private env/wrapper rules; added Python bytecode.
- C:\ISS\gym-app\README.md — persistent setup, daily/rebuild/test commands.
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\BillingService.java — corrected form, response checks and retained failure state.
- C:\ISS\gym-app\backend\src\main\java\com\fitcore\billing\StripeSdkApi.java — sanitized validation/idempotency classification.
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\billing\CheckoutIntegrationTest.java — actual encoded transport recovery/security checks.
- C:\ISS\gym-app\backend\src\test\java\com\fitcore\billing\StripeSdkConfigurationTest.java — uncertain 400/500 transport behavior.
- C:\ISS\gym-app\docs\stripe-checkout.md — current setup, WSL/private config and narrow recovery.
- C:\ISS\gym-app\docs\task07-verification.md — follow-up status while preserving historical Task 07 evidence.
- C:\ISS\gym-app\vite.config.js — no dotenv/custom env-prefix exposure; proxy unchanged.

Created source/documentation files:

- C:\ISS\gym-app\scripts\environment-variables.txt — shared explicit supported-name allowlist.
- C:\ISS\gym-app\scripts\LocalEnvironment.psm1 — literal parsing, validation, private initialization and child-only process environments.
- C:\ISS\gym-app\scripts\init-local-env.ps1 — atomic create-if-absent, never overwrite.
- C:\ISS\gym-app\scripts\start-backend.ps1 — check/build/start, persistent path, exit/child cleanup.
- C:\ISS\gym-app\scripts\start-frontend.ps1 — isolated localhost:5173 Vite startup.
- C:\ISS\gym-app\scripts\start-stripe.sh — location-independent WSL entrypoint.
- C:\ISS\gym-app\scripts\stripe_listener.py — standard-library config/account/mode checks and listener supervision.
- C:\ISS\gym-app\scripts\tests\startup.tests.ps1 — Windows startup/security tests without Pester.
- C:\ISS\gym-app\scripts\tests\listener_test.py — mocked WSL listener/parser/termination tests.
- C:\ISS\gym-app\scripts\tests\frontend-env.test.mjs — actual Vite artifact leakage test.
- C:\ISS\gym-app\docs\task071-verification.md — this report.

A private C:\ISS\gym-app\.env was created locally with the supplied nonsecret
paths/account settings and blank secrets; it remains ignored. Ignored local
verification helpers/evidence are under C:\ISS\gym-app\.build-env, including
task071-inspect.py, task071-before-database.json, task071-after-database.json,
task071-runtime.ps1 and task071-runtime-digest.py. These are not new application
dependencies. Prior Task 07 changes were preserved. No commit/push/init occurred;
the existing repository remains at a296a7c.

## 5. Existing failed attempt and recovery

Read-only inspection found:

| Fact | Preserved value |
| --- | --- |
| Attempt | e22c0222-0d87-4716-9b89-565944cbd1ef |
| Offer | 5 |
| State/reason | CREATING / null |
| Customer associations | 1, populated |
| Session / Subscription | Neither persisted |
| Mappings / payments / events | 1 / 0 / 0 |
| Created / updated milliseconds | 1796241544404 / 1796241899563 |

Stripe documents that pre-execution parameter validation does not save an
idempotent result. This specific unsupported-parameter correction can therefore
reuse fc-checkout-e22c0222-0d87-4716-9b89-565944cbd1ef after verifying the reported
Workbench outcome. The existing Customer/snapshot/history remain; no row deletion
or new operation key is used.
[Idempotent results](https://docs.stripe.com/api/idempotent_requests)

Known parameter validation surfaces as STRIPE_REQUEST_INVALID, preserving CREATING
and a safe reason without downgrading an already bound concurrent attempt.
A successful binding clears that temporary reason. Idempotency mismatch retains
RECONCILIATION_REQUIRED. Unclassified 400, network and 5xx outcomes remain
uncertain, never a reason to rotate a key. Existing ambiguous retries and 23-hour
reconciliation protection remain intact.

The attempt is not automatically released beyond the window. Its conservative
deadline is 2026-12-03T18:59:04.404Z. Any unresolved/cached outcome, expired window
or reconciliation hold requires operator/Stripe review without timestamp edits,
deletion or another initial purchase. The detailed guide supplies that boundary
and the exact owner refresh route. No actual Session recovery request was sent
to Stripe by this follow-up.

## 6. Environment implementation

There is no new dependency/library or automatic Spring dotenv import. Local
launchers alone parse UTF-8/BOM, Windows CRLF/Linux LF, literal paths/spaces,
first-equals splitting and optional quotes/comments. They never source/eval
contents, expand variables or execute shell substitutions. Unsupported/duplicate
names, malformed quotes/assignments, control characters and oversized/nonregular
files fail with sanitized line-number guidance. Explicit missing files fail
rather than silently selecting another database.

The listener retains only its required values. Windows launchers pass essential
OS variables and explicitly supported application settings to child processes.
Builds receive JDK configuration without billing credentials. Parent/user
environment is never changed. Initialization uses exclusive create-new semantics;
existing files and ACLs are never overwritten.

## 7. Precedence and deployment

Present process values override .env; application defaults apply afterward.
Use -NoEnvFile / --no-env-file for explicit environment-only startup.
-EnvFile / --env-file select an alternate file; default .env resolves from the
repository independently of cwd. Private variants are ignored but not implicitly
loaded. Unknown file names/settings are rejected rather than exported.

Direct Java/Gradle and CI/deployment still use their process environment and do
not depend on local files. Local wrappers use the shared supported-name allowlist.
Unsafe DEBUG/TRACE and SQL logging are intentionally rejected by local launchers.
The original backend remains the authority for database metadata/schema validation.

## 8. Startup functionality

Backend checks JDK/javac 21, safe profile/file suffix, port, booleans, sandbox
credentials and trusted URLs. It reuses the configured database/JAR, builds when
missing and supports explicit -Rebuild and no-start -Check. It forwards child
stdout/stderr even through hidden/nested hosts and returns exit codes, cleaning
up only its child tree on interruption.

Frontend reads no private file, creates an OS-only child environment, binds
localhost:5173 with strict port handling and retains proxy 127.0.0.1:8081.
Vite disables dotenv and custom env-prefix exposure, including normal builds.

The WSL listener maps the intended key to STRIPE_API_KEY (no secret argument),
verifies canonical account before any balance/listener request, requires explicit
boolean test mode and forwards the seven required events to the configured port.
It uses --latest with an explicit mandatory readiness check against the required
version. It does not log in, rewrite saved profiles, change API defaults or persist
keys in shell files. SIGINT/SIGTERM cleanly stop its own listener. Python is the
existing Ubuntu 3.10.12 standard library; the observed native CLI is 1.55.17.

## 9. Security results

- .env and private variants are ignored; .env.example remains tracked.
- Newly initialized private files restrict the Windows ACL to current user/SYSTEM.
- Only blank placeholders/generic paths appear in the tracked example.
- Synthetic credential tests prove frontend children and actual generated Vite
  bundles exclude private dotenv, backend variables and inherited VITE_ values.
- Parser execution-injection tests create no marker files.
- Wrong account, live key, live balance and string "false" mode proofs are rejected.
- Verification errors suppress provider output, keys and passwords.
- Normal CLI readiness/signing secret is intentionally private visible output,
  as requested; backend scripts never print keys or password values.
- Authentication, authorization, ordinary CSRF, HMAC, timestamp and exact webhook
  API-version checks remain unchanged. No Windows security controls were disabled.

## 10. Actual regression and startup results

| Check | Passed | Failures/errors/skips |
| --- | ---: | --- |
| Backend JUnit | 238 | 0 / 0 / 0 |
| Frontend Vitest | 126 | 0 / 0 / 0 |
| Windows startup/security cases | 29 | 0 / 0 / 0 |
| WSL parser/listener cases | 26 | 0 / 0 / 0 |
| Actual frontend artifact isolation case | 1 | 0 / 0 / 0 |

All previous 233 backend and 126 frontend tests remain. Five new backend cases
exercise actual SDK request encoding, legacy deterministic rejection/corrected
same-key retry, cache mismatch hold, response-field distinction and uncertain
400/500 errors. Tests use synthetic responses and temporary SQLite databases;
WSL tests substitute a fake executable. No external Stripe mutation occurred.

Executed successfully from C:\ISS\gym-app:

~~~powershell
.\backend\gradlew.bat -p backend test --no-daemon --console=plain
.\backend\gradlew.bat -p backend clean build --no-daemon --console=plain
npm.cmd run test:ci
npm.cmd run lint -- --max-warnings 0 --report-unused-disable-directives
npm.cmd run build
.\scripts\tests\startup.tests.ps1 -Jdk21 'C:\Users\dorho\.jdks\ms-21.0.9'
node --test scripts/tests/frontend-env.test.mjs
~~~

~~~bash
python3 -m unittest discover -s scripts/tests -p listener_test.py -v
~~~

The initial clean build was blocked by the old backend's open JAR. The user
stopped that backend; the subsequent clean build passed and the JAR is updated.
The supported Gradle 8.14 build still emits its existing Gradle 9 deprecation
notice. Strict frontend lint has zero warnings. Vite build passed, 110 modules,
JS 358.25 kB (gzip 109.62 kB), CSS 10.99 kB. No dependency upgrade was performed.

The actual Windows launcher was also run from another working directory with
-Rebuild and an isolated Stripe-disabled dev database, then restarted normally
against that same file. Both startups passed readiness; all table digests matched
after restart, migrations remained V1–V4, quick_check=ok and no FK violations.
Evidence: C:\ISS\gym-app\.build-env\task071-runtime-e7b4f09261b34817a3766472a779bae4.
All owned verification process trees were stopped. User listener/frontend
processes were left alone.

## 11. Database preservation

The original sandbox database was queried read-only with query_only enabled,
never started as an application/test/migration target. Every logical table's
ordered row fingerprint matched before/after, including mapping, Customer,
attempt, account and membership data; FK violations were zero. It initially had
an active WAL/open process, so no misleading before/after main-file byte-hash
comparison is claimed. The user's graceful backend stop may checkpoint physical
pages, without changing these logical contents.

Neither C:\ISS\gym-app\fitcore.db nor C:\ISS\gym-app\backend\fitcore.db was opened,
hashed or used by this follow-up, honoring the explicit no-access instruction.
Their prior Task 07 hash evidence remains in that historical report; it is not
misrepresented as a new Task 07.1 hash measurement. Startup guards rejected both
historical filename paths before filesystem/database access. V1–V4 source files
were not edited. V4 SHA-256 remains
CAF3BE7EF72131CC618037B31881CB2659A4BF428B43BC2A83A8F982AFEEF6F8.

## 12. Exact private setup

The supplied local template already exists and must not be overwritten. Open it:

~~~powershell
cd C:\ISS\gym-app
notepad.exe .env
~~~

Privately populate FITCORE_STRIPE_SECRET_KEY for the intended sandbox. Start the
new WSL listener, confirm readiness API exactly 2026-11-18.endive and copy its
current whsec_ to FITCORE_STRIPE_WEBHOOK_SECRET. Keep the existing absolute demo
database path and account ID. Leave the already-seeded demo password empty.
Do not put the key in command history, a VITE_ variable or the saved CLI profile.
If keys change, update .env and restart the affected processes; a signing-secret
change requires backend restart. Existing inherited FITCORE_ values take priority,
so remove stale terminal overrides rather than editing the file repeatedly.

## 13. Exact daily/rebuild commands

Before switching, stop old manually launched listener/frontend in their own
terminals; do not start duplicates. The backend is already stopped for this build.

~~~bash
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

After future backend source edits, Ctrl+C the backend, then use
.\scripts\start-backend.ps1 -Rebuild. Existing WSL mirrored networking is assumed
from the supplied context; no WSL settings were modified.

## 14. Exact safe attempt resume

Review the specific pre-execution Workbench failure and ensure no successful or
unresolved creation exists for the same key. After rebuilding/configuring and
starting the backend, log in as the owner and open:

http://localhost:5173/member/checkout?attempt=e22c0222-0d87-4716-9b89-565944cbd1ef

Choose Verifică plata, then continue its existing Stripe Checkout when OPEN.
This keeps the same Customer, attempt, snapshot and key. Do not select another
offer, delete rows or invent a new operation. The conservative deadline is
2026-12-03T18:59:04.404Z; stop for operator/Stripe reconciliation if the window
has elapsed, a hold exists or execution remains uncertain. See the full
[narrow recovery procedure](stripe-checkout.md#existing-failed-checkout-attempt-narrow-recovery).

## 15. Remaining manual sandbox milestone

User-supplied keys/signing-secret setup, current readiness-version validation and
owner interaction are required. Resume the intended Session, pay using the
official sandbox test card, receive a correctly signed event, confirm exactly one
paid membership/payment with canonical period/snapshot, then verify refresh,
restart, decline/cancel and replay behavior. No Products/Prices/Customers need
reprovisioning. Do not mark the external milestone passed until those operations
actually succeed.

## 16. Limitations and completion boundary

No automatic post-window hold release/reassociation tool is provided. --latest
readiness requires the documented manual version check. Frontend proxy remains
8081 even when a custom backend/listener port is configured; review it explicitly
before changing ports. Private .env is plaintext local storage.

All independent implementation/build/startup checks are complete. No real money
or additional external Stripe mutations were processed. No Task 08, recurring
renewal/cancellation/change or Portal work, frontend redesign, database reset,
saved login change, account-default API change, commit or push was performed.
