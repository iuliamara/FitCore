package com.fitcore.stripe;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
import com.fitcore.membership.MembershipCatalogueEvents;
import com.fitcore.model.TipAbonament;
import com.fitcore.repository.TipAbonamentRepository;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StripeOfferProvisioning {
    private static final long RETRY_WINDOW_MS = Duration.ofHours(23).toMillis();
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final TipAbonamentRepository offers;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;

    public StripeOfferProvisioning(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc,
            TransactionTemplate transactions, TipAbonamentRepository offers, ObjectMapper json, ApplicationEventPublisher events) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.offers = offers;
        this.json = json;
        this.events = events;
    }

    public OfferResponse create(TipAbonament offer, String operationId) {
        var client = stripe.getIfAvailable();
        if (client == null && operationId == null) return saveLocal(offer);
        if (operationId == null || !operationId.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw new MembershipException(400, "OFFER_OPERATION_REQUIRED");
        }
        var operation = find(operationId);
        if (client == null && operation == null) return saveLocal(offer);
        String terms = terms(offer);
        if (operation == null) {
            if (offer.getDurataZile() > 1095) throw new MembershipException(400, "STRIPE_INTERVAL_UNSUPPORTED");
            jdbc.update("""
                    INSERT INTO stripe_offer_provisioning(operation_id,stripe_account_id,terms_json,created_at)
                    VALUES (?,?,?,?) ON CONFLICT(operation_id) DO NOTHING
                    """, operationId, client.accountId(), terms, System.currentTimeMillis());
            operation = find(operationId);
        }
        if (!operation.terms().equals(terms) || (client != null && !operation.accountId().equals(client.accountId()))) {
            throw new MembershipException(409, "OFFER_OPERATION_CONFLICT");
        }
        if (operation.offerId() != null) return readyOffer(operation.offerId());
        if (client == null) throw new MembershipException(503, "STRIPE_PROVISIONING_FAILED");
        return publish(offer, operationId, operation, client);
    }

    public OfferResponse provisionExisting(long offerId) {
        var client = stripe.getIfAvailable();
        if (client == null || !client.verified()) throw new MembershipException(503, "STRIPE_PROVISIONING_FAILED");
        var reservation = transactions.execute(status -> {
            // Serialize reservation with other requests and catalogue edits before reading the terms.
            lockOffer(offerId);
            if (pendingChange(offerId) != null) throw new MembershipException(409, "OFFER_UPDATE_PENDING");
            var offer = offers.findById(offerId).orElseThrow(StripeOfferProvisioning::missingOffer);
            var operationId = jdbc.queryForList("""
                    SELECT operation_id FROM stripe_offer_provisioning
                    WHERE offer_id=? OR operation_id GLOB ?
                    ORDER BY CASE WHEN offer_id=? THEN 0 ELSE 1 END LIMIT 1
                    """, String.class, offerId, existingPrefix(offerId) + "*", offerId).stream().findFirst().orElse(null);
            String snapshot = terms(offer);
            if (operationId == null) {
                if (!offer.disponibil()) throw new MembershipException(409, "OFFER_UNAVAILABLE");
                if (offer.getDurataZile() > 1095) throw new MembershipException(400, "STRIPE_INTERVAL_UNSUPPORTED");
                // Include a nonce because separate databases can share offer IDs and a Stripe sandbox.
                operationId = existingPrefix(offerId) + UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO stripe_offer_provisioning(operation_id,stripe_account_id,terms_json,created_at)
                        VALUES (?,?,?,?)
                        """, operationId, client.accountId(), snapshot, System.currentTimeMillis());
            }
            var operation = find(operationId);
            if (!operation.accountId().equals(client.accountId())
                    || (operation.offerId() == null && !operation.terms().equals(snapshot))) {
                throw new MembershipException(409, "OFFER_OPERATION_CONFLICT");
            }
            return new Reservation(offer, operationId, operation);
        });
        if (reservation.operation().offerId() != null) return OfferResponse.from(reservation.offer());
        return publish(reservation.offer(), reservation.id(), reservation.operation(), client);
    }

    private OfferResponse publish(TipAbonament offer, String operationId, Operation operation, StripeOfferClient client) {
        // Stripe can prune idempotency keys after 24 hours. Never blindly replay an older pending operation.
        if (System.currentTimeMillis() - operation.createdAt() >= RETRY_WINDOW_MS) {
            throw new MembershipException(409, "OFFER_PROVISIONING_REVIEW");
        }
        var mapping = client.provision(offer, operationId);
        try {
            return transactions.execute(status -> {
                // Acquire the SQLite write lock before reading or publishing a local offer.
                int pending = jdbc.update("UPDATE stripe_offer_provisioning SET state='PENDING' WHERE operation_id=? AND state='PENDING'", operationId);
                if (pending == 0) return readyOffer(find(operationId).offerId());
                boolean existing = offer.getId() != null;
                var saved = existing ? offers.findById(offer.getId())
                        .orElseThrow(() -> new MembershipException(503, "OFFER_PROVISIONING_SAVE_FAILED"))
                        : offers.saveAndFlush(offer);
                if (existing && (!saved.disponibil() || !operation.terms().equals(terms(saved)))) {
                    throw new MembershipException(409, "OFFER_OPERATION_CONFLICT");
                }
                jdbc.update("""
                        UPDATE stripe_offer_provisioning SET state='READY', offer_id=?, stripe_product_id=?, stripe_price_id=?
                        WHERE operation_id=?
                        """, saved.getId(), mapping.productId(), mapping.priceId(), operationId);
                publishCatalogueChange();
                return OfferResponse.from(saved);
            });
        } catch (MembershipException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new MembershipException(503, "OFFER_PROVISIONING_SAVE_FAILED");
        }
    }

    public OfferResponse updateExisting(long offerId, String requestId, Boolean availability, Consumer<TipAbonament> modify) {
        var client = stripe.getIfAvailable();
        var prepared = transactions.execute(status -> prepareUpdate(offerId, requestId, availability, modify, client));
        if (prepared.operation() == null) return OfferResponse.from(prepared.target());
        var operation = prepared.operation();
        if (System.currentTimeMillis() - operation.createdAt() >= RETRY_WINDOW_MS) {
            throw new MembershipException(409, "OFFER_PROVISIONING_REVIEW");
        }
        var mapping = prepared.mapping();
        String price = prepared.priceChanged() ? client.createReplacementPrice(mapping.productId(), prepared.target(), operation.id())
                : operation.previousPrice();
        if (prepared.productChanged()) client.updateProduct(mapping.productId(), price, prepared.target(), operation.id());
        if (prepared.priceChanged()) client.retirePrice(mapping.productId(), operation.previousPrice(), operation.id());
        try {
            return transactions.execute(status -> {
                lockOffer(offerId);
                var offer = offers.findById(offerId).orElseThrow(StripeOfferProvisioning::missingOffer);
                if (findChange(operation.id()).resultingPrice() == null) {
                    modify.accept(offer);
                    offers.saveAndFlush(offer);
                    jdbc.update("UPDATE stripe_offer_provisioning SET stripe_price_id=? WHERE offer_id=?", price, offerId);
                    jdbc.update("UPDATE stripe_offer_changes SET resulting_price_id=? WHERE operation_id=?", price, operation.id());
                    publishCatalogueChange();
                }
                return OfferResponse.from(offer);
            });
        } catch (DataAccessException | TransactionException failure) {
            throw new MembershipException(503, "OFFER_PROVISIONING_SAVE_FAILED");
        }
    }

    private Prepared prepareUpdate(long offerId, String requestId, Boolean availability, Consumer<TipAbonament> modify,
            StripeOfferClient client) {
        lockOffer(offerId);
        var offer = offers.findById(offerId).orElseThrow(StripeOfferProvisioning::missingOffer);
        var mapped = jdbc.query("""
                SELECT stripe_account_id,stripe_product_id,stripe_price_id FROM stripe_offer_provisioning WHERE offer_id=?
                """, (row, index) -> new CatalogueMapping(row.getString(1), row.getString(2), row.getString(3)),
                offerId).stream().findFirst().orElse(null);
        if (mapped == null) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM stripe_offer_provisioning WHERE operation_id GLOB ?)
                    """, Boolean.class, existingPrefix(offerId) + "*"))) {
                throw new MembershipException(409, "OFFER_STRIPE_MANAGED");
            }
            modify.accept(offer);
            var saved = offers.saveAndFlush(offer);
            publishCatalogueChange();
            return unchanged(saved);
        }
        if (client == null || !client.verified() || !mapped.account().equals(client.accountId())) {
            throw new MembershipException(409, "OFFER_STRIPE_ACCOUNT_REQUIRED");
        }
        if (requestId != null && !requestId.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw new MembershipException(400, "OFFER_OPERATION_REQUIRED");
        }
        var target = new TipAbonament();
        org.springframework.beans.BeanUtils.copyProperties(offer, target);
        modify.accept(target);
        String request = availability == null ? terms(target) : availability.toString();
        var replay = requestId == null ? null : findChange(requestId);
        if (replay != null && (replay.offerId() != offerId || !replay.account().equals(mapped.account()) || !replay.request().equals(request))) {
            throw new MembershipException(409, "OFFER_OPERATION_CONFLICT");
        }
        if (replay != null && replay.resultingPrice() != null) return unchanged(offer);
        var pending = pendingChange(offerId);
        if (pending != null && (!pending.request().equals(request) || !pending.account().equals(mapped.account())
                || !pending.previousPrice().equals(mapped.priceId()))) {
            throw new MembershipException(409, "OFFER_UPDATE_PENDING");
        }
        boolean activeChanged = !Objects.equals(target.getEsteActiv(), offer.getEsteActiv());
        boolean termsChanged = !terms(target).equals(terms(offer));
        if (!activeChanged && !termsChanged && pending == null) {
            if (requestId != null) recordChange(requestId, offerId, request, mapped, mapped.priceId());
            return unchanged(offer);
        }
        if (target.getDurataZile() > 1095) throw new MembershipException(400, "STRIPE_INTERVAL_UNSUPPORTED");
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM stripe_checkout_attempts a LEFT JOIN stripe_initial_fulfillments f ON f.attempt_id=a.id
                WHERE a.offer_id=? AND a.state<>'CLOSED' AND f.attempt_id IS NULL)
                """, Boolean.class, offerId))) {
            throw new MembershipException(409, "OFFER_CHECKOUT_PENDING");
        }
        if (pending == null) {
            String id = requestId == null ? UUID.randomUUID().toString() : requestId;
            pending = recordChange(id, offerId, request, mapped, null);
            // A pending synchronization temporarily removes the offer from Checkout.
            publishCatalogueChange();
        } else if (requestId != null && !requestId.equals(pending.id())) {
            throw new MembershipException(409, "OFFER_UPDATE_PENDING");
        }
        boolean priceChanged = !Objects.equals(target.getPretBani(), offer.getPretBani())
                || !Objects.equals(target.getDurataZile(), offer.getDurataZile());
        boolean productChanged = priceChanged || activeChanged || !Objects.equals(target.getDenumire(), offer.getDenumire())
                || !Objects.equals(target.getBeneficii(), offer.getBeneficii());
        return new Prepared(target, mapped, pending, priceChanged, productChanged);
    }

    private Change recordChange(String id, long offerId, String request, CatalogueMapping mapped, String result) {
        long now = System.currentTimeMillis();
        jdbc.update("""
                INSERT INTO stripe_offer_changes(operation_id,offer_id,request_terms,stripe_account_id,previous_price_id,resulting_price_id,created_at)
                VALUES (?,?,?,?,?,?,?)
                """, id, offerId, request, mapped.account(), mapped.priceId(), result, now);
        return new Change(id, offerId, request, mapped.account(), mapped.priceId(), result, now);
    }

    private void lockOffer(long offerId) {
        // SQLite serializes this reservation with Checkout and other catalogue writes.
        if (jdbc.update("UPDATE tipuri_abonament SET id=id WHERE id=?", offerId) == 0) throw missingOffer();
    }

    private static MembershipException missingOffer() { return new MembershipException(404, "NOT_FOUND"); }

    private Change pendingChange(long offerId) {
        return readChange("offer_id=? AND resulting_price_id IS NULL", offerId);
    }

    private Change findChange(String operationId) {
        return readChange("operation_id=?", operationId);
    }

    private Change readChange(String match, Object key) {
        return jdbc.query("""
                SELECT operation_id,offer_id,request_terms,stripe_account_id,previous_price_id,resulting_price_id,created_at
                FROM stripe_offer_changes WHERE
                """ + " " + match, (row, index) -> new Change(row.getString(1), row.getLong(2), row.getString(3),
                row.getString(4), row.getString(5), row.getString(6), row.getLong(7)), key).stream().findFirst().orElse(null);
    }

    private static Prepared unchanged(TipAbonament offer) { return new Prepared(offer, null, null, false, false); }

    private static String existingPrefix(long offerId) { return "existing-offer-" + offerId + "-"; }

    private Operation find(String operationId) {
        return jdbc.query("SELECT stripe_account_id, terms_json, created_at, offer_id FROM stripe_offer_provisioning WHERE operation_id=?",
                (result, row) -> {
                    long offerId = result.getLong(4);
                    boolean pending = result.wasNull();
                    return new Operation(result.getString(1), result.getString(2), result.getLong(3), pending ? null : offerId);
                }, operationId).stream().findFirst().orElse(null);
    }

    private OfferResponse readyOffer(long id) {
        return offers.findById(id).map(OfferResponse::from).orElseThrow();
    }

    private OfferResponse saveLocal(TipAbonament offer) {
        return transactions.execute(status -> {
            var saved = offers.saveAndFlush(offer);
            publishCatalogueChange();
            return OfferResponse.from(saved);
        });
    }

    private void publishCatalogueChange() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { events.publishEvent(new MembershipCatalogueEvents.Changed()); }
        });
    }

    private String terms(TipAbonament offer) {
        try {
            return json.writeValueAsString(Arrays.asList(offer.getDenumire(), offer.getBeneficii(), offer.getPretBani(),
                    offer.getMoneda(), offer.getDurataZile(), offer.getEntitlements().stream().map(Enum::name).sorted().toList()));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Offer terms could not be encoded.", failure);
        }
    }

    private record Operation(String accountId, String terms, long createdAt, Long offerId) {}
    private record Reservation(TipAbonament offer, String id, Operation operation) {}
    private record CatalogueMapping(String account, String productId, String priceId) {}
    private record Change(String id, long offerId, String request, String account, String previousPrice, String resultingPrice, long createdAt) {}
    private record Prepared(TipAbonament target, CatalogueMapping mapping, Change operation, boolean priceChanged, boolean productChanged) {}
}
