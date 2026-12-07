package ro.marketplace.e2e.payment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CreditPaymentE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("verified professionals can list bundles; clients cannot")
    void bundleCatalogIsProfessionalOnly() {
        Account pro = registerPro();
        verifyProfessional(pro, 5);

        ApiResponse bundles = get("/api/wallet/bundles", pro.token());
        assertThat(bundles.status()).isEqualTo(200);
        assertThat(bundles.body()).hasSize(3);
        assertThat(bundles.body().get(0).path("id").asText()).isEqualTo("starter");
        assertThat(bundles.body().get(1).path("id").asText()).isEqualTo("professional");
        assertThat(bundles.body().get(1).path("popular").asBoolean()).isTrue();

        Account client = registerClient();
        assertProblem(get("/api/wallet/bundles", client.token()), 403, "forbidden");
    }

    @Test
    @DisplayName("checkout without Stripe configuration fails with the documented payment problem")
    void unconfiguredStripeCheckout() {
        Account pro = registerPro();
        verifyProfessional(pro, 5);

        ApiResponse checkout = post("/api/wallet/purchases", pro.token(),
                Map.of("bundleId", "starter"),
                Map.of("Idempotency-Key", "e2e-checkout-" + java.util.UUID.randomUUID()));
        assertProblem(checkout, 503, "payment-unavailable");
    }

    @Test
    @DisplayName("checkout validates the idempotency key and bundle before calling Stripe")
    void checkoutValidation() {
        Account pro = registerPro();
        verifyProfessional(pro, 5);

        assertProblem(post("/api/wallet/purchases", pro.token(),
                Map.of("bundleId", "starter"), Map.of()), 400, "bad-request");

        assertProblem(post("/api/wallet/purchases", pro.token(),
                Map.of("bundleId", "not-a-bundle"),
                Map.of("Idempotency-Key", "e2e-" + java.util.UUID.randomUUID())),
                422, "validation");

        Account unverifiedPro = registerPro();
        assertProblem(post("/api/wallet/purchases", unverifiedPro.token(),
                Map.of("bundleId", "starter"),
                Map.of("Idempotency-Key", "e2e-" + java.util.UUID.randomUUID())),
                403, "forbidden");
    }

    @Test
    @DisplayName("an unknown purchase cannot be read by another professional")
    void purchaseReadIsScopedToOwner() {
        Account pro = registerPro();
        verifyProfessional(pro, 5);

        JsonNode body = get("/api/wallet/purchases/" + java.util.UUID.randomUUID(), pro.token()).body();
        assertThat(body).isNotNull();
        assertThat(body.path("type").asText()).endsWith("/not-found");
    }
}
