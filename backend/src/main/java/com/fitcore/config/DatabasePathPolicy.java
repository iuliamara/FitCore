package com.fitcore.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import org.springframework.core.env.Environment;
import org.sqlite.SQLiteConfig;

public final class DatabasePathPolicy {
    private static final List<String> PROFILES = List.of("dev", "demo", "test");

    private DatabasePathPolicy() {
    }

    public static DatabaseLocation resolve(DatabaseProperties properties, Environment environment) {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) profiles = environment.getDefaultProfiles();
        List<String> selected = Arrays.stream(profiles).filter(PROFILES::contains).toList();
        if (selected.size() != 1 || !selected.get(0).equals(properties.environment())) {
            throw new IllegalStateException("Select exactly one matching database profile: dev, demo or test.");
        }
        if (properties.path() == null || properties.path().isBlank()) {
            throw new IllegalStateException("An absolute FITCORE_DB_PATH is required for this profile.");
        }
        Path path = Path.of(properties.path()).normalize();
        String filename = "fitcore-" + selected.get(0) + ".db";
        if (!path.isAbsolute() || !filename.equals(path.getFileName().toString())) {
            throw new IllegalStateException("FITCORE_DB_PATH must be absolute and end with " + filename
                    + "; historical fitcore.db files are never application targets.");
        }
        if (Files.isSymbolicLink(path)
                || (Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path))) {
            throw new IllegalStateException("The database target must be a regular file, not a symbolic link.");
        }
        return new DatabaseLocation(path, selected.get(0));
    }

    public static DatabaseLocation prepare(DatabaseLocation location, boolean initialize) throws IOException, SQLException {
        Path path = location.path();
        if (!Files.exists(path) || Files.size(path) == 0) {
            if (!initialize) {
                throw new IllegalStateException("Database initialization is disabled and no initialized database exists.");
            }
        } else {
            // Inspect an existing target read-only BEFORE the writable pool or Flyway is created.
            SQLiteConfig readConfig = new SQLiteConfig();
            readConfig.enforceForeignKeys(true);
            try (var connection = DriverManager.getConnection(location.jdbcUrl() + "?mode=ro", readConfig.toProperties());
                 var statement = connection.createStatement()) {
                statement.execute("PRAGMA query_only=ON");
                boolean metadata;
                try (var result = statement.executeQuery("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='fitcore_database_metadata'")) {
                    metadata = result.next() && result.getInt(1) == 1;
                }
                if (!metadata) {
                    try (var result = statement.executeQuery("SELECT count(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) {
                        if (result.next() && result.getInt(1) > 0) {
                            throw new IllegalStateException("Refusing an unversioned existing database; use a fresh profile database. No automatic baseline/import is permitted.");
                        }
                    }
                    if (!initialize) throw new IllegalStateException("Database initialization is disabled.");
                } else {
                    try (var result = statement.executeQuery("SELECT environment FROM fitcore_database_metadata WHERE id=1")) {
                        if (!result.next() || !location.environment().equals(result.getString(1))) {
                            throw new IllegalStateException("Database environment does not match the selected profile; refusing cross-environment reuse.");
                        }
                    }
                }
            }
        }
        Files.createDirectories(path.getParent());
        return new DatabaseLocation(path.getParent().toRealPath().resolve(path.getFileName()), location.environment());
    }
}
