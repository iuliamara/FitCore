package com.fitcore.billing;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/** Stripe-specific HTTP seam; tests replace this boundary, not billing or membership services. */
public interface StripeApi {
    JsonNode call(String method,String path,Map<String,String> form,String idempotencyKey);
}
