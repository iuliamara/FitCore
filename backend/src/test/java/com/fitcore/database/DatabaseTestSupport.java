package com.fitcore.database;

import com.fitcore.FitCoreApplication;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

final class DatabaseTestSupport {
    static final String DEMO_PASSWORD = java.util.UUID.randomUUID().toString();
    static final String ENCODED_PASSWORD = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(10).encode(DEMO_PASSWORD);
    static final String REFERENCE_DATE = "2031-04-05";

    private DatabaseTestSupport() {
    }

    static ConfigurableApplicationContext open(Path directory, String profile, Map<String, String> overrides) {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("spring.profiles.active", profile);
        settings.put("spring.main.banner-mode", "off");
        settings.put("logging.level.root", "ERROR");
        settings.put("fitcore.database.path", directory.resolve("fitcore-" + profile + ".db").toAbsolutePath().toString());
        settings.put("fitcore.database.pool-size", "2");
        settings.put("fitcore.security.bcrypt-strength", "10");
        settings.put("fitcore.demo.password", "");
        settings.put("fitcore.demo.reference-date", REFERENCE_DATE);
        settings.put("fitcore.demo.days", "7");
        settings.putAll(overrides);
        return new SpringApplicationBuilder(FitCoreApplication.class)
                .web(WebApplicationType.NONE).logStartupInfo(false)
                .run(settings.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new));
    }

    static int count(JdbcTemplate jdbc, String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    static String causes(Throwable failure) {
        StringBuilder message = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            message.append(cause.getMessage()).append('\n');
        }
        return message.toString();
    }
}
