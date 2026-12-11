package com.fitcore.stripe;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitcore.membership.MembershipException;
import com.fitcore.web.BillingRoutes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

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
    private static final String CANCEL_SUBSCRIPTION = "/api/abonamente/subscription/cancel";
    private static final String SIGNING_SECRET = "whsec_SyntheticFulfillmentFixture";
    private static final long DAY = 86_400_000;
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DATABASE = temporaryDatabase();

    @MockitoBean StripeOfferClient stripe;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired TransactionTemplate transactions;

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
        registry.add("fitcore.stripe.webhook-secret", () -> SIGNING_SECRET);
    }

    @BeforeEach
    void fixture() {
        jdbc.update("DELETE FROM stripe_renewal_fulfillments");
        jdbc.update("DELETE FROM stripe_initial_fulfillments");
        jdbc.update("DELETE FROM membership_entitlements WHERE membership_id IN (SELECT id FROM abonamente_clienti WHERE sursa='STRIPE')");
        jdbc.update("DELETE FROM abonamente_clienti WHERE sursa='STRIPE'");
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
    void acceptsOnlySignedSandboxEventsAndIgnoresUnrelatedEvents() throws Exception {
        String body = event("invoice.paid", "unused", "evt_Unrelated", false);
        webhook(body, sign(body + "\n")).andExpect(status().isBadRequest());
        webhook(body, sign(body)).andExpect(status().isNoContent());
        String live = event("checkout.session.completed", "unused", "evt_Live", true);
        webhook(live, sign(live)).andExpect(status().isBadRequest());
        mvc.perform(get(CHECKOUT + "/status")).andExpect(status().isUnauthorized());
        mvc.perform(post(BillingRoutes.STRIPE_WEBHOOK + "/other")).andExpect(status().isForbidden());
        verify(stripe, never()).initialPayment(anyString(), anyString(), anyString(), any());
    }

    @Test
    void offlineSimulationCannotChangePaidPeriodsOrEndWhileCheckoutIsUnresolved() throws Exception {
        var noMembership = login("member.none@example.test");
        long member = jdbc.queryForObject("SELECT id FROM users WHERE email='member.none@example.test'", Long.class);
        long now = System.currentTimeMillis();
        jdbc.update("""
                INSERT INTO abonamente_clienti(client_id,tip_id,inceput_la,expira_la,creat_la,stare,sursa,termeni,
                    denumire_snapshot,pret_bani_snapshot,moneda_snapshot,durata_zile_snapshot)
                VALUES (?,1,?,?,?,'OPEN','STRIPE','CAPTURED','Paid fixture',1999,'RON',30)
                """, member, now - 1000, now + 30 * DAY, now);
        long paid = jdbc.queryForObject("SELECT id FROM abonamente_clienti WHERE client_id=?", Long.class, member);
        for (String action : java.util.List.of("end", "renew", "replace")) {
            String body = "{\"membershipId\":" + paid + ("replace".equals(action) ? ",\"tipId\":2" : "") + "}";
            mutation(post("/api/abonamente/local/" + action).contentType("application/json").content(body), noMembership)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("STRIPE_MEMBERSHIP_MANAGED"));
        }
        assertEquals("OPEN", jdbc.queryForObject("SELECT stare FROM abonamente_clienti WHERE id=?", String.class, paid));

        var active = login("member.active@example.test");
        long activeClient = jdbc.queryForObject("SELECT id FROM users WHERE email='member.active@example.test'", Long.class);
        long activePeriod = jdbc.queryForObject("SELECT id FROM abonamente_clienti WHERE client_id=? AND stare='OPEN'", Long.class, activeClient);
        jdbc.update("""
                INSERT INTO stripe_checkout_attempts (id,member_id,offer_id,offer_snapshot,stripe_account_id,
                    stripe_price_id,return_origin,created_at,state,stripe_session_id)
                VALUES ('offline-open-fixture',?,1,'{}',?,?,
                    'http://localhost:5173',0,'OPEN',?)
                """, activeClient, ACCOUNT, PRICE, SESSION);
        mutation(post("/api/abonamente/local/end").contentType("application/json")
                .content("{\"membershipId\":" + activePeriod + "}"), active)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_BLOCKS_SIMULATION"));
        assertEquals("OPEN", jdbc.queryForObject("SELECT stare FROM abonamente_clienti WHERE id=?", String.class, activePeriod));
    }

    @Test
    void signedConcurrentDeliveriesActivateOnlyOneMembershipFromTheStoredSnapshot() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String attempt = attemptId();
        long start = System.currentTimeMillis() - 3000;
        var payment = paid(start);
        when(stripe.initialPayment(eq(SESSION), eq(attempt), eq(PRICE), any())).thenReturn(payment);
        mvc.perform(get(CHECKOUT + "/status").session(member)).andExpect(jsonPath("$.state").value("OPEN"));
        String body = event("checkout.session.completed", attempt, "evt_Concurrent", false);
        String signature = sign(body);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> webhook(body, signature).andReturn().getResponse().getStatus());
            var two = pool.submit(() -> webhook(body, signature).andReturn().getResponse().getStatus());
            assertEquals(204, one.get());
            assertEquals(204, two.get());
        }
        webhook(body, signature).andExpect(status().isNoContent());
        assertEquals(1, countFulfillments());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE sursa='STRIPE'", Integer.class));
        assertEquals(payment.end(), jdbc.queryForObject("SELECT expira_la FROM abonamente_clienti WHERE sursa='STRIPE'", Long.class));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM membership_entitlements e JOIN stripe_initial_fulfillments f ON f.membership_id=e.membership_id
                WHERE e.code='GYM_ACCESS'
                """, Integer.class));
        mvc.perform(get(CHECKOUT + "/status").session(member)).andExpect(jsonPath("$.state").value("FULFILLED"));
        mvc.perform(get(CHECKOUT + "/status").session(login("member.active@example.test")))
                .andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void initialFulfillmentNotifiesOnlyTheOwnerAfterCommitAndNeverOnRollbackOrReplay() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String attempt = attemptId();
        when(stripe.initialPayment(eq(SESSION), eq(attempt), eq(PRICE), any())).thenReturn(paid(System.currentTimeMillis() - 3000));
        String body = event("checkout.session.completed", attempt, "evt_InitialNotification", false);
        String signature = sign(body);
        var owner = membershipStream(member);
        var other = membershipStream(login("member.active@example.test"));
        var admin = membershipStream(login("admin@example.test"));
        try {
            transactions.executeWithoutResult(transaction -> {
                assertDoesNotThrow(() -> webhook(body, signature).andExpect(status().isNoContent()));
                assertEquals(1, countFulfillments());
                assertEquals(0, membershipNotifications(owner), "The transaction is still open");
                transaction.setRollbackOnly();
            });
            assertEquals(0, countFulfillments());
            assertEquals(0, membershipNotifications(owner));

            webhook(body, signature).andExpect(status().isNoContent());
            assertEquals(1, countFulfillments());
            assertEquals(1, membershipNotifications(owner));

            webhook(body, signature).andExpect(status().isNoContent());
            String repeat = event("checkout.session.completed", attempt, "evt_InitialReplay", false);
            webhook(repeat, sign(repeat)).andExpect(status().isNoContent());
            assertEquals(1, membershipNotifications(owner));
            assertEquals(0, membershipNotifications(other));
            assertEquals(0, membershipNotifications(admin));
            assertEquals(1, countFulfillments());
        } finally {
            owner.getRequest().getAsyncContext().complete();
            other.getRequest().getAsyncContext().complete();
            admin.getRequest().getAsyncContext().complete();
        }
    }

    private MvcResult membershipStream(MockHttpSession session) throws Exception {
        return mvc.perform(get("/api/abonamente/tipuri/events").session(session)).andExpect(request().asyncStarted()).andReturn();
    }

    private int membershipNotifications(MvcResult stream) {
        return new String(stream.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8)
                .split("event:membership-changed", -1).length - 1;
    }

    @Test
    void paymentFailureAndPersistenceRollbackLeaveTheAttemptRetryable() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String attempt = attemptId();
        when(stripe.initialPayment(eq(SESSION), eq(attempt), eq(PRICE), any()))
                .thenThrow(new MembershipException(409, "STRIPE_PAYMENT_NOT_VERIFIED"))
                .thenReturn(paid(System.currentTimeMillis() - 3000));
        String body = event("checkout.session.completed", attempt, "evt_Retry", false);
        webhook(body, sign(body)).andExpect(status().isConflict());
        assertEquals(0, countFulfillments());
        jdbc.execute("""
                CREATE TRIGGER reject_test_fulfillment BEFORE INSERT ON stripe_initial_fulfillments
                BEGIN SELECT RAISE(ABORT,'test rollback'); END
                """);
        try {
            webhook(body, sign(body)).andExpect(status().isConflict());
            assertEquals(0, countFulfillments());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE sursa='STRIPE'", Integer.class));
            assertEquals("OPEN", jdbc.queryForObject("SELECT state FROM stripe_checkout_attempts", String.class));
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_fulfillment");
        }
        webhook(body, sign(body)).andExpect(status().isNoContent());
        assertEquals(1, countFulfillments());
    }

    @Test
    void conflictingPeriodPreventsActivationAndRemainsRetryable() throws Exception {
        var member = login("member.none@example.test");
        start(member, 1).andExpect(status().isOk());
        String attempt = attemptId();
        long start = System.currentTimeMillis() - 3000;
        when(stripe.initialPayment(eq(SESSION), eq(attempt), eq(PRICE), any())).thenReturn(paid(start));
        jdbc.update("""
                INSERT INTO abonamente_clienti(client_id,tip_id,inceput_la,expira_la,creat_la,stare,sursa,termeni,
                    denumire_snapshot,pret_bani_snapshot,moneda_snapshot,durata_zile_snapshot)
                SELECT member_id,offer_id,?,?,?,'OPEN','LOCAL_SIMULATION','CAPTURED','Conflict fixture',1999,'RON',30
                FROM stripe_checkout_attempts WHERE id=?
                """, start, start + 30 * DAY, start, attempt);
        try {
            var body = event("checkout.session.completed", attempt, "evt_Conflict", false);
            webhook(body, sign(body)).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("STRIPE_MEMBERSHIP_CONFLICT"));
            assertEquals(0, countFulfillments());
        } finally {
            jdbc.update("DELETE FROM abonamente_clienti WHERE denumire_snapshot='Conflict fixture'");
        }
    }

    @Test
    void onlyTheMemberCanScheduleCancellationAndRetryWithoutChangingPaidAccess() throws Exception {
        var member = login("member.none@example.test");
        long start = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, start);
        long expiration = start + 30 * DAY;
        var before = jdbc.queryForMap("SELECT * FROM abonamente_clienti WHERE sursa='STRIPE'");
        mvc.perform(get(CHECKOUT + "/status").session(member))
                .andExpect(jsonPath("$.subscription.canCancel").value(true));
        long membership = ((Number) before.get("id")).longValue();
        mutation(cancellation(membership), null).andExpect(status().isUnauthorized());
        mutation(cancellation(membership), login("admin@example.test")).andExpect(status().isForbidden());
        mutation(cancellation(membership), login("member.active@example.test")).andExpect(status().isConflict());
        mutation(cancellation(membership + 1), member).andExpect(status().isConflict());
        mvc.perform(post(CANCEL_SUBSCRIPTION).session(member)).andExpect(status().isForbidden());
        verify(stripe, never()).subscriptionCancellation(anyString(), anyString(), anyString(), anyBoolean());
        when(stripe.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true))
                .thenThrow(new MembershipException(502, "STRIPE_CANCELLATION_FAILED"))
                .thenReturn(new StripeOfferClient.Cancellation(Instant.ofEpochMilli(expiration), null));

        mutation(cancellation(membership), member).andExpect(status().isBadGateway());
        assertNull(jdbc.queryForObject("SELECT cancel_scheduled_at FROM stripe_initial_fulfillments", Long.class));
        for (int request = 0; request < 2; request++) {
            mutation(cancellation(membership), member).andExpect(status().isOk())
                    .andExpect(jsonPath("$.subscription.canCancel").value(false))
                    .andExpect(jsonPath("$.subscription.scheduledAt").value(Instant.ofEpochMilli(expiration).toString()));
        }
        verify(stripe, times(2)).subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true);
        assertEquals(expiration, jdbc.queryForObject("SELECT cancel_scheduled_at FROM stripe_initial_fulfillments", Long.class));
        assertEquals(before, jdbc.queryForMap("SELECT * FROM abonamente_clienti WHERE sursa='STRIPE'"));
        start(member, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_MEMBERSHIP_EXISTS"));
    }

    @Test
    void treatsConfirmedEarlyTerminationAsSeparateFromPaidAccessExpiration() throws Exception {
        var member = login("member.none@example.test");
        long start = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, start);
        var ended = Instant.ofEpochMilli(start + 2500);
        when(stripe.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true))
                .thenReturn(new StripeOfferClient.Cancellation(null, ended));
        long membership = jdbc.queryForObject("SELECT membership_id FROM stripe_initial_fulfillments", Long.class);
        mutation(cancellation(membership), member).andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.endedAt").value(ended.toString()));
        assertNull(jdbc.queryForObject("SELECT purchase_released_at FROM stripe_checkout_attempts", Long.class));
        start(member, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_MEMBERSHIP_EXISTS"));
    }

    @Test
    void paidAccessExpiryAloneDoesNotReleaseCheckoutUntilStripeConfirmsTermination() throws Exception {
        var member = login("member.none@example.test");
        long paidEnd = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, paidEnd - 30 * DAY);
        var ended = Instant.ofEpochMilli(paidEnd);
        when(stripe.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, false))
                .thenReturn(new StripeOfferClient.Cancellation(ended, null))
                .thenThrow(new MembershipException(502, "STRIPE_CANCELLATION_FAILED"))
                .thenReturn(new StripeOfferClient.Cancellation(null, ended));

        mvc.perform(get(CHECKOUT + "/status").session(member)).andExpect(jsonPath("$.state").value("FULFILLED"));
        start(member, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CHECKOUT_PENDING_VERIFICATION"));
        assertNull(jdbc.queryForObject("SELECT purchase_released_at FROM stripe_checkout_attempts", Long.class));
        mvc.perform(get(CHECKOUT + "/status").session(member)).andExpect(jsonPath("$.state").value("NONE"));
        assertEquals("COMPLETE", jdbc.queryForObject("SELECT state FROM stripe_checkout_attempts WHERE id=?", String.class, attempt));
        assertNotNull(jdbc.queryForObject("SELECT purchase_released_at FROM stripe_checkout_attempts WHERE id=?", Long.class, attempt));
        var next = "cs_test_AfterSubscriptionEnd";
        when(stripe.createCheckout(anyString(), eq(PRICE), anyString()))
                .thenReturn(new StripeOfferClient.CheckoutSession(next, "open", "https://checkout.stripe.com/c/pay/" + next));
        start(member, 1).andExpect(status().isOk());
        String replay = event("checkout.session.completed", attempt, "evt_CancellationFixture", false);
        webhook(replay, sign(replay)).andExpect(status().isNoContent());
        assertEquals(1, countFulfillments());
    }

    @Test
    void renewsFromThePurchasedSnapshotAndOnlyNotifiesTheOwnerAfterCommit() throws Exception {
        var member = login("member.none@example.test");
        long boundary = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, boundary - 30 * DAY);
        var owner = mvc.perform(get("/api/abonamente/tipuri/events").session(member)).andExpect(request().asyncStarted()).andReturn();
        var other = mvc.perform(get("/api/abonamente/tipuri/events").session(login("member.active@example.test")))
                .andExpect(request().asyncStarted()).andReturn();
        var admin = mvc.perform(get("/api/abonamente/tipuri/events").session(login("admin@example.test")))
                .andExpect(request().asyncStarted()).andReturn();
        var old = jdbc.queryForMap("SELECT pret_bani,beneficii FROM tipuri_abonament WHERE id=1");
        try {
            jdbc.update("UPDATE tipuri_abonament SET pret_bani=8999,beneficii='New catalogue terms' WHERE id=1");
            jdbc.update("UPDATE stripe_offer_provisioning SET stripe_price_id='price_New' WHERE offer_id=1");
            stubRenewal(attempt, "Renewed", boundary);
            sendInvoice("invoice.paid", attempt, "Renewed", "evt_Renewed").andExpect(status().isNoContent());
            sendInvoice("invoice.paid", attempt, "Renewed", "evt_RenewedAgain").andExpect(status().isNoContent());
            verify(stripe).renewalPayment(eq("in_Renewed"), eq("sub_Fixture"), eq("cus_Fixture"), eq(attempt), eq(PRICE),
                    argThat(terms -> terms.pretBani().equals(((Number) old.get("pret_bani")).longValue())
                            && java.util.Objects.equals(terms.beneficii(), old.get("beneficii"))));
            assertEquals(1, countRenewals());
            long memberId = jdbc.queryForObject("SELECT member_id FROM stripe_checkout_attempts", Long.class);
            mvc.perform(get("/api/abonamente/client/" + memberId + "/activ").session(member)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.dataActivare").value(Instant.ofEpochMilli(boundary).toString()))
                    .andExpect(jsonPath("$.dataExpirare").value(Instant.ofEpochMilli(boundary + 30 * DAY).toString()))
                    .andExpect(jsonPath("$.tip.pretBani").value(old.get("pret_bani")));
            assertEquals(1, owner.getResponse().getContentAsString().split("event:membership-changed", -1).length - 1);
            assertFalse(other.getResponse().getContentAsString().contains("membership-changed"));
            assertFalse(admin.getResponse().getContentAsString().contains("membership-changed"));
            assertEquals(1, admin.getResponse().getContentAsString().split("event:admin-changed", -1).length - 1);
        } finally {
            jdbc.update("UPDATE tipuri_abonament SET pret_bani=?,beneficii=? WHERE id=1", old.get("pret_bani"), old.get("beneficii"));
            jdbc.update("UPDATE stripe_offer_provisioning SET stripe_price_id=? WHERE offer_id=1", PRICE);
            owner.getRequest().getAsyncContext().complete();
            other.getRequest().getAsyncContext().complete();
            admin.getRequest().getAsyncContext().complete();
        }
    }

    @Test
    void handlesOutOfOrderAndConcurrentCyclesAndRejectsAnOverlappingInvoice() throws Exception {
        var member = login("member.none@example.test");
        long boundary = System.currentTimeMillis() - 3000;
        start(member, 1).andExpect(status().isOk());
        var attempt = attemptId();
        stubRenewal(attempt, "Second", boundary + 30 * DAY);
        sendInvoice("invoice.paid", attempt, "Second", "evt_Second").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("STRIPE_INITIAL_FULFILLMENT_PENDING"));
        completeInitial(attempt, boundary - 30 * DAY);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> sendInvoice("invoice.paid", attempt, "Second", "evt_Second").andExpect(status().isNoContent()));
            var two = pool.submit(() -> sendInvoice("invoice.paid", attempt, "Second", "evt_SecondRepeat").andExpect(status().isNoContent()));
            one.get();
            two.get();
        }
        assertEquals(1, countRenewals());
        long memberId = jdbc.queryForObject("SELECT member_id FROM stripe_checkout_attempts", Long.class);
        mvc.perform(get("/api/abonamente/client/" + memberId + "/activ").session(member)).andExpect(status().isNoContent());
        stubRenewal(attempt, "First", boundary);
        sendInvoice("invoice.paid", attempt, "First", "evt_First").andExpect(status().isNoContent());
        stubRenewal(attempt, "Overlap", boundary);
        sendInvoice("invoice.paid", attempt, "Overlap", "evt_Overlap").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("STRIPE_MEMBERSHIP_CONFLICT"));
        assertEquals(2, countRenewals());
    }

    @Test
    void ignoresFailedPaymentsAndRejectsInvalidEvidenceAndCrossAccountEvents() throws Exception {
        var member = login("member.none@example.test");
        var attempt = fulfill(member, System.currentTimeMillis() - 3000);
        sendInvoice("invoice.payment_failed", attempt, "Declined", "evt_Declined").andExpect(status().isNoContent());
        var forged = invoiceEvent("invoice.paid", attempt, "Declined", "evt_Account")
                .replace("\"livemode\":false", "\"livemode\":false,\"account\":\"acct_OtherSandbox\"");
        webhook(forged, sign(forged)).andExpect(status().isBadRequest());
        verify(stripe, never()).renewalPayment(anyString(), anyString(), anyString(), anyString(), anyString(), any());
        when(stripe.renewalPayment(eq("in_Declined"), anyString(), anyString(), eq(attempt), eq(PRICE), any()))
                .thenThrow(new MembershipException(409, "STRIPE_PAYMENT_NOT_VERIFIED"));
        sendInvoice("invoice.paid", attempt, "Declined", "evt_ManuallyMarked").andExpect(status().isConflict());
        assertEquals(0, countRenewals());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE sursa='STRIPE'", Integer.class));
    }

    @Test
    void rollsBackTheRenewedPeriodIfPaymentEvidenceCannotBePersisted() throws Exception {
        var member = login("member.none@example.test");
        long boundary = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, boundary - 30 * DAY);
        stubRenewal(attempt, "Retry", boundary);
        jdbc.execute("""
                CREATE TRIGGER reject_test_renewal BEFORE INSERT ON stripe_renewal_fulfillments
                BEGIN SELECT RAISE(ABORT,'test rollback'); END
                """);
        try {
            sendInvoice("invoice.paid", attempt, "Retry", "evt_RenewalRetry").andExpect(status().isConflict());
            assertEquals(0, countRenewals());
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM abonamente_clienti WHERE sursa='STRIPE'", Integer.class));
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_renewal");
        }
        sendInvoice("invoice.paid", attempt, "Retry", "evt_RenewalRetry").andExpect(status().isNoContent());
        assertEquals(1, countRenewals());
    }

    @Test
    void cancellationPreservesPaidRenewalsAndRejectsACycleBeyondTheScheduledDate() throws Exception {
        var member = login("member.none@example.test");
        long boundary = System.currentTimeMillis() - 3000;
        var attempt = fulfill(member, boundary - 30 * DAY);
        stubRenewal(attempt, "BeforeCancellation", boundary);
        sendInvoice("invoice.paid", attempt, "BeforeCancellation", "evt_BeforeCancellation").andExpect(status().isNoContent());
        long cancelAt = boundary + 30 * DAY;
        var subscriptionTerminated = Instant.ofEpochMilli(boundary + 2500);
        var membership = jdbc.queryForObject("SELECT membership_id FROM stripe_initial_fulfillments", Long.class);
        when(stripe.subscriptionCancellation("sub_Fixture", "cus_Fixture", attempt, true))
                .thenReturn(new StripeOfferClient.Cancellation(Instant.ofEpochMilli(cancelAt), null));
        mutation(cancellation(membership), member).andExpect(status().isOk());
        stubRenewal(attempt, "AfterCancellation", cancelAt);
        sendInvoice("invoice.paid", attempt, "AfterCancellation", "evt_AfterCancellation").andExpect(status().isConflict());
        jdbc.update("UPDATE stripe_initial_fulfillments SET subscription_ended_at=?", subscriptionTerminated.toEpochMilli());
        mvc.perform(get(CHECKOUT + "/status").session(member)).andExpect(jsonPath("$.state").value("FULFILLED"));
        assertNull(jdbc.queryForObject("SELECT purchase_released_at FROM stripe_checkout_attempts", Long.class));
        start(member, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CHECKOUT_MEMBERSHIP_EXISTS"));
        assertEquals(1, countRenewals());
    }

    private String fulfill(MockHttpSession member, long start) throws Exception {
        start(member, 1).andExpect(status().isOk());
        String attempt = attemptId();
        completeInitial(attempt, start);
        return attempt;
    }

    private void completeInitial(String attempt, long start) throws Exception {
        when(stripe.initialPayment(eq(SESSION), eq(attempt), eq(PRICE), any())).thenReturn(paid(start));
        String body = event("checkout.session.completed", attempt, "evt_CancellationFixture", false);
        webhook(body, sign(body)).andExpect(status().isNoContent());
    }

    private void stubRenewal(String attempt, String suffix, long start) {
        when(stripe.renewalPayment(eq("in_" + suffix), eq("sub_Fixture"), eq("cus_Fixture"), eq(attempt), eq(PRICE), any()))
                .thenReturn(new StripePaidPeriod("cus_Fixture", "sub_Fixture", "in_" + suffix, "inpay_" + suffix,
                        "pi_" + suffix, "ch_" + suffix, 10000, start + 2000, start, start + 30 * DAY));
    }

    private ResultActions sendInvoice(String type, String attempt, String invoice, String eventId) throws Exception {
        String body = invoiceEvent(type, attempt, invoice, eventId);
        return webhook(body, sign(body));
    }

    private static String invoiceEvent(String type, String attempt, String invoice, String eventId) {
        return """
                {"id":"%s","object":"event","type":"%s","livemode":false,"api_version":"2026-11-18.endive",
                 "data":{"object":{"object":"invoice","id":"in_%s","billing_reason":"subscription_cycle",
                 "parent":{"type":"subscription_details","subscription_details":{"subscription":"sub_Fixture",
                 "metadata":{"fitcore_checkout_attempt":"%s"}}}}}}
                """.formatted(eventId, type, invoice, attempt);
    }

    private int countRenewals() { return jdbc.queryForObject("SELECT count(*) FROM stripe_renewal_fulfillments", Integer.class); }

    private String attemptId() { return jdbc.queryForObject("SELECT id FROM stripe_checkout_attempts", String.class); }
    private static MockHttpServletRequestBuilder cancellation(long membership) {
        return post(CANCEL_SUBSCRIPTION).contentType("application/json").content("{\"membershipId\":" + membership + "}");
    }
    private int countFulfillments() { return jdbc.queryForObject("SELECT count(*) FROM stripe_initial_fulfillments", Integer.class); }
    private static StripePaidPeriod paid(long start) {
        return new StripePaidPeriod("cus_Fixture", "sub_Fixture", "in_Fixture", "inpay_Fixture",
                "pi_Fixture", "ch_Fixture", 1999, start + 2000, start, start + 30 * DAY);
    }
    private static String event(String type, String attempt, String event, boolean live) {
        return """
                {"id":"%s","object":"event","type":"%s","livemode":%s,"api_version":"2026-11-18.endive",
                 "data":{"object":{"object":"checkout.session","id":"%s","client_reference_id":"%s"}}}
                """.formatted(event, type, live, SESSION, attempt);
    }
    private static String sign(String body) throws Exception {
        long now = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SIGNING_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t=" + now + ",v1=" + HexFormat.of().formatHex(mac.doFinal((now + "." + body).getBytes(StandardCharsets.UTF_8)));
    }
    private ResultActions webhook(String body, String signature) throws Exception {
        return mvc.perform(post(BillingRoutes.STRIPE_WEBHOOK).contentType("application/json")
                .header("Stripe-Signature", signature).content(body.getBytes(StandardCharsets.UTF_8)));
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
