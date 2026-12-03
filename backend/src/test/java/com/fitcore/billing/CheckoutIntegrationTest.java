package com.fitcore.billing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fitcore.model.AbonamentClient;
import com.fitcore.repository.AbonamentClientRepository;
import java.nio.file.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import com.stripe.StripeClient;
import com.stripe.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.mock.mockito.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@ActiveProfiles("demo")
@Import(CheckoutIntegrationTest.TimeConfig.class)
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class CheckoutIntegrationTest {
    static final String PASSWORD=UUID.randomUUID().toString(), SECRET="whsec_"+UUID.randomUUID().toString().replace("-","");
    static final Instant NOW=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    static final Path DIRECTORY=temporary();
    static Path temporary(){try{return Files.createTempDirectory("fitcore-checkout-");}catch(Exception e){throw new RuntimeException(e);}}
    static class MutableClock extends Clock {
        Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}public Instant instant(){return value;}
    }
    @TestConfiguration static class TimeConfig { @Bean @Primary MutableClock testClock(){return new MutableClock();} }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("fitcore.database.path",()->DIRECTORY.resolve("fitcore-demo.db").toString());
        p.add("fitcore.demo.password",()->PASSWORD);p.add("fitcore.demo.days",()->"1");
        p.add("fitcore.database.pool-size",()->"4");p.add("fitcore.security.bcrypt-strength",()->"10");
        p.add("fitcore.stripe.enabled",()->"true");p.add("fitcore.stripe.secret-key",()->"sk_test_fixture");
        p.add("fitcore.stripe.webhook-secret",()->SECRET);p.add("fitcore.stripe.account-id",()->"acct_fixture");
        p.add("logging.level.root",()->"ERROR");
    }
    @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired JdbcTemplate db;@Autowired MutableClock clock;
    @MockBean StripeApi api;@SpyBean AbonamentClientRepository memberships;
    final Map<String,JsonNode> resources=new ConcurrentHashMap<>(),operations=new ConcurrentHashMap<>();
    final AtomicInteger customerCreates=new AtomicInteger(),sessionCreates=new AtomicInteger();
    boolean ambiguousCustomer,ambiguousSession;
    record User(long id,MockHttpSession session) {}
    JsonNode tree(String text){try{return json.readTree(text);}catch(Exception e){throw new RuntimeException(e);}}
    ObjectNode object(String text){return (ObjectNode)tree(text);}
    MvcResult send(MockHttpServletRequestBuilder request,MockHttpSession session,Object body,int expected)throws Exception {
        var csrf=mvc.perform(session==null?get("/api/auth/csrf"):get("/api/auth/csrf").session(session)).andReturn();
        var token=json.readTree(csrf.getResponse().getContentAsString());
        request.session((MockHttpSession)csrf.getRequest().getSession()).header(token.get("headerName").asText(),token.get("token").asText());
        if(body!=null)request.contentType("application/json").content(body instanceof String text?text:json.writeValueAsString(body));
        var result=mvc.perform(request).andExpect(status().is(expected)).andReturn();
        assertFalse(result.getResponse().getContentAsString().contains(PASSWORD));return result;
    }
    JsonNode body(MvcResult result)throws Exception{return json.readTree(result.getResponse().getContentAsString());}
    User member()throws Exception{
        var result=send(post("/api/auth/signup"),null,Map.of("nume","Billing member","email",UUID.randomUUID()+"@example.test","password",PASSWORD),201);
        return new User(body(result).path("id").asLong(),(MockHttpSession)result.getRequest().getSession());
    }
    MockHttpSession login(String email)throws Exception{return (MockHttpSession)send(post("/api/auth/login"),null,Map.of("email",email,"password",PASSWORD),200).getRequest().getSession();}
    void mapping()throws Exception{send(post("/api/billing/offers/1/mapping"),login("admin@example.test"),
            Map.of("productId","prod_fixture","priceId","price_fixture","interval","day","intervalCount",30),200);}
    JsonNode checkout(User user)throws Exception{return body(send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),200));}
    @BeforeEach void setup() {
        reset(memberships);clock.value=NOW;resources.clear();operations.clear();customerCreates.set(0);sessionCreates.set(0);
        ambiguousCustomer=false;ambiguousSession=false;
        for(String table:List.of("billing_payments","billing_events","billing_attempts","billing_mappings","billing_customers"))db.update("DELETE FROM "+table);
        db.update("UPDATE tipuri_abonament SET pret_bani=10000,durata_zile=30,este_activ=1,denumire='Basic' WHERE id=1");
        resources.put("/v1/prices/price_fixture",tree("""
            {"id":"price_fixture","livemode":false,"active":true,"type":"recurring","product":"prod_fixture",
             "unit_amount":10000,"currency":"ron","billing_scheme":"per_unit","recurring":{"interval":"day","interval_count":30,"usage_type":"licensed"}}
            """));
        resources.put("/v1/products/prod_fixture",tree("{\"id\":\"prod_fixture\",\"livemode\":false,\"active\":true}"));
        when(api.call(anyString(),anyString(),anyMap(),nullable(String.class))).thenAnswer(invocation->
                stripeResponse(invocation.getArgument(0),invocation.getArgument(1),invocation.getArgument(2),invocation.getArgument(3)));
    }
    JsonNode stripeResponse(String method,String path,Map<String,String> params,String key) {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),"External request inside database transaction");
            if(method.equals("POST")) {
                JsonNode result=operations.computeIfAbsent(key,operation->{
                    if(path.equals("/v1/customers")) {
                        customerCreates.incrementAndGet();String id="cus_"+key.replace("-","");
                        var customer=object("{\"id\":\""+id+"\",\"livemode\":false}");
                        customer.set("metadata",json.valueToTree(Map.of("fitcore_customer",params.get("metadata[fitcore_customer]"),"fitcore_scope","acct_fixture:test")));
                        resources.put("/v1/customers/"+id,customer);return customer;
                    }
                    sessionCreates.incrementAndGet();String id="cs_test_"+key.replace("-","");
                    var session=object("{\"id\":\""+id+"\",\"mode\":\"subscription\",\"livemode\":false,\"currency\":\"ron\",\"amount_total\":10000,\"status\":\"open\",\"payment_status\":\"unpaid\",\"subscription\":null,\"invoice\":null}");
                    session.put("customer",params.get("customer"));session.put("client_reference_id",params.get("client_reference_id"));
                    session.put("ui_mode","hosted_page");session.set("payment_method_types",json.valueToTree(List.of("card")));
                    session.put("url","https://checkout.stripe.com/c/pay/"+id);
                    session.set("metadata",json.valueToTree(Map.of("fitcore_attempt",params.get("client_reference_id"),"fitcore_scope","acct_fixture:test")));
                    resources.put("/v1/checkout/sessions/"+id,session);
                    resources.put("/v1/checkout/sessions/"+id+"/line_items?limit=2",tree("{\"has_more\":false,\"data\":[{\"quantity\":1,\"price\":\"price_fixture\"}]}"));
                    assertEquals("subscription",params.get("mode"));assertEquals("card",params.get("allowed_payment_method_types[0]"));
                    assertFalse(params.containsKey("payment_method_types[0]"));
                    assertEquals("1",params.get("line_items[0][quantity]"));assertFalse(params.containsKey("trial_period_days"));
                    return session;
                });
                if(ambiguousCustomer && path.equals("/v1/customers")){ambiguousCustomer=false;throw new BillingFailure(503,"STRIPE_UNAVAILABLE");}
                if(ambiguousSession && path.equals("/v1/checkout/sessions")){ambiguousSession=false;throw new BillingFailure(503,"STRIPE_UNAVAILABLE");}
                return result;
            }
            var value=resources.get(path);if(value==null)throw new BillingFailure(503,"STRIPE_UNAVAILABLE");return value;
    }
    String sessionId(JsonNode status){return db.queryForObject("SELECT session_id FROM billing_attempts WHERE id=?",String.class,status.path("attemptId").asText());}
    void paid(JsonNode status) {
        String sid=sessionId(status),aid=status.path("attemptId").asText(),suffix=aid.replace("-","");
        var session=(ObjectNode)resources.get("/v1/checkout/sessions/"+sid);String customer=session.path("customer").asText();
        session.put("status","complete");session.put("payment_status","paid");session.putNull("url");session.put("subscription","sub_"+suffix);session.put("invoice","in_"+suffix);
        var sub=object("{\"id\":\"sub_"+suffix+"\",\"livemode\":false,\"customer\":\""+customer+"\",\"status\":\"active\",\"trial_start\":null,\"trial_end\":null,\"items\":{\"has_more\":false,\"data\":[]}}");
        sub.set("metadata",session.path("metadata").deepCopy());
        var item=object("{\"id\":\"si_fixture\",\"quantity\":1}");item.set("price",resources.get("/v1/prices/price_fixture").deepCopy());((com.fasterxml.jackson.databind.node.ArrayNode)sub.at("/items/data")).add(item);
        resources.put("/v1/subscriptions/sub_"+suffix,sub);
        var invoice=object("{\"id\":\"in_"+suffix+"\",\"livemode\":false,\"status\":\"paid\",\"billing_reason\":\"subscription_create\",\"customer\":\""+customer+"\",\"currency\":\"ron\",\"amount_paid\":10000,\"amount_due\":10000,\"amount_remaining\":0,\"total\":10000,\"discounts\":[]}");
        invoice.set("parent",tree("{\"subscription_details\":{\"subscription\":\"sub_"+suffix+"\"}}"));resources.put("/v1/invoices/in_"+suffix,invoice);
        invoice.put("collection_method","charge_automatically");
        var line=object("{\"livemode\":false,\"quantity\":1,\"amount\":10000,\"currency\":\"ron\",\"discount_amounts\":[],\"taxes\":[],\"pricing\":{\"price_details\":{\"price\":\"price_fixture\"}},\"parent\":{\"subscription_item_details\":{\"subscription\":\"sub_"+suffix+"\",\"subscription_item\":\"si_fixture\",\"proration\":false}},\"period\":{\"start\":"+NOW.minusSeconds(30).getEpochSecond()+",\"end\":"+NOW.plusSeconds(86400*30).getEpochSecond()+"}}");
        resources.put("/v1/invoices/in_"+suffix+"/lines?limit=2",json.createObjectNode().put("has_more",false).set("data",json.createArrayNode().add(line)));
        var payment=object("{\"id\":\"inpay_"+suffix+"\",\"livemode\":false,\"invoice\":\"in_"+suffix+"\",\"status\":\"paid\",\"amount_paid\":10000,\"currency\":\"ron\",\"payment\":{\"type\":\"payment_intent\",\"payment_intent\":\"pi_"+suffix+"\"},\"status_transitions\":{\"paid_at\":"+NOW.getEpochSecond()+"}}");
        resources.put("/v1/invoice_payments?invoice=in_"+suffix+"&limit=2",json.createObjectNode().put("has_more",false).set("data",json.createArrayNode().add(payment)));
        payment.put("is_default",true);payment.put("amount_requested",10000);
        resources.put("/v1/payment_intents/pi_"+suffix,tree("{\"id\":\"pi_"+suffix+"\",\"livemode\":false,\"status\":\"succeeded\",\"customer\":\""+customer+"\",\"amount\":10000,\"amount_received\":10000,\"currency\":\"ron\",\"latest_charge\":\"ch_"+suffix+"\"}"));
        resources.put("/v1/charges/ch_"+suffix,tree("{\"livemode\":false,\"paid\":true,\"amount_captured\":10000,\"payment_intent\":\"pi_"+suffix+"\",\"customer\":\""+customer+"\",\"payment_method_details\":{\"type\":\"card\"}}"));
        resources.put("/v1/checkout/sessions?subscription=sub_"+suffix+"&limit=2",json.createObjectNode().put("has_more",false).set("data",json.createArrayNode().add(session)));
    }
    String payload(String event,String type,String object)throws Exception{
        return json.writeValueAsString(Map.of("id",event,"object","event","api_version",StripeSettings.API_VERSION,"livemode",false,
                "type",type,"data",Map.of("object",Map.of("id",object,"object",type.startsWith("invoice.")?"invoice":"checkout.session"))));
    }
    String signature(String payload,long timestamp)throws Exception{
        var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA256"));
        return "t="+timestamp+",v1="+HexFormat.of().formatHex(mac.doFinal((timestamp+"."+payload).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    void event(String id,String type,String object,int expected)throws Exception{
        var text=payload(id,type,object);mvc.perform(post("/api/billing/webhooks/stripe").contentType("application/json")
                .header("Stripe-Signature",signature(text,Instant.now().getEpochSecond())).content(text)).andExpect(status().is(expected));
    }
    @Test void hostedCheckoutIsNotMembershipAndResumesSameSessionAndCustomer()throws Exception{
        mapping();var user=member();var a=checkout(user);var b=checkout(user);
        assertEquals(a.path("attemptId"),b.path("attemptId"));assertEquals(1,customerCreates.get());assertEquals(1,sessionCreates.get());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
        var customer=resources.values().stream().filter(n->n.path("id").asText().startsWith("cus_")).findFirst().orElseThrow();
        assertFalse(customer.has("email")||customer.has("name")||customer.has("greutate"));
    }
    @Test void paidInitialInvoiceGrantsExactlyOneSnapshotPeriodAndPayment()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);String sid=sessionId(a);
        event("evt_paid","checkout.session.completed",sid,200);
        event("evt_paid","checkout.session.completed",sid,200);
        event("evt_other","invoice.paid","in_"+a.path("attemptId").asText().replace("-",""),200);
        var state=body(send(get("/api/billing/attempts/"+a.path("attemptId").asText()),user.session,null,200));
        assertEquals("COMPLETED",state.path("state").asText());
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
        var period=db.queryForMap("SELECT * FROM abonamente_clienti WHERE client_id=?",user.id);
        assertEquals("VERIFIED_BILLING",period.get("sursa"));assertEquals(NOW.minusSeconds(30).toEpochMilli(),((Number)period.get("inceput_la")).longValue());
        assertEquals(10000L,((Number)period.get("pret_bani_snapshot")).longValue());
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
    }
    @ParameterizedTest @ValueSource(strings={"customer","amount","currency","quantity","price","period","outOfBand","cash","failedIntent","trial","renewal","unpaid","subscriptionCustomer","sessionCustomer"})
    void unsupportedOrMismatchedPaymentNeverGrants(String kind)throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);String suffix=a.path("attemptId").asText().replace("-","");
        var invoice=(ObjectNode)resources.get("/v1/invoices/in_"+suffix);
        var sub=(ObjectNode)resources.get("/v1/subscriptions/sub_"+suffix);
        var session=(ObjectNode)resources.get("/v1/checkout/sessions/"+sessionId(a));
        switch(kind){
            case "customer"->invoice.put("customer","cus_unrelated");
            case "amount"->invoice.put("amount_paid",9999);
            case "currency"->invoice.put("currency","eur");
            case "quantity"->((ObjectNode)sub.at("/items/data/0")).put("quantity",2);
            case "price"->((ObjectNode)sub.at("/items/data/0/price")).put("id","price_unrelated");
            case "period"->((ObjectNode)resources.get("/v1/invoices/in_"+suffix+"/lines?limit=2").at("/data/0/period")).put("end",1);
            case "outOfBand"->invoice.put("paid_out_of_band",true);
            case "cash"->((ObjectNode)resources.get("/v1/invoice_payments?invoice=in_"+suffix+"&limit=2").at("/data/0/payment")).put("type","payment_record");
            case "failedIntent"->((ObjectNode)resources.get("/v1/payment_intents/pi_"+suffix)).put("status","requires_payment_method");
            case "trial"->sub.put("trial_end",NOW.plusSeconds(100).getEpochSecond());
            case "renewal"->invoice.put("billing_reason","subscription_cycle");
            case "unpaid"->invoice.put("status","open");
            case "subscriptionCustomer"->sub.put("customer","cus_unrelated");
            case "sessionCustomer"->session.put("customer","cus_unrelated");
        }
        event("evt_check","invoice.paid","in_"+suffix,200);
        assertEquals(0,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
    }
    @ParameterizedTest @ValueSource(strings={"active","amount","currency","interval","mode","missing"})
    void invalidMappingsAreRejected(String kind)throws Exception{
        var price=(ObjectNode)resources.get("/v1/prices/price_fixture");
        switch(kind){case "active"->price.put("active",false);case "amount"->price.put("unit_amount",1);case "currency"->price.put("currency","eur");
            case "interval"->((ObjectNode)price.path("recurring")).put("interval_count",1);case "mode"->price.put("livemode",true);case "missing"->resources.remove("/v1/prices/price_fixture");}
        send(post("/api/billing/offers/1/mapping"),login("admin@example.test"),Map.of("productId","prod_fixture","priceId","price_fixture","interval","day","intervalCount",30),kind.equals("missing")?503:409);
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_mappings",Integer.class));
    }
    @Test void offerEditsInvalidateMappingsAndArchiveRejectsCheckout()throws Exception{
        mapping();var user=member();db.update("UPDATE tipuri_abonament SET pret_bani=10001 WHERE id=1");
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
        db.update("UPDATE tipuri_abonament SET este_activ=0 WHERE id=1");
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
    }
    @Test void existingMembershipBlocksCheckoutButExpiredHistoryDoesNot()throws Exception{
        mapping();send(post("/api/billing/checkout"),login("member.active@example.test"),Map.of("offerId",1),409);
        send(post("/api/billing/checkout"),login("member.expired@example.test"),Map.of("offerId",1),200);
    }
    @Test void ownershipRolesOverpostingAndCsrfRemainEnforced()throws Exception{
        mapping();var owner=member();var a=checkout(owner);var other=member();String path="/api/billing/attempts/"+a.path("attemptId").asText();
        send(get(path),other.session,null,403);send(post(path+"/refresh"),other.session,null,403);
        send(post("/api/billing/offers/1/mapping"),owner.session,Map.of(),403);
        send(post("/api/billing/checkout"),login("trainer.one@example.test"),Map.of("offerId",1),403);
        send(post("/api/billing/checkout"),other.session,Map.of("offerId",1,"priceId","price_fixture"),400);
        mvc.perform(post("/api/billing/checkout").session(other.session).contentType("application/json").content("{\"offerId\":1}")).andExpect(status().isForbidden());
        for(String route:List.of("activeaza","local/acquire","local/renew","local/replace","local/end"))
            send(post("/api/abonamente/"+route),other.session,route.contains("renew")||route.contains("end")?Map.of("membershipId",1):route.contains("replace")?Map.of("membershipId",1,"tipId",1):Map.of("tipId",1),409);
    }
    @ParameterizedTest @ValueSource(strings={"customer","session"})
    void ambiguousCreationUsesPersistedIdempotencyKey(String stage)throws Exception{
        mapping();var user=member();ambiguousCustomer=stage.equals("customer");ambiguousSession=stage.equals("session");
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),503);
        var a=checkout(user);assertEquals("OPEN",a.path("state").asText());assertEquals(1,customerCreates.get());assertEquals(1,sessionCreates.get());
    }
    @Test void idempotencyWindowExpiryFailsClosed()throws Exception{
        mapping();var user=member();ambiguousSession=true;send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),503);
        clock.value=NOW.plus(Duration.ofHours(24));
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
        assertEquals("RECONCILIATION_REQUIRED",db.queryForObject("SELECT state FROM billing_attempts",String.class));assertEquals(1,sessionCreates.get());
    }
    @Test void encodedLegacyValidationFailureResumesWithCardFilterAndSameDurableKey()throws Exception {
        var legacy=new AtomicBoolean(true);var keys=new ArrayList<String>();
        var adapter=transportAdapter(new HttpClient(){
            @Override public StripeResponse request(StripeRequest request) {
                String path=request.url().getPath();
                if(request.url().getQuery()!=null)path+="?"+request.url().getQuery();
                var form=new LinkedHashMap<String,String>();
                if(request.content()!=null && request.content().stringContent()!=null)
                    for(String entry:request.content().stringContent().split("&")) {
                        var pair=entry.split("=",2);form.put(URLDecoder.decode(pair[0],StandardCharsets.UTF_8),URLDecoder.decode(pair[1],StandardCharsets.UTF_8));
                    }
                String key=request.headers().firstValue("Idempotency-Key").orElse(null);
                assertEquals(StripeSettings.API_VERSION,request.headers().firstValue("Stripe-Version").orElseThrow());
                if(path.equals("/v1/checkout/sessions") && request.method()==ApiResource.RequestMethod.POST) {
                    keys.add(key);
                    if(form.containsKey("payment_method_types[0]"))return new StripeResponse(400,HttpHeaders.of(Map.of()),
                        "{\"error\":{\"type\":\"invalid_request_error\",\"code\":\"parameter_unknown\",\"param\":\"payment_method_types\",\"message\":\"PRIVATE_PROVIDER_MESSAGE\"}}");
                    assertEquals(List.of("card"),form.entrySet().stream().filter(e->e.getKey().startsWith("allowed_payment_method_types[")).map(Map.Entry::getValue).toList());
                    assertFalse(form.keySet().stream().anyMatch(k->k.startsWith("payment_method_types[")));
                    assertEquals("subscription",form.get("mode"));
                }
                return new StripeResponse(200,HttpHeaders.of(Map.of()),stripeResponse(request.method().name(),path,form,key).toString());
            }
        });
        doAnswer(invocation->{
            Map<String,String> form=new LinkedHashMap<>(invocation.getArgument(2));
            if(legacy.get() && invocation.getArgument(1).equals("/v1/checkout/sessions")) {
                form.remove("allowed_payment_method_types[0]");form.put("payment_method_types[0]","card");
            }
            return adapter.call(invocation.getArgument(0),invocation.getArgument(1),form,invocation.getArgument(3));
        }).when(api).call(anyString(),anyString(),anyMap(),nullable(String.class));
        mapping();var user=member();var rejected=body(send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409));
        assertEquals("STRIPE_REQUEST_INVALID",rejected.path("error").asText());assertFalse(rejected.toString().contains("PRIVATE_PROVIDER_MESSAGE"));
        String id=db.queryForObject("SELECT id FROM billing_attempts",String.class);
        assertEquals(1,customerCreates.get());assertEquals(0,sessionCreates.get());
        legacy.set(false);var recovered=checkout(user);var repeated=checkout(user);
        assertEquals(id,recovered.path("attemptId").asText());assertEquals(recovered,repeated);
        assertTrue(recovered.path("reason").isNull());
        assertEquals(List.of("fc-checkout-"+id,"fc-checkout-"+id),keys);
        assertEquals(1,customerCreates.get());assertEquals(1,sessionCreates.get());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
    }
    StripeSdkApi transportAdapter(HttpClient http) {
        var settings=new StripeSettings(true,"sk_test_fixture",SECRET,"acct_fixture","http://localhost:5173/member/checkout","http://localhost:5173/member/checkout");
        var adapter=new StripeSdkApi(settings,json);
        org.springframework.test.util.ReflectionTestUtils.setField(adapter,"client",StripeClient.builder().setApiKey(settings.secretKey()).setHttpClient(http).setMaxNetworkRetries(0).build());
        return adapter;
    }
    @Test void cachedIdempotencyMismatchRetainsHoldAndDoesNotCreateAnotherOperation()throws Exception {
        mapping();var user=member();ambiguousSession=true;send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),503);
        var adapter=transportAdapter(new HttpClient(){
            @Override public StripeResponse request(StripeRequest request) {
                return new StripeResponse(400,HttpHeaders.of(Map.of()),"{\"error\":{\"type\":\"idempotency_error\",\"message\":\"PRIVATE_PROVIDER_MESSAGE\"}}");
            }
        });
        doAnswer(invocation->adapter.call(invocation.getArgument(0),invocation.getArgument(1),invocation.getArgument(2),invocation.getArgument(3)))
                .when(api).call(eq("POST"),eq("/v1/checkout/sessions"),anyMap(),anyString());
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
        assertEquals("RECONCILIATION_REQUIRED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
        assertEquals(1,customerCreates.get());assertEquals(1,sessionCreates.get());
        send(post("/api/billing/checkout"),user.session,Map.of("offerId",1),409);
        assertEquals(1,sessionCreates.get());
    }
    @Test void responseKeepsPaymentMethodTypesAndRejectsRenamedOrNonCardFields()throws Exception {
        mapping();var user=member();var attempt=checkout(user);
        var session=(ObjectNode)resources.get("/v1/checkout/sessions/"+sessionId(attempt));
        session.remove("payment_method_types");session.set("allowed_payment_method_types",json.valueToTree(List.of("card")));
        send(post("/api/billing/attempts/"+attempt.path("attemptId").asText()+"/refresh"),user.session,null,409);
        session.set("payment_method_types",json.valueToTree(List.of("card","link")));
        send(post("/api/billing/attempts/"+attempt.path("attemptId").asText()+"/refresh"),user.session,null,409);
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
    }
    @Test void outOfOrderInvoiceCanRecoverMissingSessionBinding()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);
        db.update("UPDATE billing_attempts SET session_id=NULL WHERE id=?",a.path("attemptId").asText());
        event("evt_first","invoice.paid","in_"+a.path("attemptId").asText().replace("-",""),200);
        assertEquals("COMPLETED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
    }
    @Test void completionWithoutPaymentNeverActivatesAndRefreshCanRecoverLater()throws Exception{
        mapping();var user=member();var a=checkout(user);
        event("evt_open","checkout.session.completed",sessionId(a),200);
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        paid(a);send(post("/api/billing/attempts/"+a.path("attemptId").asText()+"/refresh"),user.session,null,200);
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
    }
    @Test void failedAndExpiredSessionsRemainRecoverableAndCannotUndoSuccess()throws Exception{
        mapping();var user=member();var a=checkout(user);
        var session=(ObjectNode)resources.get("/v1/checkout/sessions/"+sessionId(a));session.put("status","expired");
        event("evt_expired","checkout.session.expired",sessionId(a),200);
        assertEquals("EXPIRED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
        paid(a);event("evt_late","checkout.session.completed",sessionId(a),200);
        event("evt_stale","checkout.session.expired",sessionId(a),200);
        assertEquals("COMPLETED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
    }
    @Test void databaseFailureRollsBackPaymentAndMembershipThenRetrySucceeds()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("Controlled rollback")).when(memberships).saveAndFlush(argThat(m->m.getSursa()==AbonamentClient.Sursa.VERIFIED_BILLING));
        event("evt_retry","checkout.session.completed",sessionId(a),503);
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
        reset(memberships);event("evt_retry","checkout.session.completed",sessionId(a),200);
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
    }
    @Test void externallyPaidConflictIsRecordedForReconciliation()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);
        var seed=memberships.findByClientIdOrderByInceputLaDescIdDesc(3L).getFirst();
        var conflict=AbonamentClient.capture(clientsForTest(user.id),seed.getTip(),NOW.minusSeconds(10).toEpochMilli(),NOW.plusSeconds(200).toEpochMilli(),NOW.toEpochMilli(),AbonamentClient.Sursa.DEMO_SEED);
        memberships.saveAndFlush(conflict);
        event("evt_conflict","checkout.session.completed",sessionId(a),200);
        assertEquals("RECONCILIATION_REQUIRED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
    }
    @Autowired com.fitcore.repository.ClientRepository clientsRepository;
    com.fitcore.model.Client clientsForTest(long id){return clientsRepository.findById(id).orElseThrow();}
    @ParameterizedTest @ValueSource(strings={"missing","bad","modified","old","malformed","live","version","account"})
    void signatureAndEnvironmentFailuresAreRejected(String kind)throws Exception{
        String text=payload("evt_invalid","invoice.paid","in_unknown");
        if(kind.equals("live"))text=text.replace("\"livemode\":false","\"livemode\":true");
        if(kind.equals("version"))text=text.replace(StripeSettings.API_VERSION,"2020-08-27");
        if(kind.equals("account"))text=text.substring(0,text.length()-1)+",\"account\":\"acct_other\"}";
        if(kind.equals("malformed"))text="{";
        String signature=signature(text,Instant.now().getEpochSecond()-(kind.equals("old")?600:0));
        if(kind.equals("modified"))text+=" ";
        var request=post("/api/billing/webhooks/stripe").contentType("application/json").content(text);
        if(!kind.equals("missing"))request.header("Stripe-Signature",kind.equals("bad")?"invalid":signature);
        mvc.perform(request).andExpect(status().isBadRequest());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_events",Integer.class));
    }
    @Test void failedPaymentCanRecoverButStaleFailureCannotUndoSuccess()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);String invoice="in_"+a.path("attemptId").asText().replace("-","");
        ((ObjectNode)resources.get("/v1/invoices/"+invoice)).put("status","open");
        event("evt_failed","invoice.payment_failed",invoice,200);
        assertEquals("PAYMENT_FAILED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        ((ObjectNode)resources.get("/v1/invoices/"+invoice)).put("status","paid");
        event("evt_recovered","invoice.paid",invoice,200);
        event("evt_staleFailure","invoice.payment_failed",invoice,200);
        assertEquals("COMPLETED",db.queryForObject("SELECT state FROM billing_attempts",String.class));
    }
    @Test void laterRenewalIsDurablyDeferredWithoutAnotherInitialPeriod()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);
        event("evt_initial","checkout.session.completed",sessionId(a),200);
        String suffix=a.path("attemptId").asText().replace("-","");
        var later=((ObjectNode)resources.get("/v1/invoices/in_"+suffix)).deepCopy();
        later.put("id","in_cycle");later.put("billing_reason","subscription_cycle");resources.put("/v1/invoices/in_cycle",later);
        event("evt_cycle","invoice.paid","in_cycle",200);
        assertEquals("DEFERRED",db.queryForObject("SELECT state FROM billing_events WHERE id='evt_cycle'",String.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
    }
    @Test void pendingAttemptUniquenessAndInvoiceUniquenessAreRealDatabaseConstraints()throws Exception{
        mapping();var user=member();var a=checkout(user);
        assertThrows(org.springframework.dao.DataAccessException.class,()->db.update("""
            INSERT INTO billing_attempts(id,client_id,offer_id,scope,terms_json,amount,currency,price_id,product_id,interval,interval_count,state,created_at,updated_at)
            SELECT 'other-attempt',client_id,offer_id,scope,terms_json,amount,currency,price_id,product_id,interval,interval_count,state,created_at,updated_at FROM billing_attempts LIMIT 1
            """));
        paid(a);event("evt_unique","checkout.session.completed",sessionId(a),200);
        assertThrows(org.springframework.dao.DataAccessException.class,()->db.update("INSERT INTO billing_payments SELECT * FROM billing_payments LIMIT 1"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->db.update("INSERT INTO billing_events SELECT * FROM billing_events LIMIT 1"));
    }
    @Test void concurrentDistinctWebhookEventsCannotDuplicateTheInvoiceGrant()throws Exception{
        mapping();var user=member();var a=checkout(user);paid(a);
        String first=payload("evt_concurrentA","checkout.session.completed",sessionId(a));
        String second=payload("evt_concurrentB","checkout.session.completed",sessionId(a));
        try(var pool=Executors.newFixedThreadPool(2)){
            var results=pool.invokeAll(List.of((Callable<Integer>)()->mvc.perform(post("/api/billing/webhooks/stripe").contentType("application/json")
                .header("Stripe-Signature",signature(first,Instant.now().getEpochSecond())).content(first)).andReturn().getResponse().getStatus(),
                ()->mvc.perform(post("/api/billing/webhooks/stripe").contentType("application/json")
                .header("Stripe-Signature",signature(second,Instant.now().getEpochSecond())).content(second)).andReturn().getResponse().getStatus()));
            for(var result:results)assertTrue(Set.of(200,503).contains(result.get(30,TimeUnit.SECONDS)));
        }
        event("evt_concurrentA","checkout.session.completed",sessionId(a),200);
        event("evt_concurrentB","checkout.session.completed",sessionId(a),200);
        assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
    }
    @Test void concurrentCheckoutRequestsHaveOneDurableAttemptAndSession()throws Exception{
        mapping();var user=member();var csrf=body(send(get("/api/auth/csrf"),user.session,null,200));
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Integer> work=()->mvc.perform(post("/api/billing/checkout").session(user.session)
                .header(csrf.path("headerName").asText(),csrf.path("token").asText()).contentType("application/json").content("{\"offerId\":1}")).andReturn().getResponse().getStatus();
            var results=pool.invokeAll(List.of(work,work));var statuses=new ArrayList<Integer>();for(var r:results)statuses.add(r.get(30,TimeUnit.SECONDS));
            assertTrue(statuses.contains(200));assertTrue(statuses.stream().allMatch(s->s==200||s==409));
        }
        checkout(user);assertEquals(1,db.queryForObject("SELECT count(*) FROM billing_attempts",Integer.class));assertEquals(1,customerCreates.get());assertEquals(1,sessionCreates.get());
    }
}
