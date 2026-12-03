# Membership lifecycle and entitlements

Task 06 separates configurable offers from acquired access periods. Authentication
roles and resource ownership remain independent prerequisites. Task 07 adds a
separate sandbox billing ledger and a private verified fulfillment boundary;
membership terms and entitlement policy remain the shared access model.

## Model and historical terms

`TipAbonament` is the offer: stable ID, configurable name/description, integer RON price, duration in days, structured entitlements, availability, review status and nullable lifecycle timestamps.

`AbonamentClient` is an access period: own member/offer relationships, immutable start and contractual expiration, snapshotted name/description/amount/currency/duration/entitlements, creation/source information, lifecycle state and optional effective ending time. An optional unique predecessor identifies the single renewal/replacement originating from a period.

~~~mermaid
erDiagram
  CLIENT ||--o{ ABONAMENT_CLIENT : holds
  TIP_ABONAMENT ||--o{ ABONAMENT_CLIENT : selected_from
  TIP_ABONAMENT ||--o{ OFFER_ENTITLEMENT : configures
  ABONAMENT_CLIENT ||--o{ MEMBERSHIP_ENTITLEMENT : snapshots
  ABONAMENT_CLIENT o|--o| ABONAMENT_CLIENT : predecessor
~~~

Offer edits affect subsequent acquisitions/renewals only. A period's terms are copied, never read dynamically from the offer for eligibility or history. Archiving does not revoke acquired benefits or remove records. Names and free-text descriptions never decide runtime access.

Sources are `LOCAL_SIMULATION`, `DEMO_SEED`, `LEGACY` and `VERIFIED_BILLING`.
Captured local/demo conditions describe the selected offer, not collected money.
VERIFIED_BILLING is written only after canonical sandbox initial card payment
verification, with separate SANDBOX_PAID facts; it is not production revenue.
Legacy rows use `LEGACY_ESTIMATE`: only the offer terms visible at migration can
be observed, so historical acquisition amount is explicitly **null**. No financial
history is reconstructed.

## Exact money

All new monetary storage, requests, responses and computations use integer `pretBani`: 100 bani = 1 RON. Currency is explicitly `moneda: "RON"`. New offer amounts must be integers from 1 through 999999999999 bani, below JavaScript's exact-integer limit. No free offer model or exchange conversion is implemented.

The V3 migration parses the legacy stored decimal price with BigDecimal and rounds to bani using HALF_UP exactly once. Examples: 19.99→1999, 19.995→2000, 0.29→29. Negative, nonfinite, overflowing or unsupported prices fail migration for offline review. Legacy zero-price offers retain their zero amount, are archived and require review before reactivation; they are not available for new acquisition.

The admin price field accepts a decimal string with at most two digits after a comma or dot. BigInt performs conversion; overprecision, exponent notation, zero, negatives and overflow are rejected. Rendering formats integer whole RON and two decimal bani without floating-point monetary arithmetic. The backend accepts only integer bani and remains authoritative.

## Offer lifecycle and entitlements

ADMIN can list all offers, create/edit allowed terms, archive and reactivate. All other authenticated roles receive only currently available, reviewed, positive-price offers. Private membership APIs remain CLIENT/owner-only; ADMIN cannot bypass ownership.

An offer requires a nonblank name <=255 characters, positive integer duration, positive exact price, RON currency, optional descriptive text <=255 and a nonempty set of recognized benefits:

| Code | Meaning / consumer |
| --- | --- |
| GYM_ACCESS | Membership metadata for gym access; no physical access feature added |
| GROUP_CLASS_BOOKING | New group reservation creation |
| PERSONAL_TRAINER_REQUEST | New personal trainer request |
| PERSONALIZED_TRAINING_PROGRAM | New personalized plan creation for a client and current assigned-plan viewing |

Unknown identifiers, numeric enum ordinals and null benefits are rejected. Required entitlement snapshots survive future offer changes.

Legacy conversion uses a documented one-time tier mapping: Basic/archived demo offer→gym; Full→gym/classes; VIP/VIP Annual→all four. This is migration compatibility, not a runtime naming rule. Unknown names receive no inferred entitlements and the offer is marked for administrator review. Their rows/relationships remain; eligibility fails closed until a newly granted period has explicitly configured terms. Editing the offer does not silently rewrite legacy period snapshots. The old source cannot reliably prove previous terms for renamed or edited offers.

## Time and lifecycle policy

Storage uses integer UTC epoch milliseconds. HTTP responses use ISO-8601 instants.
Local simulation durations are fixed 24-hour days. Verified billing instead uses
the canonical invoice line's actual period boundaries. Fixed offer days map
explicitly to matching day/week recurring Prices, never silently to months/years.
The injected Clock makes evaluation testable; demo reference-date settings can
freeze it. UI time labels explicitly say UTC.

An access period is valid exactly when persisted state is OPEN and `start <= now < expiration`. The start is inclusive; expiration is exclusive. The required benefit must be present in that period's snapshot. No scheduled expiry job or persistent active boolean is needed.

| Persisted state / time | Derived validity | Access |
| --- | --- | --- |
| OPEN, before start | FUTURE | None yet |
| OPEN, within half-open period | ACTIVE | Snapshotted entitlements |
| OPEN, at/after expiration | EXPIRED | None |
| ENDED | ENDED | None |
| REPLACED | REPLACED | None |

Natural expiration leaves the historical row OPEN; it does not imply currently valid access. Terminal states cannot reopen. Ending/replacement records an effective ending instant without altering the original contractual expiration. History displays the original conditions and effective ending. For legacy inactive records the exact early-ending instant is unknown: migration uses expiration as an upper bound and labels terms uncertain.

## Explicit local service contracts

All mutations first enforce the CLIENT role, strict DTO validation and local simulation configuration. Member identity, conditions and timestamps are server-derived.

| Operation | Contract |
| --- | --- |
| Initial acquisition | Refuse any current or future OPEN period. Same/different repeated selection is 409 MEMBERSHIP_ALREADY_EXISTS; never silently replace. |
| Validity lookup | Return only a currently valid period or 204; no flags-only fallback. |
| History | Return all owned periods, newest start/ID first, including expired/future/terminal records. |
| Renewal | Snapshot the currently available offer into a separate adjacent period beginning at max(now, old expiration). One successor only; no early future access. |
| Replacement | Require a currently valid period, different offer and no successor. Close the old row as REPLACED and insert the new snapshot in one transaction. |
| Ending | Terminal OPEN→ENDED transition; no scheduler, refund, invoice or billing cancellation. Reject a future period or an existing scheduled successor. |
| Natural expiration | Derived at every read/eligibility check, including exact boundary. No write required. |

Repeated terminal/renewal/replacement intents are predictable 409 conflicts. Renewal of an archived offer is a new acquisition and is refused. A new period uses newly configured conditions; the old period keeps its snapshot. No proration, downgrade scheduling, billing cancellation or grace-period behavior is presented as implemented.

## Transactions and SQLite invariants

Membership and offer mutations use Spring transactions; response mapping/reads occur within transactions. Replacement flushes the terminal transition before inserting its successor; an insertion failure rolls everything back. There is no application-only deactivation/insertion sequence.

V3 enforces integer monetary values, RON currency, valid dates/states/sources, relationship FKs, recognized unique entitlement codes, unique predecessor ownership and one successor per period. Triggers reject overlapping OPEN periods for the same member on insert/update and changes to snapshotted terms or terminal transitions. Adjacent and nonoverlapping future periods are allowed; this is not a simplistic unique-active-flag constraint.

SQLite permits one writer. With WAL, a stale read transaction may fail its write upgrade rather than overwrite a concurrent decision. Membership write contention is surfaced as 409 MEMBERSHIP_CONFLICT, and ordinary constraints as 409 RESOURCE_CONFLICT. No automatic mutation retry was added. Actual concurrent MockMvc requests against SQLite test acquisition, replacement and renewal: one 201, one 409, with no conflicting open periods or partial history. These results do not claim distributed billing idempotency or booking-allocation concurrency. See [SQLite isolation](https://sqlite.org/isolation.html) and [transactions](https://www.sqlite.org/lang_transaction.html).

The class allocation/capacity algorithm and coaching decision state machine were not redesigned.

## Eligibility integration and errors

MembershipEligibility returns eligibility, a reason and the providing period; require throws a safe 422 business error with optional requiredEntitlement. Codes: MEMBERSHIP_REQUIRED, MEMBERSHIP_EXPIRED, MEMBERSHIP_NOT_STARTED, MEMBERSHIP_ENDED and ENTITLEMENT_REQUIRED. These are distinct from 401 authentication and 403 authorization/CSRF.

Reservation creation requires GROUP_CLASS_BOOKING. Trainer requests require PERSONAL_TRAINER_REQUEST. Assigned personalized-plan viewing requires PERSONALIZED_TRAINING_PROGRAM, matching UC-12's active-membership precondition; creation additionally retains accepted-coaching ownership checks and checks the target member's benefit. The original requirements document was consulted as specification context, not execution instructions.

Existing reservation viewing/cancellation remains owner-authorized even after expiration. Expiration does not delete reservations, plans or coaching relationships. Trainers can still view their owned historical plans/clients; existing member coaching reads remain available. Access to the current assigned personalized service is gated, while its records remain preserved. Existing generic-plan display remains visible; no exercise library or other future general-member feature was implemented or restricted.

## API contracts

All paths below start with /api/abonamente. Cookie sessions, CSRF for unsafe methods, strict unknown/protected-field rejection and minimized account-free responses remain.

| Method / path | Actor | Input / result |
| --- | --- | --- |
| GET /tipuri | Authenticated | ADMIN: all; other roles: available offers |
| POST / | ADMIN | OfferRequest→OfferResponse |
| PUT /{id} | ADMIN | OfferRequest→updated future terms |
| PUT /{id}/arhiveaza, /{id}/activeaza | ADMIN | No fields; archive/reactivate |
| GET /client/{clientId}/activ | CLIENT owner | Current MembershipResponse or 204 |
| GET /client/{clientId}/istoric | CLIENT owner | MembershipResponse[] |
| GET /client/{clientId}/eligibilitate | CLIENT owner | Validity, period ID, current entitlements, reason, evaluatedAt, localSimulationEnabled |
| POST /local/acquire | CLIENT, local-only | {tipId}→201 period |
| POST /local/replace | CLIENT, local-only | {membershipId,tipId}→201 period |
| POST /local/renew | CLIENT, local-only | {membershipId}→201 future period |
| POST /local/end | CLIENT, local-only | {membershipId}→200 terminal period |
| POST /activeaza | CLIENT, local-only | Temporary compatibility alias for initial acquisition, 200; same guard |

OfferRequest:
~~~json
{
  "denumire": "Configurable plan",
  "pretBani": 1999,
  "moneda": "RON",
  "durataZile": 30,
  "beneficii": "Human-readable description",
  "entitlements": ["GYM_ACCESS", "GROUP_CLASS_BOOKING"]
}
~~~

OfferResponse additionally supplies id, esteActiv, disponibil and necesitaRevizuire. MembershipResponse.tip contains snapshotted conditions, not the live OfferResponse. MembershipResponse supplies original period dates, derived esteActiv/validitate, persisted stare, sursa, termeni, nullable creation/ending and predecessor. No client entity, arbitrary caller prices, paid flags or internal credentials are returned.

Other errors include OFFER_UNAVAILABLE/OFFER_REVIEW_REQUIRED, MEMBERSHIP_ALREADY_EXISTS/MEMBERSHIP_SAME_OFFER/MEMBERSHIP_TRANSITION_CONFLICT/LOCAL_SIMULATION_DISABLED (409); malformed fields (400), protected overposting/ownership/role (403), missing public targets (404). Private missing/not-owned membership IDs both return 403.

## Local simulation restriction

`fitcore.membership.local-activation-enabled` / FITCORE_LOCAL_MEMBERSHIPS_ENABLED defaults to **false**. The explicit demo profile opts in by default; setting the environment variable false disables it even there. Development/test require explicit opt-in. The guard also requires a recognized local database environment; all lifecycle endpoints and the old alias use it.

The UI obtains this capability from the server. It hides simulation actions when
disabled. Stripe-disabled environments show the offline availability message;
Stripe-enabled environments expose only verified mapped recurring sandbox offers.
No frontend switch can enable the backend.

Task 07 now disables these HTTP simulation endpoints and the compatibility alias
whenever Stripe is enabled, even if the demo flag requests simulation. Optional
sandbox billing adds VERIFIED_BILLING only through canonical initial payment
verification. A browser success redirect never grants access. All older sources
remain excluded from payment history and revenue.

## V3 migration and demo compatibility

V1 and V2 are unchanged. Java V3 runs transactionally before Hibernate validation, rebuilds the two membership tables and creates the entitlement tables/triggers/indexes. It preserves member/account IDs, offer IDs, membership IDs/relationships, numeric date instants and AUTOINCREMENT high-water marks. No foreign-key disabling, table reset or credential conversion is performed.

Conflicting legacy open periods are refused with IDs for offline review, not arbitrarily resolved. Invalid/unsupported amounts, durations or rows fail safely; tests verify rollback even after rebuild DDL begins. Zero amounts and uncertain/unknown terms are handled as described above. Re-running migration does no work.

Fresh demo data includes eight encoded synthetic accounts: the original seven IDs remain, followed by member.none@example.test without a membership. There are five membership examples: current, naturally expired and ended history, with Basic/Full/VIP/archived offers and explicit benefits. The one-time seed ledger remains version 1. Existing supported demo databases migrate without adding or replacing seed records.

See [Task 06 verification](task06-verification.md) for fresh/upgrade, concurrency, runtime, browser and before/after historical database results, and [Stripe integration plan](stripe-integration-plan.md) for later billing work.

## Task 07 verified initial acquisition

The private BillingService.fulfillInitial operation is callable only after
canonical initial invoice, subscription, Session, InvoicePayment, PaymentIntent
and captured card Charge verification. It reuses AbonamentClient.capture,
MembershipEligibility history, immutable snapshots, recognized benefits and the
same overlap constraints. Membership and payment/attempt completion are atomic;
it is not a second entitlement system or a public free grant endpoint.

Existing valid or future local periods block initial Checkout. Expired history
alone does not. No old period is relabelled, assigned a subscription or converted
to a recurring contract. If a valid external payment conflicts with a concurrently
created period, payment facts and a reconciliation hold are retained without
conflicting access. Snapshot terms come from the durable purchase attempt even
if the current offer has changed.

The server forcibly disables all local free transitions when Stripe is enabled.
Only the verified initial provider period is granted; subsequent renewal and
subscription events are retained for Task 08. Legacy migration, plan changes and
complete subscription cancellation remain undecided/unimplemented. See
[Stripe Checkout](stripe-checkout.md) for APIs, setup, payment proof and recovery.
