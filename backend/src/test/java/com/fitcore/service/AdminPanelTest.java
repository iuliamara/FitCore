package com.fitcore.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.membership.MembershipCatalogueEvents;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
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
class AdminPanelTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = directory();
    private final List<MvcResult> streams = new ArrayList<>();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    @Autowired AdminService service;
    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate transactions;

    @DynamicPropertySource static void settings(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "1");
        properties.add("fitcore.demo.reference-date", () -> "2031-04-15");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
    }

    @BeforeEach void clearPayments() {
        jdbc.update("DELETE FROM stripe_renewal_fulfillments");
        jdbc.update("DELETE FROM stripe_initial_fulfillments");
        jdbc.update("DELETE FROM membership_entitlements WHERE membership_id IN (SELECT id FROM abonamente_clienti WHERE sursa='STRIPE')");
        jdbc.update("DELETE FROM abonamente_clienti WHERE sursa='STRIPE'");
        jdbc.update("DELETE FROM abonamente_clienti WHERE id=1007 AND sursa='LOCAL_SIMULATION'");
        jdbc.update("DELETE FROM stripe_checkout_attempts");
    }
    @AfterEach void closeStreams() {
        for (var stream : streams) stream.getRequest().getAsyncContext().complete();
        SecurityContextHolder.clearContext();
    }

    @Test void endpointsAndServiceRequireAdministratorIdentity() throws Exception {
        for (String endpoint : List.of("/api/admin/users", "/api/admin/dashboard")) {
            assertEquals(401, mvc.perform(get(endpoint)).andReturn().getResponse().getStatus());
            send(get(endpoint), login("member.active"), null, 403);
            send(get(endpoint), login("trainer.one"), null, 403);
        }
        var client = login("member.active");
        SecurityContextHolder.setContext((SecurityContext) client.http().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY));
        assertThrows(AccessDeniedException.class, service::users);
        assertThrows(AccessDeniedException.class, service::dashboard);
    }

    @Test void listsEveryRoleWithMembershipSnapshotsAndTrainerCountsWithoutAccountSecrets() throws Exception {
        var admin = login("admin");
        String old = jdbc.queryForObject("SELECT denumire FROM tipuri_abonament WHERE id=3", String.class);
        jdbc.update("UPDATE tipuri_abonament SET denumire='New catalogue name' WHERE id=3");
        try {
            var result = send(get("/api/admin/users"), admin, null, 200);
            assertEquals("no-store", result.getResponse().getHeader("Cache-Control"));
            var users = body(result);
            assertEquals(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class), users.size());
            assertEquals(Set.of("CLIENT", "ANTRENOR", "ADMIN"), new HashSet<>(users.findValuesAsText("rol")));
            var member = find(users, 3);
            assertEquals("ACTIVE", member.get("membershipStatus").asText());
            assertEquals(old, member.get("membershipType").asText());
            assertEquals("EXPIRED", find(users, 6).get("membershipStatus").asText());
            assertEquals("NONE", find(users, 8).get("membershipStatus").asText());
            assertEquals(1, find(users, 1).get("activeClients").asLong());
            assertEquals(1, find(users, 1).get("pendingRequests").asLong());
            assertEquals(0, find(users, 2).get("pendingRequests").asLong());
            for (var user : users) {
                Set<String> fields = new HashSet<>(); user.fieldNames().forEachRemaining(fields::add);
                assertEquals(Set.of("id", "nume", "email", "rol", "membershipStatus", "membershipType", "activeClients", "pendingRequests"), fields);
            }
        } finally { jdbc.update("UPDATE tipuri_abonament SET denumire=? WHERE id=3", old); }
    }

    @Test void dashboardCountsRealAccountsActiveMembersAndFutureClasses() throws Exception {
        var admin = login("admin");
        var first = body(send(get("/api/admin/dashboard"), admin, null, 200));
        assertEquals(jdbc.queryForObject("SELECT count(*) FROM users", Long.class), first.get("totalUsers").asLong());
        assertEquals(2, first.get("totalTrainers").asLong());
        assertEquals(jdbc.queryForObject("SELECT count(DISTINCT client_id) FROM abonamente_clienti WHERE stare='OPEN' AND inceput_la<=? AND expira_la>?",
                Long.class, clock.millis(), clock.millis()), first.get("activeMembers").asLong());
        var trainer = login("trainer.one");
        send(post("/api/clase"), trainer, Map.of("tip", "Admin future", "capacitateMaxima", 2, "dataOra", "2031-04-16T12:00:00"), 200);
        send(post("/api/clase"), trainer, Map.of("tip", "Admin past", "capacitateMaxima", 2, "dataOra", "2031-04-14T12:00:00"), 200);
        var next = body(send(get("/api/admin/dashboard"), admin, null, 200));
        assertEquals(first.get("upcomingClasses").asLong() + 1, next.get("upcomingClasses").asLong());
        assertEquals(0, next.get("monthlyRevenueBani").asLong());
        assertEquals(0, next.get("subscriptionsPurchasedThisMonth").asLong());
        assertTrue(next.get("sandbox").asBoolean());
        assertEquals("Europe/Chisinau", next.get("timeZone").asText());
    }

    @Test void revenueUsesVerifiedHistoricalAmountsAndPaymentMonthIncludingRenewalsWithoutDoubleCounting() throws Exception {
        long start = YearMonth.now(clock).atDay(1).atStartOfDay(clock.getZone()).toInstant().toEpochMilli();
        long end = YearMonth.now(clock).plusMonths(1).atDay(1).atStartOfDay(clock.getZone()).toInstant().toEpochMilli();
        initial("before", 1001, 1500, start - 1);
        initial("boundary", 1002, 1999, start); // March 31 UTC is already April in Chisinau.
        initial("current", 1003, 2501, clock.millis());
        renewal("renew", "before", 1004, 3507, clock.millis());
        renewal("next", "before", 1005, 8000, end);
        // Cross-table duplicate payment evidence is excluded even if encountered in an imported ledger.
        renewal("duplicate", "before", 1006, 2501, clock.millis());
        jdbc.update("UPDATE stripe_renewal_fulfillments SET stripe_invoice_id='in_current' WHERE membership_id=1006");
        // A simulated membership and an unresolved Checkout never constitute verified revenue.
        membership(1007, "LOCAL_SIMULATION");
        jdbc.update("INSERT INTO stripe_checkout_attempts(id,member_id,offer_id,offer_snapshot,stripe_account_id,stripe_price_id,return_origin,created_at,state) VALUES ('unpaid',8,3,'{}','acct_Test','price_Test','http://localhost',?,'CREATING')", clock.millis());
        long oldPrice = jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=3", Long.class);
        jdbc.update("UPDATE tipuri_abonament SET pret_bani=999999 WHERE id=3");
        try {
            var admin = login("admin");
            for (int retry = 0; retry < 2; retry++) {
                var dashboard = body(send(get("/api/admin/dashboard"), admin, null, 200));
                assertEquals(8007, dashboard.get("monthlyRevenueBani").asLong());
                assertEquals(3, dashboard.get("subscriptionsPurchasedThisMonth").asLong());
                assertEquals("2031-04", dashboard.get("month").asText());
                assertEquals("RON", dashboard.get("currency").asText());
            }
            assertThrows(org.springframework.dao.DataAccessException.class,
                    () -> jdbc.update("UPDATE stripe_renewal_fulfillments SET stripe_invoice_id='in_renew' WHERE membership_id=1005"));
            assertEquals(0, jdbc.queryForList("PRAGMA foreign_key_check").size());
        } finally { jdbc.update("UPDATE tipuri_abonament SET pret_bani=? WHERE id=3", oldPrice); }
    }

    @Test void administratorInvalidationsAreCommitBoundAndPrivateWhileRegistrationAndMembershipChangesRefreshData() throws Exception {
        var admin = login("admin");
        var adminStream = stream(admin);
        var memberStream = stream(login("member.active"));
        var trainerStream = stream(login("trainer.one"));
        transactions.executeWithoutResult(status -> {
            events.publishEvent(new MembershipCatalogueEvents.AdminChanged());
            assertEvents(0, adminStream, "admin-changed");
            status.setRollbackOnly();
        });
        assertEvents(0, adminStream, "admin-changed");
        var registration = send(post("/api/auth/signup"), csrf(get("/api/auth/csrf")),
                Map.of("nume", "Registered admin test", "email", UUID.randomUUID() + "@example.test", "password", PASSWORD), 201);
        var registered = csrf(get("/api/auth/csrf").session((MockHttpSession) registration.getRequest().getSession()));
        assertEvents(1, adminStream, "admin-changed");
        long membership = body(send(post("/api/abonamente/local/acquire"), registered, Map.of("tipId", 3), 201)).get("id").asLong();
        assertEvents(2, adminStream, "admin-changed");
        long coaching = body(send(post("/api/colaborari/solicita"), registered, Map.of("trainerId", 1), 200)).get("id").asLong();
        assertEvents(3, adminStream, "admin-changed");
        send(put("/api/colaborari/" + coaching + "/reject"), login("trainer.one"), null, 200);
        assertEvents(4, adminStream, "admin-changed");
        send(post("/api/abonamente/local/end"), registered, Map.of("membershipId", membership), 200);
        assertEvents(5, adminStream, "admin-changed");
        assertEvents(0, memberStream, "admin-changed");
        assertEvents(0, trainerStream, "admin-changed");
        assertEvents(0, adminStream, "membership-changed");
        assertEvents(0, adminStream, "coaching-changed");
    }

    private void membership(long id, String source) {
        jdbc.update("""
                INSERT INTO abonamente_clienti(id,client_id,tip_id,inceput_la,expira_la,incheiat_la,creat_la,stare,sursa,termeni,
                    denumire_snapshot,pret_bani_snapshot,moneda_snapshot,durata_zile_snapshot)
                VALUES (?,8,3,0,86400000,86400000,0,'ENDED',?,'CAPTURED','Historical purchased terms',999999,'RON',1)
                """, id, source);
    }
    private void initial(String key, long id, long amount, long paid) {
        membership(id, "STRIPE");
        jdbc.update("""
                INSERT INTO stripe_checkout_attempts(id,member_id,offer_id,offer_snapshot,stripe_account_id,stripe_price_id,return_origin,created_at,state,stripe_session_id)
                VALUES (?,8,3,'{}','acct_Test','price_Test','http://localhost',0,'CLOSED',?)
                """, key, "cs_test_" + key);
        jdbc.update("""
                INSERT INTO stripe_initial_fulfillments(attempt_id,membership_id,stripe_event_id,stripe_customer_id,stripe_subscription_id,
                    stripe_invoice_id,stripe_invoice_payment_id,stripe_payment_intent_id,stripe_charge_id,amount_paid,currency,paid_at)
                VALUES (?,?,?,'cus_Test',?,?,?,?,?,?,'ron',?)
                """, key, id, "evt_" + key, "sub_" + key, "in_" + key, "inpay_" + key, "pi_" + key, "ch_" + key, amount, paid);
    }
    private void renewal(String key, String attempt, long id, long amount, long paid) {
        membership(id, "STRIPE");
        jdbc.update("""
                INSERT INTO stripe_renewal_fulfillments(attempt_id,membership_id,stripe_event_id,stripe_invoice_id,stripe_invoice_payment_id,
                    stripe_payment_intent_id,stripe_charge_id,amount_paid,currency,paid_at)
                VALUES (?,?,?,?,?,?,?,?,'ron',?)
                """, attempt, id, "evt_" + key, "in_" + key, "inpay_" + key, "pi_" + key, "ch_" + key, amount, paid);
    }
    private JsonNode find(JsonNode users, long id) { for (var user : users) if (user.get("id").asLong() == id) return user; throw new AssertionError("Missing user " + id); }
    private void assertEvents(int count, MvcResult stream, String event) {
        assertEquals(count, new String(stream.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)
                .split("event:" + event + "\n", -1).length - 1);
    }
    private MvcResult stream(Session session) throws Exception {
        var stream = mvc.perform(get("/api/events").session(session.http())).andExpect(request().asyncStarted()).andReturn();
        streams.add(stream); return stream;
    }
    private Session login(String account) throws Exception {
        var result = send(post("/api/auth/login"), csrf(get("/api/auth/csrf")), Map.of("email", account + "@example.test", "password", PASSWORD), 200);
        return csrf(get("/api/auth/csrf").session((MockHttpSession) result.getRequest().getSession()));
    }
    private Session csrf(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request).andReturn();
        var token = body(result);
        return new Session((MockHttpSession) result.getRequest().getSession(), token.get("headerName").asText(), token.get("token").asText());
    }
    private JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    private MvcResult send(MockHttpServletRequestBuilder request, Session session, Object body, int expected) throws Exception {
        request.session(session.http()).header(session.header(), session.token());
        if (body != null) request.contentType("application/json").content(json.writeValueAsString(body));
        var result = mvc.perform(request).andReturn();
        assertEquals(expected, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return result;
    }
    private static Path directory() {
        try { return Files.createTempDirectory("fitcore-admin-"); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
    private record Session(MockHttpSession http, String header, String token) {}
}
