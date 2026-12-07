package com.fitcore.stripe;

import com.fitcore.membership.MembershipException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class StripeSubscriptionCancellation {
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    StripeSubscriptionCancellation(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc,
            TransactionTemplate transactions, Clock clock) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.clock = clock;
    }

    void schedule(long member, long membership) {
        var paid = find(member);
        if (paid == null || paid.membership() != membership) throw new MembershipException(409, "STRIPE_SUBSCRIPTION_NOT_FOUND");
        if (paid.scheduledAt() != null || paid.endedAt() != null) {
            reconcile(paid);
            return;
        }
        var client = clientFor(paid.account());
        if (client == null) throw new MembershipException(503, "STRIPE_CANCELLATION_UNAVAILABLE");
        persist(paid, client.subscriptionCancellation(paid.subscription(), paid.customer(), paid.attempt(), true));
    }

    void reconcile(long member) {
        var paid = find(member);
        if (paid != null) reconcile(paid);
    }

    boolean canSchedule(String account) { return clientFor(account) != null; }

    private void reconcile(PaidSubscription paid) {
        var now = clock.instant();
        if (paid.endedAt() != null) {
            if (!now.isBefore(paid.expiresAt())) persist(paid, new StripeOfferClient.Cancellation(null, paid.endedAt()));
            return;
        }
        if (now.isBefore(paid.expiresAt()) && (paid.scheduledAt() == null || now.isBefore(paid.scheduledAt()))) return;
        var client = clientFor(paid.account());
        if (client == null) return;
        StripeOfferClient.Cancellation confirmed;
        try {
            confirmed = client.subscriptionCancellation(paid.subscription(), paid.customer(), paid.attempt(), false);
        } catch (MembershipException unavailable) {
            return; // A provider failure must not release the purchase slot.
        }
        if (confirmed.scheduledAt() != null || confirmed.endedAt() != null) persist(paid, confirmed);
    }

    private void persist(PaidSubscription paid, StripeOfferClient.Cancellation confirmed) {
        transactions.executeWithoutResult(status -> {
            jdbc.update("""
                    UPDATE stripe_initial_fulfillments
                    SET cancel_scheduled_at=coalesce(?,cancel_scheduled_at), subscription_ended_at=coalesce(subscription_ended_at,?)
                    WHERE attempt_id=?
                    """, millis(confirmed.scheduledAt()), millis(confirmed.endedAt()), paid.attempt());
            long now = clock.millis();
            jdbc.update("""
                    UPDATE stripe_checkout_attempts SET purchase_released_at=?
                    WHERE id=? AND state='COMPLETE' AND purchase_released_at IS NULL
                      AND EXISTS (SELECT 1 FROM stripe_initial_fulfillments f
                          JOIN abonamente_clienti m ON m.id=f.membership_id
                          WHERE f.attempt_id=stripe_checkout_attempts.id AND f.subscription_ended_at<=? AND m.expira_la<=?)
                      AND NOT EXISTS (SELECT 1 FROM stripe_renewal_fulfillments r
                          JOIN abonamente_clienti m ON m.id=r.membership_id
                          WHERE r.attempt_id=stripe_checkout_attempts.id AND m.expira_la>?)
                    """, now, paid.attempt(), now, now, now);
        });
    }

    private PaidSubscription find(long member) {
        return transactions.execute(status -> jdbc.query("""
                SELECT a.id,a.stripe_account_id,f.stripe_customer_id,f.stripe_subscription_id,
                       max(m.expira_la, coalesce((SELECT max(period.expira_la) FROM stripe_renewal_fulfillments r
                           JOIN abonamente_clienti period ON period.id=r.membership_id WHERE r.attempt_id=a.id),0)),
                       f.cancel_scheduled_at,f.subscription_ended_at,f.membership_id
                FROM stripe_checkout_attempts a JOIN stripe_initial_fulfillments f ON f.attempt_id=a.id
                JOIN abonamente_clienti m ON m.id=f.membership_id AND m.client_id=a.member_id
                WHERE a.member_id=? AND a.state='COMPLETE' AND a.purchase_released_at IS NULL AND m.sursa='STRIPE'
                """, (row, index) -> new PaidSubscription(row.getString(1), row.getString(2), row.getString(3),
                row.getString(4), Instant.ofEpochMilli(row.getLong(5)), nullableTimestamp(row, 6),
                nullableTimestamp(row, 7), row.getLong(8)), member).stream().findFirst().orElse(null));
    }

    private StripeOfferClient clientFor(String account) {
        var client = stripe.getIfAvailable();
        return client != null && client.verified() && account.equals(client.accountId()) ? client : null;
    }

    static Instant nullableTimestamp(ResultSet row, int column) throws SQLException {
        long millis = row.getLong(column);
        return row.wasNull() ? null : Instant.ofEpochMilli(millis);
    }

    private static Long millis(Instant instant) { return instant == null ? null : instant.toEpochMilli(); }

    private record PaidSubscription(String attempt, String account, String customer, String subscription, Instant expiresAt,
            Instant scheduledAt, Instant endedAt, long membership) {}
}
