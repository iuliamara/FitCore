package com.fitcore.billing;

import com.fasterxml.jackson.databind.*;
import com.stripe.StripeClient;
import com.stripe.net.*;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.IdempotencyException;
import jakarta.annotation.PostConstruct;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class StripeSdkApi implements StripeApi {
    private final StripeSettings cfg; private final ObjectMapper json; private StripeClient client;
    public StripeSdkApi(StripeSettings cfg,ObjectMapper json) {this.cfg=cfg;this.json=json;}
    @PostConstruct void initialize() {
        cfg.validate();if(!cfg.enabled())return;
        client=StripeClient.builder().setApiKey(cfg.secretKey()).setConnectTimeout(10000).setReadTimeout(20000).setMaxNetworkRetries(1).build();
        try {
            var account=call("GET","/v1/account",Map.of(),null);
            var balance=call("GET","/v1/balance",Map.of(),null);
            BillingService.need(account.path("id").asText().equals(cfg.accountId()),"STRIPE_ACCOUNT_MISMATCH");
            BillingService.sandbox(balance);
        } catch(RuntimeException failure) {throw new IllegalStateException("Cannot verify configured Stripe sandbox account and test mode.");}
    }
    @Override public JsonNode call(String method,String path,Map<String,String> form,String key) {
        if(!cfg.enabled() || client==null)throw new BillingFailure(409,"STRIPE_DISABLED");
        try {
            String content=form.entrySet().stream().map(e->URLEncoder.encode(e.getKey(),StandardCharsets.UTF_8)+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8))
                .collect(java.util.stream.Collectors.joining("&"));
            var options=RawRequestOptions.builder().setAdditionalHeaders(Map.of("Stripe-Version",StripeSettings.API_VERSION,"Content-Type","application/x-www-form-urlencoded"));
            if(key!=null)options.setIdempotencyKey(key);
            var response=client.rawRequest(ApiResource.RequestMethod.valueOf(method),path,method.equals("POST")?content:null,options.build());
            return json.readTree(response.body());
        } catch(IdempotencyException failure) {
            throw new BillingFailure(409,"STRIPE_IDEMPOTENCY_CONFLICT");
        } catch(InvalidRequestException failure) {
            // Classify only explicit parameter-validation errors; never echo Stripe's
            // message/body or infer that every HTTP 400 is safe to recreate.
            var error=failure.getStripeError();
            if(Integer.valueOf(400).equals(failure.getStatusCode()) && error!=null
                    && "invalid_request_error".equals(error.getType()) && error.getParam()!=null
                    && Set.of("parameter_unknown","parameter_missing","parameter_invalid_empty","parameter_invalid_integer")
                            .contains(Objects.toString(error.getCode(),"")))
                throw new BillingFailure(409,"STRIPE_REQUEST_INVALID");
            throw new BillingFailure(503,"STRIPE_UNAVAILABLE");
        } catch(Exception failure) {throw new BillingFailure(503,"STRIPE_UNAVAILABLE");}
    }
}
