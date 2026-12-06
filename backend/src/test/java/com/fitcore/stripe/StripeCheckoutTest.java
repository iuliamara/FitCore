package com.fitcore.stripe;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.membership.MembershipException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "fitcore.stripe.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StripeCheckoutTest {
    private static final String ACCOUNT = "acct_CheckoutFixture";
    private static final String PRICE = "price_CheckoutFixture";
    private static final String SESSION = "cs_test_CheckoutFixture";
    private static final String URL = "https://checkout.stripe.com/g/pay/" + SESSION + "#opaque%2Fstate";
    private static final String CHECKOUT = "/api/abonamente/checkout";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DATABASE = temporaryDatabase();

    @MockBean StripeOfferClient stripe;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    private static Path temporaryDatabase() {
        try { return Files.createTempDirectory("fitcore-checkout-").resolve("fitcore-demo.db"); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("fitcore.database.path", DATABASE::toString);
        registry.add("fitcore.demo.password", () -> PASSWORD);
        registry.add("fitcore.demo.days", () -> 2);
        registry.add("fitcore.database.connection-timeout-ms", () -> 1500);
        registry.add("fitcore.security.bcrypt-strength", () -> 10);
    }

    @BeforeEach
    void fixture() {
        jdbc.update("DELETE FROM stripe_checkout_attempts");
        jdbc.update("""
                INSERT INTO stripe_offer_provisioning VALUES ('checkout-fixture',?,'[]',0,'READY',1,'prod_CheckoutFixture',?)
                ON CONFLICT(operation_id) DO NOTHING
                """, ACCOUNT, PRICE);
        when(stripe.accountId()).thenReturn(ACCOUNT);
        when(stripe.verified()).thenReturn(true);
        when(stripe.createCheckout(anyString(), eq(PRICE), eq("http://localhost:5173"))).thenReturn(open());
    }

    @Test
    void createsAndReusesCheckoutWithSnapshotAndNoEntitlementGrant() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk()).andExpect(jsonPath("$.url").value(URL));
        var row = jdbc.queryForMap("SELECT * FROM stripe_checkout_attempts");
        String attempt = row.get("id").toString();
        assertEquals(PRICE, row.get("stripe_price_id"));
        assertEquals(ACCOUNT, row.get("stripe_account_id"));
        assertEquals(SESSION, row.get("stripe_session_id"));
        assertEquals("OPEN", row.get("state"));
        var snapshot = json.readTree(row.get("offer_snapshot").toString());
        assertEquals(1, snapshot.required("id").asInt());
        assertEquals("RON", snapshot.required("moneda").asText());
        var owner = jdbc.queryForObject("SELECT id FROM users WHERE email='member.none@example.test'", Long.class);
        assertEquals(owner, ((Number) row.get("member_id")).longValue());
        when(stripe.checkoutStatus(attempt, SESSION)).thenReturn(open());
        start(member, 1).andExpect(status().isOk()).andExpect(jsonPath("$.url").value(URL));
        verify(stripe).createCheckout(attempt, PRICE, "http://localhost:5173");
        mvc.perform(get("/api/abonamente/client/" + owner + "/activ").session(member)).andExpect(status().isNoContent());
        mutation(post("/api/abonamente/local/acquire").contentType("application/json").content("{\"tipId\":1}"), member)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_BLOCKS_SIMULATION"));
    }

    @Test
    void rejectsAnonymousWrongRoleMissingCsrfUnmappedOfferAndOverlappingMembership() throws Exception {
        mutation(post(CHECKOUT).contentType("application/json").content("{\"tipId\":1}"), null)
                .andExpect(status().isUnauthorized());
        start(login("admin@example.test"), 1).andExpect(status().isForbidden());
        var member = login("member.none@example.test");
        mvc.perform(post(CHECKOUT).session(member).contentType("application/json").content("{\"tipId\":1}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("CSRF_INVALID"));
        start(member, 2).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_OFFER_UNAVAILABLE"));
        mutation(post(CHECKOUT).contentType("application/json").content("{\"tipId\":1,\"priceId\":\"price_other\"}"), member)
                .andExpect(status().isBadRequest());
        start(login("member.active@example.test"), 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CHECKOUT_MEMBERSHIP_EXISTS"));
        verify(stripe, never()).createCheckout(anyString(), anyString(), anyString());
    }

    @Test
    void ambiguousProviderFailureReusesTheDurableAttempt() throws Exception {
        var member = login("member.none@example.test");
        when(stripe.createCheckout(anyString(), eq(PRICE), anyString()))
                .thenThrow(new MembershipException(502, "CHECKOUT_PROVIDER_FAILED")).thenReturn(open());
        start(member, 1).andExpect(status().isBadGateway());
        String attempt = jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts WHERE state='CREATING'", String.class);
        mutation(post(CHECKOUT + "/cancel"), member).andExpect(status().isConflict());
        when(stripe.checkoutStatus(attempt, SESSION)).thenReturn(open());
        start(member, 1).andExpect(status().isOk()).andExpect(jsonPath("$.url").value(URL));
        verify(stripe, times(2)).createCheckout(eq(attempt), eq(PRICE), anyString());
        verify(stripe).checkoutStatus(attempt, SESSION);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM stripe_checkout_attempts WHERE stripe_session_id=?",
                Integer.class, SESSION));
    }

    @Test
    void expiredIdempotentReplayClosesAttemptWithoutRedirectOrNewSession() throws Exception {
        var member = login("member.none@example.test");
        when(stripe.createCheckout(anyString(), eq(PRICE), anyString()))
                .thenThrow(new MembershipException(502, "CHECKOUT_PROVIDER_FAILED")).thenReturn(open());
        start(member, 1).andExpect(status().isBadGateway());
        String attempt = jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts WHERE state='CREATING'", String.class);
        when(stripe.checkoutStatus(attempt, SESSION)).thenReturn(new StripeOfferClient.CheckoutSession(SESSION, "expired", null));

        start(member, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_EXPIRED"));

        assertEquals("CLOSED", jdbc.queryForObject("SELECT state FROM stripe_checkout_attempts WHERE id=? AND stripe_session_id=?",
                String.class, attempt, SESSION));
        verify(stripe, times(2)).createCheckout(eq(attempt), eq(PRICE), anyString());
        verify(stripe).checkoutStatus(attempt, SESSION);
    }

    @Test
    void expiredSessionIsReplacedWithASeparateAttempt() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String expiredAttempt = jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts", String.class);
        when(stripe.checkoutStatus(expiredAttempt, SESSION))
                .thenReturn(new StripeOfferClient.CheckoutSession(SESSION, "expired", null));
        String nextSession = "cs_test_CheckoutAfterExpiry";
        String nextUrl = "https://checkout.stripe.com/c/pay/" + nextSession;
        when(stripe.createCheckout(anyString(), eq(PRICE), anyString()))
                .thenReturn(new StripeOfferClient.CheckoutSession(nextSession, "open", nextUrl));

        start(member, 1).andExpect(status().isOk()).andExpect(jsonPath("$.url").value(nextUrl));

        assertEquals("CLOSED", jdbc.queryForObject("SELECT state FROM stripe_checkout_attempts WHERE id=?",
                String.class, expiredAttempt));
        String nextAttempt = jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts WHERE stripe_session_id=?",
                String.class, nextSession);
        assertNotEquals(expiredAttempt, nextAttempt);
        verify(stripe).createCheckout(eq(nextAttempt), eq(PRICE), anyString());
    }

    @Test
    void cancellationConfirmsExpiryAndCompleteSessionsStayBlocked() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String attempt = jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts", String.class);
        when(stripe.checkoutStatus(attempt, SESSION)).thenReturn(open());
        when(stripe.expireCheckout(attempt, SESSION)).thenReturn(new StripeOfferClient.CheckoutSession(SESSION, "expired", null));
        mutation(post(CHECKOUT + "/cancel"), login("member.active@example.test")).andExpect(status().isNoContent());
        verify(stripe, never()).expireCheckout(anyString(), anyString());
        mutation(post(CHECKOUT + "/cancel"), member).andExpect(status().isNoContent());
        assertEquals("CLOSED", jdbc.queryForObject("SELECT state FROM stripe_checkout_attempts WHERE id=?", String.class, attempt));
        String second = "cs_test_CheckoutSecond";
        when(stripe.createCheckout(anyString(), eq(PRICE), anyString()))
                .thenReturn(new StripeOfferClient.CheckoutSession(second, "open", "https://checkout.stripe.com/c/pay/" + second));
        start(member, 1).andExpect(status().isOk());
        when(stripe.checkoutStatus(anyString(), eq(second)))
                .thenReturn(new StripeOfferClient.CheckoutSession(second, "complete", null));
        mutation(post(CHECKOUT + "/cancel"), member).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CHECKOUT_PENDING_VERIFICATION"));
        start(member, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_PENDING_VERIFICATION"));
        verify(stripe, times(2)).createCheckout(anyString(), eq(PRICE), anyString());
    }

    private ResultActions start(MockHttpSession member, int offerId) throws Exception {
        return mutation(post(CHECKOUT).contentType("application/json").content("{\"tipId\":" + offerId + "}"), member);
    }

    private MockHttpSession login(String email) throws Exception {
        var request = post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD)));
        return (MockHttpSession) mutation(request, null).andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    private ResultActions mutation(MockHttpServletRequestBuilder request, MockHttpSession session) throws Exception {
        var csrf = get("/api/auth/csrf");
        if (session != null) csrf.session(session);
        var result = mvc.perform(csrf).andExpect(status().isOk()).andReturn();
        var token = json.readTree(result.getResponse().getContentAsString());
        return mvc.perform(request.session((MockHttpSession) result.getRequest().getSession())
                .header(token.get("headerName").asText(), token.get("token").asText()))
                .andDo(response -> {
                    if (response.getResponse().getStatus() == 500) {
                        throw new AssertionError("Unexpected internal error", response.getResolvedException());
                    }
                });
    }

    private static StripeOfferClient.CheckoutSession open() { return new StripeOfferClient.CheckoutSession(SESSION, "open", URL); }
}
