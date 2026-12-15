package ro.marketplace.nonfunctional.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security non-functional tests: abuse resistance that complements the
 * functional authentication checks. They exercise the real filters and the
 * real JWT decoder, but assert attack outcomes (rejection, bounded payloads,
 * safe reflection) rather than business behaviour.
 */
class SecurityHardeningNonFunctionalTest extends AbstractNonFunctionalTest {

    private static final int MAX_REQUEST_BYTES = 2_097_152;

    @Test
    @DisplayName("tampered and unsigned JWTs are rejected before reaching a controller")
    void forgedTokensAreRejected() {
        Account client = registerClient();
        String balancePath = "/api/wallet/" + client.id() + "/balance";

        assertThat(get(balancePath, client.token()).status()).isEqualTo(200);

        String token = client.token();
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'A' ? 'B' : 'A');
        int tamperedStatus = get(balancePath, tampered).status();
        assertThat(tamperedStatus)
                .as("a token with a modified signature is rejected")
                .isEqualTo(401);

        String unsigned = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}")
                + "." + base64Url("{\"sub\":\"" + client.id()
                + "\",\"roles\":[\"ADMIN\"],\"exp\":4102444800}") + ".";
        int unsignedStatus = get(balancePath, unsigned).status();
        assertThat(unsignedStatus)
                .as("an unsigned token is rejected")
                .isEqualTo(401);

        record("security", "forged JWT", "tampered_signature_status", tamperedStatus, "http", 401,
                tamperedStatus == 401, "modified signature");
        record("security", "forged JWT", "unsigned_token_status", unsignedStatus, "http", 401,
                unsignedStatus == 401, "alg=none");
    }

    @Test
    @DisplayName("a request body above the configured cap is rejected with 413")
    void oversizedPayloadIsRejected() {
        String oversizedName = "x".repeat(MAX_REQUEST_BYTES + 100_000);

        Map<String, Object> request = Map.of(
                "email", "oversized-" + java.util.UUID.randomUUID() + "@e2e.test",
                "password", DEFAULT_PASSWORD,
                "name", oversizedName,
                "role", "client",
                "phone", CLIENT_PHONE,
                "companyName", "Oversized Co");

        assertProblem(post("/api/auth/register", request), 413, "payload-too-large");

        record("security", "oversized payload", "payload_bytes",
                oversizedName.length(), "bytes", "> " + MAX_REQUEST_BYTES, true, "declared Content-Length");
        record("security", "oversized payload", "response_status", 413, "http", 413, true,
                "payload-too-large problem");
    }

    @Test
    @DisplayName("hostile query input is treated as data, not SQL")
    void hostileQueryInputIsInert() {
        ApiResponse injectedCategory = get("/api/leads?category=%27%20OR%201%3D1%20--");
        assertThat(injectedCategory.status()).isEqualTo(200);
        assertThat(injectedCategory.body().path("content")).isEmpty();
        assertThat(injectedCategory.body().path("totalElements").asLong()).isZero();

        ApiResponse injectedStatus = get("/api/leads?status=%27%20OR%20%271%27%3D%271");
        assertProblem(injectedStatus, 400, "bad-request");

        record("security", "SQL injection input", "injected_category_matches",
                injectedCategory.body().path("totalElements").asLong(), "rows", 0, true, "treated as data");
        record("security", "SQL injection input", "injected_status_response",
                injectedStatus.status(), "http", 400, injectedStatus.status() == 400, "rejected, not 5xx");
    }

    @Test
    @DisplayName("stored markup is returned as JSON, never executed as HTML")
    void storedMarkupStaysJson() {
        Account client = registerClient();
        String payload = "<script>alert('xss')</script>";

        Map<String, Object> request = leadPayload("instalatii");
        request.put("title", payload);

        ApiResponse created = post("/api/leads", client.token(), request);
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().path("title").asText()).isEqualTo(payload);
        assertThat(created.header("Content-Type"))
                .as("the API must not reflect user markup as HTML")
                .startsWith("application/json");

        JsonNode reloaded = get("/api/leads/" + created.body().path("id").asText()).body();
        assertThat(reloaded.path("title").asText()).isEqualTo(payload);

        record("security", "stored markup", "content_type", created.header("Content-Type"),
                "header", "application/json", created.header("Content-Type").startsWith("application/json"),
                "never reflected as HTML");
        record("security", "stored markup", "payload_round_trip",
                reloaded.path("title").asText().equals(payload), "boolean", true,
                reloaded.path("title").asText().equals(payload), "stored verbatim");
    }

    private static String base64Url(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
