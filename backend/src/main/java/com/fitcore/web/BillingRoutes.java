package com.fitcore.web;

/** Shared HTTP contract for routing and security configuration. */
public final class BillingRoutes {
    public static final String STRIPE_WEBHOOK = "/api/billing/webhooks/stripe";

    private BillingRoutes() {}
}
