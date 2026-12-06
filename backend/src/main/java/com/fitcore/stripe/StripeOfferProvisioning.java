package com.fitcore.stripe;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
import com.fitcore.model.TipAbonament;
import com.fitcore.repository.TipAbonamentRepository;
import java.time.Duration;
import java.util.Arrays;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StripeOfferProvisioning {
    private static final long RETRY_WINDOW_MS = Duration.ofHours(23).toMillis();
    private final ObjectProvider<StripeOfferClient> stripe;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final TipAbonamentRepository offers;
    private final ObjectMapper json;

    public StripeOfferProvisioning(ObjectProvider<StripeOfferClient> stripe, JdbcTemplate jdbc,
            TransactionTemplate transactions, TipAbonamentRepository offers, ObjectMapper json) {
        this.stripe = stripe;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.offers = offers;
        this.json = json;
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
                var saved = offers.saveAndFlush(offer);
                jdbc.update("""
                        UPDATE stripe_offer_provisioning SET state='READY', offer_id=?, stripe_product_id=?, stripe_price_id=?
                        WHERE operation_id=?
                        """, saved.getId(), mapping.productId(), mapping.priceId(), operationId);
                return OfferResponse.from(saved);
            });
        } catch (RuntimeException failure) {
            throw new MembershipException(503, "OFFER_PROVISIONING_SAVE_FAILED");
        }
    }

    public void requireLocallyEditable(long offerId) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM stripe_offer_provisioning WHERE offer_id=?)",
                Boolean.class, offerId))) {
            throw new MembershipException(409, "OFFER_STRIPE_MANAGED");
        }
    }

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
        return OfferResponse.from(offers.saveAndFlush(offer));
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
}
