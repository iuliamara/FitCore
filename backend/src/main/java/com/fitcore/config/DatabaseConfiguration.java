package com.fitcore.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({DatabaseProperties.class, DemoProperties.class})
public class DatabaseConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(DatabaseConfiguration.class);

    @Bean
    DatabaseLocation databaseLocation(DatabaseProperties properties, DemoProperties demo, Environment environment)
            throws IOException, SQLException {
        if (!"validate".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))) {
            throw new IllegalStateException("FitCore requires Hibernate ddl-auto=validate; schema changes belong in migrations.");
        }
        if (!properties.foreignKeys()) {
            throw new IllegalStateException("SQLite foreign-key enforcement cannot be disabled.");
        }
        DatabaseLocation location = DatabasePathPolicy.resolve(properties, environment);
        if (demo.enabled() && (!"demo".equals(location.environment())
                || !Arrays.asList(environment.getActiveProfiles()).contains("demo"))) {
            throw new IllegalStateException("Demo initialization requires the explicit demo profile.");
        }
        location = DatabasePathPolicy.prepare(location, properties.initialize());
        LOG.info("FitCore {} database: {}", location.environment(), location.path());
        return location;
    }

    @Bean(destroyMethod = "close")
    HikariDataSource dataSource(DatabaseLocation location, DatabaseProperties properties) {
        if (properties.busyTimeoutMs() < 0 || properties.poolSize() < 1 || properties.poolSize() > 8) {
            throw new IllegalStateException("Use a nonnegative busy timeout and a pool size between 1 and 8.");
        }
        String journal = properties.journalMode().toUpperCase(Locale.ROOT);
        String synchronous = properties.synchronous().toUpperCase(Locale.ROOT);
        if (!Arrays.asList("WAL", "DELETE").contains(journal)
                || !Arrays.asList("NORMAL", "FULL").contains(synchronous)) {
            throw new IllegalStateException("Use WAL/DELETE journal mode and NORMAL/FULL synchronous mode.");
        }
        SQLiteConfig sqlite = new SQLiteConfig();
        sqlite.enforceForeignKeys(true);
        sqlite.setBusyTimeout(properties.busyTimeoutMs());
        sqlite.setJournalMode(SQLiteConfig.JournalMode.valueOf(journal));
        sqlite.setSynchronous(SQLiteConfig.SynchronousMode.valueOf(synchronous));
        sqlite.setDateClass("INTEGER");
        sqlite.setDatePrecision("MILLISECONDS");
        SQLiteDataSource source = new SQLiteDataSource(sqlite);
        source.setUrl(location.jdbcUrl());
        HikariConfig pool = new HikariConfig();
        pool.setDataSource(source);
        pool.setPoolName("fitcore-" + location.environment());
        pool.setMaximumPoolSize(properties.poolSize());
        pool.setMinimumIdle(1);
        pool.setConnectionTimeout(properties.connectionTimeoutMs());
        HikariDataSource dataSource = new HikariDataSource(pool);
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var result = statement.executeQuery("PRAGMA foreign_keys")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new IllegalStateException("SQLite foreign-key enforcement is not active.");
            }
            LOG.info("SQLite foreign_keys=ON; configured on every pooled connection.");
        } catch (SQLException | RuntimeException failure) {
            dataSource.close();
            throw new IllegalStateException("Cannot verify SQLite connection integrity settings.", failure);
        }
        return dataSource;
    }

    @Bean
    Clock demoClock(DemoProperties properties) {
        ZoneId zone = ZoneId.of(properties.zone());
        return properties.referenceDate() == null || properties.referenceDate().isBlank()
                ? Clock.system(zone)
                : Clock.fixed(LocalDate.parse(properties.referenceDate()).atStartOfDay(zone).toInstant(), zone);
    }
}
