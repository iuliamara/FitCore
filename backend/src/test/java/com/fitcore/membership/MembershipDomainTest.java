package com.fitcore.membership;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fitcore.model.*;
import com.fitcore.model.AbonamentClient.*;
import com.fitcore.repository.*;
import jakarta.persistence.EntityManager;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.*;
import org.springframework.boot.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@ActiveProfiles("demo")
@Import(MembershipDomainTest.TimeConfiguration.class)
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class MembershipDomainTest {
    static final Instant NOW=Instant.parse("2031-04-05T12:00:00Z");
    static final String PASSWORD=UUID.randomUUID().toString();
    static final Path DIRECTORY=temporary();
    static class MutableClock extends Clock {
        final AtomicReference<Instant> value=new AtomicReference<>(NOW);
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return value.get(); }
    }
    @TestConfiguration static class TimeConfiguration {
        @Bean @Primary MutableClock membershipTestClock() { return new MutableClock(); }
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    @Autowired MembershipEligibility eligibility;
    @Autowired TipAbonamentRepository offers;
    @Autowired ClientRepository clients;
    @MockitoSpyBean AbonamentClientRepository memberships;
    @Autowired EntityManager entities;
    @Autowired PlatformTransactionManager transactions;
    record User(long id,MockHttpSession session) {}
    static Path temporary() {
        try { return Files.createTempDirectory("fitcore-memberships-"); }
        catch(java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }
    @DynamicPropertySource static void settings(DynamicPropertyRegistry p) {
        p.add("fitcore.database.path",()->DIRECTORY.resolve("fitcore-demo.db").toString());
        p.add("fitcore.demo.password",()->PASSWORD); p.add("fitcore.demo.days",()->"2");
        p.add("fitcore.database.pool-size",()->"4"); p.add("fitcore.security.bcrypt-strength",()->"10");
        p.add("logging.level.root",()->"ERROR");
    }
    @BeforeEach void resetClock() { clock.value.set(NOW); }
    @AfterEach void resetSpies() { reset(memberships); clock.value.set(NOW); }
    MvcResult send(MockHttpServletRequestBuilder builder,MockHttpSession session,Object payload,int expected) throws Exception {
        var csrf=mvc.perform(session==null ? get("/api/auth/csrf") : get("/api/auth/csrf").session(session)).andReturn();
        var token=body(csrf);
        builder.session((MockHttpSession)csrf.getRequest().getSession()).header(token.get("headerName").asText(),token.get("token").asText());
        if(payload!=null) builder.contentType("application/json").content(payload instanceof String raw ? raw : json.writeValueAsString(payload));
        var result=mvc.perform(builder).andExpect(status().is(expected)).andReturn();
        String response=result.getResponse().getContentAsString();
        assertFalse(response.contains(PASSWORD) || response.matches("(?s).*\\$2[aby]\\$[0-9]{2}\\$.*"));
        return result;
    }
    JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    User member() throws Exception {
        var result=send(post("/api/auth/signup"),null,Map.of("nume","Membership fixture","email",UUID.randomUUID()+"@example.test","password",PASSWORD),201);
        return new User(body(result).get("id").asLong(),(MockHttpSession)result.getRequest().getSession());
    }
    MockHttpSession login(String email) throws Exception {
        return (MockHttpSession)send(post("/api/auth/login"),null,Map.of("email",email,"password",PASSWORD),200).getRequest().getSession();
    }
    Map<String,Object> offer(long amount,Set<String> benefits) {
        return new HashMap<>(Map.of("denumire","Configurable "+UUID.randomUUID(),"pretBani",amount,"moneda","RON","durataZile",30,"beneficii","Human description","entitlements",benefits));
    }
    JsonNode createOffer(long amount,Set<String> benefits) throws Exception {
        return body(send(post("/api/abonamente"),login("admin@example.test"),offer(amount,benefits),200));
    }
    JsonNode acquire(User member,long offer) throws Exception {
        return body(send(post("/api/abonamente/local/acquire"),member.session,Map.of("tipId",offer),201));
    }
    String path(User user,String suffix) { return "/api/abonamente/client/"+user.id+"/"+suffix; }

    @Test void acquisitionCapturesTermsAndNeverClaimsPayment() throws Exception {
        var user=member(); var offer=createOffer(1999,Set.of("GYM_ACCESS","GROUP_CLASS_BOOKING"));
        var membership=acquire(user,offer.get("id").asLong());
        assertEquals(1999,membership.at("/tip/pretBani").asLong());
        assertEquals("RON",membership.at("/tip/moneda").asText());
        assertEquals("LOCAL_SIMULATION",membership.get("sursa").asText());
        assertEquals("CAPTURED",membership.get("termeni").asText());
        assertEquals("ACTIVE",membership.get("validitate").asText());
        assertEquals(NOW.toString(),membership.get("dataActivare").asText());
        assertEquals(NOW.plus(Duration.ofDays(30)).toString(),membership.get("dataExpirare").asText());
        assertFalse(membership.has("paid") || membership.has("paymentId") || membership.has("client"));
        assertEquals(1999L,jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=?",Long.class,offer.get("id").asLong()));
        assertEquals(1,body(send(get(path(user,"istoric")),user.session,null,200)).size());
    }
    @ParameterizedTest @ValueSource(strings={"0","-1","1.5","\"12\"","1e999","1000000000000","null"})
    void invalidAmountsCannotCreateOrModifyAnOffer(String value) throws Exception {
        var admin=login("admin@example.test");
        var valid=createOffer(1234,Set.of("GYM_ACCESS"));
        String raw=json.writeValueAsString(offer(1,Set.of("GYM_ACCESS"))).replace("\"pretBani\":1","\"pretBani\":"+value);
        send(post("/api/abonamente"),admin,raw,400);
        send(put("/api/abonamente/"+valid.get("id").asLong()),admin,raw,400);
        assertEquals(1234L,jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=?",Long.class,valid.get("id").asLong()));
    }
    @ParameterizedTest @ValueSource(strings={"{\"durataZile\":0}","{\"durataZile\":-1}","{\"durataZile\":1.5}","{\"moneda\":\"EUR\"}","{\"entitlements\":[\"UNKNOWN\"]}","{\"entitlements\":[0]}","{\"entitlements\":[]}","{\"entitlements\":[null]}","{\"denumire\":\" \"}"})
    void invalidDurationCurrencyOrEntitlementsAreRejected(String fields) throws Exception {
        ObjectNode data=json.valueToTree(offer(1999,Set.of("GYM_ACCESS")));
        data.setAll((ObjectNode)json.readTree(fields));
        send(post("/api/abonamente"),login("admin@example.test"),data,400);
    }
    @Test void offerEditsAndArchivePreserveAcquiredConditions() throws Exception {
        var user=member(); var admin=login("admin@example.test");
        var created=createOffer(1999,Set.of("GROUP_CLASS_BOOKING")); long id=created.get("id").asLong();
        var acquired=acquire(user,id);
        var changed=offer(2501,Set.of("GYM_ACCESS")); changed.put("denumire","Renamed future conditions");
        send(put("/api/abonamente/"+id),admin,changed,200);
        send(put("/api/abonamente/"+id+"/arhiveaza"),admin,null,200);
        var current=body(send(get(path(user,"activ")),user.session,null,200));
        assertEquals(acquired.get("tip"),current.get("tip"));
        assertTrue(eligibility.evaluate(user.id,Entitlement.GROUP_CLASS_BOOKING).eligible());
        var catalog=body(send(get("/api/abonamente/tipuri"),user.session,null,200));
        assertFalse(catalog.findValues("id").stream().anyMatch(node->node.asLong()==id));
        var another=member();
        assertEquals("OFFER_UNAVAILABLE",body(send(post("/api/abonamente/local/acquire"),another.session,Map.of("tipId",id),409)).get("error").asText());
        assertTrue(body(send(get("/api/abonamente/tipuri"),admin,null,200)).findValues("id").stream().anyMatch(node->node.asLong()==id));
        send(put("/api/abonamente/"+id+"/activeaza"),admin,null,200);
        assertEquals(2501,acquire(another,id).at("/tip/pretBani").asLong());
    }
    @Test void acquisitionNeverReplacesAnActiveMembershipAndDuplicatesArePredictable() throws Exception {
        var user=member(); var first=acquire(user,3);
        for(int offer:List.of(3,2)) assertEquals("MEMBERSHIP_ALREADY_EXISTS",
                body(send(post("/api/abonamente/local/acquire"),user.session,Map.of("tipId",offer),409)).get("error").asText());
        assertEquals(1,body(send(get(path(user,"istoric")),user.session,null,200)).size());
        assertEquals(first.get("id"),body(send(get(path(user,"activ")),user.session,null,200)).get("id"));
    }
    @Test void replacementIsExplicitAndPreservesHistory() throws Exception {
        var user=member(); long previous=acquire(user,1).get("id").asLong();
        send(post("/api/abonamente/local/replace"),user.session,Map.of("membershipId",previous,"tipId",1),409);
        clock.value.set(NOW.plusSeconds(1));
        var replacement=body(send(post("/api/abonamente/local/replace"),user.session,Map.of("membershipId",previous,"tipId",3),201));
        assertEquals(previous,replacement.get("predecessorId").asLong());
        var history=body(send(get(path(user,"istoric")),user.session,null,200));
        assertEquals(2,history.size());
        assertTrue(history.findValues("stare").stream().anyMatch(node->node.asText().equals("REPLACED")));
        assertEquals(180000,replacement.at("/tip/pretBani").asLong());
        send(post("/api/abonamente/local/replace"),user.session,Map.of("membershipId",previous,"tipId",2),409);
    }
    @Test void failedReplacementRollsBackTheClosedPeriod() throws Exception {
        var user=member(); long previous=acquire(user,1).get("id").asLong();
        doThrow(new DataIntegrityViolationException("Injected persistence failure")).when(memberships).saveAndFlush(argThat(m->m!=null && m.getId()==null));
        send(post("/api/abonamente/local/replace"),user.session,Map.of("membershipId",previous,"tipId",3),409);
        assertEquals("OPEN",jdbc.queryForObject("SELECT stare FROM abonamente_clienti WHERE id=?",String.class,previous));
        assertNull(jdbc.queryForObject("SELECT incheiat_la FROM abonamente_clienti WHERE id=?",Long.class,previous));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
    }
    @Test void renewalCreatesAnAdjacentImmutablePeriodAndActivatesAtItsBoundary() throws Exception {
        var user=member(); var first=acquire(user,3); long id=first.get("id").asLong();
        var renewal=body(send(post("/api/abonamente/local/renew"),user.session,Map.of("membershipId",id),201));
        assertEquals(first.get("dataExpirare"),renewal.get("dataActivare"));
        assertEquals("FUTURE",renewal.get("validitate").asText());
        assertEquals(id,body(send(get(path(user,"activ")),user.session,null,200)).get("id").asLong());
        send(post("/api/abonamente/local/renew"),user.session,Map.of("membershipId",id),409);
        send(post("/api/abonamente/local/end"),user.session,Map.of("membershipId",id),409);
        clock.value.set(Instant.parse(renewal.get("dataActivare").asText()));
        assertEquals(renewal.get("id"),body(send(get(path(user,"activ")),user.session,null,200)).get("id"));
        assertEquals("EXPIRED",body(send(get(path(user,"istoric")),user.session,null,200)).get(1).get("validitate").asText());
    }
    @Test void endingIsTerminalAndExpiryNeedsNoScheduler() throws Exception {
        var user=member(); long id=acquire(user,1).get("id").asLong();
        var ended=body(send(post("/api/abonamente/local/end"),user.session,Map.of("membershipId",id),200));
        assertEquals("ENDED",ended.get("validitate").asText());
        send(get(path(user,"activ")),user.session,null,204);
        send(post("/api/abonamente/local/end"),user.session,Map.of("membershipId",id),409);
        long next=acquire(user,3).get("id").asLong();
        clock.value.set(NOW.plus(Duration.ofDays(365)));
        send(get(path(user,"activ")),user.session,null,204);
        assertEquals("MEMBERSHIP_EXPIRED",eligibility.evaluate(user.id,Entitlement.GROUP_CLASS_BOOKING).reason());
        assertEquals("OPEN",jdbc.queryForObject("SELECT stare FROM abonamente_clienti WHERE id=?",String.class,next));
    }
    static Stream<Arguments> periods() { return Stream.of(
        Arguments.of(-1L,1L,"OPEN",true,"ACTIVE"), Arguments.of(0L,1L,"OPEN",true,"ACTIVE"),
        Arguments.of(-1L,0L,"OPEN",false,"EXPIRED"), Arguments.of(1L,2L,"OPEN",false,"FUTURE"),
        Arguments.of(-2L,1L,"ENDED",false,"ENDED"), Arguments.of(-2L,1L,"REPLACED",false,"REPLACED")); }
    @ParameterizedTest @MethodSource("periods")
    void halfOpenBoundariesAndLifecycleDetermineValidity(long start,long end,String state,boolean valid,String label) throws Exception {
        var user=member();
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            var membership=AbonamentClient.capture(clients.findById(user.id).orElseThrow(),offers.findById(3L).orElseThrow(),
                    NOW.plusSeconds(start).toEpochMilli(),NOW.plusSeconds(end).toEpochMilli(),NOW.toEpochMilli(),Sursa.DEMO_SEED);
            membership.setStare(Stare.valueOf(state));
            if(!state.equals("OPEN")) membership.setIncheiatLa(NOW.toEpochMilli());
            memberships.saveAndFlush(membership);
            assertEquals(valid,MembershipEligibility.valid(membership,NOW.toEpochMilli()));
            assertEquals(label,MembershipEligibility.validity(membership,NOW.toEpochMilli()));
        });
        assertEquals(valid,eligibility.evaluate(user.id,null).eligible());
        if (!valid) send(post("/api/rezervari"),user.session,Map.of("clasaId",1),422);
    }
    @Test void eligibilityEnforcesBenefitsRatherThanNamesAndDoesNotRestrictCancellation() throws Exception {
        var user=member();
        assertEquals("MEMBERSHIP_REQUIRED",body(send(post("/api/rezervari"),user.session,Map.of("clasaId",1),422)).get("error").asText());
        var offer=createOffer(1999,Set.of("GROUP_CLASS_BOOKING")); var acquired=acquire(user,offer.get("id").asLong());
        assertEquals("ENTITLEMENT_REQUIRED",body(send(post("/api/colaborari/solicita"),user.session,Map.of("trainerId",1),422)).get("error").asText());
        send(get("/api/plans/client/"+user.id+"/active"),user.session,null,422);
        long booking=body(send(post("/api/rezervari"),user.session,Map.of("clasaId",1),200)).get("id").asLong();
        clock.value.set(Instant.parse(acquired.get("dataExpirare").asText()));
        send(post("/api/rezervari"),user.session,Map.of("clasaId",3),422);
        send(post("/api/colaborari/solicita"),user.session,Map.of("trainerId",1),422);
        send(delete("/api/rezervari/"+booking),user.session,null,200);
        assertEquals(1,body(send(get(path(user,"istoric")),user.session,null,200)).size());
    }
    @Test void eligibleCoachingAndAssignedPlanAccessRemainPossible() throws Exception {
        var user=member(); acquire(user,3);
        send(post("/api/colaborari/solicita"),user.session,Map.of("trainerId",1),200);
        send(get("/api/plans/client/"+user.id+"/active"),user.session,null,200);
        assertTrue(eligibility.evaluate(user.id,Entitlement.PERSONALIZED_TRAINING_PROGRAM).eligible());
    }
    @Test void personalizedPlanAccessExpiresWithoutDeletingPlansOrCoaching() throws Exception {
        var session=login("member.active@example.test");
        assertTrue(body(send(get("/api/plans/client/3/active"),session,null,200)).has("id"));
        long plans=jdbc.queryForObject("SELECT count(*) FROM plan_antrenament WHERE client_id=3",Long.class);
        long coaching=jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE client_id=3",Long.class);
        clock.value.set(NOW.plus(Duration.ofDays(366)));
        assertEquals("MEMBERSHIP_EXPIRED",body(send(get("/api/plans/client/3/active"),session,null,422)).get("error").asText());
        assertEquals(plans,jdbc.queryForObject("SELECT count(*) FROM plan_antrenament WHERE client_id=3",Long.class));
        assertEquals(coaching,jdbc.queryForObject("SELECT count(*) FROM colaborari WHERE client_id=3",Long.class));
    }
    @ParameterizedTest @ValueSource(strings={"pretBani","entitlements","paid","stare","sursa","dataActivare","predecessorId"})
    void acquisitionCannotOverpostTermsOrLifecycle(String field) throws Exception {
        var user=member(); var data=new HashMap<String,Object>(Map.of("tipId",3)); data.put(field,1);
        send(post("/api/abonamente/local/acquire"),user.session,data,403);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
    }
    @Test void privateMembershipReadsAndTransitionsStayOwnerRestricted() throws Exception {
        var owner=member(); long id=acquire(owner,3).get("id").asLong(); var other=member();
        for(String suffix:List.of("activ","istoric","eligibilitate")) {
            send(get(path(owner,suffix)),other.session,null,403);
            send(get(path(owner,suffix)),login("admin@example.test"),null,403);
        }
        for(String action:List.of("renew","end")) send(post("/api/abonamente/local/"+action),other.session,Map.of("membershipId",id),403);
        send(post("/api/abonamente/local/replace"),other.session,Map.of("membershipId",id,"tipId",1),403);
        send(post("/api/abonamente/local/acquire"),login("trainer.one@example.test"),Map.of("tipId",3),403);
        send(post("/api/abonamente"),other.session,offer(1,Set.of("GYM_ACCESS")),403);
    }
    @ParameterizedTest @ValueSource(strings={"acquire","replace","renew"})
    void concurrentRequestsCannotCreateConflictingPeriods(String action) throws Exception {
        var user=member(); long previous=action.equals("acquire") ? 0 : acquire(user,1).get("id").asLong();
        var barrier=new CyclicBarrier(2);
        doAnswer(invocation->{
            AbonamentClient membership=invocation.getArgument(0);
            boolean pause=action.equals("replace") ? membership.getId()!=null : membership.getId()==null;
            if(membership.getClient().getId()==user.id && pause) barrier.await(10,TimeUnit.SECONDS);
            if(membership.getId()==null) entities.persist(membership);
            entities.flush(); return membership;
        }).when(memberships).saveAndFlush(any(AbonamentClient.class));
        var csrf=body(send(get("/api/auth/csrf"),user.session,null,200));
        Map<String,Object> payload=action.equals("acquire") ? Map.of("tipId",3)
                : action.equals("replace") ? Map.of("membershipId",previous,"tipId",3) : Map.of("membershipId",previous);
        String encoded=json.writeValueAsString(payload);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Integer> work=()->mvc.perform(post("/api/abonamente/local/"+action).session(user.session)
                    .header(csrf.get("headerName").asText(),csrf.get("token").asText()).contentType("application/json").content(encoded))
                    .andReturn().getResponse().getStatus();
            var futures=pool.invokeAll(List.of(work,work));
            var statuses=new ArrayList<Integer>(); for(var future:futures) statuses.add(future.get(20,TimeUnit.SECONDS));
            Collections.sort(statuses); assertEquals(List.of(201,409),statuses);
        }
        assertEquals(action.equals("acquire")?1:2,jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE client_id=?",Integer.class,user.id));
        assertEquals(0,jdbc.queryForObject("""
            SELECT count(*) FROM abonamente_clienti a JOIN abonamente_clienti b ON a.id<b.id AND a.client_id=b.client_id
            WHERE a.client_id=? AND a.stare='OPEN' AND b.stare='OPEN' AND a.inceput_la<b.expira_la AND b.inceput_la<a.expira_la
            """,Integer.class,user.id));
    }
}
