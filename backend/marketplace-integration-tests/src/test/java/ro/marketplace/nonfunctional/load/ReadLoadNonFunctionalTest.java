package ro.marketplace.nonfunctional.load;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Load test: sustains a burst of public reads and checks that the observed
 * client-side latency stays inside a generous budget while every response is
 * still a valid, complete payload.
 *
 * <p>The budget is intentionally large enough for a shared CI runner but tight
 * enough to catch a regression such as a missing index, an unbounded query, or
 * a connection-pool starvation bug. It can be overridden with
 * {@code -Dnft.load.p95-budget-ms=...} when diagnosing a slow machine.</p>
 */
class ReadLoadNonFunctionalTest extends AbstractNonFunctionalTest {

    private static final int CONCURRENCY = 16;
    private static final int REQUESTS = 240;
    private static final long P95_BUDGET_MS = Long.getLong("nft.load.p95-budget-ms", 5_000L);
    private static final long MAX_BUDGET_MS = Long.getLong("nft.load.max-budget-ms", 15_000L);

    @Test
    @DisplayName("sustained read load keeps p95 latency inside the budget and returns complete pages")
    void sustainedReadLoad() {
        // Warm up the JVM, the connection pool, and the query plan cache so the
        // measurement reflects steady-state behaviour rather than first-call cost.
        for (int i = 0; i < 10; i++) {
            assertThat(get("/api/health").status()).isEqualTo(200);
        }

        List<Sample> samples = runConcurrently(REQUESTS, CONCURRENCY,
                i -> get("/api/leads?category=instalatii&page=0&size=20"));

        assertThat(samples).hasSize(REQUESTS);
        assertThat(samples).allSatisfy(sample -> {
            assertThat(sample.response().status())
                    .as("status under load: %s", sample.response().raw())
                    .isEqualTo(200);
            assertThat(sample.response().body().path("content").isArray()).isTrue();
            assertThat(sample.response().body().has("totalElements")).isTrue();
        });

        long p95 = percentile(samples, 0.95);
        long worst = maxMillis(samples);
        assertThat(p95)
                .as("p95 latency under %d concurrent requests (budget %d ms)", CONCURRENCY, P95_BUDGET_MS)
                .isLessThanOrEqualTo(P95_BUDGET_MS);
        assertThat(worst)
                .as("worst latency under load (budget %d ms)", MAX_BUDGET_MS)
                .isLessThanOrEqualTo(MAX_BUDGET_MS);

        record("load", "lead feed read", "requests", REQUESTS, "requests", "", true,
                CONCURRENCY + " concurrent clients");
        record("load", "lead feed read", "p95_latency", p95, "ms", P95_BUDGET_MS,
                p95 <= P95_BUDGET_MS, "client-side latency");
        record("load", "lead feed read", "max_latency", worst, "ms", MAX_BUDGET_MS,
                worst <= MAX_BUDGET_MS, "client-side latency");
    }

    @Test
    @DisplayName("a burst against the health endpoint does not degrade or fail")
    void healthEndpointBurst() {
        long began = System.nanoTime();
        List<Sample> samples = runConcurrently(200, 20, i -> get("/api/health"));
        long wallMillis = (System.nanoTime() - began) / 1_000_000;

        assertThat(samples).allSatisfy(sample ->
                assertThat(sample.response().status()).isEqualTo(200));
        long p99 = percentile(samples, 0.99);
        assertThat(p99)
                .as("p99 health latency")
                .isLessThanOrEqualTo(P95_BUDGET_MS);

        record("load", "health burst", "requests", samples.size(), "requests", "", true,
                "20 concurrent clients");
        record("load", "health burst", "p99_latency", p99, "ms", P95_BUDGET_MS,
                p99 <= P95_BUDGET_MS, "client-side latency");
        record("load", "health burst", "wall_time", wallMillis, "ms", "", true,
                "total burst duration");
    }
}
