package ro.marketplace.nonfunctional.support;

import org.junit.jupiter.api.extension.ExtendWith;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;

/**
 * Base class for the non-functional suite.
 *
 * <p>The non-functional tests reuse the end-to-end harness (real Spring
 * application, real PostgreSQL, real HTTP) but assert quality attributes
 * instead of functional contracts: throughput, latency budgets, concurrency
 * safety, recovery after failures, and bounded resource usage.</p>
 *
 * <p>Measurements recorded through {@link #record} are written automatically to
 * {@code target/nonfunctional-reports} by {@link NonFunctionalReportExtension}.</p>
 */
@ExtendWith(NonFunctionalReportExtension.class)
public abstract class AbstractNonFunctionalTest extends AbstractE2ETest {

    private static final long REQUEST_TIMEOUT_SECONDS = 120;

    /**
     * A single observation: the HTTP response plus how long the caller waited
     * for it. The elapsed time is measured on the client side, so it includes
     * Tomcat, the filters, the application, and the database round trips.
     */
    protected record Sample(ApiResponse response, long elapsedMillis) {
    }

    /**
     * Fires {@code requests} calls through virtual threads, allowing at most
     * {@code parallelism} calls in flight at once, and releases them together
     * so the burst really is concurrent.
     */
    protected List<Sample> runConcurrently(int requests, int parallelism,
                                           IntFunction<ApiResponse> action) {
        if (requests <= 0) {
            throw new IllegalArgumentException("requests must be positive");
        }
        if (parallelism <= 0) {
            throw new IllegalArgumentException("parallelism must be positive");
        }

        Semaphore inFlight = new Semaphore(parallelism);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Sample>> futures = new ArrayList<>(requests);
            for (int i = 0; i < requests; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    inFlight.acquire();
                    try {
                        start.await();
                        long began = System.nanoTime();
                        ApiResponse response = action.apply(index);
                        long elapsed = Duration.ofNanos(System.nanoTime() - began).toMillis();
                        return new Sample(response, elapsed);
                    } finally {
                        inFlight.release();
                    }
                }));
            }
            start.countDown();

            List<Sample> samples = new ArrayList<>(requests);
            for (Future<Sample> future : futures) {
                samples.add(future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return samples;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running concurrent requests", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("A concurrent request failed", ex);
        }
    }

    /**
     * Runs {@code count} tasks on virtual threads with bounded parallelism and
     * returns their results in index order. Used to build large user
     * populations through the real HTTP API.
     */
    protected <T> List<T> mapConcurrently(int count, int parallelism, IntFunction<T> task) {
        Semaphore inFlight = new Semaphore(parallelism);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    inFlight.acquire();
                    try {
                        return task.apply(index);
                    } finally {
                        inFlight.release();
                    }
                }));
            }
            List<T> results = new ArrayList<>(count);
            for (Future<T> future : futures) {
                results.add(future.get(REQUEST_TIMEOUT_SECONDS * 4, TimeUnit.SECONDS));
            }
            return results;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while building the population", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("A population task failed", ex);
        }
    }

    /** Registers {@code count} accounts of the given role concurrently. */
    protected List<Account> registerMany(String role, int count, int parallelism) {
        return mapConcurrently(count, parallelism, i -> register(role));
    }

    /** Registers and admin-verifies {@code count} professionals with starting credits. */
    protected List<Account> verifiedProfessionals(int count, int credits, int parallelism) {
        String admin = adminToken();
        return mapConcurrently(count, parallelism, i -> {
            Account pro = registerPro();
            ApiResponse response = post("/api/admin/verify/" + pro.id(), admin,
                    java.util.Map.of("credits", credits));
            if (response.status() != 200) {
                throw new IllegalStateException("verification failed: " + response.raw());
            }
            return pro;
        });
    }

    protected static long countStatus(List<Sample> samples, int status) {
        return samples.stream().filter(s -> s.response().status() == status).count();
    }

    protected static long countServerErrors(List<Sample> samples) {
        return samples.stream().filter(s -> s.response().status() >= 500).count();
    }

    protected static long countType(JsonNode array, String type) {
        long count = 0;
        for (JsonNode node : array) {
            if (type.equals(node.path("type").asText())) {
                count++;
            }
        }
        return count;
    }

    /** Nearest-rank percentile of the client-side latencies in milliseconds. */
    protected static long percentile(List<Sample> samples, double percentile) {
        if (samples.isEmpty()) {
            throw new IllegalArgumentException("samples must not be empty");
        }
        if (percentile <= 0 || percentile > 1) {
            throw new IllegalArgumentException("percentile must be in (0, 1]");
        }
        long[] values = samples.stream().mapToLong(Sample::elapsedMillis).sorted().toArray();
        int index = (int) Math.ceil(percentile * values.length) - 1;
        return values[Math.max(0, Math.min(index, values.length - 1))];
    }

    protected static long maxMillis(List<Sample> samples) {
        return samples.stream().mapToLong(Sample::elapsedMillis).max().orElse(0);
    }

    /**
     * Records one observed quality attribute in the automatic CSV/Markdown
     * report. Call it after the corresponding assertion so a PASS row means the
     * measured value really satisfied its budget.
     */
    protected static void record(String area, String scenario, String metric, Object value,
                                 String unit, Object budget, boolean passed, String details) {
        NonFunctionalReport.record(area, scenario, metric, value, unit, budget, passed, details);
    }

    protected static String status(boolean passed) {
        return passed ? "PASS" : "FAIL";
    }
}
