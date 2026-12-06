package com.fitcore.stripe;

import com.fitcore.membership.MembershipException;
import com.fitcore.model.TipAbonament;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.Product;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.ProductCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StripeOfferClient {
    private static final Logger LOG = LoggerFactory.getLogger(StripeOfferClient.class);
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

    boolean verified() { return verified; }

    StripeInitialPayment initialPayment(String sessionId, String attemptId, String priceId, com.fitcore.dto.business.OfferResponse offer) {
        if (!verified) throw new MembershipException(503, "STRIPE_WEBHOOK_UNAVAILABLE");
        try {
            return StripeInitialPayment.verify(client, sessionId, attemptId, priceId, offer);
        } catch (StripeException | com.google.gson.JsonParseException failure) {
            LOG.warn("Stripe initial payment lookup failed for attempt={}", attemptId);
            throw new MembershipException(502, "STRIPE_PAYMENT_LOOKUP_FAILED");
        }
    }

    CheckoutSession createCheckout(String attemptId, String priceId, String origin) {
        if (!verified) throw new MembershipException(503, "CHECKOUT_UNAVAILABLE");
        String returnPage = origin + "/member/membership?checkout=";
        var params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                .setUiMode(SessionCreateParams.UiMode.HOSTED_PAGE)
                .addAllowedPaymentMethodType(SessionCreateParams.AllowedPaymentMethodType.CARD)
                .setAdaptivePricing(SessionCreateParams.AdaptivePricing.builder().setEnabled(false).build())
                .addLineItem(SessionCreateParams.LineItem.builder().setPrice(priceId).setQuantity(1L).build())
                .setClientReferenceId(attemptId).putMetadata("fitcore_checkout_attempt", attemptId)
                .setSubscriptionData(SessionCreateParams.SubscriptionData.builder()
                        .putMetadata("fitcore_checkout_attempt", attemptId).build())
                .setSuccessUrl(returnPage + "returned").setCancelUrl(returnPage + "canceled").build();
        return checkoutSession("create", attemptId, null, () -> client.v1().checkout().sessions().create(params,
                RequestOptions.builder().setIdempotencyKey("fitcore-v2-checkout-" + attemptId).build()));
    }

    CheckoutSession checkoutStatus(String attemptId, String sessionId) {
        if (!verified) throw new MembershipException(503, "CHECKOUT_UNAVAILABLE");
        return checkoutSession("retrieve", attemptId, sessionId, () -> client.v1().checkout().sessions().retrieve(sessionId));
    }

    CheckoutSession expireCheckout(String attemptId, String sessionId) {
        if (!verified) throw new MembershipException(503, "CHECKOUT_UNAVAILABLE");
        return checkoutSession("expire", attemptId, sessionId, () -> {
            try {
                return client.v1().checkout().sessions().expire(sessionId);
            } catch (StripeException failure) {
                // Checkout may have completed or expired after the preceding retrieval.
                Session current = client.v1().checkout().sessions().retrieve(sessionId);
                if (current == null || "open".equals(current.getStatus())) throw failure;
                return current;
            }
        });
    }

    private static CheckoutSession checkoutSession(String operation, String attemptId, String expectedId, SessionRequest request) {
        Session session;
        try {
            session = request.execute();
        } catch (StripeException failure) {
            throw checkoutFailure(operation, attemptId, "sdk_request", failure.getStatusCode());
        } catch (com.google.gson.JsonParseException failure) {
            throw checkoutFailure(operation, attemptId, "sdk_decode", null);
        }
        String failure = invalidSession(session, attemptId, expectedId);
        if (failure != null) throw checkoutFailure(operation, attemptId, failure, null);
        return new CheckoutSession(session.getId(), session.getStatus(), session.getUrl());
    }

    private static String invalidSession(Session session, String attemptId, String expectedId) {
        if (session == null) return "missing_session";
        if (!Boolean.FALSE.equals(session.getLivemode())) return "sandbox_mode";
        if (!"subscription".equals(session.getMode())) return "checkout_mode";
        if (!validId(session.getId(), "cs_test_") || (expectedId != null && !expectedId.equals(session.getId()))) return "session_id";
        if (!attemptId.equals(session.getClientReferenceId())) return "client_reference";
        String status = session.getStatus();
        if (status == null || !Set.of("open", "complete", "expired").contains(status)) return "session_status";
        if ("open".equals(status) && !HostedCheckoutLinks.stripeHosted(session.getUrl(), session.getId())) return "redirect_url";
        return null;
    }

    private static MembershipException checkoutFailure(String operation, String attemptId, String stage, Integer status) {
        LOG.warn("Stripe Checkout response processing failed: operation={} attempt={} stage={} httpStatus={}",
                operation, attemptId, stage, status);
        return new MembershipException(502, "CHECKOUT_PROVIDER_FAILED");
    }

    @FunctionalInterface
    private interface SessionRequest { Session execute() throws StripeException; }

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
    record CheckoutSession(String id, String status, String url) {}
}
