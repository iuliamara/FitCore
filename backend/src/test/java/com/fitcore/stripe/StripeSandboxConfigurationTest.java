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
