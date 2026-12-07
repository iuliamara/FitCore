package com.fitcore.security;

import static org.junit.jupiter.api.Assertions.*;

import com.fitcore.FitCoreApplication;
import com.fitcore.database.migration.V2__secure_passwords;
import java.nio.file.Path;
import java.util.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class CredentialMigrationTest {
    @TempDir Path temporary;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);

    private DataSource legacy(String profile) {
        var source = new DriverManagerDataSource("jdbc:sqlite:" + temporary.resolve("fitcore-"+profile+".db"));
        Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .placeholders(Map.of("fitcore_environment", profile)).target("1").cleanDisabled(true).load().migrate();
        return source;
    }
    private Flyway upgrade(DataSource source, String profile) {
        return Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .javaMigrations(new V2__secure_passwords(encoder))
                .placeholders(Map.of("fitcore_environment", profile)).target("2").cleanDisabled(true).load();
    }
    private void account(JdbcTemplate jdbc, long id, String email, String password, String role) {
        jdbc.update("INSERT INTO users(id,nume,email,parola,rol) VALUES (?,'Synthetic legacy account',?,?,?)", id, email, password, role);
    }
    private Map<String, Object> relationships(JdbcTemplate jdbc) {
        Map<String, Object> result = new TreeMap<>();
        for (String table : List.of("clients", "antrenori", "staff", "tipuri_abonament", "abonamente_clienti", "clase_grup",
                "rezervari", "colaborari", "plan_antrenament", "exercitiu", "demo_seed_history", "fitcore_database_metadata")) {
            result.put(table, jdbc.queryForList("SELECT * FROM " + table));
        }
        result.put("identities", jdbc.queryForList("SELECT id,nume,rol FROM users ORDER BY id"));
        return result;
    }
    @ParameterizedTest @ValueSource(strings = {"dev", "demo"})
    void supportedV1UpgradesOncePreservingEveryDomainTableAndAmbiguousLiteral(String profile) {
        var source = legacy(profile); var jdbc = new JdbcTemplate(source);
        String literal = encoder.encode(UUID.randomUUID().toString()); // This was a literal V1 password, not a marker.
        account(jdbc, 10, " MEMBER@EXAMPLE.TEST ", literal, "CLIENT");
        account(jdbc, 20, "trainer@example.test", UUID.randomUUID().toString(), "ANTRENOR");
        account(jdbc, 30, "admin@example.test", UUID.randomUUID().toString(), "ADMIN");
        jdbc.update("INSERT INTO clients(id,greutate,inaltime,obiectiv) VALUES (10,75,178,'tonifiere')");
        jdbc.update("INSERT INTO antrenori(id,specializare) VALUES (20,'Synthetic')");
        jdbc.update("INSERT INTO staff(id,nivel_acces) VALUES (30,'ADMIN')");
        jdbc.update("INSERT INTO tipuri_abonament VALUES (40,'Synthetic',100,30,'Synthetic',1)");
        jdbc.update("INSERT INTO abonamente_clienti VALUES (50,10,40,100,200,1)");
        jdbc.update("INSERT INTO clase_grup VALUES (60,20,'Synthetic',100,10,9)");
        jdbc.update("INSERT INTO rezervari VALUES (70,10,60,'activ')");
        jdbc.update("INSERT INTO colaborari VALUES (80,10,20,'accepted',100)");
        jdbc.update("INSERT INTO plan_antrenament VALUES (90,10,20,100,'Activ','Synthetic')");
        jdbc.update("INSERT INTO exercitiu VALUES (100,90,'Synthetic',3,10)");
        if (profile.equals("demo")) jdbc.update("INSERT INTO demo_seed_history VALUES (1,100,7,100)");
        Map<String, Object> before = relationships(jdbc);
        var flyway = upgrade(source, profile);
        assertEquals(1, flyway.migrate().migrationsExecuted);
        assertEquals(before, relationships(jdbc));
        assertEquals("member@example.test", jdbc.queryForObject("SELECT email FROM users WHERE id=10", String.class));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM users WHERE password_encoding='BCRYPT' AND password_reset_required=0", Integer.class));
        String encoded = jdbc.queryForObject("SELECT parola FROM users WHERE id=10", String.class);
        assertTrue(encoder.matches(literal, encoded));
        assertFalse(literal.equals(encoded));
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertTrue(encoded.equals(jdbc.queryForObject("SELECT parola FROM users WHERE id=10", String.class)), "Restart must not rehash");
        assertEquals(2, flyway.info().applied().length);
        assertEquals(0, jdbc.queryForList("PRAGMA foreign_key_check").size());
    }
    @Test void overlongLegacyPasswordLocksOnlyThatAccountUntilExplicitOfflineReset() {
        var source = legacy("dev"); var jdbc = new JdbcTemplate(source);
        account(jdbc, 10, "reset@example.test", "é".repeat(37), "CLIENT");
        jdbc.update("INSERT INTO clients(id,greutate,inaltime,obiectiv) VALUES (10,75,178,'tonifiere')");
        upgrade(source, "dev").migrate();
        assertEquals(1, jdbc.queryForObject("SELECT password_reset_required FROM users WHERE id=10", Integer.class));
        String replacement = UUID.randomUUID().toString();
        var context = new SpringApplicationBuilder(FitCoreApplication.class).web(WebApplicationType.NONE)
                .properties(Map.of("FITCORE_RESET_EMAIL", "reset@example.test", "FITCORE_RESET_PASSWORD", replacement))
                .run("--spring.profiles.active=dev", "--fitcore.database.path="+temporary.resolve("fitcore-dev.db"),
                        "--fitcore.security.local-reset.enabled=true", "--fitcore.demo.enabled=false",
                        "--fitcore.security.bcrypt-strength=10", "--logging.level.root=ERROR", "--spring.main.banner-mode=off");
        assertFalse(context.isActive(), "Offline maintenance must close the application");
        assertEquals(0, jdbc.queryForObject("SELECT password_reset_required FROM users WHERE id=10", Integer.class));
        assertTrue(encoder.matches(replacement, jdbc.queryForObject("SELECT parola FROM users WHERE id=10", String.class)));
        assertEquals(75d, jdbc.queryForObject("SELECT greutate FROM clients WHERE id=10", Double.class));
    }
    @Test void normalizedEmailCollisionFailsAtomicallyWithoutPartialCredentialConversion() {
        var source = legacy("dev"); var jdbc = new JdbcTemplate(source);
        String password = UUID.randomUUID().toString();
        account(jdbc, 10, "collision@example.test", password, "CLIENT");
        account(jdbc, 20, " collision@example.test ", password, "CLIENT");
        assertThrows(FlywayException.class, () -> upgrade(source, "dev").migrate());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success=1", Integer.class));
        assertTrue(jdbc.queryForList("SELECT parola FROM users", String.class).stream().allMatch(password::equals));
        assertFalse(jdbc.queryForList("PRAGMA table_info(users)").stream().anyMatch(column -> column.get("name").equals("password_encoding")));
    }
    @Test void migratedDatabaseRejectsAccidentalPlaintextWrites() {
        var source = legacy("dev"); var jdbc = new JdbcTemplate(source);
        upgrade(source, "dev").migrate();
        assertThrows(DataAccessException.class, () -> account(jdbc, 10, "plain@example.test", UUID.randomUUID().toString(), "CLIENT"));
        account(jdbc, 10, "encoded@example.test", encoder.encode(UUID.randomUUID().toString()), "CLIENT");
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE users SET parola=? WHERE id=10", UUID.randomUUID().toString()));
    }
}
