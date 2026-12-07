package com.fitcore.stripe;

import com.stripe.Stripe;
import com.stripe.StripeClient;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.Balance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "fitcore.stripe", name = "enabled", havingValue = "true")
class StripeSandboxConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(StripeSandboxConfiguration.class);

    @Bean
    StripeOfferClient stripeOfferClient(Environment environment) {
        Binder settings = Binder.get(environment);
        String secretKey;
        String expectedAccountId;
        try {
            secretKey = settings.bind("fitcore.stripe.secret-key", String.class).orElse("");
            expectedAccountId = settings.bind("fitcore.stripe.account-id", String.class).orElse("");
        } catch (BindException failure) {
            throw new IllegalStateException("Stripe sandbox settings could not be loaded. Check the configured key and account ID.");
        }
        validate(secretKey, expectedAccountId);
        StripeClient client = StripeClient.builder()
                .setApiKey(secretKey)
                .setApiBase(Stripe.LIVE_API_BASE)
                .setConnectTimeout(5000)
                .setReadTimeout(5000)
                .setMaxNetworkRetries(0)
                .build();
        return new StripeOfferClient(client, expectedAccountId);
    }

    @Bean
    ApplicationRunner stripeSandboxVerification(StripeOfferClient client) {
        return arguments -> client.verifySandbox();
    }

    private static void validate(String secretKey, String expectedAccountId) {
        if (secretKey.isBlank() || expectedAccountId.isBlank()) {
            throw new IllegalStateException("Stripe sandbox requires FITCORE_STRIPE_SECRET_KEY and FITCORE_STRIPE_ACCOUNT_ID.");
        }
        if (secretKey.startsWith("sk_live_") || secretKey.startsWith("rk_live_")) {
            throw new IllegalStateException("Stripe sandbox refuses live-mode credentials.");
        }
        if (!secretKey.matches("(?:sk|rk)_test_[A-Za-z0-9]+")) {
            throw new IllegalStateException("FITCORE_STRIPE_SECRET_KEY must be a Stripe test secret or restricted key.");
        }
        if (!expectedAccountId.matches("acct_[A-Za-z0-9]+")) {
            throw new IllegalStateException("FITCORE_STRIPE_ACCOUNT_ID must be a Stripe account ID beginning with acct_.");
        }
    }

    static void verify(StripeClient client, String expectedAccountId) {
        Account account;
        Balance balance = null;
        try {
            // Ask Stripe which account owns the credential, with no account override.
            account = client.v1().accounts().retrieveCurrent();
            if (account != null && expectedAccountId.equals(account.getId())) {
                balance = client.v1().balance().retrieve();
            }
        } catch (ApiConnectionException failure) {
            throw new IllegalStateException("Stripe sandbox is unreachable. Check backend DNS, outbound HTTPS and TLS.");
        } catch (AuthenticationException failure) {
            throw new IllegalStateException("Stripe sandbox denied access. Check the test key and its account and balance read permissions.");
        } catch (StripeException | RuntimeException failure) {
            // SDK exceptions can contain request or response details. Keep startup errors local and static.
            throw new IllegalStateException("Stripe sandbox verification received an unexpected Stripe API response.");
        }
        if (account == null || !expectedAccountId.equals(account.getId())) {
            throw new IllegalStateException("The Stripe credential belongs to a different account than FITCORE_STRIPE_ACCOUNT_ID.");
        }
        if (balance == null || !Boolean.FALSE.equals(balance.getLivemode())) {
            throw new IllegalStateException("Stripe balance did not confirm test mode. Use a key from the intended sandbox.");
        }
        LOG.info("Stripe sandbox verified (API {}).", Stripe.API_VERSION);
    }
}
