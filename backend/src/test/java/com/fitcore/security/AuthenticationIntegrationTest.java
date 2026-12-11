package com.fitcore.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuthenticationIntegrationTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = temporary();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired ApplicationContext context;
    @Autowired ApplicationAvailability availability;

    private static Path temporary() {
        try { return Files.createTempDirectory("fitcore-auth-test-"); }
        catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "2");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
        properties.add("logging.level.root", () -> "ERROR");
    }
    private record Token(MockHttpSession session, String header, String value) {}
    private Token token(MockHttpSession session) throws Exception {
        var builder = get("/api/auth/csrf");
        if (session != null) builder.session(session);
        MvcResult result = mvc.perform(builder).andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        return new Token((MockHttpSession) result.getRequest().getSession(), body.get("headerName").asText(), body.get("token").asText());
    }
    private MvcResult send(MockHttpServletRequestBuilder builder, MockHttpSession session, Object body, int expected) throws Exception {
        Token csrf = token(session);
        builder.session(csrf.session()).header(csrf.header(), csrf.value());
        if (body != null) builder.contentType("application/json").content(json.writeValueAsBytes(body));
        return mvc.perform(builder).andExpect(status().is(expected)).andReturn();
    }
    private MockHttpSession login(String email) throws Exception {
        return (MockHttpSession) send(post("/api/auth/login"), null,
                Map.of("email", email, "password", PASSWORD), 200).getRequest().getSession();
    }
    private long id(String email) { return jdbc.queryForObject("SELECT id FROM users WHERE email=?", Long.class, email); }
    private JsonNode safe(MvcResult result) throws Exception {
        String content = result.getResponse().getContentAsString();
        assertFalse(content.contains(PASSWORD), "Credential leak");
        assertFalse(content.matches("(?s).*\\$2[aby]\\$[0-9]{2}\\$.*"), "Encoded credential leak");
        JsonNode body = json.readTree(content);
        walk(body);
        return body;
    }
    private void walk(JsonNode node) {
        if (node.isObject()) {
            node.fields().forEachRemaining(field -> {
                assertFalse(Set.of("password", "parola", "passwordHash", "passwordEncoding", "passwordResetRequired",
                        "sessionId", "authorities", "credentials").contains(field.getKey()), "Internal credential field leak");
                walk(field.getValue());
            });
        } else if (node.isArray()) node.forEach(this::walk);
    }
    @Test void readinessIsPublicAndDoesNotCreateASession() throws Exception {
        assertNull(mvc.perform(get("/api/health/ready"))
                .andExpect(status().isOk()).andExpect(content().string(""))
                .andReturn().getRequest().getSession(false));

        ReadinessState previousState = availability.getReadinessState();
        AvailabilityChangeEvent.publish(context, ReadinessState.REFUSING_TRAFFIC);
        try {
            mvc.perform(get("/api/health/ready"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().string(""));
        } finally {
            AvailabilityChangeEvent.publish(context, previousState);
        }
    }

    @Test void signupCreatesOnlyNewClientWithNormalizedEmailEncodedPasswordAndSession() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        MvcResult result = send(post("/api/auth/signup"), null,
                Map.of("nume", "New Member", "email", "  " + email.toUpperCase(Locale.ROOT) + "  ", "password", PASSWORD), 201);
        JsonNode account = safe(result);
        assertEquals("CLIENT", account.get("rol").asText());
        assertEquals(email, account.get("email").asText());
        String hash = jdbc.queryForObject("SELECT parola FROM users WHERE email=?", String.class, email);
        assertTrue(encoder.matches(PASSWORD, hash));
        assertFalse(PASSWORD.equals(hash));
        safe(mvc.perform(get("/api/auth/me").session((MockHttpSession) result.getRequest().getSession()))
                .andExpect(status().isOk()).andReturn());
    }
    @ParameterizedTest @ValueSource(strings = {"not-an-email", "", "a@", "@example.test"})
    void invalidEmailRejected(String email) throws Exception {
        send(post("/api/auth/signup"), null, Map.of("nume", "Invalid", "email", email, "password", PASSWORD), 400);
    }
    @ParameterizedTest @ValueSource(strings = {"", "short", "            ", "ééééééééééééééééééééééééééééééééééééé"})
    void invalidPasswordIncludingUtf8ByteLimitRejected(String password) throws Exception {
        send(post("/api/auth/signup"), null, Map.of("nume", "Invalid", "email", "invalid@example.test", "password", password), 400);
    }
    @Test void bcryptBoundaryIs72Utf8Bytes() throws Exception {
        String password = "é".repeat(36);
        var result = send(post("/api/auth/signup"), null, Map.of("nume", "Boundary", "email", UUID.randomUUID()+"@example.test", "password", password), 201);
        assertTrue(encoder.matches(password, jdbc.queryForObject("SELECT parola FROM users WHERE id=?", String.class, safe(result).get("id").asLong())));
    }
    @Test void caseInsensitiveDuplicateCannotOverwriteAccount() throws Exception {
        long original = id("member.active@example.test");
        send(post("/api/auth/signup"), null, Map.of("nume", "Replacement", "email", " MEMBER.ACTIVE@EXAMPLE.TEST ", "password", PASSWORD), 409);
        assertEquals(original, id("member.active@example.test"));
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "ANTRENOR", "CLIENT"})
    void publicRegistrationRejectsRoleClaims(String role) throws Exception {
        send(post("/api/auth/signup"), null, Map.of("nume", "Forged", "email", UUID.randomUUID()+"@example.test", "password", PASSWORD, "rol", role), 400);
    }
    @Test void suppliedIdentityAndOtherProtectedFieldsAreRejected() throws Exception {
        for (String field : List.of("id", "passwordEncoding", "parola", "passwordResetRequired", "greutate")) {
            send(post("/api/auth/signup"), null, Map.of("nume", "Forged", "email", UUID.randomUUID()+"@example.test", "password", PASSWORD, field, "1"), 400);
        }
    }
    @ParameterizedTest @ValueSource(strings = {"member.active@example.test", "trainer.one@example.test", "admin@example.test"})
    void loginUsesDatabaseIdentityForEveryRoleAndRotatesSession(String email) throws Exception {
        Token before = token(null);
        String previousId = before.session().getId();
        var login = post("/api/auth/login").with(request -> {
            request.setRequestedSessionId(previousId);
            request.setRequestedSessionIdFromCookie(true);
            return request;
        });
        var result = send(login, before.session(), Map.of("email", email.toUpperCase(Locale.ROOT), "password", PASSWORD), 200);
        JsonNode account = safe(result);
        assertEquals(id(email), account.get("id").asLong());
        assertEquals(jdbc.queryForObject("SELECT rol FROM users WHERE email=?", String.class, email), account.get("rol").asText());
        assertFalse(previousId.equals(before.session().getId()), "Session identifier must rotate");
        assertEquals(account, safe(mvc.perform(get("/api/auth/me").session(before.session())).andExpect(status().isOk()).andReturn()));
        mvc.perform(post("/api/auth/logout").session(before.session()).header(before.header(), before.value()))
                .andExpect(status().isForbidden()); // pre-login CSRF token was invalidated
    }
    @Test void incorrectAndUnknownCredentialsHaveIdenticalGenericErrors() throws Exception {
        var first = send(post("/api/auth/login"), null, Map.of("email", "member.active@example.test", "password", UUID.randomUUID().toString()), 401);
        var second = send(post("/api/auth/login"), null, Map.of("email", "unknown@example.test", "password", PASSWORD), 401);
        assertEquals(safe(first), safe(second));
    }
    @Test void browserRoleCannotGrantPermissions() throws Exception {
        send(post("/api/auth/login"), null, Map.of("email", "member.active@example.test", "password", PASSWORD, "rol", "ADMIN"), 400);
        send(post("/api/abonamente"), login("member.active@example.test"), Map.of(), 403);
    }
    @Test void anonymousAndInvalidSessionRejectedAndUnmatchedRoutesDenied() throws Exception {
        for (String path : List.of("/api/auth/me", "/api/abonamente/tipuri", "/api/clase", "/api/utilizatori/antrenori")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).cookie(new Cookie("JSESSIONID", UUID.randomUUID().toString()))).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/unknown").session(login("admin@example.test"))).andExpect(status().isForbidden());
        send(post("/api/rezervari"), null, Map.of(), 401);
    }
    @Test void csrfRequiredForLoginSignupProfileAndLogout() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/signup").contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        var session = login("member.active@example.test");
        mvc.perform(put("/api/auth/update-profile").session(session).contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", "forged")).andExpect(status().isForbidden());
    }
    @Test void logoutInvalidatesSessionAndOldSessionCannotAuthorizeRequests() throws Exception {
        var session = login("member.active@example.test");
        String oldId = session.getId();
        send(post("/api/auth/logout"), session, null, 204);
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me").cookie(new Cookie("JSESSIONID", oldId))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/abonamente/tipuri").cookie(new Cookie("JSESSIONID", oldId))).andExpect(status().isUnauthorized());
    }
    @Test void profileUpdatesOnlyAuthenticatedClientAndPreservesIdentityRoleHashAndRelationships() throws Exception {
        String email = "member.pending@example.test";
        long id = id(email);
        String hash = jdbc.queryForObject("SELECT parola FROM users WHERE id=?", String.class, id);
        var before = jdbc.queryForList("SELECT * FROM colaborari WHERE client_id=?", id);
        var session = login(email);
        var body = Map.of("nume", "Updated Name", "greutate", 71.5, "inaltime", 176, "obiectiv", "tonifiere");
        var response = safe(send(put("/api/auth/update-profile"), session, body, 200));
        assertEquals(id, response.get("id").asLong()); assertEquals("CLIENT", response.get("rol").asText());
        assertEquals(email, response.get("email").asText());
        assertTrue(hash.equals(jdbc.queryForObject("SELECT parola FROM users WHERE id=?", String.class, id)));
        assertEquals(before, jdbc.queryForList("SELECT * FROM colaborari WHERE client_id=?", id));
        assertEquals(71.5, safe(mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andReturn()).get("greutate").asDouble());
        for (String field : List.of("id", "rol", "email", "parola", "password", "passwordEncoding")) {
            Map<String, Object> protectedBody = new HashMap<>(body); protectedBody.put(field, "1");
            send(put("/api/auth/update-profile"), session, protectedBody, 400);
        }
    }
    @ParameterizedTest @ValueSource(strings = {"greutate", "inaltime", "nume", "obiectiv"})
    void profileValidationRejectsInvalidData(String field) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("nume", "Member", "greutate", 70, "inaltime", 175, "obiectiv", "tonifiere"));
        body.put(field, field.equals("greutate") || field.equals("inaltime") ? -1 : " ");
        send(put("/api/auth/update-profile"), login("member.active@example.test"), body, 400);
    }
    @Test void membersCannotReadOrModifyOtherAccountsResources() throws Exception {
        var session = login("member.active@example.test");
        long other = id("member.pending@example.test");
        for (String path : List.of("/api/abonamente/client/"+other+"/activ", "/api/rezervari/user/"+other,
                "/api/colaborari/activ/"+other, "/api/colaborari/client/"+other+"/pending-trainers", "/api/plans/client/"+other+"/active")) {
            mvc.perform(get(path).session(session)).andExpect(status().isForbidden());
        }
        send(post("/api/abonamente/activeaza"), session, Map.of("clientId", other, "tipId", 1), 403);
        send(post("/api/abonamente/activeaza").param("clientId", Long.toString(other)), session, Map.of("clientId", id("member.active@example.test"), "tipId", 1), 403);
        send(post("/api/rezervari"), session, Map.of("utilizatorId", other, "clasaId", 1), 403);
        send(post("/api/colaborari/solicita"), session, Map.of("clientId", other, "trainerId", 1), 403);
        long reservation = jdbc.queryForObject("SELECT min(id) FROM rezervari WHERE client_id=?", Long.class, other);
        send(delete("/api/rezervari/"+reservation), session, null, 403);
    }
    @Test void trainersCannotModifyOtherTrainersResourcesOrClaimTheirIdentity() throws Exception {
        var session = login("trainer.one@example.test");
        long other = id("trainer.two@example.test");
        for (String path : List.of("/api/colaborari/trainer/"+other+"/pending", "/api/colaborari/trainer/"+other+"/accepted",
                "/api/trainer/"+other+"/dashboard-stats", "/api/trainer/"+other+"/upcoming-classes", "/api/trainer/"+other+"/classes-today", "/api/plans/trainer/"+other)) {
            mvc.perform(get(path).session(session)).andExpect(status().isForbidden());
        }
        long trainingClass = jdbc.queryForObject("SELECT min(id) FROM clase_grup WHERE trainer_id=?", Long.class, other);
        send(delete("/api/clase/"+trainingClass), session, null, 403);
        send(put("/api/clase/"+trainingClass), session, Map.of(), 403);
        long ownClass = jdbc.queryForObject("SELECT min(id) FROM clase_grup WHERE trainer_id=?", Long.class, id("trainer.one@example.test"));
        send(put("/api/clase/"+ownClass), session, Map.of("trainerId", other), 403);
        send(post("/api/clase"), session, Map.of("trainerId", other), 403);
        send(post("/api/clase"), session, Map.of("id", ownClass), 403);
        send(post("/api/plans"), session, Map.of("trainerId", other, "clientId", id("member.active@example.test")), 403);
        long collaboration = jdbc.queryForObject("SELECT min(id) FROM colaborari WHERE trainer_id=?", Long.class, other);
        for (String action : List.of("accept", "reject")) send(put("/api/colaborari/"+collaboration+"/"+action), session, null, 403);
    }
    @Test void rolesHaveOnlyExplicitPrivilegesAndMaintenanceIsDeniedToEveryone() throws Exception {
        for (String email : List.of("member.active@example.test", "trainer.one@example.test", "admin@example.test")) {
            var session = login(email);
            send(post("/api/admin/sync-antrenori"), session, null, 403);
            if (!email.startsWith("admin")) {
                send(post("/api/abonamente"), session, Map.of(), 403);
                send(put("/api/abonamente/1"), session, Map.of(), 403);
                send(put("/api/abonamente/1/arhiveaza"), session, null, 403);
                send(put("/api/abonamente/1/activeaza"), session, null, 403);
            }
            if (!email.startsWith("trainer")) {
                send(post("/api/clase"), session, Map.of(), 403);
                send(put("/api/clase/1"), session, Map.of(), 403);
                send(delete("/api/clase/1"), session, null, 403);
                send(post("/api/plans"), session, Map.of(), 403);
                send(put("/api/colaborari/1/accept"), session, null, 403);
            }
            if (!email.startsWith("member")) {
                send(put("/api/auth/update-profile"), session, Map.of(), 403);
                send(post("/api/rezervari"), session, Map.of(), 403);
                send(post("/api/abonamente/activeaza"), session, Map.of(), 403);
                send(post("/api/colaborari/solicita"), session, Map.of(), 403);
            }
        }
    }
    @Test void nestedMembershipReservationCoachingAndPlanResponsesNeverExposeCredentials() throws Exception {
        var member = login("member.active@example.test");
        long memberId = id("member.active@example.test");
        for (String path : List.of("/api/abonamente/client/"+memberId+"/activ", "/api/rezervari/user/"+memberId,
                "/api/colaborari/activ/"+memberId, "/api/plans/client/"+memberId+"/active", "/api/utilizatori/antrenori")) {
            safe(mvc.perform(get(path).session(member)).andExpect(status().isOk()).andReturn());
        }
        var trainer = login("trainer.one@example.test");
        long trainerId = id("trainer.one@example.test");
        for (String path : List.of("/api/colaborari/trainer/"+trainerId+"/pending", "/api/colaborari/trainer/"+trainerId+"/accepted", "/api/plans/trainer/"+trainerId)) {
            safe(mvc.perform(get(path).session(trainer)).andExpect(status().isOk()).andReturn());
        }
    }
    @Test void resetRequiredAccountCannotLogInEvenWithMatchingEncodedPassword() throws Exception {
        long user = id("member.expired@example.test");
        jdbc.update("UPDATE users SET password_reset_required=1 WHERE id=?", user);
        try { send(post("/api/auth/login"), null, Map.of("email", "member.expired@example.test", "password", PASSWORD), 401); }
        finally { jdbc.update("UPDATE users SET password_reset_required=0 WHERE id=?", user); }
    }
    @Test void permittedTrainerAndAdministratorWritesStillWork() throws Exception {
        var trainer = login("trainer.one@example.test");
        var trainingClass = new HashMap<String, Object>(Map.of("tip", "Security fixture", "dataOra", "2035-04-05T10:00:00", "capacitateMaxima", 10));
        long classId = safe(send(post("/api/clase"), trainer, trainingClass, 200)).get("id").asLong();
        assertEquals(id("trainer.one@example.test"), jdbc.queryForObject("SELECT trainer_id FROM clase_grup WHERE id=?", Long.class, classId));
        trainingClass.put("tip", "Updated security fixture");
        safe(send(put("/api/clase/"+classId), trainer, trainingClass, 200));
        send(delete("/api/clase/"+classId), trainer, null, 200);

        var admin = login("admin@example.test");
        var offer = new HashMap<String, Object>(Map.of("denumire", "Security fixture", "pretBani", 10000, "moneda", "RON", "entitlements", List.of("GYM_ACCESS"), "durataZile", 30, "beneficii", "Synthetic"));
        long offerId = safe(send(post("/api/abonamente"), admin, offer, 200)).get("id").asLong();
        offer.put("denumire", "Updated security fixture");
        safe(send(put("/api/abonamente/"+offerId), admin, offer, 200));
        safe(send(put("/api/abonamente/"+offerId+"/arhiveaza"), admin, null, 200));
        safe(send(put("/api/abonamente/"+offerId+"/activeaza"), admin, null, 200));
    }
}
