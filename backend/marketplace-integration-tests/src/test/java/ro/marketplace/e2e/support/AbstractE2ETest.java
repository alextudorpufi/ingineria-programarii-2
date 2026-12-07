package ro.marketplace.e2e.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.EnabledIf;
import org.testcontainers.junit.jupiter.Testcontainers;
import ro.marketplace.BackendApplication;
import ro.marketplace.domain.port.PasswordHasher;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base class for the end-to-end suite.
 *
 * <p>It boots the real Spring application on a random port with a real
 * PostgreSQL database and talks to it exclusively over HTTP. No controller,
 * service, or repository is mocked or invoked directly: each assertion is about
 * the observable API contract.</p>
 */
@SpringBootTest(classes = BackendApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf(expression = "#{T(ro.marketplace.e2e.support.E2EDatabase).dockerAvailable()}",
        loadContext = false)
public abstract class AbstractE2ETest {

    protected static final String ADMIN_EMAIL = "admin-e2e@marketplace.test";
    protected static final String ADMIN_PASSWORD = "Admin1234!";
    protected static final String DEFAULT_PASSWORD = "Passw0rd!23";
    protected static final String CLIENT_PHONE = "+40712345678";

    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static volatile boolean adminSeeded;

    @LocalServerPort
    private int port;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordHasher passwordHasher;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", E2EDatabase::jdbcUrl);
        registry.add("spring.datasource.username", E2EDatabase::username);
        registry.add("spring.datasource.password", E2EDatabase::password);
    }

    @BeforeEach
    void verifyInfrastructure() {
        assertThat(E2EDatabase.dockerAvailable())
                .as("Docker is required for the end-to-end suite")
                .isTrue();
    }

    // ---------------------------------------------------------------------
    // HTTP helpers
    // ---------------------------------------------------------------------

    protected ApiResponse get(String path) {
        return send("GET", path, null, null, Map.of());
    }

    protected ApiResponse get(String path, String token) {
        return send("GET", path, token, null, Map.of());
    }

    protected ApiResponse post(String path, Object body) {
        return send("POST", path, null, body, Map.of());
    }

    protected ApiResponse post(String path, String token, Object body) {
        return send("POST", path, token, body, Map.of());
    }

    protected ApiResponse post(String path, String token, Object body, Map<String, String> headers) {
        return send("POST", path, token, body, headers);
    }

    protected ApiResponse put(String path, String token, Object body) {
        return send("PUT", path, token, body, Map.of());
    }

    protected ApiResponse delete(String path, String token) {
        return send("DELETE", path, token, null, Map.of());
    }

    protected ApiResponse options(String path, String origin, String method) {
        return send("OPTIONS", path, null, null, Map.of(
                "Origin", origin,
                "Access-Control-Request-Method", method));
    }

    protected ApiResponse send(String method, String path, String token, Object body,
                               Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                    .timeout(Duration.ofSeconds(60))
                    .header("Accept", "application/json, application/problem+json");
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            headers.forEach(builder::header);

            String payload = body == null ? null : objectMapper.writeValueAsString(body);
            if (payload == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
            }

            HttpResponse<String> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String raw = response.body();
            JsonNode json = raw == null || raw.isBlank() ? null : objectMapper.readTree(raw);
            return new ApiResponse(response.statusCode(), json, response.headers(), raw);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling " + method + " " + path, ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to call " + method + " " + path, ex);
        }
    }

    protected String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    // ---------------------------------------------------------------------
    // Domain-fixture helpers
    // ---------------------------------------------------------------------

    protected record Account(UUID id, String email, String password, String role, String token) {
    }

    protected Account registerClient() {
        return register("client");
    }

    protected Account registerPro() {
        return register("pro");
    }

    protected Account register(String role) {
        String email = role + "-" + UUID.randomUUID() + "@e2e.test";
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("email", email);
        request.put("password", DEFAULT_PASSWORD);
        request.put("name", "E2E " + role);
        request.put("role", role);
        request.put("phone", CLIENT_PHONE);
        request.put("companyName", "E2E Co");

        ApiResponse response = post("/api/auth/register", request);
        assertThat(response.status())
                .as("registration should succeed: %s", response.raw())
                .isEqualTo(201);
        JsonNode body = response.body();
        return new Account(
                UUID.fromString(body.path("user").path("id").asText()),
                email,
                DEFAULT_PASSWORD,
                role,
                body.path("token").asText());
    }

    protected String login(String email, String password) {
        ApiResponse response = post("/api/auth/login", Map.of("email", email, "password", password));
        assertThat(response.status())
                .as("login should succeed: %s", response.raw())
                .isEqualTo(200);
        return response.body().path("token").asText();
    }

    protected String adminToken() {
        ensureAdmin();
        return login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    private void ensureAdmin() {
        if (adminSeeded) {
            return;
        }
        synchronized (AbstractE2ETest.class) {
            if (adminSeeded) {
                return;
            }
            jdbcTemplate.update("""
                    INSERT INTO users (id, email, password_hash, role, name, pro_verified)
                    VALUES (?, ?, ?, 'admin', 'E2E Administrator', FALSE)
                    ON CONFLICT (id) DO NOTHING
                    """, ADMIN_ID, ADMIN_EMAIL, passwordHasher.encode(ADMIN_PASSWORD));
            adminSeeded = true;
        }
    }

    protected JsonNode createLead(Account client) {
        return createLead(client, "instalatii");
    }

    protected Map<String, Object> leadPayload(String categoryId) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("title", "E2E lead " + UUID.randomUUID());
        request.put("categoryId", categoryId);
        request.put("subcategory", "Instalații");
        request.put("description", "Integration test lead created through the public API.");
        request.put("location", "Iași");
        request.put("budgetMin", 100);
        request.put("budgetMax", 500);
        request.put("budgetCurrency", "RON");
        request.put("budgetIsNegotiable", true);
        request.put("budgetIsConfirmed", true);
        request.put("timeline", "2 săptămâni");
        request.put("clientCity", "Iași");
        request.put("workMode", "REMOTE");
        request.put("requiredCapabilities", List.of("electrical"));
        request.put("preferredCapabilities", List.of("HVAC"));
        return request;
    }

    protected JsonNode createLead(Account client, String categoryId) {
        Map<String, Object> request = leadPayload(categoryId);

        ApiResponse response = post("/api/leads", client.token(), request);
        assertThat(response.status())
                .as("lead creation should succeed: %s", response.raw())
                .isEqualTo(201);
        return response.body();
    }

    protected void verifyProfessional(Account pro, int credits) {
        ApiResponse response = post("/api/admin/verify/" + pro.id(), adminToken(),
                Map.of("credits", credits));
        assertThat(response.status())
                .as("professional verification should succeed: %s", response.raw())
                .isEqualTo(200);
        assertThat(response.body().path("proVerified").asBoolean()).isTrue();
    }

    protected ApiResponse claim(JsonNode lead, Account pro) {
        return post("/api/leads/" + lead.path("id").asText() + "/claim", pro.token(), null);
    }

    protected int balance(Account account) {
        ApiResponse response = get("/api/wallet/" + account.id() + "/balance", account.token());
        assertThat(response.status())
                .as("balance read should succeed: %s", response.raw())
                .isEqualTo(200);
        return response.body().path("creditsBalance").asInt();
    }

    protected JsonNode transactions(Account account) {
        ApiResponse response = get("/api/wallet/" + account.id() + "/transactions", account.token());
        assertThat(response.status())
                .as("transaction read should succeed: %s", response.raw())
                .isEqualTo(200);
        return response.body();
    }

    protected static void assertProblem(ApiResponse response, int status, String typeSuffix) {
        assertThat(response.status())
                .as("expected HTTP %s but got %s: %s", status, response.status(), response.raw())
                .isEqualTo(status);
        assertThat(response.body()).isNotNull();
        assertThat(response.body().path("type").asText())
                .as("problem type for %s", response.raw())
                .endsWith("/" + typeSuffix);
    }

    protected record ApiResponse(int status, JsonNode body, java.net.http.HttpHeaders headers, String raw) {

        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }
}
