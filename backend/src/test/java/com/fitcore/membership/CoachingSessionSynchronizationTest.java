package com.fitcore.membership;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CoachingSessionSynchronizationTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Path DIRECTORY = directory();
    @LocalServerPort int port;
    @Autowired ObjectMapper json;

    @DynamicPropertySource static void settings(DynamicPropertyRegistry properties) {
        properties.add("fitcore.database.path", () -> DIRECTORY.resolve("fitcore-demo.db").toString());
        properties.add("fitcore.demo.password", () -> PASSWORD);
        properties.add("fitcore.demo.days", () -> "1");
        properties.add("fitcore.demo.reference-date", () -> "2031-04-05");
        properties.add("fitcore.security.bcrypt-strength", () -> "10");
    }

    @Test void decisionsReachTheMemberAndCompetingTrainerAcrossIndependentCookieSessions() throws Exception {
        try (var member = login("member.active"); var first = login("trainer.one");
                var second = login("trainer.two"); var unrelated = login("member.basic");
                var memberStream = member.stream("/api/abonamente/tipuri/events");
                var firstStream = first.stream("/api/events"); var secondStream = second.stream("/api/events");
                var unrelatedStream = unrelated.stream("/api/abonamente/tipuri/events")) {
            long firstId = member.send("POST", "/api/colaborari/solicita", Map.of("trainerId", 1)).get("id").asLong();
            memberStream.expect("coaching-changed"); firstStream.expect("coaching-changed");
            long secondId = member.send("POST", "/api/colaborari/solicita", Map.of("trainerId", 2)).get("id").asLong();
            memberStream.expect("coaching-changed"); secondStream.expect("coaching-changed");
            second.send("PUT", "/api/colaborari/" + secondId + "/accept", null);
            memberStream.expect("coaching-changed"); firstStream.expect("coaching-changed"); secondStream.expect("coaching-changed");
            assertEquals(2, member.send("GET", "/api/colaborari/activ/3", null).get("trainerId").asLong());
            assertFalse(first.send("GET", "/api/colaborari/trainer/1/pending", null).findValues("id").stream()
                    .anyMatch(id -> id.asLong() == firstId));
            second.send("PUT", "/api/colaborari/" + secondId + "/reject", null);
            memberStream.expect("coaching-changed"); secondStream.expect("coaching-changed");
            assertTrue(member.send("GET", "/api/colaborari/activ/3", null).isMissingNode());
            assertTrue(unrelatedStream.events.isEmpty(), "Unrelated authenticated sessions must not receive private events");
        }
    }

    private Session login(String account) throws Exception {
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
        var session = new Session(client);
        session.csrf = session.send("GET", "/api/auth/csrf", null);
        session.send("POST", "/api/auth/login", Map.of("email", account + "@example.test", "password", PASSWORD));
        session.csrf = session.send("GET", "/api/auth/csrf", null);
        return session;
    }

    private final class Session implements AutoCloseable {
        private final HttpClient client;
        private JsonNode csrf;
        private Session(HttpClient client) { this.client = client; }
        JsonNode send(String method, String path, Object body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
            if (csrf != null) request.header(csrf.get("headerName").asText(), csrf.get("token").asText());
            request.header("Content-Type", "application/json");
            request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            return response.body().isEmpty() ? json.missingNode() : json.readTree(response.body());
        }
        Stream stream(String path) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            assertEquals(200, response.statusCode());
            return new Stream(response.body());
        }
        @Override public void close() { client.shutdownNow(); }
    }

    private static final class Stream implements AutoCloseable {
        private final InputStream input;
        private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        private final java.util.concurrent.ExecutorService reader = Executors.newSingleThreadExecutor();
        Stream(InputStream input) {
            this.input = input;
            reader.submit(() -> {
                try (var lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = lines.readLine()) != null) {
                        if (line.startsWith("event:")) events.add(line.substring(6).strip());
                    }
                } catch (IOException ignored) { /* Closing an SSE stream interrupts its reader. */ }
            });
        }
        void expect(String event) throws InterruptedException { assertEquals(event, events.poll(5, TimeUnit.SECONDS)); }
        @Override public void close() throws IOException { input.close(); reader.shutdownNow(); }
    }

    private static Path directory() {
        try { return Files.createTempDirectory("fitcore-coaching-sessions-"); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
}
