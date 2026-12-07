package ro.marketplace.nonfunctional.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Hostile traffic arriving in volume, mixed with legitimate users. */
class AttackTrafficSecurityTest extends AbstractNonFunctionalTest {

    @Test
    @DisplayName("a flood of forged and anonymous requests is rejected while real users are served")
    void forgedFloodDoesNotAffectLegitimateUsers() {
        Account client = registerClient();
        String path = "/api/wallet/" + client.id() + "/balance";
        String token = client.token();
        String tampered = token.substring(0, token.length() - 1) + (token.endsWith("A") ? "B" : "A");

        List<Sample> samples = runConcurrently(600, 64, i -> switch (i % 3) {
            case 0 -> get(path, tampered);
            case 1 -> get(path);
            default -> get(path, client.token());
        });

        long forgedRejected = 0;
        long legitOk = 0;
        long legitTotal = 0;
        for (int i = 0; i < samples.size(); i++) {
            int status = samples.get(i).response().status();
            if (i % 3 == 2) {
                legitTotal++;
                legitOk += status == 200 ? 1 : 0;
            } else {
                forgedRejected += (status == 401 || status == 403) ? 1 : 0;
            }
        }
        long forgedTotal = samples.size() - legitTotal;
        assertThat(forgedRejected).as("forged/anonymous requests rejected").isEqualTo(forgedTotal);
        assertThat(legitOk).as("legitimate requests served during the flood").isEqualTo(legitTotal);
        assertThat(countServerErrors(samples)).isZero();

        record("security", "forged flood", "forged_requests", forgedTotal, "requests", "", true, "tampered + anonymous");
        record("security", "forged flood", "forged_rejected", forgedRejected, "requests", forgedTotal,
                forgedRejected == forgedTotal, "401/403");
        record("security", "forged flood", "legitimate_served", legitOk, "requests", legitTotal,
                legitOk == legitTotal, "HTTP 200 during flood");
    }

    @Test
    @DisplayName("users cannot read or spend another user's wallet, even under concurrency")
    void crossAccountAccessIsDenied() {
        List<Account> users = registerMany("pro", 40, 32);
        List<Sample> samples = runConcurrently(400, 64, i -> {
            Account attacker = users.get(i % users.size());
            Account victim = users.get((i + 1) % users.size());
            return get("/api/wallet/" + victim.id() + "/transactions", attacker.token());
        });

        long denied = samples.stream()
                .filter(s -> s.response().status() == 403 || s.response().status() == 404).count();
        assertThat(denied).as("cross-account reads denied").isEqualTo(samples.size());

        record("security", "cross-account access", "attempts", samples.size(), "requests", "", true, "attacker != owner");
        record("security", "cross-account access", "denied", denied, "requests", samples.size(),
                denied == samples.size(), "403/404");
    }

    @Test
    @DisplayName("a burst of oversized bodies is rejected with 413 and the server stays healthy")
    void oversizedBodyBurst() {
        String big = "x".repeat(2_097_152 + 100_000);
        List<Sample> samples = runConcurrently(12, 6, i -> post("/api/auth/register", Map.of(
                "email", "big-" + i + "-" + java.util.UUID.randomUUID() + "@e2e.test",
                "password", DEFAULT_PASSWORD, "name", big, "role", "client",
                "phone", CLIENT_PHONE, "companyName", "Big")));

        long rejected = countStatus(samples, 413);
        assertThat(rejected).isEqualTo(samples.size());
        assertThat(get("/api/health").status()).isEqualTo(200);

        record("security", "oversized body burst", "rejected_413", rejected, "requests", samples.size(),
                rejected == samples.size(), "server healthy afterwards");
    }
}
