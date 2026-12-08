package com.fitcore.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingCoachingIntegrityTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = temporaryDirectory();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.database.pool-size", () -> "4");
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "1");
        properties.add("fitcore.demo.reference-date", () -> "2031-04-05");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
    }

    @Test
    void distinctMembersCompetingForLastSeatCannotOverbook() throws Exception {
        addClass(1001, 1);
        Session first = login("member.active");
        Session second = login("member.pending");
        var responses = race(() -> book(first, 1001), () -> book(second, 1001));

        assertEquals(List.of(200, 400), statuses(responses));
        assertEquals("CLASS_FULL", error(responses.stream().filter(r -> code(r) == 400).findFirst().orElseThrow()));
        assertEquals(1, reservations(1001));
        assertEquals(0, seats(1001));
        assertEquals(0, json.readTree(responses.stream().filter(r -> code(r) == 200).findFirst().orElseThrow()
                .getResponse().getContentAsString()).at("/clasa/locuriDisponibile").asInt());
    }

    @Test
    void duplicateBookingAndCancellationOnlyChangeCapacityOnce() throws Exception {
        addClass(1002, 2);
        Session firstTab = login("member.active");
        Session secondTab = login("member.active");
        var bookings = race(() -> book(firstTab, 1002), () -> book(secondTab, 1002));

        assertEquals(List.of(200, 400), statuses(bookings));
        assertEquals("RESERVATION_ALREADY_EXISTS", error(bookings.stream().filter(r -> code(r) == 400).findFirst().orElseThrow()));
        assertEquals(1, reservations(1002));
        assertEquals(1, seats(1002));
        long reservation = jdbc.queryForObject("SELECT id FROM rezervari WHERE clasa_id = 1002", Long.class);

        var cancellations = race(() -> send(delete("/api/rezervari/" + reservation), firstTab, null),
                () -> send(delete("/api/rezervari/" + reservation), secondTab, null));
        assertEquals(List.of(200, 403), statuses(cancellations));
        assertEquals(0, reservations(1002));
        assertEquals(2, seats(1002));
    }

    @Test
    void failedInsertAndDeleteRollBackSeatUpdates() throws Exception {
        addClass(1003, 2);
        Session member = login("member.active");
        jdbc.execute("""
                CREATE TRIGGER fail_reservation_insert BEFORE INSERT ON rezervari
                WHEN NEW.clasa_id = 1003 BEGIN SELECT RAISE(ABORT, 'test insert failure'); END
                """);
        try {
            assertEquals(409, code(book(member, 1003)));
            assertEquals(0, reservations(1003));
            assertEquals(2, seats(1003));
        } finally {
            jdbc.execute("DROP TRIGGER fail_reservation_insert");
        }

        var booking = book(member, 1003);
        assertEquals(200, code(booking));
        long id = json.readTree(booking.getResponse().getContentAsString()).get("id").asLong();
        jdbc.execute("""
                CREATE TRIGGER fail_reservation_delete BEFORE DELETE ON rezervari
                WHEN OLD.clasa_id = 1003 BEGIN SELECT RAISE(ABORT, 'test delete failure'); END
                """);
        try {
            assertEquals(409, code(send(delete("/api/rezervari/" + id), member, null)));
            assertEquals(1, reservations(1003));
            assertEquals(1, seats(1003));
        } finally {
            jdbc.execute("DROP TRIGGER fail_reservation_delete");
        }
    }

    @Test
    void capacityEditsAndBookingsPreserveOccupiedSeats() throws Exception {
        addClass(1004, 1);
        Session member = login("member.active");
        Session trainer = login("trainer.one");
        var responses = race(() -> book(member, 1004), () -> send(put("/api/clase/1004"), trainer,
                Map.of("tip", "Yoga", "capacitateMaxima", 2, "dataOra", "2031-04-05T20:00:00")));

        assertEquals(List.of(200, 200), statuses(responses));
        assertEquals(1, reservations(1004));
        assertEquals(1, seats(1004));
        assertEquals(200, code(book(login("member.pending"), 1004)));
        assertEquals(409, code(send(put("/api/clase/1004"), trainer,
                Map.of("tip", "Yoga", "capacitateMaxima", 1, "dataOra", "2031-04-05T20:00:00"))));
        assertEquals(2, reservations(1004));
        assertEquals(0, seats(1004));
    }

    @Test
    void competingTrainersCanOnlyAcceptOnePendingRequestAndRetryIsSafe() throws Exception {
        addCoaching(2001, 5, 1, "pending");
        addCoaching(2002, 5, 2, "pending");
        Session first = login("trainer.one");
        Session second = login("trainer.two");

        var responses = race(() -> accept(first, 2001), () -> accept(second, 2002));
        assertEquals(List.of(200, 409), statuses(responses));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM colaborari WHERE client_id = 5 AND status = 'accepted'", Integer.class));
        boolean firstWon = code(responses.getFirst()) == 200;
        long winner = firstWon ? 2001 : 2002;
        long loser = firstWon ? 2002 : 2001;
        assertEquals(200, code(accept(firstWon ? first : second, winner)));
        assertEquals("accepted", coachingStatus(winner));
        assertEquals("rejected", coachingStatus(loser));
    }

    @Test
    void failedAcceptanceRestoresCompetingRequests() throws Exception {
        addCoaching(2011, 8, 1, "accepted");
        addCoaching(2012, 8, 2, "pending");
        addCoaching(2013, 8, 1, "pending");
        Session trainer = login("trainer.two");
        jdbc.execute("""
                CREATE TRIGGER fail_coaching_accept BEFORE UPDATE OF status ON colaborari
                WHEN NEW.id = 2012 AND NEW.status = 'accepted'
                BEGIN SELECT RAISE(ABORT, 'test acceptance failure'); END
                """);
        try {
            assertEquals(409, code(accept(trainer, 2012)));
            assertEquals("accepted", coachingStatus(2011));
            assertEquals("pending", coachingStatus(2012));
            assertEquals("pending", coachingStatus(2013));
        } finally {
            jdbc.execute("DROP TRIGGER fail_coaching_accept");
        }
    }

    private static Path temporaryDirectory() {
        try { return Files.createTempDirectory("fitcore-booking-coaching-"); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    private void addClass(int id, int capacity) {
        jdbc.update("""
                INSERT INTO clase_grup(id, trainer_id, tip, data_ora, capacitate_maxima, locuri_disponibile)
                VALUES (?, 1, 'Yoga', '2031-04-05 20:00:00', ?, ?)
                """, id, capacity, capacity);
    }

    private void addCoaching(int id, int client, int trainer, String status) {
        jdbc.update("INSERT INTO colaborari(id, client_id, trainer_id, status, created_at) VALUES (?, ?, ?, ?, '2031-04-05 12:00:00')",
                id, client, trainer, status);
    }

    private String coachingStatus(long id) { return jdbc.queryForObject("SELECT status FROM colaborari WHERE id = ?", String.class, id); }
    private int reservations(int id) { return jdbc.queryForObject("SELECT COUNT(*) FROM rezervari WHERE clasa_id = ?", Integer.class, id); }
    private int seats(int id) { return jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id = ?", Integer.class, id); }
    private MvcResult book(Session session, int id) throws Exception { return send(post("/api/rezervari"), session, Map.of("clasaId", id)); }
    private MvcResult accept(Session session, long id) throws Exception { return send(put("/api/colaborari/" + id + "/accept"), session, null); }
    private String error(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()).get("error").asText(); }
    private static int code(MvcResult result) { return result.getResponse().getStatus(); }
    private static List<Integer> statuses(List<MvcResult> results) { return results.stream().map(BookingCoachingIntegrityTest::code).sorted().toList(); }

    private Session login(String account) throws Exception {
        var result = send(post("/api/auth/login"), csrf(get("/api/auth/csrf")),
                Map.of("email", account + "@example.test", "password", PASSWORD));
        assertEquals(200, code(result));
        return csrf(get("/api/auth/csrf").session((MockHttpSession) result.getRequest().getSession()));
    }

    private Session csrf(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request).andReturn();
        assertEquals(200, code(result));
        var token = json.readTree(result.getResponse().getContentAsString());
        return new Session((MockHttpSession) result.getRequest().getSession(), token.get("headerName").asText(), token.get("token").asText());
    }

    private MvcResult send(MockHttpServletRequestBuilder request, Session session, Object body) throws Exception {
        request.session(session.http()).header(session.header(), session.token());
        if (body != null) request.contentType("application/json").content(json.writeValueAsString(body));
        return mvc.perform(request).andReturn();
    }

    private List<MvcResult> race(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        var start = new CyclicBarrier(2);
        Callable<MvcResult> left = () -> { start.await(5, TimeUnit.SECONDS); return first.call(); };
        Callable<MvcResult> right = () -> { start.await(5, TimeUnit.SECONDS); return second.call(); };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.of(left, right), 15, TimeUnit.SECONDS);
            assertTrue(results.stream().noneMatch(java.util.concurrent.Future::isCancelled), "Concurrent requests did not finish");
            return List.of(results.getFirst().get(), results.getLast().get());
        }
    }

    private record Session(MockHttpSession http, String header, String token) {}
}
