CREATE TABLE stripe_offer_provisioning (
    operation_id TEXT PRIMARY KEY NOT NULL,
    stripe_account_id TEXT NOT NULL,
    terms_json TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    state TEXT NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'READY')),
    offer_id INTEGER UNIQUE REFERENCES tipuri_abonament(id) ON DELETE RESTRICT,
    stripe_product_id TEXT,
    stripe_price_id TEXT,
    UNIQUE (stripe_account_id, stripe_product_id),
    UNIQUE (stripe_account_id, stripe_price_id),
    CHECK ((state = 'PENDING' AND offer_id IS NULL AND stripe_product_id IS NULL AND stripe_price_id IS NULL)
        OR (state = 'READY' AND offer_id IS NOT NULL AND stripe_product_id IS NOT NULL AND stripe_price_id IS NOT NULL))
);
