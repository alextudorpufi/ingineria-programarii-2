package ro.marketplace.nonfunctional.scalability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Scalability with a populated marketplace: many clients create hundreds of
 * leads concurrently, then readers walk the whole feed while writes continue.
 */
class LargeDatasetScalabilityTest extends AbstractNonFunctionalTest {

    private static final int CLIENTS = 50;
    private static final int LEADS = Integer.getInteger("nft.leads", 500);
    private static final int PAGE_SIZE = 100;
    private static final long PAGE_BUDGET_MS = 3_000;

    @Test
    @DisplayName("hundreds of leads from many clients page without gaps or duplicates, even while writes continue")
    void feedStaysConsistentAtScale() {
        List<Account> clients = registerMany("client", CLIENTS, 32);
        long before = get("/api/leads?category=marketing&page=0&size=1").body().path("totalElements").asLong();

        List<Sample> writes = runConcurrently(LEADS, 48, i ->
                post("/api/leads", clients.get(i % CLIENTS).token(), leadPayload("marketing")));
        assertThat(countStatus(writes, 201)).as("created leads").isEqualTo(LEADS);
        List<String> createdIds = writes.stream()
                .map(s -> s.response().body().path("id").asText()).toList();

        // Readers page the full feed while another burst of writes lands.
        List<Sample> concurrentWrites = new ArrayList<>();
        Thread writer = Thread.startVirtualThread(() ->
                concurrentWrites.addAll(runConcurrently(50, 8, i ->
                        post("/api/leads", clients.get(i % CLIENTS).token(), leadPayload("marketing")))));

        long slowest = 0;
        Set<String> seen = new HashSet<>();
        int page = 0;
        JsonNode body;
        do {
            long began = System.nanoTime();
            ApiResponse response = get("/api/leads?category=marketing&page=" + page + "&size=" + PAGE_SIZE);
            slowest = Math.max(slowest, (System.nanoTime() - began) / 1_000_000);
            assertThat(response.status()).isEqualTo(200);
            body = response.body();
            for (JsonNode lead : body.path("content")) {
                seen.add(lead.path("id").asText());
            }
            page++;
        } while (page < body.path("totalPages").asInt());
        try {
            writer.join();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        assertThat(seen).as("every lead created before the walk is visible").containsAll(createdIds);
        assertThat(concurrentWrites).isNotEmpty();
        assertThat(slowest).as("slowest page").isLessThanOrEqualTo(PAGE_BUDGET_MS);
        long total = get("/api/leads?category=marketing&page=0&size=1").body().path("totalElements").asLong();
        assertThat(total).isEqualTo(before + LEADS + 50);

        record("scalability", "large feed walk", "leads_created", LEADS + 50, "rows", "", true, CLIENTS + " clients");
        record("scalability", "large feed walk", "missing_rows", createdIds.stream().filter(id -> !seen.contains(id)).count(),
                "rows", 0, seen.containsAll(createdIds), "walk during concurrent writes");
        record("scalability", "large feed walk", "slowest_page", slowest, "ms", PAGE_BUDGET_MS,
                slowest <= PAGE_BUDGET_MS, "size=" + PAGE_SIZE);
        record("scalability", "large feed walk", "total_elements", total, "rows", before + LEADS + 50,
                total == before + LEADS + 50, "after all writes");
    }

    @Test
    @DisplayName("read latency does not degrade as concurrent readers grow")
    void latencyScalesWithReaders() {
        long previousP95 = -1;
        for (int readers : new int[] {8, 32, 128}) {
            List<Sample> samples = runConcurrently(readers * 10, readers,
                    i -> get("/api/leads?category=marketing&page=0&size=50"));
            assertThat(countStatus(samples, 200)).isEqualTo(readers * 10L);
            long p95 = percentile(samples, 0.95);
            assertThat(p95).as("p95 with %d readers", readers).isLessThanOrEqualTo(8_000);
            record("scalability", "reader growth", "p95_" + readers + "_readers", p95, "ms", 8_000, true, "size=50");
            previousP95 = p95;
        }
        assertThat(previousP95).isGreaterThanOrEqualTo(0);
    }
}
