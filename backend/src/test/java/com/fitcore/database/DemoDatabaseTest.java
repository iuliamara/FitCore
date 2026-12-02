package com.fitcore.database;

import static com.fitcore.database.DatabaseTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import com.fitcore.demo.DemoDataInitializer;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.repository.PlanAntrenamentRepository;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

class DemoDatabaseTest {
    @TempDir Path temporary;

    private Map<String, Integer> counts(JdbcTemplate jdbc) {
        Map<String, Integer> result = new TreeMap<>();
        for (String table : new String[]{"users", "clients", "antrenori", "staff", "tipuri_abonament",
                "abonamente_clienti", "clase_grup", "rezervari", "colaborari", "plan_antrenament",
                "exercitiu", "demo_seed_history"}) {
            result.put(table, count(jdbc, table));
        }
        return result;
    }

    @Test
    void syntheticFixturesHaveValidCapacityCoachingAndWorkoutRelationships() {
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.password", DEMO_PASSWORD))) {
            var jdbc = context.getBean(JdbcTemplate.class);
            assertEquals(Map.ofEntries(
                    Map.entry("users", 8), Map.entry("clients", 5), Map.entry("antrenori", 2), Map.entry("staff", 1),
                    Map.entry("tipuri_abonament", 4), Map.entry("abonamente_clienti", 5), Map.entry("clase_grup", 16),
                    Map.entry("rezervari", 23), Map.entry("colaborari", 4), Map.entry("plan_antrenament", 2),
                    Map.entry("exercitiu", 6), Map.entry("demo_seed_history", 1)), counts(jdbc));
            assertEquals(8, jdbc.queryForObject("SELECT count(*) FROM users WHERE email LIKE '%@example.test'", Integer.class));
            var encoder = context.getBean(org.springframework.security.crypto.password.PasswordEncoder.class);
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM users WHERE parola=?", Integer.class, DEMO_PASSWORD));
            assertEquals(8, jdbc.queryForObject("SELECT count(*) FROM users WHERE password_encoding='BCRYPT' AND password_reset_required=0", Integer.class));
            assertTrue(jdbc.queryForList("SELECT parola FROM users", String.class).stream()
                    .allMatch(hash -> encoder.matches(DEMO_PASSWORD, hash)));
            assertEquals(0, jdbc.queryForList("PRAGMA foreign_key_check").size());
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM clase_grup c WHERE c.capacitate_maxima-c.locuri_disponibile
                    <> (SELECT count(*) FROM rezervari r WHERE r.clasa_id=c.id)
                    """, Integer.class));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM plan_antrenament p WHERE NOT EXISTS (
                    SELECT 1 FROM colaborari c WHERE c.client_id=p.client_id
                    AND c.trainer_id=p.antrenor_id AND c.status='accepted')
                    """, Integer.class));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM plan_antrenament p
                    WHERE NOT EXISTS (SELECT 1 FROM exercitiu e WHERE e.plan_id=p.id)
                    """, Integer.class));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM exercitiu WHERE serii<=0 OR repetari<=0", Integer.class));
            assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE status='accepted'", Integer.class));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE status='pending'", Integer.class));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE status='rejected'", Integer.class));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM tipuri_abonament WHERE este_activ=0", Integer.class));
            long now=context.getBean(java.time.Clock.class).millis();
            assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE stare='OPEN' AND inceput_la<=? AND expira_la>?", Integer.class, now, now));
            assertTrue(context.getBean(ClasaGroupRepository.class).findAll().stream()
                    .anyMatch(c -> c.getDataOra().toLocalDate().equals(LocalDate.parse(REFERENCE_DATE))));
            assertTrue(context.getBean(PlanAntrenamentRepository.class).findAll().stream()
                    .allMatch(p -> p.getDataCreare().equals(LocalDate.parse(REFERENCE_DATE))));
            assertThrows(org.springframework.dao.DataAccessException.class,
                    () -> jdbc.update("UPDATE exercitiu SET serii=0 WHERE id=(SELECT min(id) FROM exercitiu)"));
            assertThrows(org.springframework.dao.DataAccessException.class,
                    () -> jdbc.update("UPDATE clase_grup SET locuri_disponibile=capacitate_maxima+1 WHERE id=(SELECT min(id) FROM clase_grup)"));
        }
    }

    @Test
    void repeatedSeedAndRestartPreserveRecordsAndUserEdits() {
        Map<String, Integer> before;
        String changedHash = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10).encode(java.util.UUID.randomUUID().toString());
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.password", DEMO_PASSWORD))) {
            var jdbc = context.getBean(JdbcTemplate.class);
            before = counts(jdbc);
            context.getBean(DemoDataInitializer.class).run(new DefaultApplicationArguments());
            assertEquals(before, counts(jdbc));
            jdbc.update("UPDATE clients SET greutate=91.5 WHERE id=(SELECT min(id) FROM clients)");
            jdbc.update("UPDATE users SET parola=? WHERE id=(SELECT min(id) FROM clients)", changedHash);
            jdbc.update("UPDATE plan_antrenament SET tip_plan='Edited demo plan' WHERE id=(SELECT min(id) FROM plan_antrenament)");
            jdbc.update("UPDATE clase_grup SET tip='Edited demo class' WHERE id=(SELECT min(id) FROM clase_grup)");
            jdbc.update("UPDATE abonamente_clienti SET stare='ENDED',incheiat_la=inceput_la WHERE id=(SELECT min(id) FROM abonamente_clienti)");
            jdbc.update("UPDATE rezervari SET status='arhivat' WHERE id=(SELECT max(id) FROM rezervari)");
        }
        // No password on restart: initialized demo accounts are never recreated or reset.
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.reference-date", "2032-06-07"))) {
            var jdbc = context.getBean(JdbcTemplate.class);
            assertEquals(before, counts(jdbc));
            assertTrue(changedHash.equals(jdbc.queryForObject("SELECT parola FROM users WHERE id=(SELECT min(id) FROM clients)", String.class)));
            assertEquals(91.5, jdbc.queryForObject("SELECT greutate FROM clients ORDER BY id LIMIT 1", Double.class));
            assertEquals("Edited demo plan", jdbc.queryForObject("SELECT tip_plan FROM plan_antrenament ORDER BY id LIMIT 1", String.class));
            assertEquals("Edited demo class", jdbc.queryForObject("SELECT tip FROM clase_grup ORDER BY id LIMIT 1", String.class));
            assertEquals("ENDED", jdbc.queryForObject("SELECT stare FROM abonamente_clienti ORDER BY id LIMIT 1", String.class));
            assertEquals("arhivat", jdbc.queryForObject("SELECT status FROM rezervari ORDER BY id DESC LIMIT 1", String.class));
            assertEquals(7, jdbc.queryForObject("SELECT days FROM demo_seed_history WHERE version=1", Integer.class));
        }
    }

    @Test
    void fixedReferenceDateProducesDeterministicDomainData() {
        Map<String, Object> first;
        try (var context = open(temporary.resolve("first"), "demo", Map.of("fitcore.demo.password", DEMO_PASSWORD))) {
            first = snapshot(context.getBean(JdbcTemplate.class));
        }
        try (var context = open(temporary.resolve("second"), "demo", Map.of("fitcore.demo.password", DEMO_PASSWORD))) {
            assertEquals(first, snapshot(context.getBean(JdbcTemplate.class)));
        }
    }

    private Map<String, Object> snapshot(JdbcTemplate jdbc) {
        return Map.of(
                "accounts", jdbc.queryForList("SELECT id,email,rol FROM users ORDER BY id"),
                "classes", jdbc.queryForList("SELECT * FROM clase_grup ORDER BY id"),
                "memberships", jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"),
                "requests", jdbc.queryForList("SELECT * FROM colaborari ORDER BY id"),
                "plans", jdbc.queryForList("SELECT * FROM plan_antrenament ORDER BY id"),
                "exercises", jdbc.queryForList("SELECT * FROM exercitiu ORDER BY id"));
    }

    @Test
    void missingPasswordFailsClearlyWithoutPartiallySeeding() {
        RuntimeException failure = assertThrows(RuntimeException.class, () -> open(temporary, "demo", Map.of()));
        assertTrue(causes(failure).contains("FITCORE_DEMO_PASSWORD"));
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.enabled", "false"))) {
            var jdbc = context.getBean(JdbcTemplate.class);
            assertEquals(0, count(jdbc, "users"));
            assertEquals(0, count(jdbc, "demo_seed_history"));
        }
    }

    @Test
    void existingUnseededDomainDataIsNeverReplaced() {
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.enabled", "false"))) {
            var jdbc = context.getBean(JdbcTemplate.class);
            jdbc.update("INSERT INTO users(nume,email,parola,rol) VALUES ('Preserved fixture','preserve@example.test',?,'CLIENT')", ENCODED_PASSWORD);
            jdbc.update("INSERT INTO clients(id) SELECT id FROM users WHERE email='preserve@example.test'");
        }
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> open(temporary, "demo", Map.of("fitcore.demo.password", DEMO_PASSWORD)));
        assertTrue(causes(failure).contains("empty domain tables"));
        try (var context = open(temporary, "demo", Map.of("fitcore.demo.enabled", "false"))) {
            assertEquals(1, count(context.getBean(JdbcTemplate.class), "users"));
            assertEquals(0, count(context.getBean(JdbcTemplate.class), "demo_seed_history"));
        }
    }
}
