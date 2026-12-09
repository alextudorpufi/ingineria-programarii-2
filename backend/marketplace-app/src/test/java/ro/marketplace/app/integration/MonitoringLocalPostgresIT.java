package ro.marketplace.app.integration;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Explicit opt-in harness for the same scenarios against an empty, disposable local database. */
@EnabledIfEnvironmentVariable(named = "MOP_TEST_DATABASE_URL", matches = ".+")
class MonitoringLocalPostgresIT extends AbstractMonitoringIntegrationTest {
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("MOP_TEST_DATABASE_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("MOP_TEST_DATABASE_USER"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOP_TEST_DATABASE_PASSWORD", ""));
    }
}
