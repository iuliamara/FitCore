package com.fitcore.stripe;

import com.fitcore.membership.MembershipException;
import com.fitcore.model.TipAbonament;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.Product;
import com.stripe.model.Price;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.ProductCreateParams;
import com.stripe.param.ProductUpdateParams;
import com.stripe.param.PriceCreateParams;
import com.stripe.param.PriceUpdateParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.common.EmptyParam;
import com.stripe.param.checkout.SessionCreateParams;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.time.Instant;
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

    Cancellation subscriptionCancellation(String subscriptionId, String customerId, String attemptId, boolean schedule) {
        if (!verified) throw new MembershipException(503, "STRIPE_CANCELLATION_UNAVAILABLE");
        try {
            var subscription = client.v1().subscriptions().retrieve(subscriptionId);
            var confirmed = cancellation(subscription, subscriptionId, customerId, attemptId);
            if (!schedule || confirmed.scheduledAt() != null || confirmed.endedAt() != null) return confirmed;
            var updated = client.v1().subscriptions().update(subscriptionId,
                    SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(true).build(),
                    RequestOptions.builder().setIdempotencyKey("fitcore-v2-cancel-subscription-" + attemptId).build());
            confirmed = cancellation(updated, subscriptionId, customerId, attemptId);
            if (confirmed.scheduledAt() == null && confirmed.endedAt() == null) throw cancellationFailure();
            return confirmed;
        } catch (StripeException | com.google.gson.JsonParseException failure) {
            LOG.warn("Stripe subscription cancellation request failed for attempt={}", attemptId);
            throw cancellationFailure();
        }
    }

    private static Cancellation cancellation(Subscription subscription, String subscriptionId, String customerId, String attemptId) {
        if (subscription == null || !subscriptionId.equals(subscription.getId()) || !customerId.equals(subscription.getCustomer())
                || !Boolean.FALSE.equals(subscription.getLivemode()) || subscription.getMetadata() == null
                || !attemptId.equals(subscription.getMetadata().get("fitcore_checkout_attempt")) || subscription.getStatus() == null) {
            throw cancellationFailure();
        }
        if ("canceled".equals(subscription.getStatus())) return new Cancellation(null, stripeTime(subscription.getEndedAt()));
        if (!Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd())) return new Cancellation(null, null);
        Long scheduled = subscription.getCancelAt();
        if (scheduled == null && subscription.getItems() != null && Boolean.FALSE.equals(subscription.getItems().getHasMore())
                && subscription.getItems().getData() != null && subscription.getItems().getData().size() == 1) {
            scheduled = subscription.getItems().getData().getFirst().getCurrentPeriodEnd();
        }
        return new Cancellation(stripeTime(scheduled), null);
    }

    private static Instant stripeTime(Long seconds) {
        if (seconds == null || seconds <= 0 || seconds > Long.MAX_VALUE / 1000) throw cancellationFailure();
        return Instant.ofEpochSecond(seconds);
    }

    private static MembershipException cancellationFailure() { return new MembershipException(502, "STRIPE_CANCELLATION_FAILED"); }

    record Cancellation(Instant scheduledAt, Instant endedAt) {}

    StripePaidPeriod initialPayment(String sessionId, String attemptId, String priceId, com.fitcore.dto.business.OfferResponse offer) {
        if (!verified) throw new MembershipException(503, "STRIPE_WEBHOOK_UNAVAILABLE");
        try {
            return StripePaidPeriod.verifyInitial(client, sessionId, attemptId, priceId, offer);
        } catch (StripeException | com.google.gson.JsonParseException failure) {
            LOG.warn("Stripe initial payment lookup failed for attempt={}", attemptId);
            throw new MembershipException(502, "STRIPE_PAYMENT_LOOKUP_FAILED");
        }
    }

    StripePaidPeriod renewalPayment(String invoiceId, String subscriptionId, String customer, String attemptId,
            String priceId, com.fitcore.dto.business.OfferResponse offer) {
        if (!verified) throw new MembershipException(503, "STRIPE_WEBHOOK_UNAVAILABLE");
        try {
            return StripePaidPeriod.verifyRenewal(client, invoiceId, subscriptionId, customer, attemptId, priceId, offer);
        } catch (StripeException | com.google.gson.JsonParseException failure) {
            LOG.warn("Stripe renewal payment lookup failed for attempt={}", attemptId);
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
        if (product == null || !Boolean.FALSE.equals(product.getLivemode()) || !validId(product.getId(), "prod_")
                || !matchesPrice(price, product.getId(), offer)) {
            throw new MembershipException(502, "STRIPE_PROVISIONING_FAILED");
        }
        return new Mapping(product.getId(), price.getId());
    }

    String createReplacementPrice(String productId, TipAbonament offer, String operationId) {
        var params = PriceCreateParams.builder().setProduct(productId).setCurrency("ron").setUnitAmount(offer.getPretBani())
                .setRecurring(PriceCreateParams.Recurring.builder().setInterval(PriceCreateParams.Recurring.Interval.DAY)
                        .setIntervalCount(offer.getDurataZile().longValue()).build())
                .putMetadata("fitcore_source", "fitcore_v2").putMetadata("fitcore_operation", operationId).build();
        var price = updateCatalogue("new_price", operationId,
                options -> client.v1().prices().create(params, options));
        if (!matchesPrice(price, productId, offer) || !Boolean.TRUE.equals(price.getActive())) {
            throw catalogueFailure("new_price_response", operationId);
        }
        return price.getId();
    }

    void updateProduct(String productId, String priceId, TipAbonament offer, String operationId) {
        var params = ProductUpdateParams.builder().setName(offer.getDenumire()).setActive(offer.getEsteActiv()).setDefaultPrice(priceId);
        String description = offer.getBeneficii();
        boolean blank = description == null || description.isBlank();
        if (blank) params.setDescription(EmptyParam.EMPTY); else params.setDescription(description);
        var product = updateCatalogue("product", operationId,
                options -> client.v1().products().update(productId, params.build(), options));
        if (product == null || !productId.equals(product.getId()) || !Boolean.FALSE.equals(product.getLivemode())
                || !priceId.equals(product.getDefaultPrice()) || !Objects.equals(offer.getEsteActiv(), product.getActive())
                || !offer.getDenumire().equals(product.getName())
                || !(blank ? product.getDescription() == null || product.getDescription().isBlank() : description.equals(product.getDescription()))) {
            throw catalogueFailure("product_response", operationId);
        }
    }

    void retirePrice(String productId, String priceId, String operationId) {
        var price = updateCatalogue("old_price", operationId,
                options -> client.v1().prices().update(priceId, PriceUpdateParams.builder().setActive(false).build(), options));
        if (price == null || !priceId.equals(price.getId()) || !productId.equals(price.getProduct())
                || !Boolean.FALSE.equals(price.getLivemode()) || !Boolean.FALSE.equals(price.getActive())) {
            throw catalogueFailure("old_price_response", operationId);
        }
    }

    private <T> T updateCatalogue(String stage, String operationId, CatalogueRequest<T> request) {
        if (!verified) throw new MembershipException(503, "STRIPE_PROVISIONING_FAILED");
        try {
            return request.execute(RequestOptions.builder().setIdempotencyKey("fitcore-v2-edit-" + operationId + "-" + stage).build());
        } catch (StripeException | RuntimeException failure) {
            throw catalogueFailure(stage, operationId);
        }
    }

    private static MembershipException catalogueFailure(String stage, String operationId) {
        LOG.warn("Stripe offer synchronization failed: stage={} operation={}", stage, operationId);
        return new MembershipException(502, "STRIPE_OFFER_UPDATE_FAILED");
    }

    @FunctionalInterface
    private interface CatalogueRequest<T> { T execute(RequestOptions options) throws StripeException; }

    private static boolean matchesPrice(Price price, String productId, TipAbonament offer) {
        return price != null && Boolean.FALSE.equals(price.getLivemode()) && validId(price.getId(), "price_")
                && productId.equals(price.getProduct()) && "ron".equals(price.getCurrency())
                && Objects.equals(offer.getPretBani(), price.getUnitAmount()) && price.getRecurring() != null
                && "day".equals(price.getRecurring().getInterval())
                && Objects.equals(offer.getDurataZile().longValue(), price.getRecurring().getIntervalCount());
    }

    private static boolean validId(String id, String prefix) {
        return id != null && id.startsWith(prefix) && id.length() > prefix.length();
    }

    record Mapping(String productId, String priceId) {}
    record CheckoutSession(String id, String status, String url) {}
}
