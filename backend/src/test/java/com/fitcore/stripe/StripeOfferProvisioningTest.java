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
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "fitcore.stripe.enabled=false")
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

    @MockBean StripeOfferClient stripe;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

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
    }

    @Test
    void publishesOneOfferAndMappingOnReplayAndBlocksUnsynchronizedChanges() throws Exception {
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
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("OFFER_STRIPE_MANAGED"));
        mutation(put(OFFERS + "/" + id + "/arhiveaza"), admin).andExpect(status().isConflict());
        mutation(put(OFFERS + "/1").contentType("application/json").content(TERMS), admin).andExpect(status().isOk());
    }

    @Test
    void rejectsUnauthorizedRequestsAndUnsupportedIntervalsBeforeStripe() throws Exception {
        String operation = UUID.randomUUID().toString();
        create(login("member.active@example.test"), operation, TERMS).andExpect(status().isForbidden());
        var admin = login("admin@example.test");
        create(admin, operation, TERMS.replace(":30", ":1096")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("STRIPE_INTERVAL_UNSUPPORTED"));
        create(admin, "bad-id", TERMS).andExpect(status().isBadRequest());
        verifyNoInteractions(stripe);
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
