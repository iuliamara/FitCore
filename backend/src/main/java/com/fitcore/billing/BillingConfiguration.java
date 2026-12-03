package com.fitcore.billing;
import com.fitcore.database.migration.V4__stripe_checkout;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(StripeSettings.class)
public class BillingConfiguration {
    @Bean JavaMigration stripeMigration() { return new V4__stripe_checkout(); }
}
