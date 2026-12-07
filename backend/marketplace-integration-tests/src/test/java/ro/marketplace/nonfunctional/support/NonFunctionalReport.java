package ro.marketplace.nonfunctional.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Collects the quality attributes observed by the non-functional suite and
 * writes them as CSV and Markdown artefacts.
 *
 * <p>The report is produced automatically by {@link NonFunctionalReportExtension}
 * after every non-functional test class, so running the suite needs no manual
 * post-processing. The last class to finish also rewrites the combined
 * {@code nonfunctional-results.csv} and {@code nonfunctional-results.md} with
 * every row collected in the JVM.</p>
 */
public final class NonFunctionalReport {

    public static final String DEFAULT_OUTPUT_DIR = "target/nonfunctional-reports";
    public static final String COMBINED_CSV = "nonfunctional-results.csv";
    public static final String COMBINED_MARKDOWN = "nonfunctional-results.md";

    private static final String CSV_HEADER =
            "area,test_class,test_method,scenario,metric,value,unit,budget,status,details";
    private static final List<String> AREA_ORDER =
            List.of("load", "stress", "recovery", "scalability", "security");
    private static final List<Metric> ROWS = new CopyOnWriteArrayList<>();
    private static final ThreadLocal<TestIdentity> CURRENT = new ThreadLocal<>();

    private NonFunctionalReport() {
    }

    public record Metric(String area, String testClass, String testMethod, String scenario,
                         String metric, String value, String unit, String budget,
                         String status, String details) {
    }

    record TestIdentity(String testClass, String testMethod) {
    }

    static void begin(String testClass, String testMethod) {
        CURRENT.set(new TestIdentity(testClass, testMethod));
    }

    static void clear() {
        CURRENT.remove();
    }

    /**
     * Records one observation. Reporting must never obscure the actual test
     * result, so an observation outside a test context is simply ignored.
     */
    public static void record(String area, String scenario, String metric, Object value,
                              String unit, Object budget, boolean passed, String details) {
        TestIdentity identity = CURRENT.get();
        String testClass = identity == null ? "unknown" : identity.testClass();
        String testMethod = identity == null ? "unknown" : identity.testMethod();
        String status = passed ? "PASS" : "FAIL";
        ROWS.add(new Metric(
                text(area),
                text(testClass),
                text(testMethod),
                text(scenario),
                text(metric),
                text(value),
                text(unit),
                text(budget),
                status,
                text(details)));
    }

    /** Records a failed test that did not reach its metric assertions. */
    static void recordFailure(String area, String scenario, String metric, Throwable cause) {
        record(area, scenario, metric, "FAILED", "", "", false, message(cause));
    }

    public static List<Metric> rows() {
        return List.copyOf(ROWS);
    }

    public static List<Metric> rowsFor(String testClass) {
        List<Metric> filtered = new ArrayList<>();
        for (Metric row : ROWS) {
            if (row.testClass().equals(testClass)) {
                filtered.add(row);
            }
        }
        return filtered;
    }

    static void writeReports(Path directory, String testClass) {
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(testClass + ".csv"), toCsv(rowsFor(testClass)),
                    StandardCharsets.UTF_8);
            Files.writeString(directory.resolve(COMBINED_CSV), toCsv(rows()),
                    StandardCharsets.UTF_8);
            Files.writeString(directory.resolve(COMBINED_MARKDOWN), toMarkdown(rows()),
                    StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not write the non-functional report to " + directory, ex);
        }
    }

    static String toCsv(List<Metric> rows) {
        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        for (Metric row : sorted(rows)) {
            csv.append(csvField(row.area())).append(',')
                    .append(csvField(row.testClass())).append(',')
                    .append(csvField(row.testMethod())).append(',')
                    .append(csvField(row.scenario())).append(',')
                    .append(csvField(row.metric())).append(',')
                    .append(csvField(row.value())).append(',')
                    .append(csvField(row.unit())).append(',')
                    .append(csvField(row.budget())).append(',')
                    .append(csvField(row.status())).append(',')
                    .append(csvField(row.details())).append('\n');
        }
        return csv.toString();
    }

    static String toMarkdown(List<Metric> rows) {
        StringBuilder markdown = new StringBuilder()
                .append("| Area | Scenario | Metric | Value | Budget | Status |\n")
                .append("|---|---|---|---|---|---|\n");
        for (Metric row : sorted(rows)) {
            markdown.append("| ").append(markdownField(row.area()))
                    .append(" | ").append(markdownField(row.scenario()))
                    .append(" | ").append(markdownField(row.metric()))
                    .append(" | ").append(markdownField(row.value())).append(' ').append(markdownField(row.unit()))
                    .append(" | ").append(markdownField(row.budget()))
                    .append(" | ").append(markdownField(row.status()))
                    .append(" |\n");
        }
        return markdown.toString();
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private static List<Metric> sorted(List<Metric> rows) {
        List<Metric> ordered = new ArrayList<>(rows);
        ordered.sort(Comparator
                .comparingInt((Metric row) -> areaRank(row.area()))
                .thenComparing(Metric::testClass)
                .thenComparing(Metric::testMethod)
                .thenComparing(Metric::metric));
        return ordered;
    }

    private static int areaRank(String area) {
        int index = AREA_ORDER.indexOf(area);
        return index < 0 ? AREA_ORDER.size() : index;
    }

    private static String csvField(String value) {
        String safe = value == null ? "" : value;
        if (safe.indexOf(',') < 0 && safe.indexOf('"') < 0 && safe.indexOf('\n') < 0) {
            return safe;
        }
        return '"' + safe.replace("\"", "\"\"") + '"';
    }

    private static String markdownField(String value) {
        String safe = value == null ? "" : value;
        return safe.replace("|", "\\|").replace('\n', ' ').trim();
    }

    private static String message(Throwable cause) {
        if (cause == null) {
            return "";
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            message = cause.getClass().getSimpleName();
        }
        return message.length() > 300 ? message.substring(0, 297) + "..." : message;
    }
}
