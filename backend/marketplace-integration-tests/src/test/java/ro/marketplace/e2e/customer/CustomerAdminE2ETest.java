package ro.marketplace.e2e.customer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerAdminE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("an administrator can create, read, list, update, and delete a customer")
    void customerLifecycle() {
        String admin = adminToken();
        String email = "customer-" + UUID.randomUUID() + "@e2e.test";

        ApiResponse created = post("/api/customers", admin,
                Map.of("name", "Ion Popescu", "email", email, "phone", "+40700000001"));
        assertThat(created.status()).isEqualTo(201);
        String id = created.body().path("id").asText();
        assertThat(created.body().path("email").asText()).isEqualTo(email);
        assertThat(created.body().path("version").asLong()).isZero();

        ApiResponse read = get("/api/customers/" + id, admin);
        assertThat(read.status()).isEqualTo(200);
        assertThat(read.body().path("name").asText()).isEqualTo("Ion Popescu");

        ApiResponse list = get("/api/customers?page=0&size=5", admin);
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.header("X-Total-Count")).isNotNull();
        assertThat(list.header("X-Page")).isEqualTo("0");
        assertThat(list.header("X-Page-Size")).isEqualTo("5");

        Map<String, Object> update = new LinkedHashMap<>();
        update.put("name", "Ion Updated");
        update.put("email", email);
        update.put("phone", "+40700000002");
        update.put("version", 0);
        ApiResponse updated = put("/api/customers/" + id, admin, update);
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().path("name").asText()).isEqualTo("Ion Updated");
        assertThat(updated.body().path("version").asLong()).isEqualTo(1);

        ApiResponse deleted = delete("/api/customers/" + id, admin);
        assertThat(deleted.status()).isEqualTo(204);
        assertProblem(get("/api/customers/" + id, admin), 404, "not-found");
    }

    @Test
    @DisplayName("stale versions and duplicate emails are rejected with conflicts")
    void customerConflicts() {
        String admin = adminToken();
        String email = "customer-" + UUID.randomUUID() + "@e2e.test";

        ApiResponse created = post("/api/customers", admin,
                Map.of("name", "First", "email", email));
        assertThat(created.status()).isEqualTo(201);
        String id = created.body().path("id").asText();

        Map<String, Object> update = new LinkedHashMap<>();
        update.put("name", "First updated");
        update.put("email", email);
        update.put("version", 0);
        assertThat(put("/api/customers/" + id, admin, update).status()).isEqualTo(200);

        Map<String, Object> stale = new LinkedHashMap<>();
        stale.put("name", "Stale write");
        stale.put("email", email);
        stale.put("version", 0);
        assertProblem(put("/api/customers/" + id, admin, stale), 409, "conflict");

        String otherEmail = "customer-" + UUID.randomUUID() + "@e2e.test";
        assertThat(post("/api/customers", admin,
                Map.of("name", "Other", "email", otherEmail)).status()).isEqualTo(201);
        assertProblem(post("/api/customers", admin,
                Map.of("name", "Duplicate", "email", otherEmail)), 409, "conflict");
    }

    @Test
    @DisplayName("customer endpoints validate input and enforce administrator-only access")
    void customerValidationAndAccess() {
        String admin = adminToken();
        Account client = registerClient();

        ApiResponse invalid = post("/api/customers", admin,
                Map.of("name", " ", "email", "not-an-email"));
        assertProblem(invalid, 400, "validation");
        assertThat(invalid.body().path("invalidParams").has("name")).isTrue();
        assertThat(invalid.body().path("invalidParams").has("email")).isTrue();

        assertProblem(post("/api/customers", client.token(),
                Map.of("name", "Client", "email", "client-" + client.id() + "@e2e.test")),
                403, "forbidden");

        assertProblem(get("/api/customers/" + UUID.randomUUID(), admin), 404, "not-found");
        assertProblem(delete("/api/customers/" + UUID.randomUUID(), admin), 404, "not-found");
    }

    @Test
    @DisplayName("customer responses never leak internal entities")
    void customerResponseShape() {
        String admin = adminToken();
        String email = "customer-" + UUID.randomUUID() + "@e2e.test";

        JsonNode customer = post("/api/customers", admin,
                Map.of("name", "Shape", "email", email, "phone", "+40700000003")).body();

        assertThat(customer.path("id").asText()).isNotBlank();
        assertThat(customer.path("createdAt").asText()).isNotBlank();
        assertThat(customer.has("internalNotes")).isFalse();
    }
}
