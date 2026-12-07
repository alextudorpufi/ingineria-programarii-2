package ro.marketplace.e2e.lead;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeadMarketplaceE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("server policy sets the price, capacity, status, and contact snapshot on a new lead")
    void serverPolicyOnLeadCreation() {
        Account client = registerClient();

        JsonNode created = createLead(client, "it-software");

        assertThat(created.path("leadPrice").asInt()).isEqualTo(35);
        assertThat(created.path("maxPros").asInt()).isEqualTo(4);
        assertThat(created.path("status").asText()).isEqualTo("validat");
        assertThat(created.path("workMode").asText()).isEqualTo("REMOTE");
        assertThat(created.path("client").path("name").asText()).isEqualTo("E2E client");
        assertThat(created.path("client").path("phone").asText()).isEqualTo(CLIENT_PHONE);
        assertThat(created.path("client").path("email").asText()).isEqualTo(client.email());
        assertThat(created.path("requiredCapabilities").get(0).asText()).isEqualTo("electrical");
        assertThat(created.path("leadPassport").path("completenessScore").asInt()).isEqualTo(100);
        assertThat(created.path("leadPassport").path("coherenceStatus").asText()).isEqualTo("Complet");
    }

    @Test
    @DisplayName("a verified professional claims a lead, is debited once, and sees full contact details")
    void claimDebitsCreditsAndUnlocksContact() {
        Account client = registerClient();
        Account pro = registerPro();
        verifyProfessional(pro, 30);
        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();

        ApiResponse claim = claim(lead, pro);
        assertThat(claim.status()).isEqualTo(201);
        assertThat(claim.body().path("proId").asText()).isEqualTo(pro.id().toString());
        assertThat(claim.body().path("proName").asText()).isEqualTo("E2E pro");

        assertThat(balance(pro)).isEqualTo(10);

        JsonNode reloaded = get("/api/leads/" + leadId, pro.token()).body();
        assertThat(reloaded.path("claimedPros")).hasSize(1);
        assertThat(reloaded.path("claimedPros").get(0).path("proId").asText())
                .isEqualTo(pro.id().toString());
        assertThat(reloaded.path("client").path("phone").asText()).isEqualTo(CLIENT_PHONE);
        assertThat(reloaded.path("client").path("email").asText()).isEqualTo(client.email());

        JsonNode ledger = transactions(pro);
        assertThat(firstWhere(ledger, "type", "lead_purchase").path("amount").asInt()).isEqualTo(-20);
        assertThat(firstWhere(ledger, "type", "lead_purchase").path("leadId").asText())
                .isEqualTo(leadId);

        assertProblem(claim(lead, pro), 409, "conflict");
        assertThat(balance(pro)).isEqualTo(10);
    }

    @Test
    @DisplayName("claiming checks verification, available credits, and lead state")
    void claimGuards() {
        Account client = registerClient();
        Account unverifiedPro = registerPro();
        JsonNode unpaidLead = createLead(client, "instalatii");

        assertProblem(claim(unpaidLead, unverifiedPro), 409, "conflict");

        Account poorPro = registerPro();
        verifyProfessional(poorPro, 10);
        JsonNode expensiveLead = createLead(client, "it-software");
        assertProblem(claim(expensiveLead, poorPro), 409, "conflict");
        assertThat(balance(poorPro)).isEqualTo(10);
        assertThat(get("/api/leads/" + expensiveLead.path("id").asText()).body()
                .path("status").asText()).isEqualTo("validat");

        Account verifiedPro = registerPro();
        verifyProfessional(verifiedPro, 30);
        JsonNode closedLead = createLead(client, "instalatii");
        assertThat(post("/api/leads/" + closedLead.path("id").asText() + "/close",
                adminToken(), null).status()).isEqualTo(200);

        assertProblem(claim(closedLead, verifiedPro), 409, "conflict");
        assertThat(balance(verifiedPro)).isEqualTo(30);
    }

    @Test
    @DisplayName("administrators close leads and a closed lead is final")
    void administratorClosesLead() {
        Account client = registerClient();
        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();

        ApiResponse close = post("/api/leads/" + leadId + "/close", adminToken(), null);
        assertThat(close.status()).isEqualTo(200);
        assertThat(close.body().path("status").asText()).isEqualTo("finalizat");

        ApiResponse publicRead = get("/api/leads/" + leadId);
        assertThat(publicRead.body().path("status").asText()).isEqualTo("finalizat");

        assertProblem(post("/api/leads/" + leadId + "/close", client.token(), null),
                403, "forbidden");
    }

    @Test
    @DisplayName("lead creation validates budgets, categories, and authentication")
    void creationValidation() {
        Account client = registerClient();

        Map<String, Object> invalidBudget = baseLeadRequest();
        invalidBudget.put("budgetMin", 500);
        invalidBudget.put("budgetMax", 100);

        ApiResponse badBudget = post("/api/leads", client.token(), invalidBudget);
        assertProblem(badBudget, 400, "validation");
        assertThat(badBudget.body().path("invalidParams").has("budgetConsistent")).isTrue();

        assertProblem(post("/api/leads", client.token(), baseLeadRequest("unknown-category")),
                422, "validation");

        assertProblem(post("/api/leads", baseLeadRequest("instalatii")), 401, "unauthorized");

        Account pro = registerPro();
        assertProblem(post("/api/leads", pro.token(), baseLeadRequest("instalatii")),
                403, "forbidden");
    }

    @Test
    @DisplayName("the public lead feed filters by category and rejects unknown status filters")
    void leadFeedFilters() {
        Account client = registerClient();
        JsonNode lead = createLead(client, "marketing");

        ApiResponse filtered = get("/api/leads?category=marketing&page=0&size=5");
        assertThat(filtered.status()).isEqualTo(200);
        assertThat(filtered.body().path("content")).isNotEmpty();
        assertThat(containsId(filtered.body().path("content"), lead.path("id").asText())).isTrue();

        ApiResponse byStatus = get("/api/leads?status=validat&page=0&size=5");
        assertThat(byStatus.status()).isEqualTo(200);
        assertThat(byStatus.body().path("totalElements").asLong()).isPositive();

        assertProblem(get("/api/leads?status=not-a-status"), 400, "bad-request");
    }

    private static Map<String, Object> baseLeadRequest() {
        return baseLeadRequest("instalatii");
    }

    private static Map<String, Object> baseLeadRequest(String categoryId) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("title", "Validation lead " + java.util.UUID.randomUUID());
        request.put("categoryId", categoryId);
        request.put("subcategory", "Instalații");
        request.put("description", "Validation request.");
        request.put("location", "Iași");
        request.put("budgetMin", 100);
        request.put("budgetMax", 500);
        request.put("budgetCurrency", "RON");
        request.put("timeline", "2 săptămâni");
        request.put("clientCity", "Iași");
        request.put("workMode", "REMOTE");
        return request;
    }

    private static JsonNode firstWhere(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (value.equals(node.path(field).asText())) {
                return node;
            }
        }
        throw new AssertionError("No entry with " + field + "=" + value + " in " + array);
    }

    private static boolean containsId(JsonNode array, String id) {
        for (JsonNode node : array) {
            if (id.equals(node.path("id").asText())) {
                return true;
            }
        }
        return false;
    }
}
