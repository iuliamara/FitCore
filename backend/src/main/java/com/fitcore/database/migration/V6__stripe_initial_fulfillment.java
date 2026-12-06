package com.fitcore.database.migration;

import java.util.ArrayList;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Adds the Stripe source without dropping existing membership constraints or snapshots. */
public final class V6__stripe_initial_fulfillment extends BaseJavaMigration {
    @Override public Integer getChecksum() { return 2026120605; }

    @Override public void migrate(Context context) throws Exception {
        try (var sql = context.getConnection().createStatement()) {
            String membership;
            String entitlements;
            try (var rows = sql.executeQuery("SELECT sql FROM sqlite_schema WHERE name='abonamente_clienti'")) {
                if (!rows.next()) throw new IllegalStateException("Missing membership schema");
                membership = rows.getString(1);
            }
            try (var rows = sql.executeQuery("SELECT sql FROM sqlite_schema WHERE name='membership_entitlements'")) {
                if (!rows.next()) throw new IllegalStateException("Missing entitlement schema");
                entitlements = rows.getString(1);
            }
            var dependent = new ArrayList<String>();
            try (var rows = sql.executeQuery("""
                    SELECT sql FROM sqlite_schema WHERE tbl_name='abonamente_clienti' AND type IN ('index','trigger') AND sql IS NOT NULL
                    """)) {
                while (rows.next()) dependent.add(rows.getString(1));
            }
            var sources = "'LEGACY','DEMO_SEED','LOCAL_SIMULATION'";
            if (!membership.contains(sources)) throw new IllegalStateException("Unexpected membership source constraint");
            sql.execute("ALTER TABLE membership_entitlements RENAME TO membership_entitlements_v6_old");
            sql.execute("ALTER TABLE abonamente_clienti RENAME TO memberships_v6_old");
            sql.execute(membership.replace(sources, sources + ",'STRIPE'"));
            sql.execute(entitlements);
            sql.execute("INSERT INTO abonamente_clienti SELECT * FROM memberships_v6_old");
            sql.execute("INSERT INTO membership_entitlements SELECT * FROM membership_entitlements_v6_old");
            sql.execute("""
                    UPDATE sqlite_sequence SET seq=max(seq,coalesce((SELECT seq FROM sqlite_sequence WHERE name='memberships_v6_old'),0))
                    WHERE name='abonamente_clienti'
                    """);
            sql.execute("DROP TABLE membership_entitlements_v6_old");
            sql.execute("DROP TABLE memberships_v6_old");
            for (String ddl : dependent) sql.execute(ddl);
            sql.execute("""
                    CREATE TABLE stripe_initial_fulfillments (
                        attempt_id TEXT PRIMARY KEY NOT NULL REFERENCES stripe_checkout_attempts(id),
                        membership_id INTEGER NOT NULL UNIQUE REFERENCES abonamente_clienti(id),
                        stripe_event_id TEXT NOT NULL UNIQUE,
                        stripe_customer_id TEXT NOT NULL,
                        stripe_subscription_id TEXT NOT NULL UNIQUE,
                        stripe_invoice_id TEXT NOT NULL UNIQUE,
                        stripe_invoice_payment_id TEXT NOT NULL UNIQUE,
                        stripe_payment_intent_id TEXT NOT NULL UNIQUE,
                        stripe_charge_id TEXT NOT NULL UNIQUE,
                        amount_paid INTEGER NOT NULL CHECK(amount_paid > 0),
                        currency TEXT NOT NULL CHECK(currency='ron'),
                        paid_at INTEGER NOT NULL CHECK(paid_at > 0)
                    )
                    """);
            try (var rows = sql.executeQuery("PRAGMA foreign_key_check")) {
                if (rows.next()) throw new IllegalStateException("Membership migration failed foreign key validation");
            }
        }
    }
}
