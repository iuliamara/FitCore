package com.fitcore.billing;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.*;
import com.stripe.Stripe;
import com.stripe.StripeClient;
import com.stripe.net.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class StripeSdkConfigurationTest {
    final ObjectMapper json=new ObjectMapper();
    StripeSettings settings(String key,String success,String cancel) {return new StripeSettings(true,key,"whsec_fixture","acct_fixture",success,cancel);}
    final String local="http://localhost:5173/member/checkout";
    @Test void pinnedOfficialSdkAndApiVersionMatch() {
        assertEquals("34.2.0",Stripe.VERSION);assertEquals(StripeSettings.API_VERSION,Stripe.API_VERSION);
    }
    @ParameterizedTest @ValueSource(strings={"","sk_live_fixture","pk_test_fixture","secret"})
    void invalidOrLiveCredentialsAreRefusedBeforeNetworking(String key) {assertThrows(IllegalStateException.class,()->settings(key,local,local).validate());}
    @ParameterizedTest @ValueSource(strings={"https://evil.test/member/checkout?x=1","http://evil.test/member/checkout","https://u:p@example.test/member/checkout","javascript:alert(1)","https://example.test/other"})
    void unsafeReturnUrlsAreRejected(String url) {assertThrows(IllegalStateException.class,()->settings("sk_test_fixture",url,url).validate());}
    @Test void returnOriginsMustMatchAndConfigurationCanRemainDisabled() {
        assertThrows(IllegalStateException.class,()->settings("sk_test_fixture",local,"https://other.test/member/checkout").validate());
        assertDoesNotThrow(()->new StripeSettings(false,"","","","","").validate());
    }
    @Test void actualSdkBuildsPinnedFormRequestWithStableIdempotencyHeader() {
        var cfg=settings("sk_test_fixture",local,local);cfg.validate();
        var http=new HttpClient(){
            @Override public StripeResponse request(StripeRequest request) {
                assertEquals("https",request.url().getProtocol());assertEquals("api.stripe.com",request.url().getHost());
                assertEquals("/v1/checkout/sessions",request.url().getPath());
                assertEquals(StripeSettings.API_VERSION,request.headers().firstValue("Stripe-Version").orElseThrow());
                assertEquals("stable-operation",request.headers().firstValue("Idempotency-Key").orElseThrow());
                assertEquals("application/x-www-form-urlencoded",request.headers().firstValue("Content-Type").orElseThrow());
                assertTrue(request.content().stringContent().contains("mode=subscription"));
                assertTrue(request.content().stringContent().contains("metadata%5Bfitcore_attempt%5D="));
                return new StripeResponse(200,HttpHeaders.of(Map.of()),"{\"id\":\"cs_test_fixture\"}");
            }
        };
        var sdk=StripeClient.builder().setApiKey("sk_test_fixture").setHttpClient(http).setMaxNetworkRetries(0).build();
        var adapter=new StripeSdkApi(cfg,json);ReflectionTestUtils.setField(adapter,"client",sdk);
        assertEquals("cs_test_fixture",adapter.call("POST","/v1/checkout/sessions",Map.of("mode","subscription","metadata[fitcore_attempt]","fixture"),"stable-operation").path("id").asText());
    }
    @ParameterizedTest @ValueSource(strings={"valid","live","wrongAccount"})
    void startupVerifiesActualAccountAndBalanceMode(String mode) {
        var adapter=new StripeSdkApi(settings("sk_test_fixture",local,local),json){
            @Override public JsonNode call(String method,String path,Map<String,String> form,String key){
                return path.equals("/v1/account")?json.createObjectNode().put("id",mode.equals("wrongAccount")?"acct_other":"acct_fixture")
                    :json.createObjectNode().put("livemode",mode.equals("live"));
            }
        };
        if(mode.equals("valid"))assertDoesNotThrow(adapter::initialize);
        else assertThrows(IllegalStateException.class,adapter::initialize);
    }
    @ParameterizedTest @ValueSource(ints={400,500})
    void unspecifiedContentAndServerErrorsRemainUncertainAndSanitized(int status) {
        var sdk=StripeClient.builder().setApiKey("sk_test_fixture").setMaxNetworkRetries(0).setHttpClient(new HttpClient(){
            @Override public StripeResponse request(StripeRequest request) {
                return new StripeResponse(status,HttpHeaders.of(Map.of()),"{\"error\":{\"type\":\"invalid_request_error\",\"message\":\"PRIVATE_PROVIDER_MESSAGE\"}}");
            }
        }).build();
        var adapter=new StripeSdkApi(settings("sk_test_fixture",local,local),json);ReflectionTestUtils.setField(adapter,"client",sdk);
        var failure=assertThrows(BillingFailure.class,()->adapter.call("POST","/v1/checkout/sessions",Map.of(),"stable-operation"));
        assertEquals(503,failure.status);assertEquals("STRIPE_UNAVAILABLE",failure.getMessage());
    }
}
