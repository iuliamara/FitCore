CREATE TABLE stripe_offer_changes (
    operation_id TEXT PRIMARY KEY NOT NULL,
    offer_id INTEGER NOT NULL REFERENCES tipuri_abonament(id) ON DELETE RESTRICT,
    request_terms TEXT NOT NULL,
    stripe_account_id TEXT NOT NULL,
    previous_price_id TEXT NOT NULL,
    resulting_price_id TEXT,
    created_at INTEGER NOT NULL
);

CREATE UNIQUE INDEX one_pending_stripe_offer_change
    ON stripe_offer_changes(offer_id) WHERE resulting_price_id IS NULL;
