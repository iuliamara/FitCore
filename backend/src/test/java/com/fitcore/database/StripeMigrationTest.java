package com.fitcore.database;

import static org.junit.jupiter.api.Assertions.*;
import static com.fitcore.database.DatabaseTestSupport.*;
import com.fitcore.database.migration.*;
import java.nio.file.Path;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class StripeMigrationTest {
    @TempDir Path temporary;
    @Test void supportedV3UpgradePreservesPeriodsBenefitsAndSequenceThenHibernateValidates() {
        var source=new DriverManagerDataSource("jdbc:sqlite:"+temporary.resolve("fitcore-test.db"));
        var migrations=new org.flywaydb.core.api.migration.JavaMigration[]{
            new V2__secure_passwords(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10)),
            new V3__membership_terms(),new V4__stripe_checkout()};
        Flyway.configure().dataSource(source).locations("classpath:db/migration").javaMigrations(migrations)
            .target("3").placeholders(Map.of("fitcore_environment","test")).load().migrate();
        var db=new JdbcTemplate(source);
        db.update("INSERT INTO users(id,nume,email,parola,rol) VALUES(1,'Billing upgrade','upgrade@example.test',?,'CLIENT')",ENCODED_PASSWORD);
        db.update("INSERT INTO clients(id) VALUES(1)");
        db.update("INSERT INTO tipuri_abonament(id,denumire,pret_bani,moneda,durata_zile,este_activ,termeni_confirmati) VALUES(1,'Full',1999,'RON',30,1,1)");
        db.update("INSERT INTO offer_entitlements VALUES(1,'GYM_ACCESS')");
        db.update("""
            INSERT INTO abonamente_clienti(id,client_id,tip_id,inceput_la,expira_la,stare,sursa,termeni,denumire_snapshot,moneda_snapshot,durata_zile_snapshot)
            VALUES(10,1,1,100,200,'OPEN','LEGACY','LEGACY_ESTIMATE','Full','RON',30)
            """);
        db.update("""
            INSERT INTO abonamente_clienti(id,client_id,tip_id,inceput_la,expira_la,stare,sursa,termeni,denumire_snapshot,moneda_snapshot,durata_zile_snapshot,predecessor_id)
            VALUES(11,1,1,200,300,'OPEN','LEGACY','LEGACY_ESTIMATE','Full','RON',30,10)
            """);
        db.update("INSERT INTO membership_entitlements VALUES(10,'GYM_ACCESS')");
        db.update("UPDATE sqlite_sequence SET seq=30 WHERE name='abonamente_clienti'");
        var before=db.queryForList("SELECT * FROM abonamente_clienti ORDER BY id");
        var benefits=db.queryForList("SELECT * FROM membership_entitlements ORDER BY 1,2");
        var upgrade=Flyway.configure().dataSource(source).locations("classpath:db/migration").javaMigrations(migrations)
            .placeholders(Map.of("fitcore_environment","test")).load();
        assertEquals(1,upgrade.migrate().migrationsExecuted);assertEquals(0,upgrade.migrate().migrationsExecuted);
        assertEquals(before,db.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"));
        assertEquals(benefits,db.queryForList("SELECT * FROM membership_entitlements ORDER BY 1,2"));
        assertEquals(30L,db.queryForObject("SELECT seq FROM sqlite_sequence WHERE name='abonamente_clienti'",Long.class));
        try(var context=open(temporary,"test",Map.of())){
            var jdbc=context.getBean(JdbcTemplate.class);
            assertEquals(0,jdbc.queryForList("PRAGMA foreign_key_check").size());
            assertEquals(4,context.getBean(Flyway.class).info().applied().length);
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM billing_payments",Integer.class));
            assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("INSERT INTO billing_customers VALUES('id',9999,'acct:test',NULL,0)"));
            assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE abonamente_clienti SET expira_la=400 WHERE id=10"));
        }
    }
    @Test void ordinaryOfflineStartupHasStripeDisabledAndNoBillingObjectsCreated() {
        try(var context=open(temporary,"dev",Map.of())){
            assertFalse(context.getBean(com.fitcore.billing.StripeSettings.class).enabled());
            var db=context.getBean(JdbcTemplate.class);
            for(String table:List.of("billing_customers","billing_attempts","billing_mappings","billing_events","billing_payments"))assertEquals(0,count(db,table));
        }
    }
    @Test void enabledButMissingConfigurationFailsClearlyWithoutNetwork() {
        var error=assertThrows(RuntimeException.class,()->open(temporary,"dev",Map.of("fitcore.stripe.enabled","true")));
        assertTrue(causes(error).contains("Stripe sandbox configuration"));
    }
    @Test void durableCustomerAttemptAndRetryReceiptSurviveApplicationRestart() {
        Map<String,List<Map<String,Object>>> before=new HashMap<>();
        try(var context=open(temporary,"dev",Map.of())) {
            var db=context.getBean(JdbcTemplate.class);
            db.update("INSERT INTO users(id,nume,email,parola,rol) VALUES(1,'Restart fixture','restart@example.test',?,'CLIENT')",ENCODED_PASSWORD);
            db.update("INSERT INTO clients(id) VALUES(1)");
            db.update("INSERT INTO tipuri_abonament(id,denumire,pret_bani,moneda,durata_zile,este_activ,termeni_confirmati) VALUES(1,'Restart offer',1999,'RON',30,1,1)");
            db.update("INSERT INTO billing_customers VALUES('stable-customer-operation',1,'acct_restart:test','cus_restart',100)");
            db.update("""
                INSERT INTO billing_attempts(id,client_id,offer_id,scope,terms_json,amount,currency,price_id,product_id,interval,interval_count,customer_id,session_id,state,created_at,updated_at)
                VALUES('stable-attempt',1,1,'acct_restart:test','{}',1999,'ron','price_restart','prod_restart','day',30,'cus_restart','cs_test_restart','OPEN',100,101)
                """);
            db.update("INSERT INTO billing_events VALUES('evt_restart','acct_restart:test','checkout.session.completed','cs_test_restart','RETRY','STRIPE_UNAVAILABLE',1,100,101)");
            for(String table:List.of("billing_customers","billing_attempts","billing_events"))before.put(table,db.queryForList("SELECT * FROM "+table));
        }
        try(var restarted=open(temporary,"dev",Map.of())) {
            var db=restarted.getBean(JdbcTemplate.class);
            before.forEach((table,rows)->assertEquals(rows,db.queryForList("SELECT * FROM "+table)));
            assertEquals(4,restarted.getBean(Flyway.class).info().applied().length);
            assertEquals(0,count(db,"billing_payments"));
            assertEquals(0,count(db,"abonamente_clienti"));
            assertTrue(db.queryForList("PRAGMA foreign_key_check").isEmpty());
        }
    }
}
