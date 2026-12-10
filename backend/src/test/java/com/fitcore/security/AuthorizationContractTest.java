package com.fitcore.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.*;
import com.fitcore.dto.PlanAntrenamentRequest;
import com.fitcore.dto.account.ProfileRequest;
import com.fitcore.dto.business.*;
import com.fitcore.service.*;
import com.fitcore.model.PlanAntrenament;
import com.fitcore.repository.PlanAntrenamentRepository;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.mockito.Mockito.*;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuthorizationContractTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = temporary();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext beans;
    @MockitoSpyBean PlanAntrenamentRepository planRepository;
    private static Path temporary() {
        try { return Files.createTempDirectory("fitcore-authorization-"); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "2");
        properties.add("fitcore.database.pool-size", () -> "2");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
        properties.add("logging.level.root", () -> "ERROR");
    }
    private long id(String email) { return jdbc.queryForObject("SELECT id FROM users WHERE email=?", Long.class, email); }
    private String email(String role) {
        return switch (role) { case "CLIENT" -> "member.active@example.test"; case "ANTRENOR" -> "trainer.one@example.test"; default -> "admin@example.test"; };
    }
    private MvcResult send(MockHttpServletRequestBuilder builder, MockHttpSession session, Object body, int status) throws Exception {
        var tokenRequest = get("/api/auth/csrf");
        if (session != null) tokenRequest.session(session);
        var csrf = mvc.perform(tokenRequest).andReturn();
        var token = json.readTree(csrf.getResponse().getContentAsString());
        builder.session((MockHttpSession) csrf.getRequest().getSession()).header(token.get("headerName").asText(), token.get("token").asText());
        if (body != null) builder.contentType("application/json").content(body instanceof String raw ? raw : json.writeValueAsString(body));
        var result = mvc.perform(builder).andExpect(status().is(status)).andReturn();
        String response = result.getResponse().getContentAsString();
        assertFalse(response.contains(PASSWORD), "Credential leak");
        assertFalse(response.matches("(?s).*\\$2[aby]\\$[0-9]{2}\\$.*"), "Encoded credential leak");
        if (status >= 400) {
            assertFalse(response.contains("SELECT ") || response.contains("INSERT ") || response.contains("org.hibernate")
                    || response.contains("Exception") || response.contains("stackTrace"), "Internal error details leaked");
        }
        return result;
    }
    private MockHttpSession login(String role) throws Exception {
        return (MockHttpSession) send(post("/api/auth/login"), null, Map.of("email", email(role), "password", PASSWORD), 200).getRequest().getSession();
    }
    private JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    private long classAvailability(MockHttpSession session, long classId) throws Exception {
        for (JsonNode groupClass : body(send(get("/api/clase"), session, null, 200))) {
            if (groupClass.required("id").asLong() == classId) {
                return groupClass.required("locuriDisponibile").asLong();
            }
        }
        throw new AssertionError("Class missing from catalog: " + classId);
    }
    private Map<String, Object> classBody() { return new HashMap<>(Map.of("tip", "Contract fixture", "dataOra", "2035-04-05T10:00:00", "capacitateMaxima", 8)); }
    private Map<String, Object> offerBody() { return new HashMap<>(Map.of("denumire", "Contract fixture", "pretBani", 1999, "moneda", "RON", "entitlements", List.of("GYM_ACCESS"), "durataZile", 30, "beneficii", "Synthetic")); }
    private Map<String, Object> planBody(long client) { return new HashMap<>(Map.of("clientId", client, "tipPlan", "Contract fixture", "exercitii", List.of(Map.of("nume", "Synthetic exercise", "serii", 3, "repetari", 10)))); }
    private Map<String, Object> snapshot() {
        Map<String, Object> data = new TreeMap<>();
        for (String table : List.of("abonamente_clienti", "tipuri_abonament", "clase_grup", "rezervari", "colaborari", "plan_antrenament", "exercitiu")) {
            data.put(table, jdbc.queryForList("SELECT * FROM "+table+" ORDER BY id"));
        }
        return data;
    }
    @ParameterizedTest @ValueSource(strings = {"membership", "reservation", "coaching", "class", "offer", "plan", "exercise", "decision", "activation", "deletion"})
    void protectedAndNestedOverpostingIsRejectedWithoutWrites(String family) throws Exception {
        String role = switch (family) { case "offer", "activation" -> "ADMIN"; case "class", "plan", "exercise", "decision", "deletion" -> "ANTRENOR"; default -> "CLIENT"; };
        var session = login(role);
        Map<String, Object> data;
        String route;
        HttpMethod method = HttpMethod.POST;
        List<String> fields;
        switch (family) {
            case "membership" -> { data = new HashMap<>(Map.of("tipId", 1)); route = "/api/abonamente/activeaza"; fields = List.of("clientId", "id", "esteActiv", "dataActivare", "client"); }
            case "reservation" -> { data = new HashMap<>(Map.of("clasaId", 1)); route = "/api/rezervari"; fields = List.of("utilizatorId", "id", "status", "client"); }
            case "coaching" -> { data = new HashMap<>(Map.of("trainerId", 1)); route = "/api/colaborari/solicita"; fields = List.of("clientId", "id", "status", "createdAt", "client"); }
            case "class" -> { data = classBody(); route = "/api/clase"; fields = List.of("id", "trainerId", "locuriDisponibile", "trainer"); }
            case "offer" -> { data = offerBody(); route = "/api/abonamente"; fields = List.of("id", "esteActiv", "rol", "client"); }
            case "plan", "exercise" -> { data = planBody(id(email("CLIENT"))); route = "/api/plans"; fields = family.equals("plan") ? List.of("trainerId", "id", "status", "dataCreare", "antrenor") : List.of("id", "planId", "plan", "trainerId"); }
            case "decision" -> { data = new HashMap<>(); route = "/api/colaborari/3/accept"; method = HttpMethod.PUT; fields = List.of("clientId", "trainerId", "id", "status"); }
            case "activation" -> { data = new HashMap<>(); route = "/api/abonamente/1/arhiveaza"; method = HttpMethod.PUT; fields = List.of("id", "esteActiv", "client"); }
            default -> { data = new HashMap<>(); route = "/api/clase/1"; method = HttpMethod.DELETE; fields = List.of("id", "trainerId", "locuriDisponibile"); }
        }
        var before = snapshot();
        for (String field : fields) {
            var attack = new HashMap<>(data);
            if (family.equals("exercise")) {
                var exercise = new HashMap<String, Object>(Map.of("nume", "Synthetic", "serii", 3, "repetari", 10));
                exercise.put(field, Map.of("id", 999999)); attack.put("exercitii", List.of(exercise));
            } else attack.put(field, Map.of("id", 999999, "rol", "ADMIN"));
            assertEquals("ACCESS_DENIED", body(send(request(method, route), session, attack, 403)).get("error").asText());
        }
        assertEquals(before, snapshot());
    }
    static Stream<Arguments> malformedBodies() {
        return Stream.of(
            Arguments.of("CLIENT", "/api/abonamente/activeaza", "{}"),
            Arguments.of("CLIENT", "/api/abonamente/activeaza", "{\"tipId\":0}"),
            Arguments.of("CLIENT", "/api/abonamente/activeaza", "{\"tipId\":1.8}"),
            Arguments.of("CLIENT", "/api/abonamente/activeaza", "{\"tipId\":\"1\"}"),
            Arguments.of("CLIENT", "/api/rezervari", "{\"clasaId\":null}"),
            Arguments.of("CLIENT", "/api/rezervari", "{\"clasaId\":-1}"),
            Arguments.of("CLIENT", "/api/rezervari", "{\"clasaId\":9223372036854775808}"),
            Arguments.of("CLIENT", "/api/colaborari/solicita", "{\"trainerId\":{\"id\":1}}"),
            Arguments.of("CLIENT", "/api/colaborari/solicita", "{\"trainerId\":0}"),
            Arguments.of("ANTRENOR", "/api/clase", "{\"tip\":\"Yoga\",\"capacitateMaxima\":0,\"dataOra\":\"2035-01-01T10:00:00\"}"),
            Arguments.of("ANTRENOR", "/api/clase", "{\"tip\":1,\"capacitateMaxima\":10,\"dataOra\":\"2035-01-01T10:00:00\"}"),
            Arguments.of("ANTRENOR", "/api/clase", "{\"tip\":\"Yoga\",\"capacitateMaxima\":10,\"dataOra\":[2035,1,1,10,0]}"),
            Arguments.of("ANTRENOR", "/api/clase", "{\"tip\":\"Yoga\",\"capacitateMaxima\":10,\"dataOra\":\"not-a-date\"}"),
            Arguments.of("ADMIN", "/api/abonamente", "{\"denumire\":\"Offer\",\"pretBani\":-1,\"durataZile\":30}"),
            Arguments.of("ADMIN", "/api/abonamente", "{\"denumire\":\"Offer\",\"pretBani\":1e999,\"durataZile\":30}"),
            Arguments.of("ADMIN", "/api/abonamente", "{\"denumire\":\"Offer\",\"pretBani\":\"1\",\"durataZile\":30}"),
            Arguments.of("ADMIN", "/api/abonamente", "{\"denumire\":\" \",\"pretBani\":1,\"durataZile\":30}"),
            Arguments.of("ADMIN", "/api/abonamente", "{\"denumire\":\"Offer\",\"pretBani\":1,\"durataZile\":1.5}"),
            Arguments.of("ANTRENOR", "/api/plans", "{\"clientId\":3,\"tipPlan\":\"Plan\",\"exercitii\":[]}"),
            Arguments.of("ANTRENOR", "/api/plans", "{\"clientId\":3,\"tipPlan\":\"Plan\",\"exercitii\":[null]}"),
            Arguments.of("ANTRENOR", "/api/plans", "{\"clientId\":3,\"tipPlan\":\"Plan\",\"exercitii\":[{\"nume\":\"Ex\",\"serii\":0,\"repetari\":10}]}"),
            Arguments.of("ANTRENOR", "/api/plans", "{\"clientId\":3,\"tipPlan\":\"Plan\",\"exercitii\":[{\"nume\":\"Ex\",\"serii\":3,\"repetari\":1.5}]}"),
            Arguments.of("CLIENT", "/api/rezervari", "{\"clasaId\":1,\"unrecognized\":1}"),
            Arguments.of("CLIENT", "/api/rezervari", "[]"),
            Arguments.of("CLIENT", "/api/rezervari", "{")
        );
    }
    @ParameterizedTest @MethodSource("malformedBodies")
    void malformedPayloadsArePredictableAndDoNotWrite(String role, String path, String payload) throws Exception {
        var before = snapshot();
        assertEquals("INVALID_REQUEST", body(send(post(path), login(role), payload, 400)).get("error").asText());
        assertEquals(before, snapshot());
    }
    @Test void queryClaimsMalformedIdentifiersAndWrongContentTypesAreRejected() throws Exception {
        var client = login("CLIENT");
        send(post("/api/abonamente/activeaza").param("clientId", Long.toString(id(email("CLIENT")))), client, Map.of("tipId", 1), 403);
        send(post("/api/rezervari").param("utilizatorId", "999"), client, Map.of("clasaId", 1), 403);
        send(post("/api/colaborari/solicita").param("clientId", "999"), client, Map.of("trainerId", 1), 403);
        send(get("/api/clase").param("trainerId", "1", "2"), client, null, 400);
        send(get("/api/clase").param("trainerId", "not-an-id"), client, null, 400);
        send(get("/api/clase").param("trainerId", "-1"), client, null, 400);
        send(get("/api/rezervari/user/not-an-id"), client, null, 400);
        send(get("/api/clase").param("unexpected", "1"), client, null, 400);
        var tokenResult = send(get("/api/auth/csrf"), client, null, 200);
        var csrf = body(tokenResult);
        mvc.perform(post("/api/rezervari").session(client).header(csrf.get("headerName").asText(), csrf.get("token").asText())
                .contentType("text/plain").content("clasaId=1")).andExpect(status().isUnsupportedMediaType());
    }
    @Test void missingAndNonOwnedPrivateTargetsHaveTheSameForbiddenResponse() throws Exception {
        var member = login("CLIENT"); var trainer = login("ANTRENOR");
        assertEquals(body(send(get("/api/plans/client/4/active"), member, null, 403)), body(send(get("/api/plans/client/999999/active"), member, null, 403)));
        long otherClass = jdbc.queryForObject("SELECT min(id) FROM clase_grup WHERE trainer_id=2", Long.class);
        assertEquals(body(send(put("/api/clase/"+otherClass), trainer, classBody(), 403)), body(send(put("/api/clase/999999"), trainer, classBody(), 403)));
        long otherReservation = jdbc.queryForObject("SELECT min(id) FROM rezervari WHERE client_id=4", Long.class);
        assertEquals(body(send(delete("/api/rezervari/"+otherReservation), member, null, 403)), body(send(delete("/api/rezervari/999999"), member, null, 403)));
        assertEquals(body(send(put("/api/colaborari/2/reject"), trainer, null, 403)), body(send(put("/api/colaborari/999999/reject"), trainer, null, 403)));
    }
    @Test void remainingCrossRolePrivateReadsAreDenied() throws Exception {
        List<String> clientPaths = List.of("/api/abonamente/client/3/activ", "/api/rezervari/user/3", "/api/colaborari/activ/3", "/api/colaborari/client/3/pending-trainers", "/api/plans/client/3/active");
        List<String> trainerPaths = List.of("/api/colaborari/trainer/1/pending", "/api/colaborari/trainer/1/accepted", "/api/trainer/1/dashboard-stats", "/api/trainer/1/upcoming-classes", "/api/trainer/1/classes-today", "/api/plans/trainer/1");
        for (String role : List.of("CLIENT", "ANTRENOR", "ADMIN")) {
            var session = login(role);
            if (!role.equals("CLIENT")) for (String path : clientPaths) send(get(path), session, null, 403);
            if (!role.equals("ANTRENOR")) for (String path : trainerPaths) send(get(path), session, null, 403);
        }
    }
    @Test void sharedDiscoveryAndTimetableFilteringRemainAvailableToEveryRole() throws Exception {
        for (String role : List.of("CLIENT", "ANTRENOR", "ADMIN")) {
            var session = login(role);
            for (String path : List.of("/api/abonamente/tipuri", "/api/utilizatori/antrenori", "/api/clase")) {
                minimal(body(send(get(path), session, null, 200)));
            }
            // Public timetable filtering is deliberately distinct from private trainer dashboards.
            var filtered = body(send(get("/api/clase").param("trainerId", "2"), session, null, 200));
            assertTrue(filtered.size() > 0);
            filtered.forEach(trainingClass -> assertEquals(2, trainingClass.get("trainerId").asLong()));
        }
    }
    @Test void owningTrainerCanReadAllExistingDashboardEndpoints() throws Exception {
        var session = login("ANTRENOR");
        for (String path : List.of("/api/trainer/1/dashboard-stats", "/api/trainer/1/upcoming-classes", "/api/trainer/1/classes-today")) {
            minimal(body(send(get(path), session, null, 200)));
        }
    }
    @Test void unsupportedMethodsStayDeniedWithoutInvalidatingAnExistingSession() throws Exception {
        var session = login("ADMIN");
        for (var method : List.of(HttpMethod.PATCH, HttpMethod.HEAD, HttpMethod.OPTIONS)) send(request(method, "/api/abonamente/tipuri"), session, null, 403);
        send(get("/api/auth/logout"), session, null, 403);
        send(delete("/api/auth/login"), session, null, 403);
        send(get("/api/auth/me"), session, null, 200);
    }
    @ParameterizedTest @ValueSource(strings = {"/api/abonamente/activeaza", "/api/rezervari", "/api/colaborari/solicita", "/api/clase", "/api/plans", "/api/abonamente"})
    void businessMutationsRetainCsrfEnforcement(String path) throws Exception {
        String role = path.equals("/api/abonamente") ? "ADMIN" : path.equals("/api/clase") || path.equals("/api/plans") ? "ANTRENOR" : "CLIENT";
        var result = mvc.perform(post(path).session(login(role)).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden()).andReturn();
        assertEquals("CSRF_INVALID", body(result).get("error").asText());
    }
    @Test void memberWritesDeriveActorAndReturnMinimalDtos() throws Exception {
        var registered = send(post("/api/auth/signup"), null, Map.of("nume", "Contract member", "email", UUID.randomUUID()+"@example.test", "password", PASSWORD), 201);
        var session = (MockHttpSession) registered.getRequest().getSession(); long actor = body(registered).get("id").asLong();
        send(get("/api/abonamente/client/"+actor+"/activ"), session, null, 204);
        JsonNode membership = body(send(post("/api/abonamente/activeaza"), session, Map.of("tipId", 3), 200));
        assertFalse(membership.has("client")); assertTrue(membership.get("esteActiv").asBoolean());
        assertEquals(actor, jdbc.queryForObject("SELECT client_id FROM abonamente_clienti WHERE id=?", Long.class, membership.get("id").asLong()));
        long places = jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id=1", Long.class);
        JsonNode reservation = body(send(post("/api/rezervari"), session, Map.of("clasaId", 1), 200));
        assertFalse(reservation.has("client")); assertEquals(1, reservation.get("clasa").get("id").asLong());
        assertEquals(actor, jdbc.queryForObject("SELECT client_id FROM rezervari WHERE id=?", Long.class, reservation.get("id").asLong()));
        assertEquals(places - 1, reservation.required("clasa").required("locuriDisponibile").asLong());
        assertEquals(places - 1, classAvailability(session, 1));
        send(delete("/api/rezervari/"+reservation.get("id").asLong()), session, null, 200);
        assertEquals(places, classAvailability(session, 1));
        assertEquals(places, jdbc.queryForObject("SELECT locuri_disponibile FROM clase_grup WHERE id=1", Long.class));
        JsonNode coaching = body(send(post("/api/colaborari/solicita"), session, Map.of("trainerId", 2), 200));
        assertEquals(actor, jdbc.queryForObject("SELECT client_id FROM colaborari WHERE id=?", Long.class, coaching.get("id").asLong()));
        assertEquals("pending", jdbc.queryForObject("SELECT status FROM colaborari WHERE id=?", String.class, coaching.get("id").asLong()));
        assertTrue(body(send(get("/api/colaborari/client/"+actor+"/pending-trainers"), session, null, 200)).toString().contains("2"));
    }
    @Test void createsALocalOfferWithoutStripeOrAProvisioningRecord() throws Exception {
        var terms = offerBody();
        terms.put("durataZile", 1096);
        String operation = UUID.randomUUID().toString();
        var result = body(send(post("/api/abonamente").header("Idempotency-Key", operation), login("ADMIN"), terms, 200));
        long offerId = result.required("id").asLong();
        try {
            assertTrue(result.required("disponibil").asBoolean());
            assertEquals(1096, result.required("durataZile").asInt());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM stripe_offer_provisioning WHERE operation_id=?", Integer.class, operation));
        } finally {
            jdbc.update("DELETE FROM offer_entitlements WHERE offer_id=?", offerId);
            jdbc.update("DELETE FROM tipuri_abonament WHERE id=?", offerId);
        }
    }
    @Test void trainerPlanCreationRequiresAcceptedRelationshipAndUsesOnlyServerIdentity() throws Exception {
        var trainer = login("ANTRENOR"); var before = snapshot();
        for (long client : List.of(4L, 5L, 6L, 999999L)) send(post("/api/plans"), trainer, planBody(client), 403);
        assertEquals(before, snapshot());
        JsonNode plan = body(send(post("/api/plans"), trainer, planBody(3), 200));
        assertEquals(1L, jdbc.queryForObject("SELECT antrenor_id FROM plan_antrenament WHERE id=?", Long.class, plan.get("id").asLong()));
        assertEquals("Activ", jdbc.queryForObject("SELECT status FROM plan_antrenament WHERE id=?", String.class, plan.get("id").asLong()));
        assertTrue(body(send(get("/api/plans/trainer/1"), trainer, null, 200)).findValues("id").stream().anyMatch(value -> value.asLong() == plan.get("id").asLong()));
    }
    @Test void owningTrainerCanAcceptAndRejectRequestsWithNoCallerControlledState() throws Exception {
        var registered = send(post("/api/auth/signup"), null, Map.of("nume", "Coaching contract", "email", UUID.randomUUID()+"@example.test", "password", PASSWORD), 201);
        var client = (MockHttpSession) registered.getRequest().getSession(); long clientId = body(registered).get("id").asLong();
        send(post("/api/abonamente/activeaza"), client, Map.of("tipId", 3), 200);
        var trainer = login("ANTRENOR");
        long accepted = body(send(post("/api/colaborari/solicita"), client, Map.of("trainerId", 1), 200)).get("id").asLong();
        send(put("/api/colaborari/"+accepted+"/accept"), trainer, null, 200);
        long rejected = body(send(post("/api/colaborari/solicita"), client, Map.of("trainerId", 1), 200)).get("id").asLong();
        send(put("/api/colaborari/"+rejected+"/reject"), trainer, null, 200);
        assertEquals("accepted", jdbc.queryForObject("SELECT status FROM colaborari WHERE id=?", String.class, accepted));
        assertEquals("rejected", jdbc.queryForObject("SELECT status FROM colaborari WHERE id=?", String.class, rejected));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE id IN (?,?) AND client_id=? AND trainer_id=1", Integer.class, accepted, rejected, clientId));
    }
    @Test void relationshipRevokedBetweenCheckAndSaveCannotAuthorizeANewPlan() throws Exception {
        long before = jdbc.queryForObject("SELECT count(*) FROM plan_antrenament", Long.class);
        AtomicBoolean revoked = new AtomicBoolean();
        // Test timing hook at persistence only: authentication and the relationship query stay real.
        // A separate real connection commits a revocation after the authorization read.
        doAnswer(invocation -> {
            try (var connection = beans.getBean(DataSource.class).getConnection(); var statement = connection.createStatement()) {
                statement.executeUpdate("UPDATE colaborari SET status='rejected' WHERE client_id=3 AND trainer_id=1 AND status='accepted'");
                revoked.set(true);
            }
            // The repository is an interface proxy; perform its new-entity persist on the
            // actual transaction-bound EntityManager instead of calling an abstract spy method.
            var entity = (PlanAntrenament) invocation.getArgument(0);
            var entities = beans.getBean(jakarta.persistence.EntityManager.class);
            entities.persist(entity);
            entities.flush();
            return entity;
        }).when(planRepository).save(any(PlanAntrenament.class));
        var session = login("ANTRENOR");
        SecurityContextHolder.setContext((SecurityContext) session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY));
        try {
            var request = json.convertValue(planBody(3), PlanAntrenamentRequest.class);
            RuntimeException failure = assertThrows(RuntimeException.class, () -> beans.getBean(PlanAntrenamentService.class).createPlan(request));
            boolean busySnapshot = false;
            StringBuilder failureTypes = new StringBuilder();
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                failureTypes.append(cause.getClass().getSimpleName()).append(' ');
                if (cause instanceof SQLException sql && (sql.getErrorCode() & 255) == 5) busySnapshot = true;
            }
            assertTrue(revoked.get(), "Revocation must actually commit on a separate connection");
            assertTrue(busySnapshot, "SQLite must refuse upgrading a stale authorization snapshot to a write: " + failureTypes);
            assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM plan_antrenament", Long.class));
        } finally {
            SecurityContextHolder.clearContext(); reset(planRepository);
            jdbc.update("UPDATE colaborari SET status='accepted' WHERE id=1");
        }
    }
    private void minimal(JsonNode node) {
        if (node.isArray()) node.forEach(this::minimal);
        else if (node.isObject()) node.fields().forEachRemaining(field -> {
            assertFalse(Set.of("client", "user", "antrenor", "email", "greutate", "inaltime", "obiectiv", "rol", "parola", "password", "passwordEncoding", "passwordResetRequired").contains(field.getKey()), "Private account data leaked");
            minimal(field.getValue());
        });
    }
    @Test void businessResponsesExposeOnlyNeededDataIncludingPublicDiscovery() throws Exception {
        var client = login("CLIENT"); var trainer = login("ANTRENOR"); var admin = login("ADMIN");
        for (String path : List.of("/api/abonamente/client/3/activ", "/api/rezervari/user/3", "/api/clase", "/api/utilizatori/antrenori", "/api/colaborari/activ/3", "/api/plans/client/3/active")) minimal(body(send(get(path), client, null, 200)));
        for (String path : List.of("/api/colaborari/trainer/1/pending", "/api/colaborari/trainer/1/accepted", "/api/plans/trainer/1")) minimal(body(send(get(path), trainer, null, 200)));
        minimal(body(send(get("/api/abonamente/tipuri"), admin, null, 200)));
        var discovery = body(send(get("/api/utilizatori/antrenori"), client, null, 200)).get(0);
        assertEquals(Set.of("id", "nume", "specializare"), fields(discovery));
        assertEquals(Set.of("id", "tip", "dataOra", "capacitateMaxima", "locuriDisponibile", "trainerId"), fields(body(send(get("/api/clase"), client, null, 200)).get(0)));
        assertEquals(Set.of("id", "clasa", "status"), fields(body(send(get("/api/rezervari/user/3"), client, null, 200)).get(0)));
    }
    private Set<String> fields(JsonNode node) { Set<String> fields = new HashSet<>(); node.fieldNames().forEachRemaining(fields::add); return fields; }
    @Test void directServiceEntryPointsCannotBypassRolesOrOwnership() throws Exception {
        var memberships = beans.getBean(AbonamentService.class); var reservations = beans.getBean(RezervareService.class);
        var classes = beans.getBean(ClasaGroupService.class); var coaching = beans.getBean(ColaborareService.class);
        var plans = beans.getBean(PlanAntrenamentService.class); var auth = beans.getBean(AuthService.class);
        SecurityContextHolder.clearContext();
        for (Executable action : List.<Executable>of(() -> memberships.getAllTipuri(), () -> reservations.getRezervariByUser(3L),
                () -> classes.getAllClases(), () -> coaching.getActiveColaborare(3L), () -> plans.getPlansForTrainer(1L), () -> auth.current(3L))) assertThrows(AccessDeniedException.class, action);
        var session = login("CLIENT");
        SecurityContextHolder.setContext((SecurityContext) session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY));
        try {
            assertThrows(AccessDeniedException.class, () -> memberships.getAbonamentActiv(4L));
            assertThrows(AccessDeniedException.class, () -> reservations.cancelRezervare(jdbc.queryForObject("SELECT min(id) FROM rezervari WHERE client_id=4", Long.class)));
            assertThrows(AccessDeniedException.class, () -> classes.createClasa(new ClassRequest()));
            assertThrows(AccessDeniedException.class, () -> memberships.addTipAbonament(new OfferRequest(), null));
            assertThrows(AccessDeniedException.class, () -> plans.createPlan(new PlanAntrenamentRequest()));
            assertThrows(AccessDeniedException.class, () -> auth.updateProfile(4L, new ProfileRequest()));
            assertThrows(AccessDeniedException.class, () -> beans.getBean(AntrenorService.class).syncAntrenoriTable());
            assertEquals(3, memberships.getAllTipuri().size()); // Archived offers are admin-only catalog entries.
        } finally { SecurityContextHolder.clearContext(); }
    }
    @Test void publicTargetErrorsAndDatabaseConflictsNeverExposeSql() throws Exception {
        var client = login("CLIENT"); var admin = login("ADMIN"); var trainer = login("ANTRENOR");
        assertEquals("NOT_FOUND", body(send(post("/api/rezervari"), client, Map.of("clasaId", 999999), 404)).get("error").asText());
        send(post("/api/abonamente/activeaza"), client, Map.of("tipId", 999999), 404);
        send(post("/api/colaborari/solicita"), client, Map.of("trainerId", 999999), 404);
        send(put("/api/abonamente/999999"), admin, offerBody(), 404);
        send(delete("/api/clase/1"), trainer, null, 409); // Existing FK restriction on referenced class.
        assertEquals("RESERVATION_ALREADY_EXISTS", body(send(post("/api/rezervari"), client, Map.of("clasaId", 3), 400)).get("error").asText());
    }
}
