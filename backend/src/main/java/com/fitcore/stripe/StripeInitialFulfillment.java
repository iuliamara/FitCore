package com.fitcore.stripe;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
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
import java.util.HashSet;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class StripeInitialFulfillment {
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ClientRepository clients;
    private final TipAbonamentRepository offers;
    private final AbonamentClientRepository memberships;
    private final ObjectMapper json;
    private final String secret;

    StripeInitialFulfillment(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc, TransactionTemplate transactions,
            ClientRepository clients, TipAbonamentRepository offers, AbonamentClientRepository memberships, ObjectMapper json,
            @Value("${fitcore.stripe.webhook-secret}") String secret) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.clients = clients;
        this.offers = offers;
        this.memberships = memberships;
        this.json = json;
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
        if (!"checkout.session.completed".equals(event.getType())) return;
        if (event.getData() == null || event.getDataObjectDeserializer().getRawJson() == null) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        String sessionId;
        String reference;
        try {
            // Only stable identity fields come from the event envelope. All payment data comes from the pinned SDK API.
            var data = json.readTree(event.getDataObjectDeserializer().getRawJson());
            sessionId = data.path("id").asText("");
            reference = data.path("client_reference_id").asText("");
            if (!"checkout.session".equals(data.path("object").asText()) || !sessionId.matches("cs_test_[A-Za-z0-9_]+")
                    || event.getId() == null || !event.getId().matches("evt_[A-Za-z0-9_]+")) {
                throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
            }
        } catch (JsonProcessingException failure) {
            throw error(400, "STRIPE_WEBHOOK_INVALID_EVENT");
        }
        var attempt = find(sessionId, reference);
        if (attempt == null) return; // A sandbox can also contain Checkout Sessions from other applications.
        requireOwner(attempt, sessionId, reference, client.accountId());
        if (attempt.fulfilled()) return;
        var snapshot = snapshot(attempt);
        var payment = client.initialPayment(sessionId, attempt.id(), attempt.price(), snapshot);
        transactions.executeWithoutResult(status -> persist(event.getId(), sessionId, attempt, snapshot, payment));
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

    private void persist(String eventId, String sessionId, Attempt attempt, OfferResponse terms, StripeInitialPayment payment) {
        // SQLite serializes this write with Checkout and local membership writes, before any reads in the transaction.
        jdbc.update("UPDATE stripe_checkout_attempts SET state=state WHERE id=?", attempt.id());
        var current = find(sessionId, attempt.id());
        requireOwner(current, sessionId, attempt.id(), attempt.account());
        if (current.fulfilled()) return;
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
        long id = memberships.saveAndFlush(membership).getId();
        jdbc.update("""
                INSERT INTO stripe_initial_fulfillments(attempt_id,membership_id,stripe_event_id,stripe_customer_id,
                    stripe_subscription_id,stripe_invoice_id,stripe_invoice_payment_id,stripe_payment_intent_id,
                    stripe_charge_id,amount_paid,currency,paid_at) VALUES (?,?,?,?,?,?,?,?,?,?,'ron',?)
                """, attempt.id(), id, eventId, payment.customer(), payment.subscription(), payment.invoice(),
                payment.invoicePayment(), payment.intent(), payment.charge(), payment.amount(), payment.paidAt());
        jdbc.update("UPDATE stripe_checkout_attempts SET state='COMPLETE',stripe_session_id=? WHERE id=?", sessionId, attempt.id());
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

    private record Attempt(String id, long member, long offer, String snapshot, String account, String price,
            String state, String session, boolean fulfilled) {}
}
