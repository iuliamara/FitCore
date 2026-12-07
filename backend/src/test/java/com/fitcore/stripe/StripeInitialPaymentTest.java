package com.fitcore.stripe;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipException;
import com.fitcore.model.Entitlement;
import com.stripe.StripeClient;
import com.stripe.net.HttpClient;
import com.stripe.net.HttpHeaders;
import com.stripe.net.StripeRequest;
import com.stripe.net.StripeResponse;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StripeInitialPaymentTest {
    private static final String SESSION = "/v1/checkout/sessions/cs_test_Fixture";
    private static final String SUBSCRIPTION = "/v1/subscriptions/sub_Fixture";
    private static final String INVOICE = "/v1/invoices/in_Fixture";
    private static final String PAYMENTS = "/v1/invoice_payments";
    private static final String INTENT = "/v1/payment_intents/pi_Fixture";
    private static final OfferResponse TERMS = new OfferResponse(1L, "Fixture", 1999L, "RON", 30,
            "Fixture terms", Set.of(Entitlement.GYM_ACCESS), true, true, false, null);
    private static final Map<String, String> RESPONSES = Map.of(
        SESSION, """
            {"id":"cs_test_Fixture","object":"checkout.session","mode":"subscription","status":"complete",
             "payment_status":"paid","livemode":false,"client_reference_id":"operation","currency":"ron",
             "amount_subtotal":1999,"amount_total":1999,"customer":"cus_Fixture","subscription":"sub_Fixture","invoice":"in_Fixture",
             "metadata":{"fitcore_checkout_attempt":"operation"}}
            """,
        SUBSCRIPTION, """
            {"id":"sub_Fixture","object":"subscription","customer":"cus_Fixture","status":"active","livemode":false,
             "latest_invoice":"in_Fixture","metadata":{"fitcore_checkout_attempt":"operation"},
             "items":{"object":"list","has_more":false,"data":[{"id":"si_Fixture","object":"subscription_item",
             "subscription":"sub_Fixture","quantity":1,"current_period_start":1796551200,"current_period_end":1799143200,
             "price":{"id":"price_Fixture","object":"price","type":"recurring","currency":"ron","livemode":false,
                       "unit_amount":1999,"recurring":{"interval":"day","interval_count":30,"usage_type":"licensed"}}}]}}
            """,
        INVOICE, """
            {"id":"in_Fixture","object":"invoice","customer":"cus_Fixture","currency":"ron","status":"paid","livemode":false,
             "billing_reason":"subscription_create","collection_method":"charge_automatically","amount_due":1999,"amount_paid":1999,
             "amount_paid_off_stripe":0,"amount_remaining":0,"total":1999,
             "parent":{"type":"subscription_details","subscription_details":{"subscription":"sub_Fixture"}},
             "lines":{"object":"list","has_more":false,"data":[{"id":"il_Fixture","object":"line_item","livemode":false,
             "amount":1999,"currency":"ron","quantity":1,"period":{"start":1796551200,"end":1799143200},
             "pricing":{"type":"price_details","price_details":{"price":"price_Fixture"}},
             "parent":{"type":"subscription_item_details","subscription_item_details":{"proration":false,
             "subscription":"sub_Fixture","subscription_item":"si_Fixture"}}}]}}
            """,
        PAYMENTS, """
            {"object":"list","has_more":false,"data":[{"id":"inpay_Fixture","object":"invoice_payment",
             "livemode":false,"invoice":"in_Fixture","status":"paid","currency":"ron","amount_paid":1999,
             "status_transitions":{"paid_at":1796551204},
             "payment":{"type":"payment_intent","payment_intent":"pi_Fixture"}}]}
            """,
        INTENT, """
            {"id":"pi_Fixture","object":"payment_intent","livemode":false,"customer":"cus_Fixture","status":"succeeded",
             "currency":"ron","amount":1999,"amount_received":1999,"latest_charge":{"id":"ch_Fixture","object":"charge",
             "livemode":false,"payment_intent":"pi_Fixture","customer":"cus_Fixture","currency":"ron","paid":true,
             "captured":true,"amount_captured":1999,"amount_refunded":0,"payment_method_details":{"type":"card"}}}
            """);

    @Test
    void verifiesCapturedCardPaymentAndUsesThePaidInvoicePeriod() throws Exception {
        var client = client(Map.of());
        var paid = verify(client);
        assertThat(paid.amount()).isEqualTo(1999L);
        assertThat(paid.start()).isEqualTo(1796551200000L);
        assertThat(paid.end()).isEqualTo(1799143200000L);
        assertThat(paid.invoicePayment()).isEqualTo("inpay_Fixture");
    }

    @Test
    void acceptsAnOmittedLineSubscriptionWhenTheInvoiceAndItemBothIdentifyIt() throws Exception {
        var client = client(Map.of(INVOICE, json -> json.replace("\"subscription\":\"sub_Fixture\",\"subscription_item\"", "\"subscription_item\"")));
        assertThat(verify(client).subscription()).isEqualTo("sub_Fixture");
    }

    @ParameterizedTest
    @ValueSource(strings = {"unpaid", "price", "out_of_band", "period", "invoice", "capture", "customer"})
    void rejectsUnverifiedPaymentEvidence(String mismatch) throws Exception {
        var overrides = switch (mismatch) {
            case "unpaid" -> Map.<String, UnaryOperator<String>>of(SESSION, json -> json.replace("\"payment_status\":\"paid\"", "\"payment_status\":\"unpaid\""));
            case "price" -> Map.<String, UnaryOperator<String>>of(SUBSCRIPTION, json -> json.replace("price_Fixture", "price_Different"));
            case "out_of_band" -> Map.<String, UnaryOperator<String>>of(INVOICE, json -> json.replace("\"amount_paid_off_stripe\":0", "\"amount_paid_off_stripe\":1999"));
            case "period" -> Map.<String, UnaryOperator<String>>of(INVOICE, json -> json.replace("1799143200", "1799143201"));
            case "invoice" -> Map.<String, UnaryOperator<String>>of(PAYMENTS, json -> json.replace("in_Fixture", "in_Different"));
            case "capture" -> Map.<String, UnaryOperator<String>>of(INTENT, json -> json.replace("\"captured\":true", "\"captured\":false"));
            case "customer" -> Map.<String, UnaryOperator<String>>of(INTENT, json -> json.replace("cus_Fixture", "cus_Different"));
            default -> throw new AssertionError(mismatch);
        };
        var client = client(overrides);
        assertThatThrownBy(() -> verify(client)).isInstanceOf(MembershipException.class).hasMessage("STRIPE_PAYMENT_NOT_VERIFIED");
    }

    @Test
    void verifiesHistoricalRenewalFromInvoiceDatesAfterTheSubscriptionHasAdvancedOrEnded() throws Exception {
        var client = client(Map.of(
                INVOICE, body -> body.replace("subscription_create", "subscription_cycle"),
                SUBSCRIPTION, body -> body.replace("\"status\":\"active\"", "\"status\":\"canceled\"")
                        .replace("1796551200", "1801735200").replace("1799143200", "1804327200")));
        var paid = verifyRenewal(client);
        assertThat(paid.start()).isEqualTo(1796551200000L);
        assertThat(paid.end()).isEqualTo(1799143200000L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unpaid", "manual", "price", "capture", "amount", "currency", "period", "reason", "live", "customer"})
    void rejectsRenewalWithoutMatchingCapturedPaymentEvidence(String defect) throws Exception {
        UnaryOperator<String> invoice = body -> body.replace("subscription_create", "subscription_cycle");
        var changes = new java.util.HashMap<String, UnaryOperator<String>>();
        changes.put(INVOICE, invoice);
        switch (defect) {
            case "unpaid" -> changes.put(INVOICE, body -> invoice.apply(body).replace("\"status\":\"paid\"", "\"status\":\"open\""));
            case "manual" -> changes.put(INVOICE, body -> invoice.apply(body).replace("\"amount_paid_off_stripe\":0", "\"amount_paid_off_stripe\":1999"));
            case "price" -> changes.put(INVOICE, body -> invoice.apply(body).replace("price_Fixture", "price_New"));
            case "capture" -> changes.put(INTENT, body -> body.replace("\"captured\":true", "\"captured\":false"));
            case "amount" -> changes.put(PAYMENTS, body -> body.replace("\"amount_paid\":1999", "\"amount_paid\":2000"));
            case "currency" -> changes.put(PAYMENTS, body -> body.replace("\"currency\":\"ron\"", "\"currency\":\"eur\""));
            case "period" -> changes.put(INVOICE, body -> invoice.apply(body).replace("1799143200", "1799143201"));
            case "reason" -> changes.remove(INVOICE);
            case "live" -> changes.put(INVOICE, body -> invoice.apply(body).replace("\"livemode\":false", "\"livemode\":true"));
            case "customer" -> changes.put(INTENT, body -> body.replace("cus_Fixture", "cus_Other"));
            default -> throw new AssertionError(defect);
        }
        var provider = client(changes);
        assertThatThrownBy(() -> verifyRenewal(provider)).isInstanceOf(MembershipException.class)
                .hasMessage("STRIPE_PAYMENT_NOT_VERIFIED");
    }

    private static StripePaidPeriod verifyRenewal(StripeClient client) throws Exception {
        return StripePaidPeriod.verifyRenewal(client, "in_Fixture", "sub_Fixture", "cus_Fixture", "operation", "price_Fixture", TERMS);
    }

    private static StripePaidPeriod verify(StripeClient client) throws Exception {
        return StripePaidPeriod.verifyInitial(client, "cs_test_Fixture", "operation", "price_Fixture", TERMS);
    }

    private static StripeClient client(Map<String, UnaryOperator<String>> changes) throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            assertThat(request.headers().firstValue("Stripe-Version")).contains("2026-11-18.endive");
            String path = request.url().getPath();
            String body = RESPONSES.get(path);
            assertThat(body).as("Stripe path %s", path).isNotNull();
            return new StripeResponse(200, HttpHeaders.of(Map.of()), changes.getOrDefault(path, UnaryOperator.identity()).apply(body));
        }).when(http).request(any());
        return StripeClient.builder().setApiKey("sk_test_SyntheticInitialPayment").setHttpClient(http).setMaxNetworkRetries(0).build();
    }
}
