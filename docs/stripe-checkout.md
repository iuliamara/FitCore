# Initial Stripe Checkout — Task 07

This implements an optional **sandbox-only initial subscription card purchase**.
It does not implement renewal fulfillment, cancellation, plan changes or Portal.
Actual Stripe sandbox verification is pending; see [the verification report](task07-verification.md).

## Compatibility and boundary

The official Java SDK is pinned to **34.2.0**, with API **2026-11-18.endive**.
Java 21, Spring Boot 3.2.5 and Gradle 8.14 remain unchanged. The SDK supplies
authenticated transport, bounded retries, idempotency headers and webhook HMAC
verification. A narrow StripeApi HTTP boundary uses the SDK's raw requests and
Jackson to check the pinned JSON schema explicitly. It is not a generic provider
framework. SDK transport encoding/version headers are exercised in a unit test.
See [stripe-java](https://github.com/stripe/stripe-java) and the
[pinned API constant](https://raw.githubusercontent.com/stripe/stripe-java/v34.2.0/src/main/java/com/stripe/ApiVersion.java).

Only v1 **snapshot events** at that exact API version are accepted. Thin events,
Connect events and live-mode events are rejected. The signing secret must belong
to the configured sandbox's own endpoint/CLI listener. Requests are authenticated
with that sandbox's key, startup verifies /v1/account against the configured
account ID and /v1/balance.livemode=false, and retrieved billing objects must
explicitly be test mode. Account ID plus ':test' scopes local billing references.
Changing accounts does not permit reuse of another scope's mappings or Customers.

Hosted Checkout collects cards on Stripe. No Stripe.js, publishable key, custom
card form, PAN/CVC or payment-method secret is stored by FitCore. Customer metadata
contains only operation UUID and scope, not profile measurements or email.

## Configuration

Spring does not automatically import .env. The optional local backend/listener
launchers now load it explicitly; CI/direct Java startup remain environment-only.

| Environment variable | Default / requirement when enabled |
| --- | --- |
| FITCORE_STRIPE_ENABLED | false |
| FITCORE_STRIPE_SECRET_KEY | Private sk_test_ or rk_test_ credential for this sandbox |
| FITCORE_STRIPE_WEBHOOK_SECRET | Private whsec_ signing secret from this listener/endpoint |
| FITCORE_STRIPE_ACCOUNT_ID | Expected acct_ ID, checked against canonical account |
| FITCORE_STRIPE_SUCCESS_URL | http://localhost:5173/member/checkout |
| FITCORE_STRIPE_CANCEL_URL | http://localhost:5173/member/checkout |

Return URLs must have the same trusted origin and exact /member/checkout path,
without query, fragment or user information. HTTPS is required except localhost/
127.0.0.1 HTTP for development. The server appends attempt UUID and result. Member
requests cannot select URLs, Customer, Price, amount, currency or billing period.

Enabled startup fails with a safe message if configuration, account or mode
verification fails. Disabled startup does not contact Stripe. Test/restricted keys
need account/balance read, Product/Price read, Customer and Checkout create/read,
Subscription/Invoice/InvoicePayment/PaymentIntent/Charge read permissions; otherwise
use a sandbox secret key. Keep SDK/HTTP debug logging off. Do not copy secrets into
source, command arguments, screenshots, issue reports or browser storage. Clear the
private process environment when finished. Existing ignore protections remain.

Stripe enabled unconditionally disables all /api/abonamente/local/* operations and
the /activeaza compatibility alias, including end/replace/renew, even when demo
simulation is requested. Stripe disabled preserves the prior explicit demo policy.

## Offer mappings

FitCore remains authoritative for benefits and exact integer RON bani. ADMIN
configures an explicit active test Product and per-unit, licensed, recurring Price.
Canonical currency, integer amount, Product, quantity-one terms and interval must
match. No Products or Prices are created on startup.

An offer lasting N fixed days supports either interval=day/count=N (1..365), or
interval=week/count=N/7 when N is an exact multiple of seven and the count is
1..365. Month/year mappings are deliberately unavailable through the API. A
30-day offer therefore uses every 30 days, not one calendar month; a 365-day offer
does not silently become one calendar year. Unsupported offers stay unavailable.

The mapping stores a hash of the full captured offer terms, including benefit
codes. Editing terms invalidates readiness until ADMIN verifies a matching Price
again. Amount/interval changes require a corresponding immutable Price. Pending
attempts and existing memberships retain their old Price and snapshotted terms.
The catalog's ready flag reflects the last verification and current local hash;
Checkout re-fetches canonical Price/Product before creating an initial attempt.
Provider-side archival after verification can therefore still reject a purchase.

Use the administrator Abonamente page's Stripe sandbox mapping form. Enter the
local offer ID, prod_ and price_ IDs, day/week interval and count. Successful
verification shows readiness; invalid or edited mappings remain unavailable.
Members and trainers cannot write mappings. See
[Stripe Price management](https://docs.stripe.com/products-prices/manage-prices).

## Purchase and transaction sequence

```mermaid
sequenceDiagram
    actor M as Member browser
    participant F as FitCore
    participant D as SQLite
    participant S as Stripe sandbox
    M->>F: POST checkout (offerId, session cookie, CSRF)
    F->>S: Canonical Price/Product validation (outside write transaction)
    F->>D: Commit UUID attempt + terms + Customer operation
    F->>S: Create/reuse Customer with persisted idempotency key
    F->>D: Commit Customer association
    F->>S: Create/reuse subscription Checkout with persisted attempt key
    F->>D: Commit Session binding
    F-->>M: Owned status and validated hosted URL
    M->>S: Complete hosted test-card payment
    S->>F: Signed raw snapshot webhook
    F->>D: Durable unique event receipt
    F->>S: Fetch canonical Session, subscription, invoice, line and card payment proof
    F->>D: Atomic membership + entitlements + payment + completed attempt
    F->>D: Mark receipt processed after fulfillment commits
    F-->>S: Acknowledge, or 503 for retryable failure
    S-->>M: Trusted return URL (no grant)
    M->>F: Owned GET status / explicit POST refresh
    F-->>M: Confirmed state and freshly read membership
```

Customer association is unique per member/scope, created from the authenticated
principal and reused across attempts and restarts. UUID operation IDs commit
before external calls. Stable keys are fc-customer-<operation UUID> and
fc-checkout-<attempt UUID>. No SQLite write transaction spans an external call.

One partial unique pending-attempt index plus membership/subscription checks
prevents conflicting initial purchases. Double clicks, tabs and concurrent
requests reuse the same pending offer's attempt or return a safe conflict. An
expired Session allows a new attempt with the same Customer. Ambiguous creation
retries reuse exactly the saved parameters/key. Creation retries stop at 23 hours,
before Stripe's minimum idempotency retention window; they never guess a fresh key.

| Attempt state | Meaning |
| --- | --- |
| CREATING | Durable intent; Customer/Session may need a stable-key retry |
| OPEN | Hosted Session exists; no membership granted |
| CONFIRMING | Canonical payment or activation is pending |
| PAYMENT_FAILED | Initial payment failed; keep/recheck the same attempt |
| EXPIRED | Canonical Session expired without a subscription |
| COMPLETED | Verified initial payment and membership committed |
| RECONCILIATION_REQUIRED | Validation/invariant conflict or unsafe creation retry window; block another purchase |

## Initial payment proof and fulfillment

checkout.session.completed alone does not grant access. The backend retrieves
canonical objects under the pinned version and verifies the intended Session,
stored Customer, metadata/scope, active non-trial Subscription, one expected
recurring Price and quantity one. The invoice must be subscription_create for that
Subscription, paid, positive, exact RON amount, automatic collection, with no
credits, discount, tax, balance adjustment or out-of-band settlement. The single
nonprorated line must belong to that subscription item and expected Price.

The default paid InvoicePayment must cover the exact amount and reference a
succeeded PaymentIntent with the same Customer/currency/amount. Its latest Charge
must be a captured, paid, undisputed, nonrefunded card payment for that intent and
Customer. These checks use the pinned
[invoice](https://docs.stripe.com/api/invoices/object),
[invoice line](https://docs.stripe.com/api/invoice-line-item/object) and
[InvoicePayment](https://docs.stripe.com/api/invoice-payment/object) contracts.

Access uses the verified invoice line's UTC start/end boundaries, never local
day addition. A private internal fulfillment operation reuses AbonamentClient
capture, existing eligibility/history and overlap/immutability constraints. In one
transaction it saves the VERIFIED_BILLING period and entitlement snapshot, exact
SANDBOX_PAID payment facts, and completed attempt. No free grant HTTP API exists.
Payment facts remain separate from benefits. Historical memberships acquire no
invented payment record. Paid local conflicts record payment plus reconciliation
without overlapping access; failed transactions roll back all fulfillment writes.

## Webhooks, ordering and recovery

Only POST /api/billing/webhooks/stripe is anonymous and exempt from CSRF. SDK HMAC
verification uses the original body and default 300-second timestamp tolerance.
Missing/modified/stale signatures, malformed payloads, wrong API version, live mode
and Connect context return 400 before persistence. Ordinary API CSRF is unchanged.
The receiving secret must be supplied for the same sandbox/account; an HMAC secret
has no account identifier of its own. See [Stripe webhooks](https://docs.stripe.com/webhooks).

Receipts store event ID, scope, type, object ID, state/reason, attempt count and
timestamps, not raw payloads. Event IDs, invoice/payment/subscription references
and attempt-to-membership associations are unique. Successful receipt completion
occurs after the grant transaction commits. Duplicate/distinct events for one
invoice cannot create another period; stale failed/expired events do not undo it.

Transient API/SQLite failures retain RETRY/RECEIVED and return 503. Stripe can
redeliver; the owning member can explicitly refresh canonical status, and ADMIN
can retry a retained event. An invoice arriving before Session persistence can
recover its unique Session from Stripe. Missing prerequisites remain recoverable
via retained state and explicit retry, rather than a silent successful discard.
No background scheduler or unbounded polling is implemented.

Subsequent invoices and subscription lifecycle events are DEFERRED with object
references for Task 08; they never extend access. Replaying a deferred event in
Task 07 keeps it deferred. Renewals, cancellation and status synchronization must
be implemented before production. An old active/unknown subscription association
continues blocking a new initial purchase even after earned access expires.

Recovery procedure:

1. Keep the same attempt. Read its owned status; use Verifică plata to retry
   canonical confirmation, or resume its existing Checkout URL.
2. For a transient event, ADMIN retries the retained event ID through the API
   below; a lost acknowledgement is safe after restart. Check the same sandbox's
   Dashboard event/object for the canonical outcome.
3. If creation is ambiguous and still within 23 hours, refresh retries the saved
   operation key. Do not delete the attempt or change its parameters.
4. If the window elapsed, a paid conflict exists, or references/terms do not match,
   retain RECONCILIATION_REQUIRED and stop new purchases. Resolve the specific
   sandbox resources against recorded UUID metadata with operator review. No
   general reassociation/refund/release tool is implemented in Task 07; do not
   improvise SQL deletions, free activation or another Checkout to clear the hold.

## API contracts

All ordinary APIs use the existing cookie session, closed request contracts,
strict scalars, unknown/protected-field rejection and CSRF on unsafe methods.

| Method and path (under /api/billing) | Actor | Request / result |
| --- | --- | --- |
| GET /catalog | Authenticated | Enabled/sandbox flags, offer readiness/interval; CLIENT own pending; ADMIN mapping IDs/verification time |
| POST /checkout | CLIENT | {offerId: positive integer}; owned status + private hosted URL |
| POST /offers/{id}/mapping | ADMIN | {productId,priceId,interval,intervalCount}; {verified:true} |
| GET /attempts/{uuid} | CLIENT owner | attemptId,state,membershipId,reason,sandbox,checkoutUrl when resumable |
| POST /attempts/{uuid}/refresh | CLIENT owner | No fields; canonical status/recovery |
| POST /events/{eventId}/retry | ADMIN | No fields; {retried:true} |
| POST /webhooks/stripe | Stripe signature | Raw event; {received:true} after safe handling |

Private missing and not-owned attempts both return 403. Typical responses: 400
invalid closed input/signature/context, 401 unauthenticated, 403 role/ownership/
CSRF, 409 mapping/membership/subscription/SQLite conflict, 503 Stripe unavailable or
retryable webhook processing. Safe reason codes omit provider messages and secrets.

## Exact local sandbox setup (manual milestone)

Task 07.1 replaces repeated environment prompts with private local launchers.
PowerShell 7 runs Windows processes; Ubuntu WSL runs the native Linux Stripe CLI.
Python 3 in Ubuntu is the only listener helper dependency (standard library).
The working WSL CLI was observed as 1.55.17; its saved login is left unchanged.

### Initial private .env setup

For another checkout, run this once from Windows (an existing file is never overwritten):

~~~powershell
cd C:\ISS\gym-app
.\scripts\init-local-env.ps1
notepad.exe .env
~~~

A private .env template was already created locally for the supplied isolated
sandbox: JDK/profile/database/account/return URLs are filled, **both Stripe secret
values are empty**. Populate only FITCORE_STRIPE_SECRET_KEY and the current
FITCORE_STRIPE_WEBHOOK_SECRET privately. The existing seeded demo needs an empty
FITCORE_DEMO_PASSWORD; a fresh demo requires a new synthetic seed password.
Do not replace the persistent database path on each launch.

The tracked .env.example is generic and disabled by default; it contains no
machine-specific paths, sandbox account IDs or credentials. The root private
file and all private variants are ignored. Newly initialized Windows files get a
current-user/SYSTEM ACL; existing files and permissions are untouched. This is
plaintext credential storage: keep its filesystem access private and do not
share the file, terminal readiness output, screenshots or backups containing it.

### Syntax and precedence

Both local loaders accept UTF-8 (optional BOM), LF/CRLF, blank lines, full-line
comments and NAME=value. They split only the first equals sign. Windows
backslashes, spaces and further equals signs are literal. Single/double quotes
preserve the enclosed value; there is no escape processing or interpolation.
Unquoted inline comments begin at whitespace followed by #; quote such values
when # is part of a password. These are configuration data, never shell commands.

No source, eval, export syntax, variable expansion, multiline values or shell
substitutions are supported. Unknown/duplicate names, bad quotes, control
characters and malformed assignments fail with line-number errors that omit
values. Only scripts/environment-variables.txt names are accepted.

Precedence is: **present process environment > selected .env > application
defaults**. A present empty process variable overrides the file where supported
by the OS; remove stale variables to use the file. The backend launcher passes
only supported configuration and essential OS variables to the child, never
changes the caller's environment, and excludes billing credentials from Gradle.
Backend defaults still use dev/development and demo profile-specific user-home
databases. Test profile requires an explicit path.

Use -NoEnvFile (Windows) or --no-env-file (listener) to bypass file loading.
-EnvFile / --env-file can explicitly select a different local file. Direct
java/Gradle startup and production/CI do not load local .env at all. The frontend
never reads it; its child has an OS-variable allowlist and Vite disables dotenv
and custom client env prefixes for builds too. No backend setting becomes VITE_.

Local launchers reject HTTP/root DEBUG/TRACE and SQL logging; normal safe INFO,
WARN, ERROR or OFF logging is supported. All existing application configuration
names remain allowlisted; backend startup retains authoritative value/schema
validation beyond launcher preflight. There is no new Spring property loader.

### Daily startup

When switching from the old manually launched processes, stop the old listener
and frontend in their own terminals with Ctrl+C before replacing them with these
scripts. Do not start duplicate listeners or a second frontend. The existing
backend was stopped for the rebuild; restart it only after filling private keys.

Terminal 1 — Ubuntu WSL, with the supplied mirrored networking configuration:

~~~bash
cd /mnt/c/ISS/gym-app
bash scripts/start-stripe.sh
~~~

The script reads only listener settings, maps FITCORE_STRIPE_SECRET_KEY into
STRIPE_API_KEY, verifies GET /v1/account and /v1/balance under the pinned version,
rejects account mismatches and anything except boolean livemode=false, and starts:

~~~text
stripe listen --latest --events checkout.session.completed,checkout.session.expired,invoice.paid,invoice.payment_failed,customer.subscription.created,customer.subscription.updated,customer.subscription.deleted --forward-to http://127.0.0.1:<configured-port>/api/billing/webhooks/stripe
~~~

No key is passed in command arguments, written to shell startup files, or saved
to the CLI profile. An inherited STRIPE_API_KEY is replaced by the explicitly
configured FitCore key; FITCORE_ process overrides still take precedence over
.env. There are no login/config/account-update/provisioning commands.

**Mandatory before testing:** --latest must report exactly
**2026-11-18.endive** in listener readiness. The preflight GETs pin their version,
but that does not pin --latest. CLI versions/output may change, so the script
does not claim reliable automatic readiness-version parsing. Stop immediately
if the readiness version differs; do not change the account default or weaken
FitCore's exact webhook API-version check. The original HMAC/timestamp checks remain.

CLI readiness, including its whsec_, is private output explicitly permitted for
local setup. Copy the current signing secret into .env before backend startup.
The first listener can start with an empty signing-secret setting; any nonempty
value must have valid whsec_ syntax. The backend always requires and validates it.

Terminal 2 — Windows PowerShell:

~~~powershell
cd C:\ISS\gym-app
.\scripts\start-backend.ps1
~~~

Terminal 3 — Windows PowerShell:

~~~powershell
cd C:\ISS\gym-app
.\scripts\start-frontend.ps1
~~~

The launchers locate the root independently of the current directory. Backend
checks JDK and javac 21, safe profile/path/port, sandbox credentials and trusted
URLs, then runs the persistent JAR/database. Canonical Stripe account/mode
verification still occurs inside the app. No current-user environment is
permanently changed. Frontend uses existing Vite on localhost:5173, strict port,
with the unchanged /api proxy to 127.0.0.1:8081. Changing the backend port also
requires explicitly reviewing that existing proxy; the listener follows the port.

Mirrored WSL networking allows the listener's 127.0.0.1 target to reach Windows
Spring Boot. Do not silently substitute an unrelated address, modify WSL config
or weaken Windows protections. If forwarding fails, verify the existing mirrored
mode and that the backend is listening; no networking settings are changed here.

### Rebuild, rotation and offline development

Normal startup reuses the JAR, building it only if absent. After source changes,
stop the backend with Ctrl+C before replacing its open JAR, then:

~~~powershell
.\scripts\start-backend.ps1 -Rebuild
# Or package separately:
.\backend\gradlew.bat -p backend bootJar --no-daemon --console=plain
.\scripts\start-backend.ps1
# Preflight only (does not start a server or contact Stripe):
.\scripts\start-backend.ps1 -Check
.\scripts\start-frontend.ps1 -Check
~~~

Ctrl+C stops the foreground launcher and its owned child processes; child failures
propagate exit codes. A second frontend fails on an occupied 5173 instead of moving
to another port. Do not kill unrelated processes or delete a locked JAR/database.

Rotate only the intended sandbox test key privately in .env, restart the listener,
verify account/mode/API readiness, copy its current whsec_ and restart the backend.
A stale process FITCORE_ variable can override the file; unset it in that terminal.
No CLI saved-profile changes or API-default changes are needed. Reusing the same
sandbox/account retains Customers, mappings and attempts. An unrelated account
must not reuse those identifiers.

For offline work set FITCORE_STRIPE_ENABLED=false, use a separate explicit
dev/demo database and omit the listener. Optional local simulation still requires
its existing flag; Stripe-enabled mode continues to force it off. Never use either
historical fitcore.db file or reset the existing sandbox database for testing.

### Existing failed Checkout attempt: narrow recovery

Endive removed payment_method_types from **creation**. The corrected encoded
request uses allowed_payment_method_types[0]=card; the response still reports
payment_method_types and ui_mode=hosted_page. The backend checks that response
contains exactly card and keeps all canonical payment proof unchanged.
[Official migration](https://docs.stripe.com/changelog/endive/2026-09-30/remove-payment-method-types-checkout-sessions)

Read-only inspection found one existing CREATING attempt for offer 5:
e22c0222-0d87-4716-9b89-565944cbd1ef, one persisted Customer, no Session or Subscription,
no payment/event records, and one mapping. The initial operation key is
fc-checkout-e22c0222-0d87-4716-9b89-565944cbd1ef. No row was deleted or rewritten.

The reported Workbench request req_Or8HEyQwtDOxYM failed parameter validation before
endpoint execution. Stripe does not save that idempotent result, so this specific
correction can reuse the same operation key; do not apply that reasoning to all
400 responses or unknown outcomes. [Stripe idempotency](https://docs.stripe.com/api/idempotent_requests)

1. Stop the old backend, use the rebuilt JAR, complete the private configuration
   above, verify listener readiness/version/secret and start the backend.
2. In the intended sandbox Workbench, confirm that all requests for that operation
   were the reported pre-execution validation failure, with no successful or
   unresolved creation. Do not recreate the already mapped Product/Price/Customer.
3. Log in as the member who owns this attempt and open:
   http://localhost:5173/member/checkout?attempt=e22c0222-0d87-4716-9b89-565944cbd1ef
4. Select Verifică plata once. Within the existing 23-hour limit this resumes the
   **same** attempt/snapshot/Customer/key with corrected parameters. OPEN means the
   Session was obtained; use Continuă în Stripe Checkout — test. Merely resuming
   or returning grants no membership.
5. The recorded creation was 2026-12-02T19:59:04.404Z. Its conservative retry
   deadline is **2026-12-03T18:59:04.404Z** (20:59:04.404 Chisinau local time).
   If the hold is already RECONCILIATION_REQUIRED, the window elapsed, Workbench
   has an unresolved request, or Stripe returns idempotency mismatch, **stop**.
   The app retains the hold and never rotates the key. Preserve the request/key,
   account and UUID evidence for Stripe/operator reconciliation; there is no
   general release/reassociation tool in this task. Contact Stripe support if
   absence of execution cannot be established. Do not delete rows, generate a
   fresh attempt, use direct free activation, or edit timestamps to bypass it.

Explicit SDK parameter-validation errors now surface as safe STRIPE_REQUEST_INVALID
without discarding history; idempotency conflicts become a durable reconciliation
hold. Unclassified 400, network and 5xx failures remain uncertain. The corrected
key is never automatically replaced. Tests exercise the actual encoded SDK HTTP
boundary for legacy rejection, corrected retry, cache mismatch and uncertainty.
[Error/retry semantics](https://docs.stripe.com/error-low-level)

## Manual sandbox verification checklist

Use a fresh isolated database for independent successful/declined/canceled cases,
or distinct members with no current membership. Keep the same sandbox scope.

1. Log in as member.none@example.test. Check recurring RON/interval and sandbox
   labels, unavailable unmapped offers, and absence of all simulation actions.
2. Purchase the mapped offer. Double clicking/multiple tabs must resume one
   attempt/Session. Confirm navigation is to https://checkout.stripe.com/c/pay/.
3. Use official test card **4242424242424242**, future expiry (for example 12/34)
   and any three-digit CVC. Use synthetic contact details. See
   [Stripe test cards](https://docs.stripe.com/testing); never use a real card.
4. Observe signed webhook delivery, return to FitCore and explicitly refresh if
   still confirming. Confirm exactly one VERIFIED_BILLING membership, captured
   terms/benefits and canonical period, plus one SANDBOX_PAID initial invoice.
5. Compare the attempt's Customer/Session/Subscription/Invoice and payment intent
   associations to that sandbox's Dashboard. No live resources should exist.
6. Refresh the browser. Stop/restart the backend with the **same database path and
   Stripe settings**, without FITCORE_DEMO_PASSWORD after initial seeding. Log in
   again (server sessions reset) and verify the same period/history/associations.
7. ADMIN can repeat processing of an already retained signed event using the
   retry endpoint; read its evt_ ID from the sandbox Dashboard. In an authenticated
   admin browser console, with your actual nonsecret event ID substituted:

~~~javascript
const csrf = await fetch('/api/auth/csrf').then(r => r.json());
await fetch('/api/billing/events/evt_REPLACE_WITH_RETAINED_EVENT_ID/retry', {
  method: 'POST', credentials: 'same-origin', headers: { [csrf.headerName]: csrf.token }
});
~~~

   Re-read history/payment rows to confirm no duplicate. For provider redelivery,
   use Workbench Resend to a registered HTTPS sandbox endpoint with its own
   matching signing secret; events resend targets registered endpoint IDs, not an
   arbitrary local CLI URL. CLI synthetic triggers alone are not payment proof.
8. For a separate unentitled member/fresh demo, use declined card
   **4000000000009995**. No membership/payment grant should appear. Use the same
   unfinished attempt to recover if retrying a card.
9. In a separate case return using Checkout's back/cancel link. The page must
   state that return does not prove cancellation. No redirect may grant access;
   use canonical refresh. Another account must receive 403 for its attempt ID.
10. Verify local simulation remains rejected even if the demo flag is true.
    Clean up by canceling only test subscriptions created for these scenarios in
    that sandbox; archive only your test Prices/Products when appropriate. Keep
    unrelated resources and local audit history intact. Stop CLI/frontend/backend
    terminals and clear secret environment variables:

~~~powershell
Remove-Item Env:FITCORE_STRIPE_SECRET_KEY,Env:FITCORE_STRIPE_WEBHOOK_SECRET,Env:FITCORE_DEMO_PASSWORD -ErrorAction SilentlyContinue
~~~

## Troubleshooting and limits

An unavailable offer needs ADMIN mapping review; changed price/currency/interval
or archived provider objects require a matching active Price. A safe startup
failure means check key permissions, configured acct_, mode, trusted URLs and
network without logging credentials. A webhook 400 means verify original body,
listener signing secret, machine clock and snapshot API version. A 503 is retryable;
inspect the retained receipt rather than starting another purchase.

Tests run without Stripe connectivity using the HTTP boundary plus real SDK
signature/transport tests, actual SQLite, security filters and membership writes.
They are not proof that this pinned schema has completed an external payment.
Run the five regression commands in README. See task07-verification.md for actual
counts and the pending real milestone.

No subsequent invoice grants access in this task. Subscription cancellation,
failure/grace, changes, refunds/disputes, Portal, financial reports and automated
operator reconciliation are deferred. Old subscription status may keep new
initial purchases blocked pending Task 08. This is intentionally not production
billing readiness, and no real money was processed.
