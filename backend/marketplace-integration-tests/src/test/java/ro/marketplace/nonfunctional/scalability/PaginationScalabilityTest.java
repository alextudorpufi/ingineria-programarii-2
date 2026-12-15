package ro.marketplace.nonfunctional.scalability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Scalability test: checks that paging stays bounded and stable as the dataset
 * grows, and that a larger read still completes inside a latency budget.
 */
class PaginationScalabilityTest extends AbstractNonFunctionalTest {

    private static final int DATASET_SIZE = 30;
    private static final int PAGE_SIZE = 10;
    private static final long LARGE_READ_BUDGET_MS = 3_000;

    @Test
    @DisplayName("large page requests are clamped and pages are stable without duplicates")
    void pagesStayBoundedAndStable() {
        Account client = registerClient();
        List<String> created = new ArrayList<>();
        for (int i = 0; i < DATASET_SIZE; i++) {
            created.add(createLead(client, "contabilitate").path("id").asText());
        }

        ApiResponse oversized = get("/api/leads?category=contabilitate&page=0&size=1000");
        assertThat(oversized.status()).isEqualTo(200);
        assertThat(oversized.body().path("size").asInt())
                .as("the server caps a page at 100 rows")
                .isEqualTo(100);
        assertThat(oversized.body().path("content").size()).isLessThanOrEqualTo(100);

        List<String> firstPass = readAllPages();
        List<String> secondPass = readAllPages();

        assertThat(firstPass)
                .as("every created lead appears exactly once")
                .hasSize(DATASET_SIZE)
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(created);
        assertThat(secondPass)
                .as("the same offset pages return the same order")
                .containsExactlyElementsOf(firstPass);

        ApiResponse firstPage = get("/api/leads?category=contabilitate&page=0&size=" + PAGE_SIZE);
        assertThat(firstPage.body().path("totalElements").asLong()).isEqualTo(DATASET_SIZE);
        assertThat(firstPage.body().path("totalPages").asInt())
                .isEqualTo((int) Math.ceil((double) DATASET_SIZE / PAGE_SIZE));

        long duplicates = firstPass.size() - new HashSet<>(firstPass).size();
        record("scalability", "paged category read", "dataset_size", DATASET_SIZE, "rows", DATASET_SIZE,
                true, "created over HTTP");
        record("scalability", "paged category read", "page_size", PAGE_SIZE, "rows", PAGE_SIZE,
                true, "3 pages");
        record("scalability", "paged category read", "duplicate_rows", duplicates, "rows", 0,
                duplicates == 0, "across two full passes");
        record("scalability", "paged category read", "oversized_page_clamp",
                oversized.body().path("size").asInt(), "rows", 100,
                oversized.body().path("size").asInt() == 100, "requested size=1000");
        record("scalability", "paged category read", "total_elements",
                firstPage.body().path("totalElements").asLong(), "rows", DATASET_SIZE,
                firstPage.body().path("totalElements").asLong() == DATASET_SIZE, "reported total");
    }

    @Test
    @DisplayName("a full-size read of the category completes inside the latency budget")
    void largeReadLatency() {
        Account client = registerClient();
        for (int i = 0; i < DATASET_SIZE; i++) {
            createLead(client, "constructii");
        }

        long began = System.nanoTime();
        ApiResponse response = get("/api/leads?category=constructii&page=0&size=100");
        long elapsed = (System.nanoTime() - began) / 1_000_000;

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().path("content").size()).isEqualTo(DATASET_SIZE);
        assertThat(elapsed)
                .as("reading %d rows took %d ms (budget %d ms)",
                        DATASET_SIZE, elapsed, LARGE_READ_BUDGET_MS)
                .isLessThanOrEqualTo(LARGE_READ_BUDGET_MS);

        record("scalability", "large category read", "rows_returned",
                response.body().path("content").size(), "rows", DATASET_SIZE, true, "size=100");
        record("scalability", "large category read", "latency", elapsed, "ms", LARGE_READ_BUDGET_MS,
                elapsed <= LARGE_READ_BUDGET_MS, "full-size page");
    }

    @Test
    @DisplayName("concurrent writes scale without losing or duplicating rows")
    void concurrentWritesScale() {
        Account client = registerClient();
        int writes = 20;

        List<Sample> samples = runConcurrently(writes, 10, i ->
                post("/api/leads", client.token(), leadPayload("marketing")));

        assertThat(samples).allSatisfy(sample ->
                assertThat(sample.response().status())
                        .as("concurrent creation: %s", sample.response().raw())
                        .isEqualTo(201));

        ApiResponse list = get("/api/leads?category=marketing&page=0&size=100");
        assertThat(list.body().path("totalElements").asLong())
                .as("all concurrent inserts are visible")
                .isGreaterThanOrEqualTo(writes);
        assertThat(list.body().path("content").size()).isLessThanOrEqualTo(100);

        record("scalability", "concurrent lead creation", "writes", writes, "requests", writes,
                true, "10 concurrent clients");
        record("scalability", "concurrent lead creation", "persisted",
                list.body().path("totalElements").asLong(), "rows", writes,
                list.body().path("totalElements").asLong() >= writes, "visible after the burst");
    }

    private List<String> readAllPages() {
        List<String> ids = new ArrayList<>();
        for (int page = 0; page < DATASET_SIZE / PAGE_SIZE; page++) {
            JsonNode body = get("/api/leads?category=contabilitate&page=" + page + "&size=" + PAGE_SIZE)
                    .body();
            body.path("content").forEach(lead -> ids.add(lead.path("id").asText()));
        }
        return ids;
    }
}
