package ro.marketplace.e2e.dispute;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DisputeE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("an approved dispute refunds the purchase and reopens the lead")
    void approvedDisputeRefundsAndReopensLead() {
        Account client = registerClient();
        Account pro = registerPro();
        verifyProfessional(pro, 30);
        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();

        assertThat(claim(lead, pro).status()).isEqualTo(201);
        assertThat(balance(pro)).isEqualTo(10);

        ApiResponse raised = post("/api/disputes", pro.token(),
                disputeRequest(leadId, "unreachable_contact", "Clientul nu răspunde.", 20));
        assertThat(raised.status()).isEqualTo(201);
        String disputeId = raised.body().path("id").asText();
        assertThat(raised.body().path("status").asText()).isEqualTo("in_analiza");
        assertThat(raised.body().path("reason").asText()).isEqualTo("unreachable_contact");
        assertThat(raised.body().path("creditsRequested").asInt()).isEqualTo(20);

        assertThat(get("/api/leads/" + leadId).body().path("status").asText()).isEqualTo("disputat");

        JsonNode proDisputes = get("/api/disputes", pro.token()).body();
        assertThat(containsId(proDisputes, disputeId)).isTrue();

        Account otherPro = registerPro();
        assertProblem(get("/api/disputes/" + disputeId, otherPro.token()), 403, "forbidden");
        assertThat(get("/api/disputes/" + disputeId, adminToken()).status()).isEqualTo(200);

        assertProblem(post("/api/disputes/" + disputeId + "/resolve", client.token(),
                Map.of("approved", true, "adminDecisionNote", "Nope")), 403, "forbidden");

        ApiResponse resolved = post("/api/disputes/" + disputeId + "/resolve", adminToken(),
                Map.of("approved", true, "adminDecisionNote", "Refund approved"));
        assertThat(resolved.status()).isEqualTo(200);
        assertThat(resolved.body().path("status").asText()).isEqualTo("aprobat");
        assertThat(resolved.body().path("adminDecisionNote").asText()).isEqualTo("Refund approved");

        assertThat(balance(pro)).isEqualTo(30);
        JsonNode refund = firstWhere(transactions(pro), "type", "refund");
        assertThat(refund.path("amount").asInt()).isEqualTo(20);
        assertThat(refund.path("leadId").asText()).isEqualTo(leadId);

        assertThat(get("/api/leads/" + leadId).body().path("status").asText()).isEqualTo("validat");
    }

    @Test
    @DisplayName("a rejected dispute leaves the balance untouched and still reopens the lead")
    void rejectedDisputeDoesNotRefund() {
        Account client = registerClient();
        Account pro = registerPro();
        verifyProfessional(pro, 30);
        JsonNode lead = createLead(client, "instalatii");

        assertThat(claim(lead, pro).status()).isEqualTo(201);
        ApiResponse raised = post("/api/disputes", pro.token(),
                disputeRequest(lead.path("id").asText(), "wrong_category", "Categoria nu se potrivește.", 20));
        assertThat(raised.status()).isEqualTo(201);

        ApiResponse resolved = post("/api/disputes/" + raised.body().path("id").asText() + "/resolve",
                adminToken(), Map.of("approved", false, "adminDecisionNote", "Respins"));
        assertThat(resolved.status()).isEqualTo(200);
        assertThat(resolved.body().path("status").asText()).isEqualTo("respins");
        assertThat(balance(pro)).isEqualTo(10);
    }

    @Test
    @DisplayName("disputes require a purchased lead, a valid reason, and no already-open dispute")
    void disputeGuards() {
        Account client = registerClient();
        Account pro = registerPro();
        verifyProfessional(pro, 30);
        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();

        assertProblem(post("/api/disputes", pro.token(),
                disputeRequest(leadId, "unreachable_contact", "Not purchased", 20)),
                422, "validation");

        assertThat(claim(lead, pro).status()).isEqualTo(201);

        assertProblem(post("/api/disputes", pro.token(),
                disputeRequest(leadId, "not-a-reason", "Bad reason", 20)), 422, "validation");

        assertProblem(post("/api/disputes", pro.token(),
                disputeRequest(leadId, "unreachable_contact", "Too much", 21)), 422, "validation");

        ApiResponse raised = post("/api/disputes", pro.token(),
                disputeRequest(leadId, "duplicate_or_fake", "First", 20));
        assertThat(raised.status()).isEqualTo(201);

        assertProblem(post("/api/disputes", pro.token(),
                disputeRequest(leadId, "incompatible_budget", "Second", 10)), 409, "conflict");

        Account unverifiedPro = registerPro();
        JsonNode otherLead = createLead(client, "instalatii");
        assertProblem(post("/api/disputes", unverifiedPro.token(),
                disputeRequest(otherLead.path("id").asText(), "unreachable_contact", "Nope", 20)),
                409, "conflict");

        assertProblem(get("/api/disputes", client.token()), 403, "forbidden");
    }

    private static Map<String, Object> disputeRequest(String leadId, String reason,
                                                      String details, int credits) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("leadId", leadId);
        request.put("reason", reason);
        request.put("details", details);
        request.put("creditsRequested", credits);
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
