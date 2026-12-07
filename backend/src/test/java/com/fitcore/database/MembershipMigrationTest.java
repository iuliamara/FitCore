package com.fitcore.database;

import static com.fitcore.database.DatabaseTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;
import com.fitcore.database.migration.*;
import com.fitcore.membership.Money;
import java.nio.file.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteDataSource;
import org.sqlite.SQLiteConfig;

class MembershipMigrationTest {
    @TempDir Path temporary;
    SQLiteDataSource source;
    JdbcTemplate jdbc;
    Flyway migration() {
        return Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .javaMigrations(new V2__secure_passwords(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10)),
                        new V3__membership_terms(), new V6__stripe_initial_fulfillment())
                .placeholders(Map.of("fitcore_environment","demo")).cleanDisabled(true).load();
    }
    void legacy() {
        SQLiteConfig config=new SQLiteConfig(); config.enforceForeignKeys(true);
        source=new SQLiteDataSource(config); source.setUrl("jdbc:sqlite:"+temporary.resolve("fitcore-demo.db"));
        Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .javaMigrations(new V2__secure_passwords(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10)))
                .target("2").placeholders(Map.of("fitcore_environment","demo")).cleanDisabled(true).load().migrate();
        jdbc=new JdbcTemplate(source);
        jdbc.update("INSERT INTO users(id,nume,email,parola,rol) VALUES (10,'Legacy member','legacy@example.test',?,'CLIENT')",ENCODED_PASSWORD);
        jdbc.update("INSERT INTO clients(id) VALUES (10)");
        jdbc.update("INSERT INTO demo_seed_history VALUES(1,100,7,100)");
    }
    void offer(long id,String name,String price) {
        jdbc.update("INSERT INTO tipuri_abonament(id,denumire,pret,durata_zile,beneficii,este_activ) VALUES (?,?,?,30,'Legacy description',1)",id,name,new java.math.BigDecimal(price));
    }
    @ParameterizedTest @CsvSource({"19.99,1999","19.995,2000","0.29,29","0.005,1","0,0","1234.56,123456"})
    void deterministicDecimalConversion(String amount,long bani) { assertEquals(bani,Money.legacyRonToBani(amount)); }

    @Test void supportedV2UpgradePreservesIdentitiesPeriodsAndUnknownHistoricalPrices() {
        legacy(); offer(40,"Full","19.995"); offer(41,"Custom renamed offer","0.29"); offer(42,"Basic","0");
        jdbc.update("INSERT INTO abonamente_clienti VALUES(50,10,40,1000,2000,1)");
        jdbc.update("INSERT INTO abonamente_clienti VALUES(51,10,41,100,300,0)");
        jdbc.update("UPDATE sqlite_sequence SET seq=70 WHERE name='tipuri_abonament'");
        jdbc.update("UPDATE sqlite_sequence SET seq=80 WHERE name='abonamente_clienti'");
        var identities=jdbc.queryForList("SELECT id,nume,email,parola,rol FROM users");
        assertEquals(6,migration().migrate().migrationsExecuted);
        assertEquals(0,migration().migrate().migrationsExecuted);
        assertEquals(identities,jdbc.queryForList("SELECT id,nume,email,parola,rol FROM users"));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM tipuri_abonament",Integer.class));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti",Integer.class));
        assertEquals(70L,jdbc.queryForObject("SELECT seq FROM sqlite_sequence WHERE name='tipuri_abonament'",Long.class));
        assertEquals(80L,jdbc.queryForObject("SELECT seq FROM sqlite_sequence WHERE name='abonamente_clienti'",Long.class));
        assertEquals(2000L,jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=40",Long.class));
        assertEquals(29L,jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=41",Long.class));
        assertEquals(0,jdbc.queryForObject("SELECT este_activ FROM tipuri_abonament WHERE id=42",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT termeni_confirmati FROM tipuri_abonament WHERE id=41",Integer.class));
        assertEquals(40L,jdbc.queryForObject("SELECT tip_id FROM abonamente_clienti WHERE id=50",Long.class));
        assertEquals(1000L,jdbc.queryForObject("SELECT inceput_la FROM abonamente_clienti WHERE id=50",Long.class));
        assertEquals(2000L,jdbc.queryForObject("SELECT expira_la FROM abonamente_clienti WHERE id=50",Long.class));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE pret_bani_snapshot IS NULL AND termeni='LEGACY_ESTIMATE'",Integer.class));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM membership_entitlements WHERE membership_id=50",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM membership_entitlements WHERE membership_id=51",Integer.class));
        assertEquals("ENDED",jdbc.queryForObject("SELECT stare FROM abonamente_clienti WHERE id=51",String.class));
        assertEquals(0,jdbc.queryForList("PRAGMA foreign_key_check").size());
        try(var context=open(temporary,"demo",Map.of())) {
            assertEquals("validate",context.getBean(jakarta.persistence.EntityManagerFactory.class).getProperties().get("hibernate.hbm2ddl.auto"));
            assertEquals(2,count(context.getBean(JdbcTemplate.class),"abonamente_clienti"));
            assertEquals(1,count(context.getBean(JdbcTemplate.class),"users")); // No destructive reseed.
        }
    }

    @Test void v6PreservesExistingPredecessorsEntitlementsAndCheckoutAttempts() {
        legacy(); offer(40,"Full","19.99");
        jdbc.update("INSERT INTO abonamente_clienti VALUES(50,10,40,1000,2000,1)");
        Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .javaMigrations(new V2__secure_passwords(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10)),new V3__membership_terms())
                .target("5").placeholders(Map.of("fitcore_environment","demo")).cleanDisabled(true).load().migrate();
        jdbc.update("""
                INSERT INTO abonamente_clienti(id,client_id,tip_id,inceput_la,expira_la,creat_la,stare,sursa,termeni,
                    denumire_snapshot,pret_bani_snapshot,moneda_snapshot,durata_zile_snapshot,predecessor_id)
                VALUES(51,10,40,2000,3000,1000,'OPEN','LOCAL_SIMULATION','CAPTURED','Full',1999,'RON',30,50)
                """);
        jdbc.update("INSERT INTO membership_entitlements VALUES(51,'GYM_ACCESS')");
        jdbc.update("""
                INSERT INTO stripe_checkout_attempts VALUES('persisted',10,40,'{}','acct_Fixture','price_Fixture',
                    'http://localhost:5173',0,'OPEN','cs_test_Fixture')
                """);
        var periods = jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id");
        var entitlements = jdbc.queryForList("SELECT * FROM membership_entitlements ORDER BY membership_id,code");
        String oldAttemptColumns = """
                SELECT id,member_id,offer_id,offer_snapshot,stripe_account_id,stripe_price_id,
                       return_origin,created_at,state,stripe_session_id FROM stripe_checkout_attempts
                """;
        var attempts = jdbc.queryForList(oldAttemptColumns);
        assertEquals(3, migration().migrate().migrationsExecuted);
        assertEquals(periods, jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"));
        assertEquals(entitlements, jdbc.queryForList("SELECT * FROM membership_entitlements ORDER BY membership_id,code"));
        assertEquals(attempts, jdbc.queryForList(oldAttemptColumns));
        assertNull(jdbc.queryForObject("SELECT purchase_released_at FROM stripe_checkout_attempts", Long.class));
        assertTrue(jdbc.queryForList("PRAGMA foreign_key_check").isEmpty());
    }
    @Test void conflictingLegacyOpenPeriodsFailAtomicallyWithoutChoosingAnArbitraryWinner() {
        legacy(); offer(40,"Full","100");
        jdbc.update("INSERT INTO abonamente_clienti VALUES(50,10,40,1000,3000,1)");
        jdbc.update("INSERT INTO abonamente_clienti VALUES(51,10,40,2000,4000,1)");
        var before=jdbc.queryForList("SELECT * FROM abonamente_clienti");
        assertThrows(FlywayException.class,()->migration().migrate());
        assertEquals(before,jdbc.queryForList("SELECT * FROM abonamente_clienti"));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success=1",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM sqlite_master WHERE name='offer_entitlements'",Integer.class));
    }
    @Test void aFailureAfterTableRebuildBeginsRollsBackDDLAndAllCopiedRows() {
        legacy(); offer(40,"Full","100"); offer(41,"X".repeat(256),"100");
        var before=jdbc.queryForList("SELECT * FROM tipuri_abonament");
        assertThrows(FlywayException.class,()->migration().migrate());
        assertEquals(before,jdbc.queryForList("SELECT * FROM tipuri_abonament"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM sqlite_master WHERE name LIKE 'legacy_%_v3'",Integer.class));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success=1",Integer.class));
    }
    @Test void schemaAllowsAdjacentFuturePeriodsAndRejectsOverlapsUnknownBenefitsAndTermChanges() {
        legacy(); offer(40,"Full","100"); jdbc.update("INSERT INTO abonamente_clienti VALUES(50,10,40,1000,2000,1)");
        migration().migrate();
        String insert="""
            INSERT INTO abonamente_clienti(client_id,tip_id,inceput_la,expira_la,stare,sursa,termeni,
              denumire_snapshot,moneda_snapshot,durata_zile_snapshot)
            VALUES(10,40,?,?,'OPEN','LEGACY','LEGACY_ESTIMATE','Full','RON',30)
            """;
        jdbc.update(insert,2000,3000);
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update(insert,1500,2500));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE abonamente_clienti SET expira_la=4000 WHERE id=50"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("INSERT INTO offer_entitlements VALUES(40,'UNKNOWN')"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("INSERT INTO membership_entitlements VALUES(999,'GYM_ACCESS')"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE tipuri_abonament SET pret_bani=1.2 WHERE id=40"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE tipuri_abonament SET moneda='EUR' WHERE id=40"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE abonamente_clienti SET stare='ENDED',incheiat_la=NULL WHERE id=50"));
        jdbc.update("UPDATE abonamente_clienti SET stare='ENDED',incheiat_la=1500 WHERE id=50");
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE abonamente_clienti SET stare='OPEN',incheiat_la=NULL WHERE id=50"));
        assertEquals(0,jdbc.queryForList("PRAGMA foreign_key_check").size());
    }
    @Test void localSimulationIsDisabledInOrdinaryDevelopmentEvenWithAValidMember() {
        try(var context=open(temporary.resolve("normal"),"dev",Map.of())) {
            assertFalse(context.getBean(com.fitcore.membership.LocalMembershipPolicy.class).enabled());
            var failure=assertThrows(com.fitcore.membership.MembershipException.class,
                    ()->context.getBean(com.fitcore.membership.LocalMembershipPolicy.class).requireEnabled());
            assertEquals("LOCAL_SIMULATION_DISABLED",failure.getMessage());
        }
    }
}
