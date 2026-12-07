package ro.marketplace.nonfunctional.load;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Load tests that model a busy day: a large population of users signs up at
 * once, then browses, reads wallets and posts leads in a realistic mix.
 *
 * <p>Population sizes can be raised with {@code -Dnft.users=...} to soak a
 * bigger machine.</p>
 */
class RealisticTrafficLoadTest extends AbstractNonFunctionalTest {

    private static final int USERS = Integer.getInteger("nft.users", 600);
    private static final int PARALLELISM = 64;
    private static final long P95_BUDGET_MS = Long.getLong("nft.mixed.p95-budget-ms", 8_000L);

    @Test
    @DisplayName("a signup wave of hundreds of users is fully accepted with unique accounts")
    void signupWave() {
        long began = System.nanoTime();
        List<Sample> samples = runConcurrently(USERS, PARALLELISM, i -> {
            String role = i % 2 == 0 ? "client" : "pro";
            return post("/api/auth/register", java.util.Map.of(
                    "email", role + "-wave-" + java.util.UUID.randomUUID() + "@e2e.test",
                    "password", DEFAULT_PASSWORD, "name", "Wave " + i, "role", role,
                    "phone", CLIENT_PHONE, "companyName", "Wave Co"));
        });
        long wall = (System.nanoTime() - began) / 1_000_000;

        long created = countStatus(samples, 201);
        long serverErrors = countServerErrors(samples);
        long distinctIds = samples.stream()
                .map(s -> s.response().body().path("user").path("id").asText())
                .distinct().count();
        assertThat(serverErrors).as("5xx during signup wave").isZero();
        assertThat(created).as("accepted signups").isEqualTo(USERS);
        assertThat(distinctIds).as("unique user ids").isEqualTo(USERS);

        long p95 = percentile(samples, 0.95);
        double throughput = USERS * 1000.0 / Math.max(1, wall);
        record("load", "signup wave", "users", USERS, "users", "", true, PARALLELISM + " concurrent clients");
        record("load", "signup wave", "accepted_signups", created, "users", USERS, created == USERS, "HTTP 201");
        record("load", "signup wave", "server_errors", serverErrors, "responses", 0, serverErrors == 0, "5xx");
        record("load", "signup wave", "p95_latency", p95, "ms", 30_000, p95 <= 30_000, "includes password hashing");
        record("load", "signup wave", "throughput", String.format("%.1f", throughput), "req/s", "", true, "wall " + wall + " ms");
        assertThat(p95).isLessThanOrEqualTo(30_000);
    }

    @Test
    @DisplayName("a mixed read/write workload from many signed-in users stays fast and error-free")
    void mixedWorkload() {
        List<Account> clients = registerMany("client", 40, PARALLELISM);
        List<Account> pros = verifiedProfessionals(USERS / 2, 30, PARALLELISM);
        String[] categories = {"instalatii", "contabilitate", "constructii", "marketing"};

        // 60% feed browsing, 20% wallet reads, 15% lead posting, 5% health.
        List<Sample> samples = runConcurrently(USERS * 4, PARALLELISM, i -> {
            int dice = ThreadLocalRandom.current().nextInt(100);
            String category = categories[ThreadLocalRandom.current().nextInt(categories.length)];
            if (dice < 60) {
                return get("/api/leads?category=" + category + "&page=" + (i % 3) + "&size=20");
            } else if (dice < 80) {
                Account pro = pros.get(i % pros.size());
                return get("/api/wallet/" + pro.id() + "/balance", pro.token());
            } else if (dice < 95) {
                Account client = clients.get(i % clients.size());
                return post("/api/leads", client.token(), leadPayload(category));
            }
            return get("/api/health");
        });

        long serverErrors = countServerErrors(samples);
        long clientErrors = samples.stream().filter(s -> s.response().status() >= 400).count();
        long p95 = percentile(samples, 0.95);
        long p99 = percentile(samples, 0.99);
        assertThat(serverErrors).as("5xx under mixed load").isZero();
        assertThat(clientErrors).as("unexpected 4xx under mixed load").isZero();
        assertThat(p95).as("p95 under mixed load").isLessThanOrEqualTo(P95_BUDGET_MS);

        record("load", "mixed workload", "requests", samples.size(), "requests", "", true,
                (USERS / 2 + 40) + " signed-in users, " + PARALLELISM + " in flight");
        record("load", "mixed workload", "server_errors", serverErrors, "responses", 0, serverErrors == 0, "5xx");
        record("load", "mixed workload", "unexpected_4xx", clientErrors, "responses", 0, clientErrors == 0, "4xx");
        record("load", "mixed workload", "p95_latency", p95, "ms", P95_BUDGET_MS, p95 <= P95_BUDGET_MS, "client-side");
        record("load", "mixed workload", "p99_latency", p99, "ms", "", true, "client-side");
    }
}
