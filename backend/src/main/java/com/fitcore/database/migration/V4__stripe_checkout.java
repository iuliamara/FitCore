package com.fitcore.database.migration;

import java.sql.Connection;
import java.util.*;
import org.flywaydb.core.api.migration.*;

public final class V4__stripe_checkout extends BaseJavaMigration {
    @Override public Integer getChecksum() { return 2026120201; }
    @Override public void migrate(Context context) throws Exception {
        Connection c=context.getConnection();
        List<String> definitions=new ArrayList<>();
        String membership="",benefits=""; long sequence=0;
        try(var sql=c.createStatement();var rows=sql.executeQuery("SELECT type,name,sql FROM sqlite_master WHERE tbl_name IN ('abonamente_clienti','membership_entitlements') AND sql IS NOT NULL ORDER BY type")) {
            while(rows.next()) {
                if(rows.getString("name").equals("abonamente_clienti")) membership=rows.getString("sql");
                else if(rows.getString("name").equals("membership_entitlements")) benefits=rows.getString("sql");
                else definitions.add(rows.getString("sql"));
            }
        }
        try(var sql=c.createStatement();var rows=sql.executeQuery("SELECT seq FROM sqlite_sequence WHERE name='abonamente_clienti'")) { if(rows.next()) sequence=rows.getLong(1); }
        try(var sql=c.createStatement()) {
            sql.execute("ALTER TABLE membership_entitlements RENAME TO old_benefits_v4");
            sql.execute("ALTER TABLE abonamente_clienti RENAME TO old_memberships_v4");
            sql.execute(membership.replace("'LOCAL_SIMULATION'","'LOCAL_SIMULATION','VERIFIED_BILLING'"));
            sql.execute(benefits);
            sql.execute("INSERT INTO abonamente_clienti SELECT * FROM old_memberships_v4");
            sql.execute("INSERT INTO membership_entitlements SELECT * FROM old_benefits_v4");
            sql.execute("DROP TABLE old_benefits_v4");
            sql.execute("DROP TABLE old_memberships_v4");
            sql.execute("UPDATE sqlite_sequence SET seq=max(seq,"+sequence+") WHERE name='abonamente_clienti'");
            for(String definition:definitions) sql.execute(definition);
            sql.execute("""
                CREATE TABLE billing_customers(
                id TEXT PRIMARY KEY, client_id INTEGER NOT NULL REFERENCES clients(id), scope TEXT NOT NULL,
                customer_id TEXT UNIQUE, created_at INTEGER NOT NULL, UNIQUE(client_id,scope))
                """);
            sql.execute("""
                CREATE TABLE billing_mappings(
                offer_id INTEGER NOT NULL REFERENCES tipuri_abonament(id), scope TEXT NOT NULL,
                product_id TEXT NOT NULL, price_id TEXT NOT NULL, interval TEXT NOT NULL CHECK(interval IN ('day','week','month','year')),
                interval_count INTEGER NOT NULL CHECK(interval_count BETWEEN 1 AND 365),
                terms_hash TEXT NOT NULL, verified_at INTEGER NOT NULL, PRIMARY KEY(offer_id,scope), UNIQUE(scope,price_id))
                """);
            sql.execute("""
                CREATE TABLE billing_attempts(
                id TEXT PRIMARY KEY, client_id INTEGER NOT NULL REFERENCES clients(id), offer_id INTEGER NOT NULL REFERENCES tipuri_abonament(id),
                scope TEXT NOT NULL, terms_json TEXT NOT NULL, amount INTEGER NOT NULL CHECK(typeof(amount)='integer' AND amount>0),
                currency TEXT NOT NULL CHECK(currency='ron'), price_id TEXT NOT NULL, product_id TEXT NOT NULL,
                interval TEXT NOT NULL CHECK(interval IN ('day','week','month','year')), interval_count INTEGER NOT NULL CHECK(interval_count>0),
                customer_id TEXT, session_id TEXT UNIQUE, subscription_id TEXT UNIQUE, invoice_id TEXT UNIQUE,
                subscription_status TEXT, checkout_url TEXT,
                state TEXT NOT NULL CHECK(state IN ('CREATING','OPEN','CONFIRMING','COMPLETED','EXPIRED','PAYMENT_FAILED','RECONCILIATION_REQUIRED')),
                membership_id INTEGER UNIQUE REFERENCES abonamente_clienti(id), reason TEXT,
                created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)
                """);
            sql.execute("CREATE UNIQUE INDEX billing_one_pending ON billing_attempts(client_id,scope) WHERE state IN ('CREATING','OPEN','CONFIRMING','PAYMENT_FAILED','RECONCILIATION_REQUIRED')");
            sql.execute("""
                CREATE TABLE billing_payments(
                invoice_id TEXT PRIMARY KEY, attempt_id TEXT NOT NULL UNIQUE REFERENCES billing_attempts(id),
                scope TEXT NOT NULL, client_id INTEGER NOT NULL REFERENCES clients(id), customer_id TEXT NOT NULL,
                subscription_id TEXT NOT NULL UNIQUE, payment_id TEXT NOT NULL UNIQUE, amount INTEGER NOT NULL CHECK(typeof(amount)='integer' AND amount>0),
                currency TEXT NOT NULL CHECK(currency='ron'), paid_at INTEGER NOT NULL,
                period_start INTEGER NOT NULL, period_end INTEGER NOT NULL CHECK(period_end>period_start),
                status TEXT NOT NULL CHECK(status='SANDBOX_PAID'))
                """);
            sql.execute("""
                CREATE TABLE billing_events(
                id TEXT PRIMARY KEY, scope TEXT NOT NULL, type TEXT NOT NULL, object_id TEXT NOT NULL,
                state TEXT NOT NULL CHECK(state IN ('RECEIVED','RETRY','PROCESSED','DEFERRED','RECONCILIATION_REQUIRED')),
                reason TEXT, attempts INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)
                """);
            sql.execute("CREATE INDEX billing_event_recovery ON billing_events(state,updated_at)");
            sql.execute("CREATE INDEX billing_attempt_owner ON billing_attempts(client_id,scope,created_at)");
        }
    }
}
