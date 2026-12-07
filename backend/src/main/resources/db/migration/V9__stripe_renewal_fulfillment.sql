CREATE TABLE stripe_renewal_fulfillments (
    attempt_id TEXT NOT NULL REFERENCES stripe_initial_fulfillments(attempt_id),
    membership_id INTEGER NOT NULL UNIQUE REFERENCES abonamente_clienti(id),
    stripe_event_id TEXT NOT NULL UNIQUE,
    stripe_invoice_id TEXT PRIMARY KEY NOT NULL,
    stripe_invoice_payment_id TEXT NOT NULL UNIQUE,
    stripe_payment_intent_id TEXT NOT NULL UNIQUE,
    stripe_charge_id TEXT NOT NULL UNIQUE,
    amount_paid INTEGER NOT NULL CHECK(amount_paid > 0),
    currency TEXT NOT NULL CHECK(currency='ron'),
    paid_at INTEGER NOT NULL CHECK(paid_at > 0)
);

CREATE INDEX stripe_renewal_fulfillments_by_attempt ON stripe_renewal_fulfillments(attempt_id);
