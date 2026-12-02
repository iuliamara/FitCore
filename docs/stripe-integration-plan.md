# Stripe integration preparation — Tasks 07–09

Task 06 provides exact offer amounts, immutable period snapshots, entitlement evaluation and transactional local transitions. **Stripe is not integrated.** No SDK, credentials, network calls, customer/subscription/invoice tables, payment ledger, webhooks or Checkout/Portal endpoints were added. This document is a proposed handoff, not implemented billing behavior.

## Ownership of facts

| Concept | Future integration boundary |
| --- | --- |
| Local account and authorization | FitCore remains authoritative for identity, roles and resource ownership. Never trust browser account IDs or role claims. |
| Local offer and entitlements | FitCore defines names, supported benefits and future selectable conditions. Existing periods preserve snapshots. |
| Product | Map an offer identity to a Stripe Product when billing is implemented. Do not overload membership IDs with Product IDs. |
| Price | Map a specific monetary/interval version of offer terms to a Stripe Price. Preserve previous mappings for existing subscriptions/history. |
| Customer | Persist a unique account-to-Customer association; create from the trusted principal, not a caller-selected customer ID. |
| Checkout Session | Persist the pending intent and expected member/offer/Price. A completed browser redirect alone must never grant access. |
| Subscription | Track external billing lifecycle and relevant confirmed access periods separately from the local entitlement projection. |
| Invoice/payment history | External verified payment/invoice facts belong in new billing persistence, not inferred from membership snapshots or simulated grants. |
| Customer Portal | Later create a scoped, short-lived session for the authenticated mapped Customer. Reconcile resulting changes through verified events. |

Stripe Prices have amount constraints that require a new Price for a new amount; archiving a Price does not itself cancel existing subscriptions. Therefore local offer edits must create/select a new version mapping rather than rewriting old billing references. Name/description-only changes need an explicit synchronization policy. These local version mappings are deferred until needed, rather than speculative tables in Task 06. [Stripe Products and Prices](https://docs.stripe.com/products-prices/manage-prices)

## Activation and renewal

For initial purchase, a trusted server creates Checkout using the selected reviewed offer/version. Persist the expected exact amount, RON currency, beneficiary and mode before leaving FitCore. Verify the resulting external state and payment outcome; only then create the access period in a transaction. Handle delayed payment methods explicitly. A success URL, client-supplied amount, subscription ID or reported paid flag is insufficient.

Renewals must create an adjacent local period from the externally verified service period, not infer calendar billing from the current fixed-day demo duration. A paid invoice and the associated eligible subscription state must be reconciled before extension. Failed or incomplete payments must not create a new unpaid period. Current access can remain until its already-earned end according to the selected policy. [Stripe subscription events](https://docs.stripe.com/billing/subscriptions/webhooks)

The current private grant method belongs to a local-only service. Billing work should extract a narrowly trusted period-grant boundary, keeping roles, snapshots, dates and overlap checks. Add a VERIFIED_BILLING source only alongside real verification/persistence; do not relabel LOCAL_SIMULATION, DEMO_SEED or LEGACY as paid.

## Changes, cancellation and failures

These are target FitCore policies requiring later product confirmation and implementation:

- Immediate upgrades follow successful confirmed prorated payment and atomically end/replace the old access projection.
- Downgrades can be scheduled for the next confirmed billing period. Preserve current entitlements through the paid period.
- Cancellation at period end should stop future renewals while retaining earned access until expiration; it is not equivalent to the current immediate local end simulation.
- Failed renewals do not grant fresh benefits. Define retry, grace, recovery and terminal unpaid/canceled handling explicitly.
- Refunds, disputes and chargebacks require a separate policy; do not delete membership or financial history.

No fake proration, scheduled billing cancellation, trial or recurring invoice workflow is present. Existing local renewal/replacement/end operations are simulations for domain verification, not these completed billing policies.

## Verified events, transactions and idempotency

A future webhook endpoint must verify Stripe signatures over the raw payload and match the intended environment/account. Exempt only that dedicated signature-verified endpoint from browser CSRF if required; preserve CSRF and cookie/ownership protection on user APIs. Use a pinned API version and allowlisted event types.

Persist processed event IDs uniquely and also enforce uniqueness of the business outcome (such as invoice/line or subscription-period grant). Events can be duplicated and arrive out of order; event.created is not a reliable ordering/deduplication key. Reconcile authoritative object state before changing the local projection. Commit event acknowledgement and period/history changes atomically, or use durable intake plus idempotent processing. [Stripe webhook guidance](https://docs.stripe.com/webhooks)

Outgoing creation/change calls will need stable operation-specific idempotency keys and persisted intents. Reusing a key must refer to the same parameters; a transient retry must not create another Customer, Checkout Session or subscription change. [Stripe idempotent requests](https://docs.stripe.com/api/idempotent_requests)

Do not hold a SQLite write transaction open during an external API call. Separate durable intent, external request and verified application with recovery/reconciliation. Retain the overlap/predecessor rules where appropriate, but revisit the current one-successor local rule for scheduled changes, cancellation and reconciliation. The tested local SQLite invariant is not a distributed transaction with Stripe.

## Required future persistence, not added now

Tasks 07–09 will need reviewed migrations for Product/Price term-version mappings, account/Customer ownership, pending Checkout/change intents, external subscription state and periods, verified invoice/payment facts, webhook receipts and unique business-operation keys. Store only necessary billing references/statuses; no card data or secrets in frontend storage, URLs or application logs.

The old /api/abonamente/activeaza alias and all /local/* HTTP lifecycle operations must be disabled/removed from the payment-backed application. FITCORE_LOCAL_MEMBERSHIPS_ENABLED=false already fails closed, and server capability hides the actions. Do not rely only on hidden buttons.

## Decisions before billing implementation

Confirm one-time purchase versus recurring subscriptions; supported calendar intervals and billing anchors; immediate versus deferred upgrades/downgrades; entitlement versioning/grandfathering; taxes and displayed price inclusion; rounding/minimum/maximum charge constraints; allowed payment methods; grace/retry/refund/dispute policies; cancellation timing; handling of legacy unknown terms and active demo/legacy access; migration to real Customer/Price mappings; administrative reconciliation authority; and deployment/API/webhook environment separation.

The current offer's fixed number of 24-hour days is not automatically a monthly or annual Stripe billing interval. Legacy unknown acquisition prices and all simulated access must remain excluded from verified payment history and revenue.
