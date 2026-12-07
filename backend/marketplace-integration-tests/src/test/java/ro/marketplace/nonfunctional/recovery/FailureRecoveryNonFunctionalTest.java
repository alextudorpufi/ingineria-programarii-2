package ro.marketplace.nonfunctional.recovery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Recovery test: drives the application into failure, then proves the service
 * is still healthy and that a later legitimate operation succeeds. The failed
 * transactions must be fully rolled back, leaving no partial claim or ledger
 * entry behind.
 */
class FailureRecoveryNonFunctionalTest extends AbstractNonFunctionalTest {

    @Test
    @DisplayName("failed claims roll back completely and the service recovers for a retry")
    void failedClaimsRollBackAndServiceRecovers() {
        Account client = registerClient();
        Account professional = registerPro();
        verifyProfessional(professional, 10); // Not enough for the 20-credit lead below.

        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();
        int price = lead.path("leadPrice").asInt();
        assertThat(price).isGreaterThan(10);

        List<Sample> failures = runConcurrently(8, 8, i -> claim(lead, professional));

        assertThat(failures).allSatisfy(sample ->
                assertThat(sample.response().status())
                        .as("every attempt is rejected while funds are missing: %s",
                                sample.response().raw())
                        .isEqualTo(409));

        // Nothing from the rejected transactions may survive.
        assertThat(balance(professional)).isEqualTo(10);
        assertThat(get("/api/leads/" + leadId).body().path("claimedPros")).isEmpty();
        assertThat(countWhere(transactions(professional), "type", "lead_purchase")).isZero();

        // The service is still healthy and the same professional can succeed
        // once an administrator adds credits.
        assertThat(get("/api/health").status()).isEqualTo(200);
        assertThat(post("/api/wallet/" + professional.id() + "/top-up", adminToken(),
                Map.of("credits", 30, "description", "Recovery top-up")).status()).isEqualTo(201);

        ApiResponse retry = claim(lead, professional);
        assertThat(retry.status()).as("recovered claim: %s", retry.raw()).isEqualTo(201);
        assertThat(balance(professional)).isEqualTo(40 - price);
        assertThat(get("/api/leads/" + leadId).body().path("claimedPros")).hasSize(1);
        assertThat(countWhere(transactions(professional), "type", "lead_purchase")).isEqualTo(1);

        record("recovery", "insufficient-credit claim burst", "rejected_claims", failures.size(),
                "claims", failures.size(), true, "all rolled back");
        record("recovery", "insufficient-credit claim burst", "balance_after_rollback", 10,
                "credits", 10, true, "no partial debit");
        record("recovery", "insufficient-credit claim burst", "ledger_purchase_rows", 0,
                "rows", 0, true, "no partial ledger entry");
        record("recovery", "insufficient-credit claim burst", "recovered_claim_status",
                retry.status(), "http", 201, retry.status() == 201, "top-up then retry");
    }

    @Test
    @DisplayName("a burst of invalid requests never produces a 5xx and the service keeps working")
    void invalidRequestBurstDoesNotBreakTheService() {
        Account client = registerClient();

        List<Sample> invalid = runConcurrently(40, 12,
                i -> post("/api/leads", client.token(), Map.of("title", "")));

        assertThat(invalid).allSatisfy(sample ->
                assertThat(sample.response().status())
                        .as("client errors must not become server errors: %s", sample.response().raw())
                        .isEqualTo(400));

        assertThat(get("/api/health").status()).isEqualTo(200);
        assertThat(get("/api/health").body().path("status").asText()).isEqualTo("UP");

        JsonNode lead = createLead(client, "instalatii");
        assertThat(get("/api/leads/" + lead.path("id").asText()).status()).isEqualTo(200);

        long serverErrors = invalid.stream()
                .filter(sample -> sample.response().status() >= 500)
                .count();
        record("recovery", "invalid-input burst", "requests", invalid.size(), "requests", invalid.size(),
                true, "12 concurrent clients");
        record("recovery", "invalid-input burst", "server_errors", serverErrors, "responses", 0,
                serverErrors == 0, "no 5xx");
        record("recovery", "post-burst health", "health_status",
                get("/api/health").status(), "http", 200, true, "service still serving");
    }

    private static long countWhere(JsonNode array, String field, String value) {
        long count = 0;
        for (JsonNode node : array) {
            if (value.equals(node.path(field).asText())) {
                count++;
            }
        }
        return count;
    }
}
