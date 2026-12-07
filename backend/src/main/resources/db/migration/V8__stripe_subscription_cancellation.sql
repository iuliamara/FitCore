ALTER TABLE stripe_initial_fulfillments ADD COLUMN cancel_scheduled_at INTEGER CHECK(cancel_scheduled_at > 0);
ALTER TABLE stripe_initial_fulfillments ADD COLUMN subscription_ended_at INTEGER CHECK(subscription_ended_at > 0);
ALTER TABLE stripe_checkout_attempts ADD COLUMN purchase_released_at INTEGER CHECK(purchase_released_at > 0);

DROP INDEX one_unresolved_checkout_per_member;
CREATE UNIQUE INDEX one_unresolved_checkout_per_member
    ON stripe_checkout_attempts(member_id)
    WHERE state <> 'CLOSED' AND purchase_released_at IS NULL;
