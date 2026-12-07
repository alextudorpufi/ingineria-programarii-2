package ro.marketplace.nonfunctional.support;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;

import java.nio.file.Path;

/**
 * Binds every non-functional observation to its test and writes the CSV and
 * Markdown report when the class finishes.
 *
 * <p>Configured through {@link AbstractNonFunctionalTest}, so it applies to
 * every non-functional test automatically. The output directory can be
 * overridden with {@code -Dnft.report.dir=...}; it defaults to the module's
 * {@code target/nonfunctional-reports}.</p>
 */
public final class NonFunctionalReportExtension implements BeforeEachCallback, TestWatcher, AfterAllCallback {

    private static final String OUTPUT_DIR_PROPERTY = "nft.report.dir";

    @Override
    public void beforeEach(ExtensionContext context) {
        NonFunctionalReport.begin(
                context.getRequiredTestClass().getSimpleName(),
                context.getRequiredTestMethod().getName());
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        NonFunctionalReport.recordFailure(
                "execution",
                context.getDisplayName(),
                "test_outcome",
                cause);
    }

    @Override
    public void afterAll(ExtensionContext context) {
        NonFunctionalReport.clear();
        Path directory = Path.of(System.getProperty(OUTPUT_DIR_PROPERTY, NonFunctionalReport.DEFAULT_OUTPUT_DIR));
        NonFunctionalReport.writeReports(directory, context.getRequiredTestClass().getSimpleName());
    }
}
