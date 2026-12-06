package com.fitcore.stripe;

import com.fitcore.membership.MembershipException;
import com.fitcore.model.TipAbonament;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.Product;
import com.stripe.net.RequestOptions;
import com.stripe.param.ProductCreateParams;
import java.util.Map;
import java.util.Objects;

public class StripeOfferClient {
    private final StripeClient client;
    private final String accountId;
    private volatile boolean verified;

    StripeOfferClient(StripeClient client, String accountId) {
        this.client = client;
        this.accountId = accountId;
    }

    void verifySandbox() {
        StripeSandboxConfiguration.verify(client, accountId);
        verified = true;
    }

    String accountId() {
        return accountId;
    }

    Mapping provision(TipAbonament offer, String operationId) {
        if (!verified) throw new MembershipException(503, "STRIPE_PROVISIONING_FAILED");
        var metadata = Map.of("fitcore_source", "fitcore_v2", "fitcore_operation", operationId);
        // Inline product_data on Price creation cannot carry a Product description.
        var params = ProductCreateParams.builder().setName(offer.getDenumire())
                .putAllMetadata(metadata).addExpand("default_price")
                .setDefaultPriceData(ProductCreateParams.DefaultPriceData.builder()
                        .setCurrency("ron").setUnitAmount(offer.getPretBani()).putAllMetadata(metadata)
                        .setRecurring(ProductCreateParams.DefaultPriceData.Recurring.builder()
                                .setInterval(ProductCreateParams.DefaultPriceData.Recurring.Interval.DAY)
                                .setIntervalCount(offer.getDurataZile().longValue()).build()).build());
        if (offer.getBeneficii() != null && !offer.getBeneficii().isBlank()) {
            params.setDescription(offer.getBeneficii());
        }
        var options = RequestOptions.builder().setIdempotencyKey("fitcore-v2-offer-" + operationId).build();
        Product product;
        try {
            product = client.v1().products().create(params.build(), options);
        } catch (StripeException | RuntimeException failure) {
            throw new MembershipException(502, "STRIPE_PROVISIONING_FAILED");
        }
        var price = product == null ? null : product.getDefaultPriceObject();
        if (price == null || !Boolean.FALSE.equals(product.getLivemode()) || !Boolean.FALSE.equals(price.getLivemode())
                || !validId(product.getId(), "prod_") || !validId(price.getId(), "price_")
                || !product.getId().equals(price.getProduct()) || !"ron".equals(price.getCurrency())
                || !Objects.equals(offer.getPretBani(), price.getUnitAmount()) || price.getRecurring() == null
                || !"day".equals(price.getRecurring().getInterval())
                || !Objects.equals(offer.getDurataZile().longValue(), price.getRecurring().getIntervalCount())) {
            throw new MembershipException(502, "STRIPE_PROVISIONING_FAILED");
        }
        return new Mapping(product.getId(), price.getId());
    }

    private static boolean validId(String id, String prefix) {
        return id != null && id.startsWith(prefix) && id.length() > prefix.length();
    }

    record Mapping(String productId, String priceId) {}
}
