package com.fitcore.billing;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fitcore.stripe")
public record StripeSettings(boolean enabled,String secretKey,String webhookSecret,String accountId,String successUrl,String cancelUrl) {
    public static final String API_VERSION="2026-11-18.endive";
    public String scope() { return accountId+":test"; }
    public void validate() {
        if(!enabled) return;
        if(secretKey==null || !secretKey.matches("(sk|rk)_test_[A-Za-z0-9]+") || webhookSecret==null
                || !webhookSecret.matches("whsec_[A-Za-z0-9]+") || accountId==null || !accountId.matches("acct_[A-Za-z0-9]+"))
            throw new IllegalStateException("Stripe sandbox configuration is incomplete or invalid.");
        URI success=trusted(successUrl),cancel=trusted(cancelUrl);
        if(!success.getAuthority().equals(cancel.getAuthority()) || !success.getScheme().equals(cancel.getScheme()))
            throw new IllegalStateException("Stripe return URLs must use the same trusted application origin.");
    }
    private URI trusted(String text) {
        try {
            URI uri=URI.create(text);
            if(uri.getHost()==null || uri.getUserInfo()!=null || uri.getFragment()!=null || uri.getQuery()!=null
                    || !uri.getPath().equals("/member/checkout") || !(uri.getScheme().equals("https")
                    || uri.getScheme().equals("http") && java.util.Set.of("localhost","127.0.0.1").contains(uri.getHost())))
                throw new IllegalArgumentException();
            return uri;
        } catch(RuntimeException failure) { throw new IllegalStateException("Configure trusted absolute Stripe return URLs at /member/checkout."); }
    }
}
