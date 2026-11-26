package com.fitcore.security;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** Explicit offline maintenance for local supported databases, never an HTTP endpoint. */
@Component
@Profile({"dev", "demo"})
@ConditionalOnProperty(name = "fitcore.security.local-reset.enabled", havingValue = "true")
public class LocalPasswordReset implements ApplicationRunner {
    private final ConfigurableApplicationContext context;
    private final Environment environment;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transaction;
    public LocalPasswordReset(ConfigurableApplicationContext context, Environment environment, JdbcTemplate jdbc,
            PasswordEncoder encoder, PlatformTransactionManager manager) {
        this.context = context; this.environment = environment; this.jdbc = jdbc; this.encoder = encoder;
        transaction = new TransactionTemplate(manager);
    }
    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext || environment.getProperty("fitcore.demo.enabled", Boolean.class, false)) {
            throw new IllegalStateException("Local reset requires web-application-type=none and demo initialization disabled");
        }
        String email = environment.getProperty("FITCORE_RESET_EMAIL", "").strip().toLowerCase(Locale.ROOT);
        String password = environment.getProperty("FITCORE_RESET_PASSWORD", "");
        if (email.isBlank() || password.isBlank() || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Supply FITCORE_RESET_EMAIL and FITCORE_RESET_PASSWORD (12 characters minimum, 72 UTF-8 bytes maximum)");
        }
        transaction.executeWithoutResult(status -> {
            int changed = jdbc.update("UPDATE users SET parola=?, password_encoding='BCRYPT', password_reset_required=0 WHERE email=? COLLATE NOCASE",
                    encoder.encode(password), email);
            if (changed != 1) throw new IllegalStateException("Local reset target must be one existing account");
        });
        context.close();
    }
}
