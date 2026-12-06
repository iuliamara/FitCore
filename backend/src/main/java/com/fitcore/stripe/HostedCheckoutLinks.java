package com.fitcore.stripe;

import java.net.URI;
import java.util.Set;

final class HostedCheckoutLinks {
    private HostedCheckoutLinks() {}

    static String origin(String value) {
        URI uri = URI.create(value);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        boolean localHttp = "http".equals(scheme) && host != null && Set.of("localhost", "127.0.0.1", "[::1]").contains(host);
        if (host == null || (!"https".equals(scheme) && !localHttp) || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (!uri.getRawPath().isEmpty() && !"/".equals(uri.getRawPath())) || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Expected a trusted web origin");
        }
        return scheme + "://" + uri.getRawAuthority();
    }

    static boolean stripeHosted(String value, String sessionId) {
        if (value == null || sessionId == null || !sessionId.matches("cs_test_[A-Za-z0-9_]+")
                || value.chars().anyMatch(Character::isISOControl)) return false;
        try {
            // Stripe's opaque fragment does not participate in the redirect destination.
            int fragment = value.indexOf('#');
            URI uri = URI.create(fragment < 0 ? value : value.substring(0, fragment));
            String authority = uri.getRawAuthority();
            String path = uri.getRawPath();
            return "https".equals(uri.getScheme())
                    && ("checkout.stripe.com".equals(authority) || "checkout.stripe.com:443".equals(authority))
                    && (("/c/pay/" + sessionId).equals(path) || ("/g/pay/" + sessionId).equals(path));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
