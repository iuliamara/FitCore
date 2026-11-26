package com.fitcore.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class DatabasePathPolicyTest {
    @TempDir Path temporary;

    private DatabaseProperties properties(String profile, Path path, boolean initialize) {
        return new DatabaseProperties(profile, path.toString(), initialize, true, 5000, 30000, 1, "WAL", "NORMAL");
    }

    private MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }

    @Test
    void absolutePathIsExplicitAndDoesNotUseWorkingDirectory() {
        Path target = temporary.resolve("nested").resolve("..").resolve("fitcore-test.db");
        assertEquals(temporary.resolve("fitcore-test.db"),
                DatabasePathPolicy.resolve(properties("test", target, true), environment("test")).path());
    }

    @Test
    void relativeAndMissingPathsAreRejectedBeforeOpeningAFile() {
        assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.resolve(properties("test", Path.of("fitcore-test.db"), true), environment("test")));
        assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.resolve(properties("test", Path.of(""), true), environment("test")));
    }

    @Test
    void bothHistoricalLocationsAreRejectedWithoutAccessingTheirContents() throws Exception {
        Path backend = Files.createDirectory(temporary.resolve("backend"));
        for (Path historical : List.of(temporary.resolve("fitcore.db"), backend.resolve("fitcore.db"))) {
            byte[] sentinel = "historical fixture - never opened as SQLite".getBytes();
            Files.write(historical, sentinel);
            for (String profile : List.of("dev", "demo", "test")) {
                assertThrows(IllegalStateException.class,
                        () -> DatabasePathPolicy.resolve(properties(profile, historical, true), environment(profile)));
            }
            assertArrayEquals(sentinel, Files.readAllBytes(historical));
            assertFalse(Files.exists(Path.of(historical + "-wal")));
            assertFalse(Files.exists(Path.of(historical + "-shm")));
        }
    }

    @Test
    void profilesCannotSelectEachOthersFilenamesOrRunTogether() {
        Path target = temporary.resolve("fitcore-demo.db");
        assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.resolve(properties("test", target, true), environment("test")));
        assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.resolve(properties("demo", target, true), environment("dev", "demo")));
        assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.resolve(properties("dev", temporary.resolve("fitcore-dev.db"), true), environment("test")));
    }

    @Test
    void disabledInitializationDoesNotCreateDirectoriesOrFiles() {
        Path target = temporary.resolve("absent").resolve("fitcore-test.db");
        DatabaseLocation location = DatabasePathPolicy.resolve(properties("test", target, false), environment("test"));
        assertThrows(IllegalStateException.class, () -> DatabasePathPolicy.prepare(location, false));
        assertFalse(Files.exists(target.getParent()));
    }

    @Test
    void unversionedExistingDatabaseIsInspectedReadOnlyAndRejected() throws Exception {
        Path target = temporary.resolve("fitcore-test.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + target);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE legacy_data (value TEXT)");
            statement.execute("INSERT INTO legacy_data VALUES ('preserve this synthetic fixture')");
        }
        byte[] before = Files.readAllBytes(target);
        DatabaseLocation location = DatabasePathPolicy.resolve(properties("test", target, true), environment("test"));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> DatabasePathPolicy.prepare(location, true));
        assertTrue(failure.getMessage().contains("unversioned"));
        assertArrayEquals(before, Files.readAllBytes(target));
    }

    @Test
    void environmentMarkerPreventsRenamedCrossProfileDatabaseReuse() throws Exception {
        Path target = temporary.resolve("fitcore-test.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + target);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE fitcore_database_metadata (id INTEGER PRIMARY KEY, environment TEXT)");
            statement.execute("INSERT INTO fitcore_database_metadata VALUES (1, 'demo')");
        }
        byte[] before = Files.readAllBytes(target);
        assertThrows(IllegalStateException.class, () -> DatabasePathPolicy.prepare(
                DatabasePathPolicy.resolve(properties("test", target, true), environment("test")), true));
        assertArrayEquals(before, Files.readAllBytes(target));
    }

    @Test
    void demoInitializationRequiresAnExplicitActiveProfile() {
        var environment = new MockEnvironment().withProperty("spring.jpa.hibernate.ddl-auto", "validate");
        environment.setDefaultProfiles("demo");
        var demo = new DemoProperties(true, "disposable-fixture", "", 7, "UTC");
        assertThrows(IllegalStateException.class, () -> new DatabaseConfiguration().databaseLocation(
                properties("demo", temporary.resolve("fitcore-demo.db"), true), demo, environment));
        assertFalse(Files.exists(temporary.resolve("fitcore-demo.db")));
    }

    @Test
    void foreignKeysAndSchemaValidationCannotBeSilentlyDisabled() {
        DatabaseConfiguration configuration = new DatabaseConfiguration();
        var demo = new DemoProperties(false, "", "", 7, "UTC");
        var environment = environment("test").withProperty("spring.jpa.hibernate.ddl-auto", "update");
        assertThrows(IllegalStateException.class, () -> configuration.databaseLocation(
                properties("test", temporary.resolve("fitcore-test.db"), true), demo, environment));
        var noForeignKeys = new DatabaseProperties("test", temporary.resolve("fitcore-test.db").toString(),
                true, false, 5000, 30000, 1, "WAL", "NORMAL");
        environment.setProperty("spring.jpa.hibernate.ddl-auto", "validate");
        assertThrows(IllegalStateException.class,
                () -> configuration.databaseLocation(noForeignKeys, demo, environment));
        assertFalse(Files.exists(temporary.resolve("fitcore-test.db")));
    }
}
