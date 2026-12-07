package com.fitcore.stripe;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipEligibility;
import com.fitcore.membership.MembershipException;
import com.fitcore.model.AbonamentClient.Stare;
import com.fitcore.repository.TipAbonamentRepository;
import com.fitcore.security.ResourceAccess;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StripeCheckoutService {
    private static final long RETRY_WINDOW_MS = Duration.ofHours(23).toMillis();
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final TipAbonamentRepository offers;
    private final MembershipEligibility eligibility;
    private final ResourceAccess access;
    private final Clock clock;
    private final ObjectMapper json;
    private final String origin;
    private final StripeSubscriptionCancellation cancellations;

    public StripeCheckoutService(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc,
            TransactionTemplate transactions, TipAbonamentRepository offers, MembershipEligibility eligibility,
            ResourceAccess access, Clock clock, ObjectMapper json, StripeSubscriptionCancellation cancellations,
            @Value("${fitcore.stripe.checkout-origin}") String origin) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.offers = offers;
        this.eligibility = eligibility;
        this.access = access;
        this.clock = clock;
        this.json = json;
        this.cancellations = cancellations;
        this.origin = HostedCheckoutLinks.origin(origin);
    }

    public Set<Long> readyOfferIds() {
        var client = stripe.getIfAvailable();
        if (client == null || !client.verified()) return Set.of();
        return new HashSet<>(jdbc.queryForList("""
                SELECT p.offer_id FROM stripe_offer_provisioning p WHERE p.state='READY' AND p.stripe_account_id=?
                AND NOT EXISTS (SELECT 1 FROM stripe_offer_changes c WHERE c.offer_id=p.offer_id AND c.resulting_price_id IS NULL)
                """, Long.class, client.accountId()));
    }

    public CheckoutStatus status() {
        long member = access.requireRole("CLIENT");
        cancellations.reconcile(member);
        return readStatus(member);
    }

    public CheckoutStatus cancelSubscription(long membership) {
        long member = access.requireRole("CLIENT");
        cancellations.schedule(member, membership);
        return readStatus(member);
    }

    private CheckoutStatus readStatus(long member) {
        return transactions.execute(status -> jdbc.query("""
                SELECT a.state,f.membership_id,a.stripe_account_id,f.cancel_scheduled_at,f.subscription_ended_at
                FROM stripe_checkout_attempts a
                LEFT JOIN stripe_initial_fulfillments f ON f.attempt_id=a.id
                WHERE a.member_id=? AND a.state<>'CLOSED' AND a.purchase_released_at IS NULL
                """, (row, index) -> {
            long membership = row.getLong(2);
            if (!row.wasNull()) {
                var scheduled = StripeSubscriptionCancellation.nullableTimestamp(row, 4);
                var ended = StripeSubscriptionCancellation.nullableTimestamp(row, 5);
                return new CheckoutStatus("FULFILLED", membership, new SubscriptionCancellation(
                        scheduled == null && ended == null && cancellations.canSchedule(row.getString(3)), scheduled, ended));
            }
            return new CheckoutStatus("COMPLETE".equals(row.getString(1)) ? "PENDING" : row.getString(1), null, null);
        }, member).stream().findFirst().orElse(new CheckoutStatus("NONE", null, null)));
    }

    public record CheckoutStatus(String state, Long membershipId,
            @JsonInclude(JsonInclude.Include.NON_NULL) SubscriptionCancellation subscription) {}
    public record SubscriptionCancellation(boolean canCancel, Instant scheduledAt, Instant endedAt) {}

    public String start(long offerId) {
        long member = access.requireRole("CLIENT");
        var stripeClient = configuredClient();
        cancellations.reconcile(member);
        var attempt = reserve(member, offerId, stripeClient.accountId());
        requireCurrentAccount(attempt, stripeClient);
        if ("COMPLETE".equals(attempt.state())) throw blocked("CHECKOUT_PENDING_VERIFICATION");

        if (attempt.sessionId() != null) {
            var session = stripeClient.checkoutStatus(attempt.id(), attempt.sessionId());
            record(attempt, session);
            if ("complete".equals(session.status())) throw blocked("CHECKOUT_PENDING_VERIFICATION");
            if ("open".equals(session.status())) {
                if (attempt.offerId() != offerId) throw blocked("CHECKOUT_ALREADY_OPEN");
                return session.url();
            }
            // Reserve again after Stripe confirms that the old URL is no longer payable.
            attempt = reserve(member, offerId, stripeClient.accountId());
            requireCurrentAccount(attempt, stripeClient);
            if (!"CREATING".equals(attempt.state())) throw blocked("CHECKOUT_ALREADY_OPEN");
        }
        if (attempt.offerId() != offerId) throw blocked("CHECKOUT_ALREADY_OPEN");
        if (System.currentTimeMillis() - attempt.createdAt() >= RETRY_WINDOW_MS) throw blocked("CHECKOUT_REVIEW_REQUIRED");
        var session = stripeClient.createCheckout(attempt.id(), attempt.priceId(), attempt.origin());
        record(attempt, session);
        if (!attempt.newlyReserved() && "open".equals(session.status())) {
            // An idempotent replay can return the original open response after the Session has expired.
            session = stripeClient.checkoutStatus(attempt.id(), session.id());
            record(attempt, session);
        }
        if ("complete".equals(session.status())) throw blocked("CHECKOUT_PENDING_VERIFICATION");
        if ("expired".equals(session.status())) throw blocked("CHECKOUT_EXPIRED");
        return session.url();
    }

    public void cancel() {
        long member = access.requireRole("CLIENT");
        var stripeClient = configuredClient();
        var attempt = transactions.execute(status -> unresolved(member));
        if (attempt == null) return;
        requireCurrentAccount(attempt, stripeClient);
        if ("COMPLETE".equals(attempt.state())) throw blocked("CHECKOUT_PENDING_VERIFICATION");
        if (attempt.sessionId() == null) throw blocked("CHECKOUT_RETRY_ORIGINAL");
        var session = stripeClient.checkoutStatus(attempt.id(), attempt.sessionId());
        if ("open".equals(session.status())) session = stripeClient.expireCheckout(attempt.id(), attempt.sessionId());
        record(attempt, session);
        if ("complete".equals(session.status())) throw blocked("CHECKOUT_PENDING_VERIFICATION");
        if (!"expired".equals(session.status())) throw blocked("CHECKOUT_ALREADY_OPEN");
    }

    // Keep this read in the local membership transaction. SQLite rejects an upgrade
    // to a write if a concurrent Checkout reservation has changed its snapshot.
    public void requireNoCheckout(long member) {
        if (unresolved(member) != null) throw blocked("CHECKOUT_BLOCKS_SIMULATION");
    }

    private Attempt reserve(long member, long offerId, String account) {
        return transactions.execute(status -> {
            lockMember(member);
            long now = clock.millis();
            if (eligibility.history(member).stream().anyMatch(period -> period.getStare() == Stare.OPEN && period.getExpiraLa() > now)) {
                throw blocked("CHECKOUT_MEMBERSHIP_EXISTS");
            }
            var offer = offers.findById(offerId).filter(item -> item.disponibil())
                    .orElseThrow(() -> blocked("CHECKOUT_OFFER_UNAVAILABLE"));
            String price = jdbc.queryForList("""
                    SELECT p.stripe_price_id FROM stripe_offer_provisioning p
                    WHERE p.offer_id=? AND p.stripe_account_id=? AND p.state='READY'
                    AND NOT EXISTS (SELECT 1 FROM stripe_offer_changes c WHERE c.offer_id=p.offer_id AND c.resulting_price_id IS NULL)
                    """, String.class, offerId, account).stream().findFirst()
                    .orElseThrow(() -> blocked("CHECKOUT_OFFER_UNAVAILABLE"));
            var existing = unresolved(member);
            if (existing != null) return existing;
            String id = UUID.randomUUID().toString();
            long createdAt = System.currentTimeMillis();
            jdbc.update("""
                    INSERT INTO stripe_checkout_attempts (id,member_id,offer_id,offer_snapshot,stripe_account_id,stripe_price_id,return_origin,created_at,state)
                    VALUES (?,?,?,?,?,?,?,?,'CREATING')
                    """, id, member, offerId, snapshot(OfferResponse.from(offer)), account, price, origin, createdAt);
            return new Attempt(id, offerId, account, price, origin, createdAt, "CREATING", null, true);
        });
    }

    private void lockMember(long member) {
        // Take the SQLite write lock before reading membership and attempt state.
        jdbc.update("UPDATE clients SET id=id WHERE id=?", member);
    }

    private Attempt unresolved(long member) {
        return jdbc.query("""
                SELECT id,offer_id,stripe_account_id,stripe_price_id,return_origin,created_at,state,stripe_session_id
                FROM stripe_checkout_attempts WHERE member_id=? AND state<>'CLOSED' AND purchase_released_at IS NULL
                """, (row, index) -> new Attempt(row.getString(1), row.getLong(2), row.getString(3), row.getString(4),
                        row.getString(5), row.getLong(6), row.getString(7), row.getString(8), false), member).stream().findFirst().orElse(null);
    }

    private void record(Attempt attempt, StripeOfferClient.CheckoutSession session) {
        String state = switch (session.status()) {
            case "open" -> "OPEN";
            case "expired" -> "CLOSED";
            case "complete" -> "COMPLETE";
            default -> throw new MembershipException(502, "CHECKOUT_PROVIDER_FAILED");
        };
        int changed = transactions.execute(status -> jdbc.update("""
                UPDATE stripe_checkout_attempts SET state=?, stripe_session_id=?
                WHERE id=? AND state IN ('CREATING','OPEN') AND (stripe_session_id IS NULL OR stripe_session_id=?)
                """, state, session.id(), attempt.id(), session.id()));
        if (changed == 0 && "OPEN".equals(state)) throw blocked("CHECKOUT_STATE_CHANGED");
    }

    private StripeOfferClient configuredClient() {
        var client = stripe.getIfAvailable();
        if (client == null || !client.verified()) throw new MembershipException(503, "CHECKOUT_UNAVAILABLE");
        return client;
    }

    private void requireCurrentAccount(Attempt attempt, StripeOfferClient client) {
        if (!attempt.account().equals(client.accountId())) throw blocked("CHECKOUT_REVIEW_REQUIRED");
    }

    private String snapshot(OfferResponse offer) {
        try { return json.writeValueAsString(offer); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("Checkout snapshot could not be encoded", failure); }
    }

    private static MembershipException blocked(String code) { return new MembershipException(409, code); }

    private record Attempt(String id, long offerId, String account, String priceId, String origin,
            long createdAt, String state, String sessionId, boolean newlyReserved) {}
}
