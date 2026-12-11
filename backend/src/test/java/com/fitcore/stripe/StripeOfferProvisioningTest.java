package com.fitcore.stripe;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.membership.MembershipException;
import com.fitcore.model.TipAbonament;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {"fitcore.stripe.enabled=true", "fitcore.membership.local-activation-enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StripeOfferProvisioningTest {
    private static final String ACCOUNT = "acct_ProvisioningFixture";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DATABASE = temporaryDatabase();
    private static final String OFFERS = "/api/abonamente";
    private static final String TERMS = """
            {"denumire":"Stripe fixture","beneficii":"Synthetic description","moneda":"RON","pretBani":1999,
             "durataZile":30,"entitlements":["GYM_ACCESS","GROUP_CLASS_BOOKING"]}
            """;

    @MockitoBean StripeOfferClient stripe;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired StripeOfferProvisioning provisioning;
    @Autowired TransactionTemplate transactions;

    private static Path temporaryDatabase() {
        try { return Files.createTempDirectory("fitcore-stripe-offers-").resolve("fitcore-demo.db"); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("fitcore.database.path", DATABASE::toString);
        registry.add("fitcore.demo.password", () -> PASSWORD);
        registry.add("fitcore.demo.days", () -> 2);
        registry.add("fitcore.security.bcrypt-strength", () -> 10);
    }

    @BeforeEach
    void sandboxAccount() {
        when(stripe.accountId()).thenReturn(ACCOUNT);
        when(stripe.verified()).thenReturn(true);
    }

    @Test
    void streamsCommittedCatalogueChangesToAdministratorsAndMembersOnly() throws Exception {
        String path = OFFERS + "/tipuri/events";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).session(login("trainer.one@example.test"))).andExpect(status().isForbidden());
        var admin = login("admin@example.test");
        var member = login("member.none@example.test");
        var adminStream = mvc.perform(get(path).session(admin)).andExpect(request().asyncStarted()).andReturn();
        var memberStream = mvc.perform(get(path).session(member)).andExpect(request().asyncStarted()).andReturn();
        try {
            var originalName = jdbc.queryForObject("SELECT denumire FROM tipuri_abonament WHERE id=4", String.class);
            transactions.executeWithoutResult(status -> {
                provisioning.updateExisting(4, null, null, offer -> offer.setDenumire("Rolled back catalogue edit"));
                assertFalse(new String(adminStream.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8)
                        .contains("catalogue-changed"));
                status.setRollbackOnly();
            });
            assertEquals(originalName, jdbc.queryForObject("SELECT denumire FROM tipuri_abonament WHERE id=4", String.class));
            assertFalse(adminStream.getResponse().getContentAsString().contains("catalogue-changed"));
            assertFalse(memberStream.getResponse().getContentAsString().contains("catalogue-changed"));

            var fixture = mappedOffer(admin);
            assertTrue(adminStream.getResponse().getContentAsString().contains("event:catalogue-changed"));
            assertTrue(memberStream.getResponse().getContentAsString().contains("event:catalogue-changed"));
            mvc.perform(get(OFFERS + "/tipuri").session(member))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("\"id\":" + fixture.id())));
        } finally {
            adminStream.getRequest().getAsyncContext().complete();
            memberStream.getRequest().getAsyncContext().complete();
        }
    }

    @Test
    void missingOffersKeepTheNotFoundContract() throws Exception {
        var admin = login("admin@example.test");
        long missing = 999999;
        provisionExisting(admin, missing).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        editOffer(admin, missing, UUID.randomUUID().toString(), TERMS).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        verify(stripe, never()).provision(any(), anyString());
    }

    @Test
    void publishesOneOfferAndMappingOnReplay() throws Exception {
        var admin = login("admin@example.test");
        String operation = UUID.randomUUID().toString();
        var mapping = mapping(operation);
        when(stripe.provision(any(), eq(operation))).thenReturn(mapping);
        var first = create(admin, operation, TERMS).andExpect(status().isOk()).andReturn().getResponse();
        long id = json.readTree(first.getContentAsString()).get("id").asLong();
        create(admin, operation, TERMS.replace("\"GYM_ACCESS\",\"GROUP_CLASS_BOOKING\"", "\"GROUP_CLASS_BOOKING\",\"GYM_ACCESS\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        verify(stripe).provision(argThat(offer -> offer.getPretBani() == 1999 && offer.getDurataZile() == 30), eq(operation));
        var saved = jdbc.queryForMap("SELECT * FROM stripe_offer_provisioning WHERE operation_id=?", operation);
        assertEquals("READY", saved.get("state"));
        assertEquals(id, ((Number) saved.get("offer_id")).longValue());
        assertEquals(ACCOUNT, saved.get("stripe_account_id"));
        assertEquals(mapping.productId(), saved.get("stripe_product_id"));
        assertEquals(mapping.priceId(), saved.get("stripe_price_id"));
        assertTrue(json.readTree(first.getContentAsString()).get("disponibil").asBoolean());
        create(admin, operation, TERMS.replace("1999", "2000"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_OPERATION_CONFLICT"));
        mutation(put(OFFERS + "/" + id).contentType("application/json").content(TERMS), admin)
                .andExpect(status().isOk());
        mutation(put(OFFERS + "/4").contentType("application/json").content(TERMS), admin).andExpect(status().isOk());
    }

    @Test
    void synchronizesNamesAndAvailabilityAndKeepsBenefitsOnlyEditsLocal() throws Exception {
        var admin = login("admin@example.test");
        var fixture = mappedOffer(admin);
        long id = fixture.id();
        String price = fixture.mapping().priceId();
        String product = fixture.mapping().productId();
        editOffer(admin, id, UUID.randomUUID().toString(), TERMS.replace(",\"GROUP_CLASS_BOOKING\"", ""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.entitlements[0]").value("GYM_ACCESS"));
        verify(stripe, never()).updateProduct(anyString(), anyString(), any(), anyString());
        String renamed = TERMS.replace("Stripe fixture", "Renamed fixture").replace("Synthetic description", "New description");
        String editKey = UUID.randomUUID().toString();
        editOffer(admin, id, editKey, renamed).andExpect(status().isOk());
        verify(stripe).updateProduct(eq(product), eq(price),
                argThat(offer -> offer.getDenumire().equals("Renamed fixture") && offer.getBeneficii().equals("New description")), eq(editKey));
        String archiveKey = UUID.randomUUID().toString();
        String restoreKey = UUID.randomUUID().toString();
        mutation(put(OFFERS + "/" + id + "/arhiveaza").header("Idempotency-Key", archiveKey), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.esteActiv").value(false));
        mutation(put(OFFERS + "/" + id + "/activeaza").header("Idempotency-Key", restoreKey), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.esteActiv").value(true));
        mutation(put(OFFERS + "/" + id + "/arhiveaza").header("Idempotency-Key", archiveKey), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.esteActiv").value(true));
        verify(stripe).updateProduct(eq(product), eq(price), argThat(offer -> !offer.getEsteActiv()), eq(archiveKey));
        verify(stripe).updateProduct(eq(product), eq(price), argThat(TipAbonament::getEsteActiv), eq(restoreKey));
        verify(stripe, never()).createReplacementPrice(anyString(), any(), anyString());
        create(admin, fixture.creationKey(), TERMS).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void retriesPriceReplacementWithoutPublishingPartialChangesOrRewritingSnapshots() throws Exception {
        var admin = login("admin@example.test");
        var member = login("member.none@example.test");
        var fixture = mappedOffer(admin);
        long id = fixture.id();
        String oldPrice = fixture.mapping().priceId();
        String product = fixture.mapping().productId();
        String operation = UUID.randomUUID().toString();
        insertAttempt(fixture, "CLOSED");
        var snapshots = jdbc.queryForList("SELECT * FROM stripe_checkout_attempts WHERE offer_id=?", id);
        var memberships = jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id");
        when(stripe.createReplacementPrice(eq(product), any(), eq(operation))).thenReturn("price_Replacement");
        doThrow(new MembershipException(502, "STRIPE_OFFER_UPDATE_FAILED")).doNothing()
                .when(stripe).updateProduct(eq(product), eq("price_Replacement"), any(), eq(operation));
        String terms = TERMS.replace("1999", "2199").replace(":30", ":45");
        editOffer(admin, id, operation, terms).andExpect(status().isBadGateway());
        assertEquals(oldPrice, currentPrice(id));
        mutation(post(OFFERS + "/checkout").contentType("application/json").content("{\"tipId\":" + id + "}"), member)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_OFFER_UNAVAILABLE"));
        mutation(put(OFFERS + "/" + id + "/arhiveaza"), admin)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_UPDATE_PENDING"));
        provisionExisting(admin, id).andExpect(status().isConflict());
        jdbc.execute("""
                CREATE TRIGGER reject_test_offer_change BEFORE UPDATE ON stripe_offer_changes
                WHEN NEW.resulting_price_id IS NOT NULL BEGIN SELECT RAISE(ABORT,'test rollback'); END
                """);
        try {
            editOffer(admin, id, operation, terms).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error").value("OFFER_PROVISIONING_SAVE_FAILED"));
            assertEquals(oldPrice, currentPrice(id));
            assertEquals(1999L, jdbc.queryForObject("SELECT pret_bani FROM tipuri_abonament WHERE id=?", Long.class, id));
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_offer_change");
        }
        editOffer(admin, id, operation, terms).andExpect(status().isOk())
                .andExpect(jsonPath("$.pretBani").value(2199)).andExpect(jsonPath("$.durataZile").value(45));
        editOffer(admin, id, operation, terms).andExpect(status().isOk());
        verify(stripe, times(3)).createReplacementPrice(eq(product), any(), eq(operation));
        verify(stripe, times(2)).retirePrice(product, oldPrice, operation);
        assertEquals("price_Replacement", currentPrice(id));
        assertEquals(oldPrice, jdbc.queryForObject("SELECT previous_price_id FROM stripe_offer_changes WHERE operation_id=?", String.class, operation));
        assertEquals(snapshots, jdbc.queryForList("SELECT * FROM stripe_checkout_attempts WHERE offer_id=?", id));
        assertEquals(memberships, jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"));
        String session = "cs_test_Replacement";
        when(stripe.createCheckout(anyString(), eq("price_Replacement"), anyString())).thenReturn(
                new StripeOfferClient.CheckoutSession(session, "open", "https://checkout.stripe.com/g/pay/" + session));
        mutation(post(OFFERS + "/checkout").contentType("application/json").content("{\"tipId\":" + id + "}"), member)
                .andExpect(status().isOk());
        var purchasedTerms = json.readTree(jdbc.queryForObject("SELECT offer_snapshot FROM stripe_checkout_attempts WHERE stripe_session_id=?",
                String.class, session));
        assertEquals(2199L, purchasedTerms.get("pretBani").asLong());
        assertEquals(45, purchasedTerms.get("durataZile").asInt());
        jdbc.update("UPDATE stripe_checkout_attempts SET state='CLOSED' WHERE stripe_session_id=?", session);
    }

    @Test
    void blocksOfferChangesWithUnresolvedCheckout() throws Exception {
        var admin = login("admin@example.test");
        var fixture = mappedOffer(admin);
        insertAttempt(fixture, "OPEN");
        try {
            mutation(put(OFFERS + "/" + fixture.id() + "/arhiveaza"), admin)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_CHECKOUT_PENDING"));
            verify(stripe, never()).updateProduct(anyString(), anyString(), any(), anyString());
        } finally {
            jdbc.update("UPDATE stripe_checkout_attempts SET state='CLOSED' WHERE offer_id=?", fixture.id());
        }
    }

    private void insertAttempt(MappedOffer fixture, String state) {
        jdbc.update("""
                INSERT INTO stripe_checkout_attempts (id,member_id,offer_id,offer_snapshot,stripe_account_id,
                    stripe_price_id,return_origin,created_at,state,stripe_session_id)
                VALUES (?,(SELECT id FROM users WHERE email='member.expired@example.test'),
                    ?,'{}',?,?,'http://localhost:5173',0,?,?)
                """, UUID.randomUUID().toString(), fixture.id(), ACCOUNT, fixture.mapping().priceId(), state,
                "cs_test_" + fixture.id());
    }

    private String currentPrice(long id) {
        return jdbc.queryForObject("SELECT stripe_price_id FROM stripe_offer_provisioning WHERE offer_id=?", String.class, id);
    }

    private MappedOffer mappedOffer(MockHttpSession admin) throws Exception {
        String key = UUID.randomUUID().toString();
        var mapping = mapping(key);
        when(stripe.provision(any(), eq(key))).thenReturn(mapping);
        var response = create(admin, key, TERMS).andExpect(status().isOk()).andReturn().getResponse();
        return new MappedOffer(json.readTree(response.getContentAsString()).get("id").asLong(), key, mapping);
    }

    private org.springframework.test.web.servlet.ResultActions editOffer(MockHttpSession admin, long id, String key, String terms) throws Exception {
        return mutation(put(OFFERS + "/" + id).header("Idempotency-Key", key).contentType("application/json").content(terms), admin);
    }

    private record MappedOffer(long id, String creationKey, StripeOfferClient.Mapping mapping) {}

    @Test
    void rejectsUnauthorizedRequestsAndUnsupportedIntervalsBeforeStripe() throws Exception {
        String operation = UUID.randomUUID().toString();
        create(login("member.active@example.test"), operation, TERMS).andExpect(status().isForbidden());
        var admin = login("admin@example.test");
        create(admin, operation, TERMS.replace(":30", ":1096")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("STRIPE_INTERVAL_UNSUPPORTED"));
        create(admin, "bad-id", TERMS).andExpect(status().isBadRequest());
        verify(stripe, never()).provision(any(), anyString());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM stripe_offer_provisioning WHERE operation_id=?", Integer.class, operation));
    }

    @Test
    void retainsPendingOperationAndReusesIdentityAfterProviderFailure() throws Exception {
        var admin = login("admin@example.test");
        String operation = UUID.randomUUID().toString();
        when(stripe.provision(any(), eq(operation)))
                .thenThrow(new MembershipException(502, "STRIPE_PROVISIONING_FAILED")).thenReturn(mapping(operation));
        int before = offerCount();
        create(admin, operation, TERMS).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("STRIPE_PROVISIONING_FAILED"));
        assertPending(operation, before);
        create(admin, operation, TERMS).andExpect(status().isOk());
        assertEquals(before + 1, offerCount());
        verify(stripe, times(2)).provision(any(), eq(operation));
    }

    @Test
    void rollsBackPublicationOnLocalWriteFailureAndCanRecoverWithSameIdentity() throws Exception {
        var admin = login("admin@example.test");
        String operation = UUID.randomUUID().toString();
        when(stripe.provision(any(), eq(operation))).thenReturn(mapping(operation));
        int before = offerCount();
        jdbc.execute("""
                CREATE TRIGGER reject_test_publication BEFORE UPDATE ON stripe_offer_provisioning
                WHEN NEW.state='READY' BEGIN SELECT RAISE(ABORT,'test persistence failure'); END
                """);
        try {
            create(admin, operation, TERMS).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error").value("OFFER_PROVISIONING_SAVE_FAILED"));
            assertPending(operation, before);
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_publication");
        }
        create(admin, operation, TERMS).andExpect(status().isOk());
        assertEquals(before + 1, offerCount());
        verify(stripe, times(2)).provision(any(TipAbonament.class), eq(operation));
    }

    @Test
    void expiredPendingOperationAndAccountChangesDoNotRetryStripe() throws Exception {
        var admin = login("admin@example.test");
        String operation = UUID.randomUUID().toString();
        when(stripe.provision(any(), eq(operation))).thenThrow(new MembershipException(502, "STRIPE_PROVISIONING_FAILED"));
        create(admin, operation, TERMS).andExpect(status().isBadGateway());
        when(stripe.accountId()).thenReturn("acct_DifferentSandbox");
        create(admin, operation, TERMS).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("OFFER_OPERATION_CONFLICT"));
        when(stripe.accountId()).thenReturn(ACCOUNT);
        jdbc.update("UPDATE stripe_offer_provisioning SET created_at=0 WHERE operation_id=?", operation);
        create(admin, operation, TERMS).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("OFFER_PROVISIONING_REVIEW"));
        verify(stripe).provision(any(), eq(operation));
    }

    @Test
    void mapsTheExistingCatalogueWithoutChangingTermsIdsOrHistory() throws Exception {
        var admin = login("admin@example.test");
        var member = login("member.none@example.test");
        var offersBefore = jdbc.queryForList("SELECT * FROM tipuri_abonament ORDER BY id");
        var benefitsBefore = jdbc.queryForList("SELECT * FROM offer_entitlements ORDER BY offer_id, code");
        var historyBefore = jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id");
        var ids = jdbc.queryForList("SELECT id FROM tipuri_abonament WHERE denumire IN ('Basic','Full','VIP Annual') ORDER BY id", Long.class);
        assertEquals(3, ids.size());
        when(stripe.provision(any(), anyString())).thenAnswer(call -> mapping(call.getArgument(1)));
        for (long id : ids) {
            provisionExisting(admin, id).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
            provisionExisting(admin, id).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        }
        when(stripe.createCheckout(anyString(), anyString(), anyString())).thenReturn(
                new StripeOfferClient.CheckoutSession("cs_test_CatalogueFixture", "open", "https://checkout.stripe.com/g/pay/cs_test_CatalogueFixture"));
        var catalogResponse = mvc.perform(get(OFFERS + "/tipuri").session(member)).andExpect(status().isOk()).andReturn().getResponse();
        var purchasableIds = new java.util.HashSet<Long>();
        for (var entry : json.readTree(catalogResponse.getContentAsString())) {
            if (entry.path("checkoutAvailable").asBoolean()) purchasableIds.add(entry.get("id").asLong());
        }
        assertTrue(purchasableIds.containsAll(ids));
        assertEquals(offersBefore, jdbc.queryForList("SELECT * FROM tipuri_abonament ORDER BY id"));
        assertEquals(benefitsBefore, jdbc.queryForList("SELECT * FROM offer_entitlements ORDER BY offer_id, code"));
        assertEquals(historyBefore, jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"));
        verify(stripe, times(3)).provision(any(), anyString());

        mutation(post(OFFERS + "/checkout").contentType("application/json").content("{\"tipId\":" + ids.getFirst() + "}"), member)
                .andExpect(status().isOk());
        when(stripe.checkoutStatus(anyString(), eq("cs_test_CatalogueFixture"))).thenReturn(
                new StripeOfferClient.CheckoutSession("cs_test_CatalogueFixture", "open", "https://checkout.stripe.com/g/pay/cs_test_CatalogueFixture"));
        mutation(post(OFFERS + "/checkout").contentType("application/json").content("{\"tipId\":" + ids.getLast() + "}"), member)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_ALREADY_OPEN"));
        verify(stripe).createCheckout(anyString(), anyString(), anyString());
        jdbc.update("UPDATE stripe_checkout_attempts SET state='CLOSED' WHERE stripe_session_id='cs_test_CatalogueFixture'");
    }

    @Test
    void requiresAdminAndCsrfAndReusesTheExistingOfferOperationOnRetry() throws Exception {
        var admin = login("admin@example.test");
        long id = createUnmappedOffer();
        provisionExisting(login("member.none@example.test"), id).andExpect(status().isForbidden());
        mvc.perform(post(OFFERS + "/" + id + "/stripe/provision").session(admin)).andExpect(status().isForbidden());
        provisionExisting(admin, 4L).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_UNAVAILABLE"));
        verify(stripe, never()).provision(any(), anyString());
        int before = offerCount();
        when(stripe.provision(any(), anyString())).thenThrow(new MembershipException(502, "STRIPE_PROVISIONING_FAILED"))
                .thenAnswer(call -> mapping(call.getArgument(1)));
        provisionExisting(admin, id).andExpect(status().isBadGateway());
        String operation = jdbc.queryForObject("SELECT operation_id FROM stripe_offer_provisioning WHERE operation_id GLOB ?",
                String.class, "existing-offer-" + id + "-*");
        assertPending(operation, before);
        mutation(put(OFFERS + "/" + id).contentType("application/json").content(TERMS), admin)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_STRIPE_MANAGED"));
        provisionExisting(admin, id).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        verify(stripe, times(2)).provision(any(), eq(operation));
        assertEquals(before, offerCount());
    }

    @Test
    void stripeModeOverridesSimulationAndDeniesEveryLocalMutation() throws Exception {
        var member = login("member.active@example.test");
        long client = jdbc.queryForObject("SELECT id FROM users WHERE email='member.active@example.test'", Long.class);
        long membership = jdbc.queryForObject("SELECT id FROM abonamente_clienti WHERE client_id=? AND stare='OPEN'", Long.class, client);
        mvc.perform(get(OFFERS + "/client/" + client + "/eligibilitate").session(member))
                .andExpect(jsonPath("$.stripeEnabled").value(true)).andExpect(jsonPath("$.localSimulationEnabled").value(false));
        var before = jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id");
        for (var endpoint : java.util.Map.of(
                "/activeaza", "{\"tipId\":1}", "/local/acquire", "{\"tipId\":1}",
                "/local/replace", "{\"membershipId\":" + membership + ",\"tipId\":2}",
                "/local/renew", "{\"membershipId\":" + membership + "}",
                "/local/end", "{\"membershipId\":" + membership + "}").entrySet()) {
            mutation(post(OFFERS + endpoint.getKey()).contentType("application/json").content(endpoint.getValue()), member)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("LOCAL_SIMULATION_DISABLED"));
        }
        assertEquals(before, jdbc.queryForList("SELECT * FROM abonamente_clienti ORDER BY id"));
    }

    private long createUnmappedOffer() {
        jdbc.update("""
                INSERT INTO tipuri_abonament(denumire,pret_bani,moneda,durata_zile,beneficii,este_activ,termeni_confirmati)
                VALUES ('Unmapped retry fixture',1999,'RON',30,'Synthetic terms',1,1)
                """);
        long id = jdbc.queryForObject("SELECT id FROM tipuri_abonament WHERE denumire='Unmapped retry fixture'", Long.class);
        jdbc.update("INSERT INTO offer_entitlements VALUES (?,'GYM_ACCESS')", id);
        return id;
    }

    private org.springframework.test.web.servlet.ResultActions provisionExisting(MockHttpSession session, long id) throws Exception {
        return mutation(post(OFFERS + "/" + id + "/stripe/provision"), session);
    }

    private MockHttpSession login(String email) throws Exception {
        var request = post("/api/auth/login").contentType("application/json").content(json.writeValueAsString(
                java.util.Map.of("email", email, "password", PASSWORD)));
        return (MockHttpSession) mutation(request, null).andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    private org.springframework.test.web.servlet.ResultActions create(MockHttpSession session, String operation, String terms) throws Exception {
        return mutation(post(OFFERS).header("Idempotency-Key", operation).contentType("application/json").content(terms), session);
    }

    private org.springframework.test.web.servlet.ResultActions mutation(MockHttpServletRequestBuilder request, MockHttpSession session) throws Exception {
        var csrf = get("/api/auth/csrf");
        if (session != null) csrf.session(session);
        var result = mvc.perform(csrf).andExpect(status().isOk()).andReturn();
        var token = json.readTree(result.getResponse().getContentAsString());
        return mvc.perform(request.session((MockHttpSession) result.getRequest().getSession())
                .header(token.get("headerName").asText(), token.get("token").asText()));
    }

    private int offerCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tipuri_abonament", Integer.class);
    }

    private void assertPending(String operation, int before) {
        assertEquals(before, offerCount());
        assertEquals("PENDING", jdbc.queryForObject("SELECT state FROM stripe_offer_provisioning WHERE operation_id=?", String.class, operation));
        assertNull(jdbc.queryForObject("SELECT offer_id FROM stripe_offer_provisioning WHERE operation_id=?", Long.class, operation));
    }

    private static StripeOfferClient.Mapping mapping(String operation) {
        return new StripeOfferClient.Mapping("prod_" + operation, "price_" + operation);
    }
}
