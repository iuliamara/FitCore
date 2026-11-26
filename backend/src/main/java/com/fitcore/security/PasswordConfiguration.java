package com.fitcore.security;

import com.fitcore.database.migration.V2__secure_passwords;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfiguration {
    @Bean
    PasswordEncoder passwordEncoder(@Value("${fitcore.security.bcrypt-strength:12}") int strength) {
        if (strength < 10 || strength > 14) {
            throw new IllegalArgumentException("BCrypt strength must be between 10 and 14");
        }
        return new BCryptPasswordEncoder(strength);
    }

    // No JPA dependencies: Flyway must finish before Hibernate validates the schema.
    @Bean
    JavaMigration securePasswordsMigration(PasswordEncoder encoder) {
        return new V2__secure_passwords(encoder);
    }
}
