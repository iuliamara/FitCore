package com.fitcore.stripe;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
import com.fitcore.membership.MembershipCatalogueEvents;
import com.fitcore.model.AbonamentClient;
import com.fitcore.repository.AbonamentClientRepository;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.TipAbonamentRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class StripeMembershipFulfillment {
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ClientRepository clients;
    private final TipAbonamentRepository offers;
    private final AbonamentClientRepository memberships;
    private final ObjectMapper json;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final String secret;

    StripeMembershipFulfillment(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc, TransactionTemplate transactions,
            ClientRepository clients, TipAbonamentRepository offers, AbonamentClientRepository memberships, ObjectMapper json,
            Clock clock, ApplicationEventPublisher events,
            @Value("${fitcore.stripe.webhook-secret}") String secret) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.clients = clients;
        this.offers = offers;
        this.memberships = memberships;
        this.json = json;
        this.clock = clock;
        this.events = events;
        if (!secret.isEmpty() && !secret.matches("whsec_[A-Za-z0-9]+")) {
            throw new IllegalStateException("FITCORE_STRIPE_WEBHOOK_SECRET must be a Stripe webhook signing secret.");
        }
        this.secret = secret;
    }

    void accept(byte[] body, String signature) {
        var client = stripe.getIfAvailable();
        if (secret.isEmpty() || client == null || !client.verified()) throw error(503, "STRIPE_WEBHOOK_UNAVAILABLE");
        Event event;
        try {
            var raw = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
            event = Webhook.constructEvent(raw, signature, secret);
        } catch (SignatureVerificationException | CharacterCodingException | RuntimeException failure) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_SIGNATURE");
        }
        if (event == null || !Boolean.FALSE.equals(event.getLivemode())
                || (event.getAccount() != null && !client.accountId().equals(event.getAccount()))) {
            throw error(400, "STRIPE_WEBHOOK_WRONG_ACCOUNT_OR_MODE");
        }
        boolean checkout = "checkout.session.completed".equals(event.getType());
        if (!checkout && !"invoice.paid".equals(event.getType())) return;
        if (event.getData() == null || event.getDataObjectDeserializer().getRawJson() == null
                || !validId(event.getId(), "evt_")) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        JsonNode data;
        try {
            data = json.readTree(event.getDataObjectDeserializer().getRawJson());
        } catch (JsonProcessingException failure) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        // The signed envelope routes the event. Only the pinned SDK's reads supply payment evidence.
        if (checkout) fulfillInitial(client, event.getId(), data);
        else fulfillRenewal(client, event.getId(), data);
    }

    private void fulfillInitial(StripeOfferClient client, String eventId, JsonNode data) {
        String sessionId = data.path("id").asText("");
        String reference = data.path("client_reference_id").asText("");
        if (!"checkout.session".equals(data.path("object").asText()) || !validId(sessionId, "cs_test_")) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        var attempt = find(sessionId, reference);
        if (attempt == null) return; // A sandbox can also contain Checkout Sessions from other applications.
        requireOwner(attempt, sessionId, reference, client.accountId());
        if (attempt.fulfilled()) return;
        var snapshot = snapshot(attempt);
        var payment = client.initialPayment(sessionId, attempt.id(), attempt.price(), snapshot);
        transactions.executeWithoutResult(status -> persistInitial(eventId, sessionId, attempt, snapshot, payment));
    }

    private void fulfillRenewal(StripeOfferClient client, String eventId, JsonNode data) {
        if (!"subscription_cycle".equals(data.path("billing_reason").asText())) return;
        String invoice = data.path("id").asText("");
        String subscription = data.path("parent").path("subscription_details").path("subscription").asText("");
        if (!"invoice".equals(data.path("object").asText()) || !validId(invoice, "in_") || !validId(subscription, "sub_")) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        var owner = findSubscription(subscription);
        if (owner == null) {
            // Stripe can deliver a new cycle before the initial Checkout webhook.
            String reference = data.path("parent").path("subscription_details").path("metadata")
                    .path("fitcore_checkout_attempt").asText("");
            var pending = find("", reference);
            if (pending != null && pending.account().equals(client.accountId()) && !pending.fulfilled()
                    && !"CLOSED".equals(pending.state())) throw error(409, "STRIPE_INITIAL_FULFILLMENT_PENDING");
            return;
        }
        var attempt = owner.attempt();
        if (!attempt.account().equals(client.accountId())) throw error(409, "STRIPE_CHECKOUT_OWNERSHIP_MISMATCH");
        if (alreadyRenewed(attempt.id(), invoice)) return;
        var terms = snapshot(attempt);
        var payment = client.renewalPayment(invoice, subscription, owner.customer(), attempt.id(), attempt.price(), terms);
        transactions.executeWithoutResult(status -> persistRenewal(eventId, owner, terms, payment));
    }

    private SubscriptionOwner findSubscription(String subscription) {
        return jdbc.query("""
                SELECT a.id,a.member_id,a.offer_id,a.offer_snapshot,a.stripe_account_id,a.stripe_price_id,
                       a.state,a.stripe_session_id,f.stripe_customer_id,m.expira_la,
                       f.cancel_scheduled_at,f.subscription_ended_at
                FROM stripe_initial_fulfillments f JOIN stripe_checkout_attempts a ON a.id=f.attempt_id
                JOIN abonamente_clienti m ON m.id=f.membership_id AND m.client_id=a.member_id
                WHERE f.stripe_subscription_id=? AND a.state='COMPLETE' AND m.sursa='STRIPE'
                """, (row, index) -> new SubscriptionOwner(new Attempt(row.getString(1), row.getLong(2), row.getLong(3),
                row.getString(4), row.getString(5), row.getString(6), row.getString(7), row.getString(8), true),
                row.getString(9), row.getLong(10), StripeSubscriptionCancellation.nullableTimestamp(row, 11),
                StripeSubscriptionCancellation.nullableTimestamp(row, 12)), subscription).stream().findFirst().orElse(null);
    }

    private boolean alreadyRenewed(String attempt, String invoice) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM stripe_renewal_fulfillments WHERE attempt_id=? AND stripe_invoice_id=?)
                """, Boolean.class, attempt, invoice));
    }

    private void persistRenewal(String eventId, SubscriptionOwner owner, OfferResponse terms, StripePaidPeriod payment) {
        var attempt = owner.attempt();
        lockAttempt(attempt.id());
        if (alreadyRenewed(attempt.id(), payment.invoice())) return;
        var current = findSubscription(payment.subscription());
        if (current == null || !current.attempt().id().equals(attempt.id()) || !current.customer().equals(payment.customer())) {
            throw error(409, "STRIPE_CHECKOUT_OWNERSHIP_MISMATCH");
        }
        // Allow independently paid cycles to arrive out of order. Unpaid gaps remain gaps.
        long periodLength = java.time.Duration.ofDays(terms.durataZile()).toMillis();
        if (payment.start() < current.initialExpiration() || (payment.start() - current.initialExpiration()) % periodLength != 0
                || (current.scheduledAt() != null && payment.end() > current.scheduledAt().toEpochMilli())
                || (current.endedAt() != null && (payment.start() >= current.endedAt().toEpochMilli()
                    || payment.paidAt() > current.endedAt().toEpochMilli()))) {
            throw error(409, "STRIPE_PAYMENT_NOT_VERIFIED");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM stripe_initial_fulfillments
                    WHERE stripe_invoice_id=? OR stripe_invoice_payment_id=? OR stripe_payment_intent_id=? OR stripe_charge_id=?)
                """, Boolean.class, payment.invoice(), payment.invoicePayment(), payment.intent(), payment.charge()))) {
            throw error(409, "STRIPE_PAYMENT_NOT_VERIFIED");
        }

        if (payment.end() > clock.millis()) restorePurchaseLock(attempt);
        long id = createPeriod(attempt, terms, payment);
        jdbc.update("""
                INSERT INTO stripe_renewal_fulfillments(attempt_id,membership_id,stripe_event_id,stripe_invoice_id,
                    stripe_invoice_payment_id,stripe_payment_intent_id,stripe_charge_id,amount_paid,currency,paid_at)
                VALUES (?,?,?,?,?,?,?,?,'ron',?)
                """, attempt.id(), id, eventId, payment.invoice(), payment.invoicePayment(), payment.intent(),
                payment.charge(), payment.amount(), payment.paidAt());
        events.publishEvent(new MembershipCatalogueEvents.MembershipChanged(attempt.member()));
    }

    // A paid period delivered after external early termination can still have access remaining.
    private void restorePurchaseLock(Attempt attempt) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM stripe_checkout_attempts WHERE member_id=? AND id<>?
                    AND state<>'CLOSED' AND purchase_released_at IS NULL)
                """, Boolean.class, attempt.member(), attempt.id()))) {
            throw error(409, "STRIPE_MEMBERSHIP_CONFLICT");
        }
        jdbc.update("UPDATE stripe_checkout_attempts SET purchase_released_at=NULL WHERE id=? AND purchase_released_at IS NOT NULL",
                attempt.id());
    }

    private Attempt find(String session, String reference) {
        return jdbc.query("""
                SELECT a.id,a.member_id,a.offer_id,a.offer_snapshot,a.stripe_account_id,a.stripe_price_id,
                       a.state,a.stripe_session_id,f.membership_id IS NOT NULL
                FROM stripe_checkout_attempts a LEFT JOIN stripe_initial_fulfillments f ON f.attempt_id=a.id
                WHERE a.stripe_session_id=? OR a.id=?
                ORDER BY CASE WHEN a.stripe_session_id=? THEN 0 ELSE 1 END LIMIT 1
                """, (row, index) -> new Attempt(row.getString(1), row.getLong(2), row.getLong(3), row.getString(4),
                row.getString(5), row.getString(6), row.getString(7), row.getString(8), row.getBoolean(9)),
                session, reference, session).stream().findFirst().orElse(null);
    }

    private void persistInitial(String eventId, String sessionId, Attempt attempt, OfferResponse terms, StripePaidPeriod payment) {
        lockAttempt(attempt.id());
        var current = find(sessionId, attempt.id());
        requireOwner(current, sessionId, attempt.id(), attempt.account());
        if (current.fulfilled()) return;
        long id = createPeriod(attempt, terms, payment);
        jdbc.update("""
                INSERT INTO stripe_initial_fulfillments(attempt_id,membership_id,stripe_event_id,stripe_customer_id,
                    stripe_subscription_id,stripe_invoice_id,stripe_invoice_payment_id,stripe_payment_intent_id,
                    stripe_charge_id,amount_paid,currency,paid_at) VALUES (?,?,?,?,?,?,?,?,?,?,'ron',?)
                """, attempt.id(), id, eventId, payment.customer(), payment.subscription(), payment.invoice(),
                payment.invoicePayment(), payment.intent(), payment.charge(), payment.amount(), payment.paidAt());
        jdbc.update("UPDATE stripe_checkout_attempts SET state='COMPLETE',stripe_session_id=? WHERE id=?", sessionId, attempt.id());
        events.publishEvent(new MembershipCatalogueEvents.MembershipChanged(attempt.member()));
    }

    private void lockAttempt(String attempt) {
        // Acquire SQLite's write lock before reading any state inside the transaction.
        jdbc.update("UPDATE stripe_checkout_attempts SET state=state WHERE id=?", attempt);
    }

    private long createPeriod(Attempt attempt, OfferResponse terms, StripePaidPeriod payment) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM abonamente_clienti WHERE client_id=? AND inceput_la<?
                               AND coalesce(incheiat_la,expira_la)>?)
                """, Boolean.class, attempt.member(), payment.end(), payment.start()))) {
            throw error(409, "STRIPE_MEMBERSHIP_CONFLICT");
        }
        var membership = new AbonamentClient();
        membership.setClient(clients.getReferenceById(attempt.member()));
        membership.setTip(offers.getReferenceById(attempt.offer()));
        membership.setInceputLa(payment.start());
        membership.setExpiraLa(payment.end());
        membership.setCreatLa(System.currentTimeMillis());
        membership.setStare(AbonamentClient.Stare.OPEN);
        membership.setSursa(AbonamentClient.Sursa.STRIPE);
        membership.setTermeni(AbonamentClient.Termeni.CAPTURED);
        membership.setDenumireSnapshot(terms.denumire());
        membership.setBeneficiiSnapshot(terms.beneficii());
        membership.setPretBaniSnapshot(terms.pretBani());
        membership.setMonedaSnapshot(terms.moneda());
        membership.setDurataZileSnapshot(terms.durataZile());
        membership.setEntitlements(new HashSet<>(terms.entitlements()));
        return memberships.saveAndFlush(membership).getId();
    }

    private OfferResponse snapshot(Attempt attempt) {
        try {
            var terms = json.readValue(attempt.snapshot(), OfferResponse.class);
            if (terms == null || terms.id() == null || terms.id() != attempt.offer() || terms.pretBani() == null
                    || terms.pretBani() <= 0 || !"RON".equals(terms.moneda()) || terms.durataZile() == null
                    || terms.durataZile() <= 0 || terms.entitlements() == null || terms.entitlements().isEmpty()) {
                throw error(409, "STRIPE_CHECKOUT_INVALID_SNAPSHOT");
            }
            return terms;
        } catch (JsonProcessingException failure) {
            throw error(409, "STRIPE_CHECKOUT_INVALID_SNAPSHOT");
        }
    }

    private static void requireOwner(Attempt attempt, String sessionId, String reference, String account) {
        if (attempt == null || !attempt.id().equals(reference) || !attempt.account().equals(account)
                || "CLOSED".equals(attempt.state()) || (attempt.session() != null && !attempt.session().equals(sessionId))) {
            throw error(409, "STRIPE_CHECKOUT_OWNERSHIP_MISMATCH");
        }
    }

    private static MembershipException error(int status, String code) { return new MembershipException(status, code); }

    private static boolean validId(String id, String prefix) { return id != null && id.matches(prefix + "[A-Za-z0-9_]+"); }

    private record Attempt(String id, long member, long offer, String snapshot, String account, String price,
            String state, String session, boolean fulfilled) {}
    private record SubscriptionOwner(Attempt attempt, String customer, long initialExpiration, Instant scheduledAt, Instant endedAt) {}
}
