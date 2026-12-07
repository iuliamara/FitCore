CREATE TABLE stripe_checkout_attempts (
    id TEXT PRIMARY KEY NOT NULL,
    member_id INTEGER NOT NULL REFERENCES clients(id) ON DELETE RESTRICT,
    offer_id INTEGER NOT NULL REFERENCES tipuri_abonament(id) ON DELETE RESTRICT,
    offer_snapshot TEXT NOT NULL,
    stripe_account_id TEXT NOT NULL,
    stripe_price_id TEXT NOT NULL,
    return_origin TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    state TEXT NOT NULL CHECK (state IN ('CREATING', 'OPEN', 'COMPLETE', 'CLOSED')),
    stripe_session_id TEXT UNIQUE,
    CHECK ((state = 'CREATING' AND stripe_session_id IS NULL)
        OR (state <> 'CREATING' AND stripe_session_id IS NOT NULL))
);

CREATE UNIQUE INDEX one_unresolved_checkout_per_member
    ON stripe_checkout_attempts(member_id) WHERE state <> 'CLOSED';
