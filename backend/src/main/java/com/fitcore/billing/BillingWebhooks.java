package com.fitcore.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.net.Webhook;
import java.time.Clock;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class BillingWebhooks {
    private final StripeSettings cfg;private final BillingService billing;private final JdbcTemplate db;private final Clock clock;private final ObjectMapper json;
    public BillingWebhooks(StripeSettings cfg,BillingService billing,JdbcTemplate db,Clock clock,ObjectMapper json) {
        this.cfg=cfg;this.billing=billing;this.db=db;this.clock=clock;this.json=json;
    }
    public void receive(String payload,String signature) {
        if(!cfg.enabled())throw new BillingFailure(404,"STRIPE_DISABLED");
        String id,type,object;
        try {
            var event=Webhook.constructEvent(payload,signature,cfg.webhookSecret());
            var tree=json.readTree(payload);
            if(!Boolean.FALSE.equals(event.getLivemode()) || event.getAccount()!=null || !StripeSettings.API_VERSION.equals(event.getApiVersion()))
                throw new BillingFailure(400,"WEBHOOK_CONTEXT_INVALID");
            id=event.getId();type=event.getType();object=tree.at("/data/object/id").asText();
            if(id==null || !id.matches("evt_[A-Za-z0-9]+") || !object.matches("[A-Za-z0-9_]+") || type==null)
                throw new BillingFailure(400,"WEBHOOK_INVALID");
        } catch(BillingFailure failure){throw failure;}
        catch(Exception failure){throw new BillingFailure(400,"WEBHOOK_SIGNATURE_INVALID");}
        db.update("INSERT OR IGNORE INTO billing_events(id,scope,type,object_id,state,created_at,updated_at) VALUES(?,?,?,?,'RECEIVED',?,?)",
                id,cfg.scope(),type,object,clock.millis(),clock.millis());
        var row=db.queryForMap("SELECT * FROM billing_events WHERE id=?",id);
        BillingService.need(cfg.scope().equals(row.get("scope")) && type.equals(row.get("type")) && object.equals(row.get("object_id")),"EVENT_CONFLICT");
        if(row.get("state").equals("PROCESSED"))return;
        process(id);
    }
    public void retry(String id) { if(!cfg.enabled())throw new BillingFailure(409,"STRIPE_DISABLED");process(id); }
    private void process(String id) {
        var rows=db.queryForList("SELECT * FROM billing_events WHERE id=? AND scope=?",id,cfg.scope());
        if(rows.isEmpty())throw new BillingFailure(404,"EVENT_NOT_FOUND");
        var row=rows.getFirst();
        db.update("UPDATE billing_events SET attempts=attempts+1,updated_at=? WHERE id=?",clock.millis(),id);
        try {
            billing.processEvent((String)row.get("type"),(String)row.get("object_id"));
            finish(id,"PROCESSED",null);
        } catch(BillingFailure failure) {
            if(failure.getMessage().startsWith("DEFERRED_")) {finish(id,"DEFERRED",failure.getMessage());return;}
            if(failure.status==409){finish(id,"RECONCILIATION_REQUIRED",failure.getMessage());return;}
            finish(id,"RETRY",failure.getMessage());throw new BillingFailure(503,"WEBHOOK_RETRY");
        } catch(RuntimeException failure){finish(id,"RETRY","PROCESSING_RETRY");throw new BillingFailure(503,"WEBHOOK_RETRY");}
    }
    private void finish(String id,String state,String reason) {db.update("UPDATE billing_events SET state=?,reason=?,updated_at=? WHERE id=?",state,reason,clock.millis(),id);}
}
