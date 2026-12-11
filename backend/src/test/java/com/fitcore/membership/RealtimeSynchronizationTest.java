package com.fitcore.membership;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.dto.business.ClassRequest;
import com.fitcore.dto.business.CoachingRequest;
import com.fitcore.dto.business.ReservationRequest;
import com.fitcore.model.PlanAntrenament;
import com.fitcore.service.ClasaGroupService;
import com.fitcore.service.ColaborareService;
import com.fitcore.service.RezervareService;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RealtimeSynchronizationTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = temporaryDirectory();
    private final List<MvcResult> streams = new ArrayList<>();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired EntityManager entities;
    @Autowired ClasaGroupService classes;
    @Autowired RezervareService reservations;
    @Autowired ColaborareService coaching;
    @Autowired org.springframework.context.ApplicationEventPublisher events;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "1");
        properties.add("fitcore.demo.reference-date", () -> "2031-04-05");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
    }

    @AfterEach void closeStreams() {
        for (var stream : streams) stream.getRequest().getAsyncContext().complete();
        SecurityContextHolder.clearContext();
    }

    @Test void streamRequiresAuthenticationAndPreservesTheCatalogueRoleContract() throws Exception {
        assertEquals(401, mvc.perform(get("/api/events")).andReturn().getResponse().getStatus());
        var trainer = login("trainer.one");
        send(get("/api/abonamente/tipuri/events"), trainer, null, 403);
        var stream = stream(trainer);
        assertEquals("no-store", stream.getResponse().getHeader("Cache-Control"));
        assertEquals("no", stream.getResponse().getHeader("X-Accel-Buffering"));
    }

    @Test void legacyEventsKeepTheirRecipientIsolationOnTheGeneralStream() throws Exception {
        var owner = stream(login("member.active"));
        var other = stream(login("member.basic"));
        var trainer = stream(login("trainer.one"));
        var admin = stream(login("admin"));
        // Catalogue publishers already dispatch after commit; its legacy audience stays CLIENT/ADMIN.
        events.publishEvent(new MembershipCatalogueEvents.Changed());
        assertEvents(1, "catalogue-changed", owner, other, admin);
        assertEvents(0, "catalogue-changed", trainer);
        transactions.executeWithoutResult(status -> {
            events.publishEvent(new MembershipCatalogueEvents.MembershipChanged(3));
            assertEvents(0, "membership-changed", owner, other, trainer, admin);
        });
        assertEvents(1, "membership-changed", owner);
        assertEvents(0, "membership-changed", other, trainer, admin);
    }

    @Test void classLifecycleAndReservationsNotifyOtherAccountsWithCommittedAvailability() throws Exception {
        var trainer = login("trainer.one");
        var member = login("member.active");
        var other = login("member.pending");
        var memberStream = stream(member);
        var otherStream = stream(other);
        var trainerStream = stream(trainer);
        long id = body(send(post("/api/clase"), trainer, classBody(2), 200)).get("id").asLong();
        long reservation = body(send(post("/api/rezervari"), member, Map.of("clasaId", id), 200)).get("id").asLong();
        assertEvents(2, "classes-changed", memberStream, otherStream, trainerStream);
        var visible = body(send(get("/api/clase"), other, null, 200));
        assertEquals(1, visible.findValues("id").stream().filter(n -> n.asLong() == id).count());
        assertEquals(1, jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id=?", Integer.class, id));
        send(put("/api/clase/" + id), trainer, classBody(3), 200);
        assertEquals(2, jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id=?", Integer.class, id));
        send(delete("/api/rezervari/" + reservation), member, null, 200);
        send(delete("/api/clase/" + id), trainer, null, 200);
        assertEvents(5, "classes-changed", memberStream, otherStream, trainerStream);
        assertFalse(body(send(get("/api/clase"), other, null, 200)).findValues("id").stream().anyMatch(n -> n.asLong() == id));
        assertEquals(0, body(send(get("/api/rezervari/user/3"), member, null, 200)).findValues("id").stream()
                .filter(n -> n.asLong() == reservation).count());
        assertRefreshOnly(otherStream);
    }

    @Test void classAndReservationEventsWaitForCommitAndDisappearOnRollback() throws Exception {
        var trainer = login("trainer.one");
        var member = login("member.active");
        var observer = stream(login("member.pending"));
        long id = body(send(post("/api/clase"), trainer, classBody(2), 200)).get("id").asLong();
        as(member, () -> transactions.execute(status -> {
            var reservation = reservations.createRezervare(convert(Map.of("clasaId", id), ReservationRequest.class));
            entities.flush();
            assertEvents(1, "classes-changed", observer);
            status.setRollbackOnly();
            return reservation;
        }));
        assertEvents(1, "classes-changed", observer);
        assertEquals(2, jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id=?", Integer.class, id));
        as(trainer, () -> transactions.execute(status -> {
            classes.updateClasa(id, convert(classBody(5), ClassRequest.class));
            entities.flush();
            assertEvents(1, "classes-changed", observer);
            status.setRollbackOnly();
            return null;
        }));
        as(trainer, () -> transactions.execute(status -> {
            classes.deleteClasa(id);
            entities.flush();
            assertEvents(1, "classes-changed", observer);
            status.setRollbackOnly();
            return null;
        }));
        as(trainer, () -> transactions.execute(status -> {
            classes.createClasa(convert(classBody(1), ClassRequest.class));
            entities.flush();
            assertEvents(1, "classes-changed", observer);
            status.setRollbackOnly();
            return null;
        }));
        long reservation = body(send(post("/api/rezervari"), member, Map.of("clasaId", id), 200)).get("id").asLong();
        as(member, () -> transactions.execute(status -> {
            reservations.cancelRezervare(reservation);
            entities.flush();
            assertEvents(2, "classes-changed", observer);
            status.setRollbackOnly();
            return null;
        }));
        assertEvents(2, "classes-changed", observer);
        send(delete("/api/clase/" + id), trainer, null, 409); // FK failure during commit.
        send(post("/api/rezervari"), member, Map.of("clasaId", id), 400);
        send(delete("/api/rezervari/" + reservation), login("member.pending"), null, 403);
        assertEvents(2, "classes-changed", observer);
    }

    @Test void coachingNotifiesOnlyTheMemberAndEveryTrainerWhoseRequestsChange() throws Exception {
        var member = login("member.none");
        send(post("/api/abonamente/activeaza"), member, Map.of("tipId", 3), 200);
        var first = login("trainer.one");
        var second = login("trainer.two");
        var owner = stream(member);
        var firstStream = stream(first);
        var secondStream = stream(second);
        var unrelated = stream(login("member.basic"));
        var admin = stream(login("admin"));
        long firstRequest = body(send(post("/api/colaborari/solicita"), member, Map.of("trainerId", 1), 200)).get("id").asLong();
        assertEvents(1, "coaching-changed", owner, firstStream);
        assertEvents(0, "coaching-changed", secondStream, unrelated, admin);
        long secondRequest = body(send(post("/api/colaborari/solicita"), member, Map.of("trainerId", 2), 200)).get("id").asLong();
        send(put("/api/colaborari/" + firstRequest + "/accept"), first, null, 200);
        assertEvents(3, "coaching-changed", owner);
        assertEvents(2, "coaching-changed", firstStream, secondStream);
        assertEquals("rejected", jdbc.queryForObject("SELECT status FROM colaborari WHERE id=?", String.class, secondRequest));
        assertTrue(body(send(get("/api/colaborari/trainer/2/pending"), second, null, 200))
                .findValues("id").stream().noneMatch(n -> n.asLong() == secondRequest));
        send(put("/api/colaborari/" + firstRequest + "/accept"), first, null, 200); // Idempotent retry.
        assertEvents(3, "coaching-changed", owner);
        long replacement = body(send(post("/api/colaborari/solicita"), member, Map.of("trainerId", 2), 200)).get("id").asLong();
        send(put("/api/colaborari/" + replacement + "/accept"), second, null, 200);
        assertEvents(3, "coaching-changed", firstStream); // Previous accepted trainer also loses the client.
        send(put("/api/colaborari/" + replacement + "/reject"), second, null, 200);
        assertEvents(6, "coaching-changed", owner);
        assertEvents(0, "coaching-changed", unrelated, admin);
        assertRefreshOnly(owner);
    }

    @Test void coachingCreationAndDecisionsAreSilentBeforeCommitAndOnRollback() throws Exception {
        var member = login("member.active");
        var trainer = login("trainer.two");
        var owner = stream(member);
        var recipient = stream(trainer);
        as(member, () -> transactions.execute(status -> {
            coaching.requestTrainer(convert(Map.of("trainerId", 2), CoachingRequest.class));
            entities.flush();
            assertEvents(0, "coaching-changed", owner, recipient);
            status.setRollbackOnly();
            return null;
        }));
        long id = body(send(post("/api/colaborari/solicita"), member, Map.of("trainerId", 2), 200)).get("id").asLong();
        for (boolean accept : List.of(true, false)) {
            as(trainer, () -> transactions.execute(status -> {
                if (accept) coaching.acceptRequest(id); else coaching.rejectRequest(id);
                entities.flush();
                assertEvents(1, "coaching-changed", owner, recipient);
                status.setRollbackOnly();
                return null;
            }));
        }
        assertEquals("pending", jdbc.queryForObject("SELECT status FROM colaborari WHERE id=?", String.class, id));
        assertEvents(1, "coaching-changed", owner, recipient);
        send(put("/api/colaborari/" + id + "/reject"), login("trainer.one"), null, 403);
        assertEvents(1, "coaching-changed", owner, recipient);
    }

    @Test void planAndExerciseChangesArePrivateCoalescedAndCommitBound() throws Exception {
        var member = login("member.active");
        var trainer = login("trainer.one");
        var owner = stream(member);
        var author = stream(trainer);
        var otherMember = stream(login("member.basic"));
        var otherTrainer = stream(login("trainer.two"));
        var admin = stream(login("admin"));
        // A refresh must select the newest assignment even when both were created on the same day.
        jdbc.update("UPDATE plan_antrenament SET data_creare=? WHERE client_id=3", java.sql.Date.valueOf(java.time.LocalDate.now()));
        long id = body(send(post("/api/plans"), trainer, Map.of("clientId", 3, "tipPlan", "SSE plan",
                "exercitii", List.of(Map.of("nume", "Squat", "serii", 3, "repetari", 10),
                        Map.of("nume", "Row", "serii", 2, "repetari", 8))), 200)).get("id").asLong();
        assertEvents(1, "plan-changed", owner, author);
        assertEquals(id, body(send(get("/api/plans/client/3/active"), member, null, 200)).get("id").asLong());
        transactions.executeWithoutResult(status -> {
            var plan = entities.find(PlanAntrenament.class, id);
            plan.setTipPlan("Changed plan");
            plan.getExercitii().getFirst().setRepetari(12);
            entities.flush();
            assertEvents(1, "plan-changed", owner, author);
        });
        assertEvents(2, "plan-changed", owner, author);
        transactions.executeWithoutResult(status -> {
            var plan = entities.find(PlanAntrenament.class, id);
            plan.getExercitii().getFirst().setSerii(5); // Exercise-only edits also invalidate the plan.
            entities.flush();
            assertEvents(2, "plan-changed", owner, author);
        });
        assertEvents(3, "plan-changed", owner, author);
        var refreshed = body(send(get("/api/plans/client/3/active"), member, null, 200));
        assertEquals("Changed plan", refreshed.get("tipPlan").asText());
        assertEquals(5, refreshed.get("exercitii").get(0).get("serii").asInt());
        transactions.executeWithoutResult(status -> {
            var plan = entities.find(PlanAntrenament.class, id);
            plan.setTipPlan("Rolled back");
            plan.getExercitii().getFirst().setNume("Rolled back exercise");
            entities.flush();
            status.setRollbackOnly();
        });
        assertEvents(3, "plan-changed", owner, author);
        assertEvents(0, "plan-changed", otherMember, otherTrainer, admin);
        assertEquals("Changed plan", jdbc.queryForObject("SELECT tip_plan FROM plan_antrenament WHERE id=?", String.class, id));
        long before = jdbc.queryForObject("SELECT count(*) FROM plan_antrenament", Long.class);
        jdbc.execute("""
                CREATE TRIGGER fail_plan_exercise BEFORE INSERT ON exercitiu
                WHEN NEW.nume = 'Rejected exercise' BEGIN SELECT RAISE(ABORT, 'test exercise failure'); END
                """);
        try {
            send(post("/api/plans"), trainer, Map.of("clientId", 3, "tipPlan", "Failed plan",
                    "exercitii", List.of(Map.of("nume", "Valid exercise", "serii", 3, "repetari", 10),
                            Map.of("nume", "Rejected exercise", "serii", 2, "repetari", 8))), 409);
            assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM plan_antrenament", Long.class));
            assertEvents(3, "plan-changed", owner, author);
        } finally {
            jdbc.execute("DROP TRIGGER fail_plan_exercise");
        }
        assertRefreshOnly(owner);
    }

    @Test void invalidatedOrSwitchedSessionsStopReceivingPrivateEvents() throws Exception {
        var member = login("member.pending");
        var owner = stream(member);
        var switched = login("member.pending");
        var oldStream = stream(switched);
        var invalidated = login("member.pending");
        var loggedOutStream = stream(invalidated);
        invalidated.http().invalidate();
        // Login replaces the authentication in the same session, even when its ID rotates.
        send(post("/api/auth/login"), switched, Map.of("email", "member.basic@example.test", "password", PASSWORD), 200);
        long id = body(send(post("/api/colaborari/solicita"), member, Map.of("trainerId", 1), 200)).get("id").asLong();
        assertEvents(1, "coaching-changed", owner);
        assertEvents(0, "coaching-changed", oldStream, loggedOutStream);
        send(put("/api/colaborari/" + id + "/reject"), login("trainer.one"), null, 200);
        assertEvents(2, "coaching-changed", owner);
        assertEvents(0, "coaching-changed", oldStream, loggedOutStream);
    }

    private void assertEvents(int count, String name, MvcResult... targets) {
        for (var target : targets) assertEquals(count, new String(target.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)
                .split("event:" + name + "\n", -1).length - 1, name);
    }
    private void assertRefreshOnly(MvcResult target) {
        var data = new String(target.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8).lines().filter(line -> line.startsWith("data:")).toList();
        assertFalse(data.isEmpty());
        assertTrue(data.stream().allMatch(line -> line.equals("data:refresh")));
    }
    private MvcResult stream(Session session) throws Exception {
        var result = mvc.perform(get("/api/events").session(session.http())).andExpect(request().asyncStarted()).andReturn();
        streams.add(result);
        return result;
    }
    private <T> T as(Session session, Supplier<T> work) {
        SecurityContextHolder.setContext((SecurityContext) session.http().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY));
        try { return work.get(); } finally { SecurityContextHolder.clearContext(); }
    }
    private <T> T convert(Object body, Class<T> type) { return json.convertValue(body, type); }
    private com.fasterxml.jackson.databind.JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    private Map<String, Object> classBody(int capacity) { return Map.of("tip", "SSE class", "capacitateMaxima", capacity, "dataOra", "2031-04-05T20:00:00"); }
    private Session login(String account) throws Exception {
        var result = send(post("/api/auth/login"), csrf(get("/api/auth/csrf")), Map.of("email", account + "@example.test", "password", PASSWORD), 200);
        return csrf(get("/api/auth/csrf").session((MockHttpSession) result.getRequest().getSession()));
    }
    private Session csrf(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        var token = body(result);
        return new Session((MockHttpSession) result.getRequest().getSession(), token.get("headerName").asText(), token.get("token").asText());
    }
    private MvcResult send(MockHttpServletRequestBuilder request, Session session, Object body, int expected) throws Exception {
        request.session(session.http()).header(session.header(), session.token());
        if (body != null) request.contentType("application/json").content(json.writeValueAsString(body));
        var result = mvc.perform(request).andReturn();
        assertEquals(expected, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return result;
    }
    private static Path temporaryDirectory() {
        try { return Files.createTempDirectory("fitcore-realtime-"); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
    private record Session(MockHttpSession http, String header, String token) {}
}
