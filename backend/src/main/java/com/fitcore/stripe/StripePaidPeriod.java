package com.fitcore.stripe;

import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.SubscriptionItem;
import com.stripe.model.StripeCollection;
import com.stripe.model.checkout.Session;
import com.stripe.param.InvoicePaymentListParams;
import com.stripe.param.InvoiceRetrieveParams;
import com.stripe.param.PaymentIntentRetrieveParams;
import java.time.Duration;
import java.util.Objects;

record StripePaidPeriod(String customer, String subscription, String invoice, String invoicePayment,
        String intent, String charge, long amount, long paidAt, long start, long end) {

    static StripePaidPeriod verifyInitial(StripeClient client, String sessionId, String attemptId, String priceId,
            OfferResponse offer) throws StripeException {
        long amount = offer.pretBani();
        Session session = client.v1().checkout().sessions().retrieve(sessionId);
        require(session != null && sessionId.equals(session.getId()) && sandbox(session.getLivemode())
                && "subscription".equals(session.getMode()) && "complete".equals(session.getStatus())
                && "paid".equals(session.getPaymentStatus()) && attemptId.equals(session.getClientReferenceId())
                && session.getMetadata() != null && attemptId.equals(session.getMetadata().get("fitcore_checkout_attempt"))
                && "ron".equals(session.getCurrency()) && eq(amount, session.getAmountSubtotal()) && eq(amount, session.getAmountTotal()));
        String customer = id(session.getCustomer(), "cus_");
        String subscriptionId = id(session.getSubscription(), "sub_");
        String invoiceId = id(session.getInvoice(), "in_");

        var item = verifySubscription(client, subscriptionId, customer, attemptId, priceId, offer, true);
        return verifyInvoice(client, invoiceId, customer, subscriptionId, priceId, offer, item, "subscription_create");
    }

    static StripePaidPeriod verifyRenewal(StripeClient client, String invoiceId, String subscriptionId, String customer,
            String attemptId, String priceId, OfferResponse offer) throws StripeException {
        var item = verifySubscription(client, subscriptionId, customer, attemptId, priceId, offer, false);
        return verifyInvoice(client, invoiceId, customer, subscriptionId, priceId, offer, item, "subscription_cycle");
    }

    private static SubscriptionItem verifySubscription(StripeClient client, String subscriptionId, String customer,
            String attemptId, String priceId, OfferResponse offer, boolean initial) throws StripeException {
        var subscription = client.v1().subscriptions().retrieve(subscriptionId);
        require(subscription != null && subscriptionId.equals(subscription.getId()) && sandbox(subscription.getLivemode())
                && customer.equals(subscription.getCustomer()) && (!initial || "active".equals(subscription.getStatus()))
                && subscription.getMetadata() != null && attemptId.equals(subscription.getMetadata().get("fitcore_checkout_attempt")));
        var item = only(subscription.getItems());
        var price = item.getPrice();
        require(subscriptionId.equals(item.getSubscription()) && eq(1, item.getQuantity()) && price != null
                && priceId.equals(price.getId()) && sandbox(price.getLivemode()) && "ron".equals(price.getCurrency())
                && eq(offer.pretBani(), price.getUnitAmount()) && "recurring".equals(price.getType()) && price.getRecurring() != null
                && "day".equals(price.getRecurring().getInterval()) && "licensed".equals(price.getRecurring().getUsageType())
                && eq(offer.durataZile(), price.getRecurring().getIntervalCount()));

        return item;
    }

    private static StripePaidPeriod verifyInvoice(StripeClient client, String invoiceId, String customer, String subscriptionId,
            String priceId, OfferResponse offer, SubscriptionItem item, String reason) throws StripeException {
        long amount = offer.pretBani();
        var invoice = client.v1().invoices().retrieve(invoiceId,
                InvoiceRetrieveParams.builder().addExpand("amount_paid_off_stripe").build());
        var parent = invoice == null ? null : invoice.getParent();
        require(invoice != null && invoiceId.equals(invoice.getId()) && sandbox(invoice.getLivemode()) && customer.equals(invoice.getCustomer())
                && parent != null && "subscription_details".equals(parent.getType()) && parent.getSubscriptionDetails() != null
                && subscriptionId.equals(parent.getSubscriptionDetails().getSubscription())
                && reason.equals(invoice.getBillingReason()) && "charge_automatically".equals(invoice.getCollectionMethod())
                && "paid".equals(invoice.getStatus()) && "ron".equals(invoice.getCurrency())
                && eq(amount, invoice.getTotal()) && eq(amount, invoice.getAmountDue()) && eq(amount, invoice.getAmountPaid())
                && eq(0, invoice.getAmountPaidOffStripe()) && eq(0, invoice.getAmountRemaining()));
        var line = only(invoice.getLines());
        var lineParent = line.getParent();
        var details = lineParent == null ? null : lineParent.getSubscriptionItemDetails();
        require(lineParent != null && "subscription_item_details".equals(lineParent.getType())
                && details != null && sandbox(line.getLivemode()) && Boolean.FALSE.equals(details.getProration())
                && (details.getSubscription() == null || subscriptionId.equals(details.getSubscription()))
                && id(item.getId(), "si_").equals(details.getSubscriptionItem())
                && "ron".equals(line.getCurrency()) && eq(amount, line.getAmount()) && eq(1, line.getQuantity())
                && line.getPricing() != null && line.getPricing().getPriceDetails() != null
                && priceId.equals(line.getPricing().getPriceDetails().getPrice()) && line.getPeriod() != null);
        long start = millis(line.getPeriod().getStart());
        long end = millis(line.getPeriod().getEnd());
        require(end - start == Duration.ofDays(offer.durataZile()).toMillis());
        // A renewal can arrive after Stripe has already moved the item into a newer cycle.
        if ("subscription_create".equals(reason)) {
            boolean current = Objects.equals(line.getPeriod().getStart(), item.getCurrentPeriodStart())
                    && Objects.equals(line.getPeriod().getEnd(), item.getCurrentPeriodEnd());
            require(current || (item.getCurrentPeriodStart() != null && item.getCurrentPeriodStart() >= line.getPeriod().getEnd()));
        }

        var payments = client.v1().invoicePayments().list(InvoicePaymentListParams.builder()
                .setInvoice(invoiceId).setLimit(100L).build());
        require(payments != null && Boolean.FALSE.equals(payments.getHasMore()) && payments.getData() != null);
        var paid = payments.getData().stream().filter(entry -> "paid".equals(entry.getStatus())).toList();
        require(paid.size() == 1);
        var payment = paid.getFirst();
        require(invoiceId.equals(payment.getInvoice()) && sandbox(payment.getLivemode()) && "ron".equals(payment.getCurrency())
                && eq(amount, payment.getAmountPaid()) && payment.getPayment() != null
                && "payment_intent".equals(payment.getPayment().getType()) && payment.getStatusTransitions() != null);
        long paidAt = millis(payment.getStatusTransitions().getPaidAt());
        require(paidAt < end);
        String intentId = id(payment.getPayment().getPaymentIntent(), "pi_");
        var intent = client.v1().paymentIntents().retrieve(intentId,
                PaymentIntentRetrieveParams.builder().addExpand("latest_charge").build());
        var charge = intent == null ? null : intent.getLatestChargeObject();
        require(intent != null && intentId.equals(intent.getId()) && sandbox(intent.getLivemode()) && customer.equals(intent.getCustomer())
                && "succeeded".equals(intent.getStatus()) && "ron".equals(intent.getCurrency())
                && eq(amount, intent.getAmount()) && eq(amount, intent.getAmountReceived())
                && charge != null && sandbox(charge.getLivemode()) && intentId.equals(charge.getPaymentIntent())
                && customer.equals(charge.getCustomer()) && "ron".equals(charge.getCurrency())
                && Boolean.TRUE.equals(charge.getPaid()) && Boolean.TRUE.equals(charge.getCaptured())
                && eq(amount, charge.getAmountCaptured()) && eq(0, charge.getAmountRefunded())
                && charge.getPaymentMethodDetails() != null && "card".equals(charge.getPaymentMethodDetails().getType()));
        return new StripePaidPeriod(customer, subscriptionId, invoiceId, id(payment.getId(), "inpay_"),
                intentId, id(charge.getId(), "ch_"), amount, paidAt, start, end);
    }

    private static <T extends com.stripe.model.HasId> T only(StripeCollection<T> listed) {
        require(listed != null && Boolean.FALSE.equals(listed.getHasMore()) && listed.getData() != null && listed.getData().size() == 1);
        return listed.getData().getFirst();
    }

    private static long millis(Long seconds) {
        require(seconds != null && seconds > 0 && seconds <= Long.MAX_VALUE / 1000);
        return seconds * 1000;
    }

    private static String id(String value, String prefix) {
        require(value != null && value.startsWith(prefix) && value.substring(prefix.length()).matches("[A-Za-z0-9_]+"));
        return value;
    }

    private static boolean eq(long expected, Long actual) { return actual != null && expected == actual; }
    private static boolean sandbox(Boolean live) { return Boolean.FALSE.equals(live); }
    private static void require(boolean valid) {
        if (!valid) throw new MembershipException(409, "STRIPE_PAYMENT_NOT_VERIFIED");
    }
}
