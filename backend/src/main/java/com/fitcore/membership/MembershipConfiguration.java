package com.fitcore.membership;
import com.fitcore.database.migration.V3__membership_terms;
import com.fitcore.database.migration.V6__stripe_initial_fulfillment;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MembershipConfiguration {
    @Bean JavaMigration membershipTermsMigration() { return new V3__membership_terms(); }
    @Bean JavaMigration stripeInitialFulfillmentMigration() { return new V6__stripe_initial_fulfillment(); }
}
