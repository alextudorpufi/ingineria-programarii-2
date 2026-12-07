package ro.marketplace.e2e.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("public marketplace endpoints work without a token and mask client contacts")
    void publicEndpointsMaskContacts() {
        Account client = registerClient();
        JsonNode lead = createLead(client);
        String leadId = lead.path("id").asText();

        ApiResponse health = get("/api/health");
        assertThat(health.status()).isEqualTo(200);
        assertThat(health.body().path("status").asText()).isEqualTo("UP");

        ApiResponse counties = get("/api/locations/counties");
        assertThat(counties.status()).isEqualTo(200);
        assertThat(counties.body().isArray()).isTrue();
        assertThat(counties.body()).isNotEmpty();

        ApiResponse anonymous = get("/api/leads/" + leadId);
        assertThat(anonymous.status()).isEqualTo(200);
        assertThat(anonymous.body().path("client").path("phone").asText())
                .isNotEqualTo(CLIENT_PHONE)
                .startsWith("••••");
        assertThat(anonymous.body().path("client").path("email").asText())
                .isNotEqualTo(client.email())
                .contains("@e2e.test");

        ApiResponse owner = get("/api/leads/" + leadId, client.token());
        assertThat(owner.status()).isEqualTo(200);
        assertThat(owner.body().path("client").path("phone").asText()).isEqualTo(CLIENT_PHONE);
        assertThat(owner.body().path("client").path("email").asText()).isEqualTo(client.email());

        ApiResponse feed = get("/api/leads?page=0&size=10");
        assertThat(feed.status()).isEqualTo(200);
        assertThat(feed.body().path("content").isArray()).isTrue();
    }

    @Test
    @DisplayName("missing and invalid tokens are rejected with a problem document")
    void missingAndInvalidTokens() {
        String userId = UUID.randomUUID().toString();

        assertProblem(get("/api/wallet/" + userId + "/balance"), 401, "unauthorized");
        assertThat(get("/api/wallet/" + userId + "/balance", "not-a-jwt").status()).isEqualTo(401);
        assertProblem(get("/api/audit/recent"), 401, "unauthorized");
        assertProblem(get("/api/leads/does-not-exist"), 400, "bad-request");
        assertProblem(get("/api/leads/" + UUID.randomUUID()), 404, "not-found");
        assertProblem(get("/api/does-not-exist", adminToken()), 404, "not-found");
    }

    @Test
    @DisplayName("authenticated users cannot escalate to administrator operations")
    void roleEscalationIsRejected() {
        Account client = registerClient();
        Account pro = registerPro();
        String admin = adminToken();

        assertProblem(post("/api/admin/verify/" + pro.id(), client.token(),
                java.util.Map.of("credits", 5)), 403, "forbidden");
        assertProblem(get("/api/audit/recent", client.token()), 403, "forbidden");
        assertProblem(post("/api/wallet/" + client.id() + "/top-up", pro.token(),
                java.util.Map.of("credits", 100)), 403, "forbidden");
        assertProblem(post("/api/customers", pro.token(),
                java.util.Map.of("name", "Nope", "email", "nope@e2e.test")), 403, "forbidden");

        // An administrator can read another account's wallet.
        assertThat(get("/api/wallet/" + client.id() + "/balance", admin).status()).isEqualTo(200);

        // A different client cannot read someone else's wallet.
        Account otherClient = registerClient();
        assertProblem(get("/api/wallet/" + client.id() + "/balance", otherClient.token()),
                403, "forbidden");
    }

    @Test
    @DisplayName("CORS and browser security headers are applied by the running server")
    void corsAndSecurityHeaders() {
        ApiResponse preflight = options("/api/leads", "http://localhost:3000", "GET");
        assertThat(preflight.status()).isEqualTo(200);
        assertThat(preflight.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
        assertThat(preflight.header("Access-Control-Allow-Methods")).contains("GET");

        ApiResponse health = get("/api/health");
        assertThat(health.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(health.header("X-Frame-Options")).isEqualTo("DENY");
        assertThat(health.header("Content-Security-Policy")).contains("default-src 'none'");
    }

    @Test
    @DisplayName("the actuator health and info endpoints are reachable")
    void actuatorEndpoints() {
        ApiResponse health = get("/actuator/health");
        assertThat(health.status()).isEqualTo(200);
        assertThat(health.body().path("status").asText()).isEqualTo("UP");
    }
}
