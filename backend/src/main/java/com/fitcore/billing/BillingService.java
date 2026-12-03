package com.fitcore.billing;

import com.fasterxml.jackson.databind.*;
import com.fitcore.dto.business.OfferResponse;
import com.fitcore.membership.MembershipEligibility;
import com.fitcore.model.*;
import com.fitcore.repository.*;
import com.fitcore.security.ResourceAccess;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BillingService {
    private final StripeSettings cfg; private final StripeApi api; private final JdbcTemplate db;
    private final TransactionTemplate transaction; private final ObjectMapper json; private final Clock clock;
    private final ResourceAccess access; private final TipAbonamentRepository offers; private final ClientRepository clients;
    private final AbonamentClientRepository memberships; private final MembershipEligibility eligibility; private final EntityManager em;
    public BillingService(StripeSettings cfg,StripeApi api,JdbcTemplate db,PlatformTransactionManager manager,ObjectMapper json,
            Clock clock,ResourceAccess access,TipAbonamentRepository offers,ClientRepository clients,
            AbonamentClientRepository memberships,MembershipEligibility eligibility,EntityManager em) {
        this.cfg=cfg;this.api=api;this.db=db;transaction=new TransactionTemplate(manager);this.json=json;this.clock=clock;
        this.access=access;this.offers=offers;this.clients=clients;this.memberships=memberships;this.eligibility=eligibility;this.em=em;
    }
    private <T>T tx(Supplier<T> work) { return transaction.execute(s->work.get()); }
    private long now() { return clock.millis(); }
    private void enabled() { if(!cfg.enabled()) throw new BillingFailure(409,"STRIPE_DISABLED"); }
    static void need(boolean condition,String code) { if(!condition) throw new BillingFailure(409,code); }
    static String id(JsonNode node) { return node.isTextual()?node.asText():node.path("id").asText(); }
    static String at(JsonNode node,String path) { return node.at(path).asText(); }
    static void sandbox(JsonNode node) { need(node.has("livemode") && node.path("livemode").isBoolean() && !node.path("livemode").asBoolean(),"STRIPE_LIVE_OR_INVALID"); }
    private JsonNode get(String path) { return api.call("GET",path,Map.of(),null); }
    private JsonNode post(String path,Map<String,String> params,String key) { return api.call("POST",path,params,key); }
    private String encode(Object value) { try{return json.writeValueAsString(value);}catch(Exception e){throw new BillingFailure(500,"BILLING_INTERNAL");} }
    JsonNode decode(String value) { try{return json.readTree(value);}catch(Exception e){throw new BillingFailure(500,"BILLING_INTERNAL");} }
    private String hash(TipAbonament offer) {
        var codes=offer.getEntitlements().stream().map(Enum::name).sorted().toList();
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(List.of(offer.getId(),offer.getDenumire(),
                offer.getPretBani(),offer.getMoneda(),offer.getDurataZile(),Objects.toString(offer.getBeneficii(),""),codes)).getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new BillingFailure(500,"BILLING_INTERNAL");}
    }
    private Map<String,Object> one(String query,Object... params) {
        var rows=db.queryForList(query,params);return rows.isEmpty()?null:rows.getFirst();
    }
    private Map<String,Object> attempt(String id) { var row=one("SELECT * FROM billing_attempts WHERE id=? AND scope=?",id,cfg.scope());if(row==null)throw ResourceAccess.denied();return row; }
    private Map<String,Object> owned(String id) {
        long client=access.requireRole("CLIENT");var row=attempt(id);
        if(((Number)row.get("client_id")).longValue()!=client)throw ResourceAccess.denied();return row;
    }
    private TipAbonament offer(long id) { var offer=offers.findById(id).orElseThrow(()->new BillingFailure(404,"OFFER_NOT_FOUND"));need(offer.disponibil(),"OFFER_UNAVAILABLE");return offer; }
    public Map<String,Object> catalog() {
        access.currentId();
        return tx(()->{
            boolean admin=access.hasRole("ADMIN");
            var list=new ArrayList<Map<String,Object>>();
            for(var offer:offers.findAll()) {
                if(!admin && !offer.disponibil())continue;
                var mapping=one("SELECT * FROM billing_mappings WHERE offer_id=? AND scope=?",offer.getId(),cfg.scope());
                var row=new LinkedHashMap<String,Object>();row.put("offerId",offer.getId());
                row.put("ready",cfg.enabled() && offer.disponibil() && mapping!=null && hash(offer).equals(mapping.get("terms_hash")));
                if(mapping!=null) {
                    row.put("interval",mapping.get("interval"));row.put("intervalCount",mapping.get("interval_count"));
                    if(admin){row.put("productId",mapping.get("product_id"));row.put("priceId",mapping.get("price_id"));row.put("verifiedAt",mapping.get("verified_at"));}
                }
                list.add(row);
            }
            var result=new LinkedHashMap<String,Object>();result.put("enabled",cfg.enabled());result.put("sandbox",true);result.put("offers",list);
            if(access.hasRole("CLIENT")) {
                var pending=one("SELECT * FROM billing_attempts WHERE client_id=? AND scope=? AND state NOT IN ('COMPLETED','EXPIRED') ORDER BY created_at DESC LIMIT 1",access.currentId(),cfg.scope());
                result.put("pending",pending==null?null:status(pending));
            }
            return result;
        });
    }
    public Map<String,Object> mapping(long offerId,String product,String price,String interval,int count) {
        access.requireRole("ADMIN");enabled();
        need(product.matches("prod_[A-Za-z0-9]+") && price.matches("price_[A-Za-z0-9]+"),"MAPPING_INVALID");
        var snapshot=tx(()->{var o=offer(offerId);validateInterval(interval,count,o.getDurataZile());return OfferResponse.from(o);});
        verifyPrice(product,price,interval,count,snapshot.pretBani());
        return tx(()->{
            var o=offer(offerId);need(snapshot.equals(OfferResponse.from(o)),"OFFER_CHANGED");
            db.update("""
                INSERT INTO billing_mappings VALUES(?,?,?,?,?,?,?,?)
                ON CONFLICT(offer_id,scope) DO UPDATE SET product_id=excluded.product_id,price_id=excluded.price_id,
                interval=excluded.interval,interval_count=excluded.interval_count,terms_hash=excluded.terms_hash,verified_at=excluded.verified_at
                """,offerId,cfg.scope(),product,price,interval,count,hash(o),now());
            return Map.of("verified",true);
        });
    }
    private void validateInterval(String interval,int count,int days) {
        need(count>=1 && count<=365 && (interval.equals("day") && count==days || interval.equals("week") && (long)count*7==days),"INTERVAL_MISMATCH");
    }
    private void verifyPrice(String product,String price,String interval,int count,long amount) {
        var p=get("/v1/prices/"+price);sandbox(p);
        need(p.path("active").asBoolean() && "recurring".equals(p.path("type").asText()) && id(p.path("product")).equals(product)
            && p.path("unit_amount").isIntegralNumber() && p.path("unit_amount").asLong()==amount && "ron".equals(p.path("currency").asText())
            && interval.equals(at(p,"/recurring/interval")) && p.at("/recurring/interval_count").asInt()==count
            && "licensed".equals(at(p,"/recurring/usage_type")) && "per_unit".equals(p.path("billing_scheme").asText()),"PRICE_MISMATCH");
        var productObject=get("/v1/products/"+product);sandbox(productObject);need(productObject.path("active").asBoolean(),"PRODUCT_INACTIVE");
    }
    public Map<String,Object> checkout(long offerId) {
        long client=access.requireRole("CLIENT");enabled();
        // Read-only remote validation cannot leave a failed first selection holding a purchase slot.
        if(one("SELECT id FROM billing_attempts WHERE client_id=? AND scope=? AND state IN ('CREATING','OPEN','CONFIRMING','PAYMENT_FAILED','RECONCILIATION_REQUIRED')",client,cfg.scope())==null) {
            var preflight=tx(()->{
                need(eligibility.history(client).stream().noneMatch(m->m.getStare()==AbonamentClient.Stare.OPEN && m.getExpiraLa()>now()),"MEMBERSHIP_ALREADY_EXISTS");
                var o=offer(offerId);var mapping=one("SELECT * FROM billing_mappings WHERE offer_id=? AND scope=?",offerId,cfg.scope());
                need(mapping!=null && hash(o).equals(mapping.get("terms_hash")),"MAPPING_REQUIRED");
                var copy=new HashMap<>(mapping);copy.put("amount",o.getPretBani());return copy;
            });
            verifyPrice((String)preflight.get("product_id"),(String)preflight.get("price_id"),(String)preflight.get("interval"),
                    ((Number)preflight.get("interval_count")).intValue(),((Number)preflight.get("amount")).longValue());
        }
        String attemptId=tx(()->{
            var pending=one("SELECT * FROM billing_attempts WHERE client_id=? AND scope=? AND state IN ('CREATING','OPEN','CONFIRMING','PAYMENT_FAILED','RECONCILIATION_REQUIRED')",client,cfg.scope());
            if(pending!=null){need(((Number)pending.get("offer_id")).longValue()==offerId,"CHECKOUT_CONFLICT");return (String)pending.get("id");}
            need(eligibility.history(client).stream().noneMatch(m->m.getStare()==AbonamentClient.Stare.OPEN && m.getExpiraLa()>now()),"MEMBERSHIP_ALREADY_EXISTS");
            need(one("SELECT id FROM billing_attempts WHERE client_id=? AND scope=? AND subscription_id IS NOT NULL AND COALESCE(subscription_status,'unknown') NOT IN ('canceled','incomplete_expired')",client,cfg.scope())==null,"SUBSCRIPTION_CONFLICT");
            var o=offer(offerId);var mapping=one("SELECT * FROM billing_mappings WHERE offer_id=? AND scope=?",offerId,cfg.scope());
            need(mapping!=null && hash(o).equals(mapping.get("terms_hash")),"MAPPING_REQUIRED");
            String id=UUID.randomUUID().toString();
            db.update("""
                INSERT INTO billing_attempts(id,client_id,offer_id,scope,terms_json,amount,currency,price_id,product_id,interval,interval_count,state,created_at,updated_at)
                VALUES(?,?,?,?,?,?,'ron',?,?,?,?,'CREATING',?,?)
                """,id,client,offerId,cfg.scope(),encode(OfferResponse.from(o)),o.getPretBani(),mapping.get("price_id"),
                mapping.get("product_id"),mapping.get("interval"),mapping.get("interval_count"),now(),now());
            db.update("INSERT OR IGNORE INTO billing_customers(id,client_id,scope,created_at) VALUES(?,?,?,?)",UUID.randomUUID().toString(),client,cfg.scope(),now());
            return id;
        });
        return resume(attemptId);
    }
    private Map<String,Object> resume(String attemptId) {
        var a=attempt(attemptId);
        if(a.get("session_id")!=null)return refreshInternal(a);
        need(!a.get("state").equals("RECONCILIATION_REQUIRED"),"RECONCILIATION_REQUIRED");
        if(now()-((Number)a.get("created_at")).longValue()>23*3600000L) {
            mark(attemptId,"RECONCILIATION_REQUIRED","IDEMPOTENCY_WINDOW");throw new BillingFailure(409,"RECONCILIATION_REQUIRED");
        }
        verifyPrice((String)a.get("product_id"),(String)a.get("price_id"),(String)a.get("interval"),((Number)a.get("interval_count")).intValue(),((Number)a.get("amount")).longValue());
        var association=one("SELECT * FROM billing_customers WHERE client_id=? AND scope=?",a.get("client_id"),cfg.scope());
        String customer=(String)association.get("customer_id");
        if(customer==null) {
            if(now()-((Number)association.get("created_at")).longValue()>=23*3600000L) {
                mark(attemptId,"RECONCILIATION_REQUIRED","CUSTOMER_IDEMPOTENCY_WINDOW");
                throw new BillingFailure(409,"RECONCILIATION_REQUIRED");
            }
            var c=post("/v1/customers",Map.of("metadata[fitcore_customer]",(String)association.get("id"),"metadata[fitcore_scope]",cfg.scope()),"fc-customer-"+association.get("id"));
            sandbox(c);customer=c.path("id").asText();need(customer.matches("cus_[A-Za-z0-9]+"),"CUSTOMER_INVALID");
            final String linked=customer;
            tx(()->{db.update("UPDATE billing_customers SET customer_id=? WHERE id=? AND customer_id IS NULL",linked,association.get("id"));return null;});
            need(customer.equals(one("SELECT customer_id FROM billing_customers WHERE id=?",association.get("id")).get("customer_id")),"CUSTOMER_CONFLICT");
        }
        var c=get("/v1/customers/"+customer);sandbox(c);
        need(!c.path("deleted").asBoolean() && at(c,"/metadata/fitcore_customer").equals(association.get("id"))
                && at(c,"/metadata/fitcore_scope").equals(cfg.scope()),"CUSTOMER_INVALID");
        final String linked=customer;
        tx(()->{db.update("UPDATE billing_attempts SET customer_id=?,updated_at=? WHERE id=?",linked,now(),attemptId);return null;});
        Map<String,String> params=new LinkedHashMap<>();
        params.put("mode","subscription");params.put("customer",customer);params.put("client_reference_id",attemptId);
        params.put("line_items[0][price]",(String)a.get("price_id"));params.put("line_items[0][quantity]","1");
        params.put("allowed_payment_method_types[0]","card");params.put("allow_promotion_codes","false");
        params.put("automatic_tax[enabled]","false");params.put("billing_address_collection","auto");
        params.put("success_url",cfg.successUrl()+"?attempt="+attemptId+"&result=success");
        params.put("cancel_url",cfg.cancelUrl()+"?attempt="+attemptId+"&result=cancel");
        params.put("metadata[fitcore_attempt]",attemptId);params.put("metadata[fitcore_scope]",cfg.scope());
        params.put("subscription_data[metadata][fitcore_attempt]",attemptId);params.put("subscription_data[metadata][fitcore_scope]",cfg.scope());
        JsonNode session;
        try {
            // Pre-execution validation has no saved Stripe result. Corrected requests
            // retain this key; an uncertain/cached outcome must never rotate it.
            session=post("/v1/checkout/sessions",params,"fc-checkout-"+attemptId);
        } catch(BillingFailure failure) {
            if(failure.getMessage().equals("STRIPE_REQUEST_INVALID"))tx(()->{
                db.update("UPDATE billing_attempts SET reason='STRIPE_REQUEST_INVALID',updated_at=? WHERE id=? AND state='CREATING' AND session_id IS NULL",now(),attemptId);
                return null;
            });
            if(failure.getMessage().equals("STRIPE_IDEMPOTENCY_CONFLICT"))mark(attemptId,"RECONCILIATION_REQUIRED","STRIPE_IDEMPOTENCY_CONFLICT");
            throw failure;
        }
        validateSession(attempt(attemptId),session);
        tx(()->{bindSession(attemptId,session);return null;});
        return status(attempt(attemptId));
    }
    static void hosted(String url) {
        try{var u=java.net.URI.create(url);need("https".equals(u.getScheme()) && "checkout.stripe.com".equals(u.getHost())
                && u.getUserInfo()==null && u.getPort()==-1 && u.getPath().startsWith("/c/pay/"),"CHECKOUT_URL_INVALID");}
        catch(IllegalArgumentException ex){throw new BillingFailure(502,"CHECKOUT_URL_INVALID");}
    }
    private void validateSession(Map<String,Object>a,JsonNode session) {
        sandbox(session);
        // Endive renamed only the creation filter, not this response field.
        need("hosted_page".equals(session.path("ui_mode").asText())
                && session.path("payment_method_types").isArray() && session.path("payment_method_types").size()==1
                && "card".equals(session.path("payment_method_types").get(0).asText()),"SESSION_PAYMENT_METHOD_MISMATCH");
        need("subscription".equals(session.path("mode").asText()) && id(session.path("customer")).equals(a.get("customer_id"))
                && session.path("client_reference_id").asText().equals(a.get("id")) && at(session,"/metadata/fitcore_attempt").equals(a.get("id"))
                && at(session,"/metadata/fitcore_scope").equals(cfg.scope()) && session.path("currency").asText().equals("ron")
                && session.path("amount_total").asLong(-1)==((Number)a.get("amount")).longValue(),"SESSION_MISMATCH");
        need(!session.at("/automatic_tax/enabled").asBoolean() && session.path("total_details").path("amount_discount").asLong()==0
                && session.path("total_details").path("amount_tax").asLong()==0,"UNSUPPORTED_PRICING");
        var lines=get("/v1/checkout/sessions/"+session.path("id").asText()+"/line_items?limit=2");
        need(!lines.path("has_more").asBoolean() && lines.path("data").size()==1,"SESSION_ITEMS_MISMATCH");
        var line=lines.path("data").get(0);
        need(line.path("quantity").asLong()==1 && id(line.path("price")).equals(a.get("price_id")),"SESSION_ITEMS_MISMATCH");
        if(!session.path("url").isNull() && !session.path("url").isMissingNode())hosted(session.path("url").asText());
    }
    private void bindSession(String id,JsonNode session) {
        var a=attempt(id);need(a.get("session_id")==null || a.get("session_id").equals(session.path("id").asText()),"SESSION_CONFLICT");
        db.update("UPDATE billing_attempts SET session_id=?,checkout_url=?,updated_at=?,reason=CASE WHEN state='CREATING' THEN NULL ELSE reason END,state=CASE WHEN state='CREATING' THEN 'OPEN' ELSE state END WHERE id=?",
                session.path("id").asText(),session.path("url").isTextual()?session.path("url").asText():null,now(),id);
    }
    private void mark(String id,String state,String reason) {
        tx(()->{db.update("UPDATE billing_attempts SET state=?,reason=?,updated_at=? WHERE id=? AND state<>'COMPLETED'",state,reason,now(),id);return null;});
    }
    public Map<String,Object> statusOwned(String id) { return status(owned(id)); }
    public Map<String,Object> refreshOwned(String id) {enabled();var a=owned(id);return a.get("session_id")==null?resume(id):refreshInternal(a);}
    private Map<String,Object> status(Map<String,Object>a) {
        var out=new LinkedHashMap<String,Object>();out.put("attemptId",a.get("id"));out.put("state",a.get("state"));
        out.put("membershipId",a.get("membership_id"));out.put("reason",a.get("reason"));out.put("sandbox",true);
        out.put("checkoutUrl",Set.of("OPEN","PAYMENT_FAILED").contains(a.get("state"))?a.get("checkout_url"):null);return out;
    }
    private Map<String,Object> refreshInternal(Map<String,Object>a) {
        if(a.get("state").equals("COMPLETED"))return status(a);
        var session=get("/v1/checkout/sessions/"+a.get("session_id"));validateSession(a,session);
        if("expired".equals(session.path("status").asText()) && id(session.path("subscription")).isEmpty())mark((String)a.get("id"),"EXPIRED","CHECKOUT_EXPIRED");
        else if("complete".equals(session.path("status").asText()) && !id(session.path("subscription")).isEmpty())confirm(a,session);
        return status(attempt((String)a.get("id")));
    }
    void processEvent(String type,String objectId) {
        if(type.startsWith("checkout.session.")) {
            var session=get("/v1/checkout/sessions/"+objectId);sandbox(session);
            String attemptId=at(session,"/metadata/fitcore_attempt");
            if(!attemptId.matches("[a-f0-9-]{36}"))throw new BillingFailure(409,"DEFERRED_UNRELATED");
            var a=attempt(attemptId);validateSession(a,session);
            tx(()->{bindSession(attemptId,session);return null;});
            refreshInternal(attempt(attemptId));return;
        }
        if(type.startsWith("invoice.")) {
            var invoice=get("/v1/invoices/"+objectId);sandbox(invoice);
            String subId=id(invoice.at("/parent/subscription_details/subscription"));
            if(subId.isEmpty())throw new BillingFailure(409,"DEFERRED_UNRELATED");
            var sub=get("/v1/subscriptions/"+subId);sandbox(sub);
            String attemptId=at(sub,"/metadata/fitcore_attempt");
            if(!attemptId.matches("[a-f0-9-]{36}"))throw new BillingFailure(409,"DEFERRED_UNRELATED");
            var a=attempt(attemptId);
            if(!"subscription_create".equals(invoice.path("billing_reason").asText()))throw new BillingFailure(409,"DEFERRED_RECURRING");
            if(a.get("session_id")==null) {
                var sessions=get("/v1/checkout/sessions?subscription="+subId+"&limit=2");
                need(sessions.path("data").size()==1 && !sessions.path("has_more").asBoolean(),"SESSION_PENDING");
                var session=sessions.path("data").get(0);validateSession(a,session);
                tx(()->{bindSession(attemptId,session);return null;});a=attempt(attemptId);
            }
            var session=get("/v1/checkout/sessions/"+a.get("session_id"));validateSession(a,session);
            need(id(session.path("invoice")).equals(objectId),"INITIAL_INVOICE_MISMATCH");
            if(type.equals("invoice.payment_failed") && !"paid".equals(invoice.path("status").asText()))mark(attemptId,"PAYMENT_FAILED","PAYMENT_FAILED");
            else confirm(a,session);
            return;
        }
        throw new BillingFailure(409,"DEFERRED_RECURRING");
    }
    private void confirm(Map<String,Object>a,JsonNode session) {
        String attemptId=(String)a.get("id");if(a.get("state").equals("COMPLETED"))return;
        String subId=id(session.path("subscription")),invoiceId=id(session.path("invoice"));
        if(invoiceId.isEmpty()){mark(attemptId,"CONFIRMING","INVOICE_PENDING");throw new BillingFailure(503,"INVOICE_PENDING");}
        var sub=get("/v1/subscriptions/"+subId);sandbox(sub);
        var invoice=get("/v1/invoices/"+invoiceId);sandbox(invoice);
        if(!"paid".equals(invoice.path("status").asText())){mark(attemptId,"CONFIRMING","PAYMENT_PENDING");return;}
        try {
            need("complete".equals(session.path("status").asText()) && "paid".equals(session.path("payment_status").asText()),"PAYMENT_UNCONFIRMED");
            need("active".equals(sub.path("status").asText()) && sub.path("trial_start").isNull() && sub.path("trial_end").isNull()
                && id(sub.path("customer")).equals(a.get("customer_id")) && at(sub,"/metadata/fitcore_attempt").equals(attemptId)
                && at(sub,"/metadata/fitcore_scope").equals(cfg.scope()),"SUBSCRIPTION_MISMATCH");
            need(sub.path("items").path("data").size()==1 && !sub.path("items").path("has_more").asBoolean(),"SUBSCRIPTION_ITEMS_MISMATCH");
            var item=sub.path("items").path("data").get(0);var price=item.path("price");sandbox(price);
            need(item.path("quantity").asLong()==1 && id(price).equals(a.get("price_id")) && price.path("unit_amount").asLong()==((Number)a.get("amount")).longValue()
                    && price.path("currency").asText().equals("ron") && at(price,"/recurring/interval").equals(a.get("interval"))
                    && price.at("/recurring/interval_count").asInt()==((Number)a.get("interval_count")).intValue(),"SUBSCRIPTION_PRICE_MISMATCH");
            long amount=((Number)a.get("amount")).longValue();
            need("subscription_create".equals(invoice.path("billing_reason").asText()) && id(invoice.path("customer")).equals(a.get("customer_id"))
                && id(invoice.at("/parent/subscription_details/subscription")).equals(subId) && "ron".equals(invoice.path("currency").asText())
                && invoice.path("amount_paid").asLong()==amount && invoice.path("amount_due").asLong()==amount && invoice.path("total").asLong()==amount
                && invoice.path("amount_remaining").asLong(-1)==0 && !invoice.path("paid_out_of_band").asBoolean()
                && "charge_automatically".equals(invoice.path("collection_method").asText()) && invoice.path("amount_overpaid").asLong()==0
                && invoice.path("starting_balance").asLong()==0 && invoice.path("ending_balance").asLong()==0
                && invoice.path("pre_payment_credit_notes_amount").asLong()==0 && invoice.path("post_payment_credit_notes_amount").asLong()==0
                && invoice.path("discounts").size()==0 && !invoice.at("/automatic_tax/enabled").asBoolean(),"INVOICE_MISMATCH");
            var lines=get("/v1/invoices/"+invoiceId+"/lines?limit=2");
            need(lines.path("data").size()==1 && !lines.path("has_more").asBoolean(),"INVOICE_LINES_MISMATCH");
            var line=lines.path("data").get(0);sandbox(line);
            need(id(line.at("/pricing/price_details/price")).equals(a.get("price_id")) && line.path("quantity").asLong()==1
                && line.path("amount").asLong()==amount && "ron".equals(line.path("currency").asText())
                && !line.at("/parent/subscription_item_details/proration").asBoolean()
                && id(line.at("/parent/subscription_item_details/subscription")).equals(subId)
                && id(line.at("/parent/subscription_item_details/subscription_item")).equals(item.path("id").asText())
                && line.path("discount_amounts").size()==0 && line.path("taxes").size()==0,"INVOICE_LINES_MISMATCH");
            long start=line.at("/period/start").asLong()*1000,end=line.at("/period/end").asLong()*1000;
            need(start>0 && end>start,"PERIOD_INVALID");
            var payments=get("/v1/invoice_payments?invoice="+invoiceId+"&limit=2");
            need(payments.path("data").size()==1 && !payments.path("has_more").asBoolean(),"CARD_PAYMENT_REQUIRED");
            var payment=payments.path("data").get(0);sandbox(payment);
            need("paid".equals(payment.path("status").asText()) && id(payment.path("invoice")).equals(invoiceId)
                    && payment.path("is_default").asBoolean() && payment.path("amount_requested").asLong()==amount
                    && payment.path("amount_paid").asLong()==amount && "ron".equals(payment.path("currency").asText())
                    && "payment_intent".equals(at(payment,"/payment/type")),"CARD_PAYMENT_REQUIRED");
            String piId=id(payment.at("/payment/payment_intent"));var pi=get("/v1/payment_intents/"+piId);sandbox(pi);
            need("succeeded".equals(pi.path("status").asText()) && pi.path("amount_received").asLong()==amount
                    && pi.path("amount").asLong()==amount && "ron".equals(pi.path("currency").asText())
                    && id(pi.path("customer")).equals(a.get("customer_id")),"CARD_PAYMENT_REQUIRED");
            var charge=get("/v1/charges/"+id(pi.path("latest_charge")));sandbox(charge);
            need(charge.path("paid").asBoolean() && !charge.path("refunded").asBoolean() && !charge.path("disputed").asBoolean()
                    && charge.path("amount_captured").asLong()==amount && id(charge.path("payment_intent")).equals(piId)
                    && id(charge.path("customer")).equals(a.get("customer_id")) && "card".equals(at(charge,"/payment_method_details/type")),"CARD_PAYMENT_REQUIRED");
            long paidAt=payment.at("/status_transitions/paid_at").asLong()*1000;need(paidAt>0,"PAYMENT_TIME_REQUIRED");
            fulfillInitial(a,sub,invoiceId,subId,piId,amount,paidAt,start,end);
        } catch(BillingFailure validation) {
            mark(attemptId,"RECONCILIATION_REQUIRED",validation.getMessage());throw validation;
        }
    }
    /** Only the verified canonical-payment path above can call this grant transaction. */
    private void fulfillInitial(Map<String,Object> a,JsonNode sub,String invoiceId,String subId,String piId,
            long amount,long paidAt,long start,long end) {
        String attemptId=(String)a.get("id");
        tx(()->{
            var latest=attempt(attemptId);if(latest.get("state").equals("COMPLETED"))return null;
            var terms=decode((String)a.get("terms_json"));long client=((Number)a.get("client_id")).longValue();
            boolean conflict=eligibility.history(client).stream().anyMatch(m->m.getStare()==AbonamentClient.Stare.OPEN && start<m.getExpiraLa() && m.getInceputLa()<end);
            Long membershipId=null;
            if(!conflict) {
                var snapshot=new TipAbonament();snapshot.setId(((Number)a.get("offer_id")).longValue());
                snapshot.setDenumire(terms.path("denumire").asText());snapshot.setPretBani(amount);snapshot.setMoneda("RON");
                snapshot.setDurataZile(terms.path("durataZile").asInt());snapshot.setBeneficii(terms.path("beneficii").isNull()?null:terms.path("beneficii").asText());
                var codes=new HashSet<Entitlement>();terms.path("entitlements").forEach(code->codes.add(Entitlement.valueOf(code.asText())));snapshot.setEntitlements(codes);
                var membership=AbonamentClient.capture(clients.findById(client).orElseThrow(),snapshot,start,end,now(),AbonamentClient.Sursa.VERIFIED_BILLING);
                membership.setTip(em.getReference(TipAbonament.class,snapshot.getId()));membershipId=memberships.saveAndFlush(membership).getId();
            }
            db.update("""
                INSERT INTO billing_payments VALUES(?,?,?,?,?,?,?,?,?,?,?,?,'SANDBOX_PAID')
                ON CONFLICT(invoice_id) DO NOTHING
                """,invoiceId,attemptId,cfg.scope(),client,a.get("customer_id"),subId,piId,amount,"ron",paidAt,start,end);
            need(attemptId.equals(one("SELECT attempt_id FROM billing_payments WHERE invoice_id=?",invoiceId).get("attempt_id")),"INVOICE_CONFLICT");
            db.update("UPDATE billing_attempts SET state=?,reason=?,subscription_id=?,subscription_status=?,invoice_id=?,membership_id=?,updated_at=? WHERE id=?",
                conflict?"RECONCILIATION_REQUIRED":"COMPLETED",conflict?"MEMBERSHIP_CONFLICT":null,subId,sub.path("status").asText(),invoiceId,membershipId,now(),attemptId);
            return null;
        });
    }

}
