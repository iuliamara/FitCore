package com.fitcore.database;

import static com.fitcore.database.DatabaseTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import com.fitcore.config.DatabaseLocation;
import com.fitcore.model.Antrenor;
import com.fitcore.model.Client;
import com.fitcore.model.Staff;
import com.fitcore.model.TipAbonament;
import com.fitcore.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.hibernate.tool.schema.spi.SchemaManagementException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.data.repository.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class DatabaseInfrastructureTest {
    @TempDir Path temporary;

    @Test
    void freshDatabaseMigratesValidatesAndInitializesEveryRepository() throws Exception {
        try (var context = open(temporary, "test", Map.of())) {
            var jdbc = context.getBean(JdbcTemplate.class);
            assertEquals(10, context.getBean(Flyway.class).info().applied().length);
            assertEquals("10", context.getBean(Flyway.class).info().current().getVersion().getVersion());
            assertEquals("test", jdbc.queryForObject("SELECT environment FROM fitcore_database_metadata WHERE id=1", String.class));
            assertEquals(0, count(jdbc, "users"));
            assertEquals(10, context.getBeansOfType(Repository.class).size());
            assertEquals("validate", context.getBean(EntityManagerFactory.class).getProperties().get("hibernate.hbm2ddl.auto"));
            assertEquals(temporary.resolve("fitcore-test.db").toRealPath(), context.getBean(DatabaseLocation.class).path());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sqlite_master WHERE name LIKE 'HTE_%' OR name LIKE 'HT_%'", Integer.class));
            DataSource source = context.getBean(DataSource.class);
            try (var first = source.getConnection(); var second = source.getConnection()) {
                for (var connection : new java.sql.Connection[]{first, second}) {
                    try (var statement = connection.createStatement(); var result = statement.executeQuery("PRAGMA foreign_keys")) {
                        assertTrue(result.next());
                        assertEquals(1, result.getInt(1));
                    }
                }
            }
            assertEquals(0, jdbc.queryForList("PRAGMA foreign_key_check").size());
        }
    }

    @Test
    void joinedEntitiesPersistAndRestartPreservesDataWithoutDemoSeeding() {
        try (var context = open(temporary, "dev", Map.of("fitcore.demo.password", ENCODED_PASSWORD))) {
            Client client = new Client();
            client.setNume("Synthetic Member");
            client.setEmail("persist.member@example.test");
            client.setParola(ENCODED_PASSWORD);
            client.setRol("CLIENT");
            // Signup currently uses zeros, so the schema must accept these placeholders.
            client.setGreutate(0.0);
            client.setInaltime(0.0);
            context.getBean(ClientRepository.class).save(client);
            Antrenor trainer = new Antrenor();
            trainer.setNume("Synthetic Trainer");
            trainer.setEmail("persist.trainer@example.test");
            trainer.setParola(ENCODED_PASSWORD);
            trainer.setRol("ANTRENOR");
            context.getBean(AntrenorRepository.class).save(trainer);
            Staff staff = new Staff();
            staff.setNume("Synthetic Admin");
            staff.setEmail("persist.admin@example.test");
            staff.setParola(ENCODED_PASSWORD);
            staff.setRol("ADMIN");
            staff.setNivelAcces("ADMIN");
            new TransactionTemplate(context.getBean(PlatformTransactionManager.class))
                    .executeWithoutResult(status -> context.getBean(EntityManager.class).persist(staff));
            TipAbonament offer = new TipAbonament();
            offer.setDenumire("Exact-price persistence fixture");
            offer.setPretBani(10001L);
            offer.setEntitlements(java.util.Set.of(com.fitcore.model.Entitlement.GYM_ACCESS));
            offer.setDurataZile(30);
            offer.setEsteActiv(true);
            context.getBean(TipAbonamentRepository.class).save(offer);
            context.getBean(JdbcTemplate.class).update("""
                    INSERT INTO stripe_offer_provisioning(operation_id,stripe_account_id,terms_json,created_at,state,offer_id,stripe_product_id,stripe_price_id)
                    VALUES ('fixture-operation','acct_Fixture','[]',1,'READY',?,'prod_Fixture','price_Fixture')
                    """, offer.getId());
            assertEquals(3, context.getBean(UserRepository.class).count());
            assertEquals(0, count(context.getBean(JdbcTemplate.class), "demo_seed_history"));
            assertEquals(0, context.getBean(Flyway.class).migrate().migrationsExecuted);
        }
        try (var context = open(temporary, "dev", Map.of())) {
            assertEquals(3, context.getBean(UserRepository.class).count());
            assertEquals(1, context.getBean(ClientRepository.class).count());
            assertEquals(1, context.getBean(AntrenorRepository.class).count());
            assertEquals(1, count(context.getBean(JdbcTemplate.class), "staff"));
            assertTrue(context.getBean(TipAbonamentRepository.class).findAll().get(0).getEsteActiv());
            assertEquals("price_Fixture", context.getBean(JdbcTemplate.class).queryForObject(
                    "SELECT stripe_price_id FROM stripe_offer_provisioning WHERE operation_id='fixture-operation'", String.class));
            assertEquals(10, context.getBean(Flyway.class).info().applied().length);
            assertEquals(0, count(context.getBean(JdbcTemplate.class), "demo_seed_history"));
        }
    }

    @Test
    void constraintsRejectInvalidReferencesEmailRolesAndNumbers() {
        try (var context = open(temporary, "test", Map.of())) {
            var jdbc = context.getBean(JdbcTemplate.class);
            jdbc.update("INSERT INTO users(nume,email,parola,rol) VALUES ('Synthetic Member','unique@example.test',?,'CLIENT')", ENCODED_PASSWORD);
            long member = jdbc.queryForObject("SELECT id FROM users WHERE email='unique@example.test'", Long.class);
            jdbc.update("INSERT INTO clients(id,greutate,inaltime) VALUES (?,0,0)", member);
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO users(nume,email,parola,rol) VALUES ('Duplicate','UNIQUE@example.test',?,'CLIENT')", ENCODED_PASSWORD));
            assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO clients(id) VALUES (99999)"));
            assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO antrenori(id) VALUES (?)", member));
            assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE users SET rol='ANTRENOR' WHERE id=?", member));
            assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO rezervari(client_id,clasa_id,status) VALUES (?,99999,'activ')", member));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO clase_grup(trainer_id,tip,data_ora,capacitate_maxima,locuri_disponibile) VALUES (?,'Yoga',0,10,10)", member));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO colaborari(client_id,trainer_id,status,created_at) VALUES (?,99999,'pending',0)", member));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO plan_antrenament(client_id,antrenor_id,data_creare,status,tip_plan) VALUES (?,99999,0,'Activ','Forță')", member));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO exercitiu(plan_id,nume,serii,repetari) VALUES (99999,'Squat',3,10)"));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO tipuri_abonament(denumire,pret_bani,moneda,durata_zile,este_activ,termeni_confirmati) VALUES ('Invalid',-1,'RON',30,1,1)"));
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO tipuri_abonament(denumire,pret_bani,moneda,durata_zile,este_activ,termeni_confirmati) VALUES ('Invalid',1,'RON',0,1,1)"));
            assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE clients SET greutate=-1 WHERE id=?", member));
            assertEquals(0, jdbc.queryForList("PRAGMA foreign_key_check").size());
        }
    }

    @Test
    void aRealSchemaMismatchFailsHibernateValidation() throws Exception {
        try (var context = open(temporary, "test", Map.of())) {
            context.getBean(JdbcTemplate.class).execute("ALTER TABLE exercitiu RENAME COLUMN serii TO wrong_serii");
        }
        RuntimeException failure = assertThrows(RuntimeException.class, () -> open(temporary, "test", Map.of()));
        assertThat(failure).rootCause()
                .isInstanceOf(SchemaManagementException.class)
                .hasMessageContaining("missing column [serii] in table [exercitiu]");
    }

    @Test
    void supportedUpgradePreservesDataAndFailedMigrationRollsBack() {
        try (var context = open(temporary, "test", Map.of())) {
            var jdbc = context.getBean(JdbcTemplate.class);
            jdbc.update("INSERT INTO users(nume,email,parola,rol) VALUES ('Upgrade fixture','upgrade@example.test',?,'CLIENT')", ENCODED_PASSWORD);
            long member = jdbc.queryForObject("SELECT id FROM users WHERE email='upgrade@example.test'", Long.class);
            jdbc.update("INSERT INTO clients(id) VALUES (?)", member);
            Flyway upgrade = Flyway.configure().dataSource(context.getBean(DataSource.class))
                    .javaMigrations(context.getBeansOfType(org.flywaydb.core.api.migration.JavaMigration.class).values().toArray(org.flywaydb.core.api.migration.JavaMigration[]::new))
                    .locations("classpath:db/migration", "classpath:db/test-upgrade")
                    .placeholders(Map.of("fitcore_environment", "test")).cleanDisabled(true).load();
            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(1, count(jdbc, "users"));
            assertEquals(1, count(jdbc, "migration_probe"));
            int successfulMigrations = upgrade.info().applied().length;
            Flyway broken = Flyway.configure().dataSource(context.getBean(DataSource.class))
                    .javaMigrations(context.getBeansOfType(org.flywaydb.core.api.migration.JavaMigration.class).values().toArray(org.flywaydb.core.api.migration.JavaMigration[]::new))
                    .locations("classpath:db/migration", "classpath:db/test-upgrade", "classpath:db/test-failure")
                    .placeholders(Map.of("fitcore_environment", "test")).cleanDisabled(true).load();
            assertThrows(FlywayException.class, broken::migrate);
            assertEquals(1, count(jdbc, "users"));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sqlite_master WHERE name='rollback_probe'", Integer.class));
            assertEquals(successfulMigrations, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success=1", Integer.class));
        }
    }

    @Test
    void legacyNamedFilesRemainIndependentAndByteIdentical() throws Exception {
        Path root = Files.createDirectories(temporary.resolve("historical"));
        Path backend = Files.createDirectories(root.resolve("backend"));
        byte[] original = "synthetic historical sentinel".getBytes();
        Files.write(root.resolve("fitcore.db"), original);
        Files.write(backend.resolve("fitcore.db"), original);
        try (var context = open(temporary.resolve("isolated"), "test", Map.of(
                "spring.datasource.url", "jdbc:sqlite:" + root.resolve("fitcore.db")))) {
            assertEquals(0, count(context.getBean(JdbcTemplate.class), "users"));
        }
        assertArrayEquals(original, Files.readAllBytes(root.resolve("fitcore.db")));
        assertArrayEquals(original, Files.readAllBytes(backend.resolve("fitcore.db")));
        assertFalse(Files.exists(root.resolve("fitcore.db-wal")));
        assertFalse(Files.exists(backend.resolve("fitcore.db-wal")));
    }
}
