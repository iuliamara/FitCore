package com.fitcore.stripe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stripe.StripeClient;
import com.stripe.exception.ApiConnectionException;
import com.stripe.net.ApiResource.RequestMethod;
import com.stripe.net.HttpClient;
import com.stripe.net.HttpHeaders;
import com.stripe.net.StripeRequest;
import com.stripe.net.StripeResponse;
import com.fitcore.model.TipAbonament;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class StripeSandboxConfigurationTest {
    private static final String ACCOUNT = "acct_ExampleSandbox";
    private static final String KEY = "sk_test_SyntheticKey";
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(StripeSandboxConfiguration.class);

    @Test
    void disabledStartupDoesNotRegisterAVerifierEvenWithAnInvalidKey() {
        context.run(application -> assertThat(application).hasNotFailed().doesNotHaveBean(ApplicationRunner.class));
        context.withPropertyValues("fitcore.stripe.enabled=false", "fitcore.stripe.secret-key=sk_live_Invalid")
                .run(application -> assertThat(application).hasNotFailed().doesNotHaveBean(ApplicationRunner.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {KEY, "rk_test_SyntheticKey"})
    void enabledConfigurationRegistersTheStartupVerifier(String key) {
        context.withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("FITCORE_STRIPE_ENABLED=true", "FITCORE_STRIPE_SECRET_KEY=" + key,
                        "FITCORE_STRIPE_ACCOUNT_ID=" + ACCOUNT)
                .run(application -> assertThat(application).hasNotFailed().hasSingleBean(ApplicationRunner.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fitcore.stripe.account-id=" + ACCOUNT, "fitcore.stripe.secret-key=" + KEY})
    void enabledStartupRequiresBothCredentials(String onlyProperty) {
        context.withPropertyValues("fitcore.stripe.enabled=true", onlyProperty)
                .run(application -> assertThat(application.getStartupFailure())
                        .hasRootCauseMessage("Stripe sandbox requires FITCORE_STRIPE_SECRET_KEY and FITCORE_STRIPE_ACCOUNT_ID."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"pk_test_NotSecret", "sk_test_", "sk_test_Bad Key", "invalid", "sk_test_${unresolved}"})
    void enabledStartupRejectsInvalidTestKeyFormat(String key) {
        context.withPropertyValues("fitcore.stripe.enabled=true", "fitcore.stripe.secret-key=" + key,
                        "fitcore.stripe.account-id=" + ACCOUNT)
                .run(application -> assertThat(application.getStartupFailure())
                        .hasRootCauseMessage("FITCORE_STRIPE_SECRET_KEY must be a Stripe test secret or restricted key."));
    }

    @Test
    void enabledStartupRejectsInvalidAccountFormat() {
        context.withPropertyValues("fitcore.stripe.enabled=true", "fitcore.stripe.secret-key=" + KEY,
                        "fitcore.stripe.account-id=invalid-account")
                .run(application -> assertThat(application.getStartupFailure())
                        .hasRootCauseMessage("FITCORE_STRIPE_ACCOUNT_ID must be a Stripe account ID beginning with acct_."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sk_live_SyntheticKey", "rk_live_SyntheticKey"})
    void enabledStartupRejectsLiveKeysBeforeAnyRequests(String key) {
        context.withPropertyValues("fitcore.stripe.enabled=true", "fitcore.stripe.secret-key=" + key,
                        "fitcore.stripe.account-id=" + ACCOUNT)
                .run(application -> assertThat(application.getStartupFailure())
                        .hasRootCauseMessage("Stripe sandbox refuses live-mode credentials."));
    }

    @Test
    void verifiesTheCredentialOwnerAndBalanceUsingOnlyGetRequests() throws Exception {
        List<String> paths = new ArrayList<>();
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            assertThat(request.method()).isEqualTo(RequestMethod.GET);
            assertThat(request.url().getHost()).isEqualTo("api.stripe.com");
            assertThat(request.headers().firstValue("Stripe-Account")).isEmpty();
            assertThat(request.headers().firstValue("Stripe-Version")).contains("2026-11-18.endive");
            String path = request.url().getPath();
            paths.add(path);
            return switch (path) {
                case "/v1/account" -> accountResponse(ACCOUNT);
                case "/v1/balance" -> response(200, "{\"object\":\"balance\",\"livemode\":false}");
                default -> throw new AssertionError("Unexpected Stripe route");
            };
        }).when(http).request(any());

        StripeSandboxConfiguration.verify(client(http), ACCOUNT);

        assertThat(paths).containsExactly("/v1/account", "/v1/balance");
    }

    @Test
    void mismatchedAccountStopsBeforeBalanceWithoutExposingEitherId() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> accountResponse("acct_OtherSandbox")).when(http).request(any());

        assertThatThrownBy(() -> StripeSandboxConfiguration.verify(client(http), ACCOUNT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("belongs to a different account")
                .hasMessageNotContaining(ACCOUNT).hasMessageNotContaining("acct_OtherSandbox").hasNoCause();
        verify(http, times(1)).request(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "true")
    void balanceMustExplicitlyConfirmTestMode(String livemode) throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        String balance = livemode == null ? "{\"object\":\"balance\"}"
                : "{\"object\":\"balance\",\"livemode\":" + livemode + "}";
        doAnswer(call -> accountResponse(ACCOUNT)).doReturn(response(200, balance)).when(http).request(any());

        assertThatThrownBy(() -> StripeSandboxConfiguration.verify(client(http), ACCOUNT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("did not confirm test mode");
    }

    @Test
    void providerConnectionFailureIsSanitized() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doThrow(new ApiConnectionException("Underlying details " + KEY)).when(http).request(any());

        assertThatThrownBy(() -> StripeSandboxConfiguration.verify(client(http), ACCOUNT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Stripe sandbox is unreachable")
                .hasMessageNotContaining(KEY).hasNoCause();
    }

    @Test
    void rejectedCredentialDoesNotExposeProviderErrorDetails() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doReturn(response(401, "{\"error\":{\"message\":\"Invalid credential " + KEY + "\"}}"))
                .when(http).request(any());

        assertThatThrownBy(() -> StripeSandboxConfiguration.verify(client(http), ACCOUNT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("denied access")
                .hasMessageNotContaining(KEY).hasNoCause();
    }

    @Test
    void provisionsProductAndExactDailyPriceInOneSdkRequest() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        String operation = "23a98251-c037-4f4a-ab07-3fd34891a1ab";
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            return switch (request.url().getPath()) {
                case "/v1/account" -> accountResponse(ACCOUNT);
                case "/v1/balance" -> response(200, "{\"object\":\"balance\",\"livemode\":false}");
                case "/v1/products" -> {
                    assertThat(request.method()).isEqualTo(RequestMethod.POST);
                    assertThat(request.headers().firstValue("Idempotency-Key")).contains("fitcore-v2-offer-" + operation);
                    String params = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(request.params());
                    assertThat(params).contains("\"name\":\"Day plan\"", "\"description\":\"Group sessions\"",
                            "\"default_price_data\":", "\"currency\":\"ron\"", "\"unit_amount\":1999",
                            "\"interval\":\"day\"", "\"interval_count\":30", "\"fitcore_source\":\"fitcore_v2\"",
                            "\"fitcore_operation\":\"" + operation + "\"");
                    yield response(200, """
                            {"id":"prod_Synthetic","object":"product","livemode":false,
                             "default_price":{"id":"price_Synthetic","object":"price","livemode":false,
                             "product":"prod_Synthetic","currency":"ron","unit_amount":1999,
                             "recurring":{"interval":"day","interval_count":30}}}
                            """);
                }
                default -> throw new AssertionError("Unexpected Stripe route");
            };
        }).when(http).request(any());
        var catalog = new StripeOfferClient(client(http), ACCOUNT);
        catalog.verifySandbox();
        var offer = new TipAbonament();
        offer.setDenumire("Day plan");
        offer.setBeneficii("Group sessions");
        offer.setPretBani(1999L);
        offer.setDurataZile(30);
        assertThat(catalog.provision(offer, operation)).isEqualTo(new StripeOfferClient.Mapping("prod_Synthetic", "price_Synthetic"));
        verify(http, times(3)).request(any());
    }

    @Test
    void schedulesPeriodEndCancellationAndRecoversAnAlreadyScheduledOrTerminatedSubscription() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        String attempt = "6b83159b-aafc-47b6-a89a-7890b88e4660";
        int[] reads = {0};
        String subscription = """
                {"id":"sub_Fixture","object":"subscription","livemode":false,"customer":"cus_Fixture",
                 "metadata":{"fitcore_checkout_attempt":"%s"},%s}
                """;
        String scheduled = """
                "status":"active","cancel_at_period_end":true,"items":{"has_more":false,
                "data":[{"current_period_end":1924992000}]}
                """;
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            return switch (request.url().getPath()) {
                case "/v1/account" -> accountResponse(ACCOUNT);
                case "/v1/balance" -> response(200, "{\"object\":\"balance\",\"livemode\":false}");
                case "/v1/subscriptions/sub_Fixture" -> {
                    if (request.method() == RequestMethod.POST) {
                        assertThat(request.headers().firstValue("Idempotency-Key"))
                                .contains("fitcore-v2-cancel-subscription-" + attempt);
                        assertThat(request.params()).isEqualTo(Map.of("cancel_at_period_end", true));
                        yield response(200, subscription.formatted(attempt, scheduled));
                    }
                    assertThat(request.method()).isEqualTo(RequestMethod.GET);
                    String fields = switch (++reads[0]) {
                        case 1 -> "\"status\":\"active\",\"cancel_at_period_end\":false";
                        case 2 -> scheduled;
                        default -> "\"status\":\"canceled\",\"canceled_at\":1922000000,\"ended_at\":1924992000";
                    };
                    yield response(200, subscription.formatted(attempt, fields));
                }
                default -> throw new AssertionError("Unexpected Stripe route");
            };
        }).when(http).request(any());
        var catalog = new StripeOfferClient(client(http), ACCOUNT);
        catalog.verifySandbox();
        var boundary = java.time.Instant.ofEpochSecond(1924992000);
        var expected = new StripeOfferClient.Cancellation(boundary, null);
        assertThat(catalog.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true)).isEqualTo(expected);
        assertThat(catalog.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true)).isEqualTo(expected);
        assertThat(catalog.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, false))
                .isEqualTo(new StripeOfferClient.Cancellation(null, boundary));
        verify(http, times(6)).request(any());
    }

    @Test
    void createsHostedEndiveCheckoutUsingOnlyStoredPriceAndCard() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        String attempt = "6b83159b-aafc-47b6-a89a-7890b88e4660";
        String hosted = "https://checkout.stripe.com/g/pay/cs_test_Synthetic#fidSynthetic%2Fopaque|state";
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            return switch (request.url().getPath()) {
                case "/v1/account" -> accountResponse(ACCOUNT);
                case "/v1/balance" -> response(200, "{\"object\":\"balance\",\"livemode\":false}");
                case "/v1/checkout/sessions" -> {
                    assertThat(request.method()).isEqualTo(RequestMethod.POST);
                    assertThat(request.headers().firstValue("Stripe-Version")).contains("2026-11-18.endive");
                    assertThat(request.headers().firstValue("Idempotency-Key")).contains("fitcore-v2-checkout-" + attempt);
                    String params = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(request.params());
                    assertThat(params).contains("\"mode\":\"subscription\"", "\"ui_mode\":\"hosted_page\"",
                            "\"allowed_payment_method_types\":[\"card\"]", "\"price\":\"price_Stored\"", "\"quantity\":1",
                            "\"adaptive_pricing\":{\"enabled\":false}", "\"client_reference_id\":\"" + attempt + "\"",
                            "http://localhost:5173/member/membership?checkout=returned",
                            "http://localhost:5173/member/membership?checkout=canceled")
                            .doesNotContain("\"payment_method_types\"", "\"customer_creation\"", "\"unit_amount\"");
                    yield response(200, """
                            {"id":"cs_test_Synthetic","object":"checkout.session","livemode":false,
                             "client_reference_id":"%1$s","metadata":{"fitcore_checkout_attempt":"%1$s"},
                             "mode":"subscription","status":"open","ui_mode":"hosted_page","url":"%2$s",
                             "adaptive_pricing":{"enabled":false},"allowed_payment_method_types":["card"],
                             "amount_subtotal":1999,"amount_total":1999,"currency":"ron",
                             "customer":null,"customer_creation":"always","customer_details":null,"invoice":null,
                             "payment_intent":null,"payment_method_collection":"always","payment_method_types":["card"],
                             "payment_status":"unpaid","subscription":null,"created":1796551200,"expires_at":1796637600,
                             "success_url":"http://localhost:5173/member/membership?checkout=returned",
                             "cancel_url":"http://localhost:5173/member/membership?checkout=canceled"}
                            """.formatted(attempt, hosted));
                }
                default -> throw new AssertionError("Unexpected Stripe route");
            };
        }).when(http).request(any());
        var catalog = new StripeOfferClient(client(http), ACCOUNT);
        catalog.verifySandbox();
        assertThat(catalog.createCheckout(attempt, "price_Stored", "http://localhost:5173").url()).isEqualTo(hosted);
    }

    @Test
    void synchronizesCatalogueWithDistinctEndiveIdempotencyKeys() throws Exception {
        HttpClient http = mock(HttpClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> {
            StripeRequest request = call.getArgument(0);
            String path = request.url().getPath();
            if (path.equals("/v1/account")) return accountResponse(ACCOUNT);
            if (path.equals("/v1/balance")) return response(200, "{\"object\":\"balance\",\"livemode\":false}");
            assertThat(request.headers().firstValue("Stripe-Version")).contains("2026-11-18.endive");
            var params = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(request.params());
            String key = request.headers().firstValue("Idempotency-Key").orElseThrow();
            return switch (path) {
                case "/v1/prices" -> {
                    assertThat(key).isEqualTo("fitcore-v2-edit-synthetic-new_price");
                    assertThat(params).contains("\"product\":\"prod_Existing\"", "\"unit_amount\":2199",
                            "\"currency\":\"ron\"", "\"interval\":\"day\"", "\"interval_count\":45");
                    yield response(200, """
                            {"id":"price_New","object":"price","product":"prod_Existing","active":true,"livemode":false,
                             "currency":"ron","unit_amount":2199,"recurring":{"interval":"day","interval_count":45}}
                            """);
                }
                case "/v1/products/prod_Existing" -> {
                    assertThat(key).isEqualTo("fitcore-v2-edit-synthetic-product");
                    assertThat(params).contains("\"default_price\":\"price_New\"", "\"active\":false",
                            "\"name\":\"Edited plan\"");
                    assertThat(request.content().stringContent().split("&")).contains("description=");
                    yield response(200, """
                            {"id":"prod_Existing","object":"product","default_price":"price_New","active":false,
                             "livemode":false,"name":"Edited plan","description":null}
                            """);
                }
                case "/v1/prices/price_Old" -> {
                    assertThat(key).isEqualTo("fitcore-v2-edit-synthetic-old_price");
                    assertThat(params).contains("\"active\":false");
                    yield response(200, """
                            {"id":"price_Old","object":"price","product":"prod_Existing","active":false,"livemode":false}
                            """);
                }
                default -> throw new AssertionError("Unexpected Stripe route");
            };
        }).when(http).request(any());
        var client = new StripeOfferClient(client(http), ACCOUNT);
        client.verifySandbox();
        var offer = new TipAbonament();
        offer.setPretBani(2199L);
        offer.setDurataZile(45);
        offer.setDenumire("Edited plan");
        offer.setEsteActiv(false);
        assertThat(client.createReplacementPrice("prod_Existing", offer, "synthetic")).isEqualTo("price_New");
        client.updateProduct("prod_Existing", "price_New", offer, "synthetic");
        client.retirePrice("prod_Existing", "price_Old", "synthetic");
    }

    @Test
    void hostedCheckoutValidatesTheDestinationSeparatelyFromTheFragment() {
        String id = "cs_test_Synthetic";
        String host = "https://checkout.stripe.com";
        String current = host + "/g/pay/" + id;
        assertThat(HostedCheckoutLinks.stripeHosted(current + "#fidSynthetic%2Fopaque", id)).isTrue();
        assertThat(HostedCheckoutLinks.stripeHosted(host + "/c/pay/" + id + "#fidSynthetic|opaque", id)).isTrue();
        assertThat(HostedCheckoutLinks.stripeHosted(host + ":443/g/pay/" + id, id)).isTrue();
        assertThat(HostedCheckoutLinks.stripeHosted(current + "#opaque\rstate", id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted("http://checkout.stripe.com/g/pay/" + id, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(host + ":444/g/pay/" + id, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(host + ".example.test/g/pay/" + id, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(host + "@example.test/g/pay/" + id, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted("https://@checkout.stripe.com/g/pay/" + id, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(host + "/other#" + current, id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(current, "cs_test_Different")).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(current + "Extra", id)).isFalse();
        assertThat(HostedCheckoutLinks.stripeHosted(current + "/extra", id)).isFalse();
    }

    private StripeClient client(HttpClient http) {
        return StripeClient.builder().setApiKey(KEY).setMaxNetworkRetries(0).setHttpClient(http).build();
    }

    private StripeResponse accountResponse(String accountId) {
        return response(200, "{\"object\":\"account\",\"id\":\"" + accountId + "\"}");
    }

    private StripeResponse response(int status, String body) {
        return new StripeResponse(status, HttpHeaders.of(Map.of()), body);
    }
}
