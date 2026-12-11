package com.fitcore.service;

import com.fitcore.dto.account.AdminUserResponse;
import com.fitcore.dto.business.AdminDashboardResponse;
import com.fitcore.membership.MembershipEligibility;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.repository.UserRepository;
import com.fitcore.security.ResourceAccess;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AdminService {
    private final ResourceAccess access;
    private final UserRepository users;
    private final ClasaGroupRepository classes;
    private final MembershipEligibility eligibility;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AdminService(ResourceAccess access, UserRepository users, ClasaGroupRepository classes,
            MembershipEligibility eligibility, JdbcTemplate jdbc, Clock clock) {
        this.access = access; this.users = users; this.classes = classes;
        this.eligibility = eligibility; this.jdbc = jdbc; this.clock = clock;
    }

    public List<AdminUserResponse> users() {
        access.requireRole("ADMIN");
        long now = clock.millis();
        Map<Long, TrainerCounts> counts = jdbc.query("""
                SELECT trainer_id,
                       count(DISTINCT CASE WHEN status='accepted' THEN client_id END) AS active_clients,
                       sum(CASE WHEN status='pending' THEN 1 ELSE 0 END) AS pending_requests
                FROM colaborari GROUP BY trainer_id
                """, (row, index) -> new TrainerCounts(row.getLong("trainer_id"), row.getLong("active_clients"),
                        row.getLong("pending_requests"))).stream().collect(Collectors.toMap(TrainerCounts::trainer, c -> c));
        return users.findAll().stream().sorted(Comparator.comparing(com.fitcore.model.User::getNume,
                String.CASE_INSENSITIVE_ORDER).thenComparing(com.fitcore.model.User::getId)).map(user -> {
            String status = null, type = null;
            Long active = null, pending = null;
            if ("CLIENT".equals(user.getRol())) {
                var history = eligibility.history(user.getId());
                var membership = history.stream().filter(m -> MembershipEligibility.valid(m, now)).findFirst()
                        .orElse(history.isEmpty() ? null : history.getFirst());
                status = membership == null ? "NONE" : MembershipEligibility.validity(membership, now);
                type = membership == null ? null : membership.getDenumireSnapshot();
            } else if ("ANTRENOR".equals(user.getRol())) {
                var trainer = counts.getOrDefault(user.getId(), new TrainerCounts(user.getId(), 0, 0));
                active = trainer.active(); pending = trainer.pending();
            }
            return new AdminUserResponse(user.getId(), user.getNume(), user.getEmail(), user.getRol(), status, type, active, pending);
        }).toList();
    }

    public AdminDashboardResponse dashboard() {
        access.requireRole("ADMIN");
        var now = clock.instant();
        var month = YearMonth.from(now.atZone(clock.getZone()));
        long start = month.atDay(1).atStartOfDay(clock.getZone()).toInstant().toEpochMilli();
        long end = month.plusMonths(1).atDay(1).atStartOfDay(clock.getZone()).toInstant().toEpochMilli();
        // Fulfillment rows are written only after Stripe payment verification. Catalogue prices
        // and membership creation dates are deliberately absent from the revenue calculation.
        var payments = jdbc.queryForMap("""
                WITH verified_payments AS (
                    SELECT f.amount_paid, f.paid_at FROM stripe_initial_fulfillments f
                    JOIN abonamente_clienti m ON m.id=f.membership_id AND m.sursa='STRIPE'
                    WHERE f.currency='ron'
                    UNION ALL
                    SELECT r.amount_paid, r.paid_at FROM stripe_renewal_fulfillments r
                    JOIN abonamente_clienti m ON m.id=r.membership_id AND m.sursa='STRIPE'
                    WHERE r.currency='ron' AND NOT EXISTS (
                        SELECT 1 FROM stripe_initial_fulfillments i
                        WHERE i.stripe_invoice_id=r.stripe_invoice_id
                           OR i.stripe_invoice_payment_id=r.stripe_invoice_payment_id
                           OR i.stripe_payment_intent_id=r.stripe_payment_intent_id
                           OR i.stripe_charge_id=r.stripe_charge_id)
                )
                SELECT coalesce(sum(amount_paid),0) AS revenue, count(*) AS purchases
                FROM verified_payments WHERE paid_at>=? AND paid_at<?
                """, start, end);
        long active = jdbc.queryForObject("""
                SELECT count(DISTINCT client_id) FROM abonamente_clienti
                WHERE stare='OPEN' AND inceput_la<=? AND expira_la>?
                """, Long.class, now.toEpochMilli(), now.toEpochMilli());
        return new AdminDashboardResponse(users.count(), active, ((Number) payments.get("revenue")).longValue(),
                ((Number) payments.get("purchases")).longValue(), classes.countByDataOraAfter(LocalDateTime.ofInstant(now, clock.getZone())),
                users.countByRol("ANTRENOR"), month.toString(), clock.getZone().getId(), "RON", true);
    }

    private record TrainerCounts(long trainer, long active, long pending) {}
}
