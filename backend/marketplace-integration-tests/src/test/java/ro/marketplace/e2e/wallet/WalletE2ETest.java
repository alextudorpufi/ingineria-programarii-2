package ro.marketplace.e2e.wallet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WalletE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("administrator verification grants welcome credits and writes a bonus ledger row")
    void verificationGrantsWelcomeCredits() {
        Account pro = registerPro();

        verifyProfessional(pro, 20);

        assertThat(balance(pro)).isEqualTo(20);

        JsonNode ledger = transactions(pro);
        assertThat(ledger.isArray()).isTrue();
        JsonNode bonus = firstWhere(ledger, "type", "bonus");
        assertThat(bonus).isNotNull();
        assertThat(bonus.path("amount").asInt()).isEqualTo(20);
        assertThat(bonus.path("balanceAfter").asInt()).isEqualTo(20);
        assertThat(bonus.path("userId").asText()).isEqualTo(pro.id().toString());

        JsonNode audit = get("/api/audit/recent?limit=200", adminToken()).body();
        assertThat(containsEntityAction(audit, "User", pro.id().toString(), "VERIFY_PROFESSIONAL"))
                .as("verification must be recorded in the audit trail")
                .isTrue();
    }

    @Test
    @DisplayName("an administrator top-up reaches the balance and appears in the ledger")
    void adminTopUpCredits() {
        Account client = registerClient();

        ApiResponse topUp = post("/api/wallet/" + client.id() + "/top-up", adminToken(),
                Map.of("credits", 50, "description", "E2E top-up"));
        assertThat(topUp.status()).isEqualTo(201);
        assertThat(topUp.body().path("type").asText()).isEqualTo("top_up");
        assertThat(topUp.body().path("amount").asInt()).isEqualTo(50);
        assertThat(topUp.body().path("balanceAfter").asInt()).isEqualTo(50);

        assertThat(balance(client)).isEqualTo(50);

        JsonNode ledger = transactions(client);
        JsonNode entry = firstWhere(ledger, "type", "top_up");
        assertThat(entry).isNotNull();
        assertThat(entry.path("description").asText()).isEqualTo("E2E top-up");
    }

    @Test
    @DisplayName("verification rules reject clients, duplicate approvals, and excessive grants")
    void verificationRules() {
        Account client = registerClient();
        Account pro = registerPro();

        assertProblem(post("/api/admin/verify/" + client.id(), adminToken(),
                Map.of("credits", 5)), 422, "validation");

        verifyProfessional(pro, 5);
        assertProblem(post("/api/admin/verify/" + pro.id(), adminToken(),
                Map.of("credits", 5)), 409, "conflict");

        Account secondPro = registerPro();
        assertProblem(post("/api/admin/verify/" + secondPro.id(), adminToken(),
                Map.of("credits", 31)), 400, "validation");
    }

    @Test
    @DisplayName("wallet reads are scoped to the owner or an administrator")
    void walletAccessScope() {
        Account owner = registerClient();
        Account stranger = registerClient();

        assertProblem(get("/api/wallet/" + owner.id() + "/balance", stranger.token()),
                403, "forbidden");
        assertThat(get("/api/wallet/" + owner.id() + "/balance", owner.token()).status()).isEqualTo(200);
        assertThat(get("/api/wallet/" + owner.id() + "/balance", adminToken()).status()).isEqualTo(200);

        assertProblem(get("/api/wallet/" + java.util.UUID.randomUUID() + "/balance", adminToken()),
                404, "not-found");
    }

    private static JsonNode firstWhere(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (value.equals(node.path(field).asText())) {
                return node;
            }
        }
        return null;
    }

    private static boolean containsEntityAction(JsonNode array, String entityName,
                                                String entityId, String action) {
        for (JsonNode node : array) {
            if (entityName.equals(node.path("entityName").asText())
                    && entityId.equals(node.path("entityId").asText())
                    && action.equals(node.path("action").asText())) {
                return true;
            }
        }
        return false;
    }
}
