# Stripe integration status and deferred decisions

Task 07 implements optional sandbox subscription-mode hosted Checkout and the
initial verified card payment. Task 06's exact bani, snapshotted terms, shared
membership capture/eligibility and overlap/immutability constraints remain the
access foundation. See [the implemented workflow and setup](stripe-checkout.md)
and [actual verification results](task07-verification.md).

## Implemented in Task 07

FitCore owns accounts, authorization, offers and entitlements. Explicit Product/
recurring Price mappings bind immutable external purchase terms to a local offer
hash. Fixed durations map only to the same number of days or whole weeks; no
automatic month/year conversion occurs. Changes to any captured offer terms
require mapping review. Pending attempts retain their original snapshot.

V4 persists account-scoped Customer operations, Price mappings, Checkout attempts,
verified initial sandbox payments and signed event receipts. Outgoing Customer
and Session operations have stable persisted idempotency keys. Only canonical
initial paid invoice + active subscription + captured card payment proof can
invoke the private fulfillment transaction. Browser returns grant nothing.

The official SDK is pinned to 34.2.0; requests and snapshot webhooks use
2026-11-18.endive. No Stripe.js, card fields, live credentials, automatic product
provisioning or generic provider framework is introduced.

Enabling Stripe makes all local free lifecycle endpoints inaccessible, regardless
of the demo simulation flag. Historical DEMO_SEED, LOCAL_SIMULATION and LEGACY
periods remain unchanged and have no invented payments. Existing valid/future
periods block initial Checkout; expired history alone does not.

## Deferred Task 08 lifecycle

Subsequent invoices and subscription lifecycle events are stored as DEFERRED
receipts containing verified event identity, scope, type and object reference.
They do not grant extensions or overwrite already earned access. The current
initial subscription association continues to block another initial purchase;
Task 07 does not clear it when a later cancellation arrives.

Task 08 must define and implement renewal fulfillment from canonical billing
periods, payment failure/retry/grace policy, cancellation timing, terminal
subscription reconciliation, future changes and legacy migration. Durable event
references allow canonical retrieval/reprocessing; they are not a completed
recurring billing queue or scheduler. Verify provider retention before long-term
replay, and retain necessary audited facts in that later implementation.

Upgrades/downgrades, proration, scheduled changes, grandfathering and entitlement
versioning require explicit product decisions. Do not equate an immediate local
simulation end with provider cancellation, or fixed days with calendar months.

## Deferred Task 09 and other boundaries

Customer Portal, complete invoice/payment history, administrative reconciliation
workflows, reporting, refunds, disputes and tax/discount/trial policies are not
operational. Their task assignment must follow the actual next specifications;
this document does not pre-implement them.

No live billing should be enabled before the complete lifecycle and deployment
review. Actual sandbox payment verification is still pending. No Task 08 or 09
implementation, booking allocation redesign or coaching redesign is included.
