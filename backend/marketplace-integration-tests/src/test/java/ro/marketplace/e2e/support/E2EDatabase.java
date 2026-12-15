package ro.marketplace.e2e.support;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A single PostgreSQL container shared by every end-to-end test in the JVM.
 *
 * <p>Spring caches one application context across the suite, so the database
 * must live for the whole run. A per-class container would stop between test
 * classes and leave the cached context pointing at a dead port.</p>
 */
public final class E2EDatabase {

    private static final String IMAGE = "postgres:16-alpine";
    private static final PostgreSQLContainer CONTAINER = start();

    private E2EDatabase() {
    }

    private static PostgreSQLContainer start() {
        if (!DockerClientFactory.instance().isDockerAvailable()) {
            return null;
        }
        PostgreSQLContainer container = new PostgreSQLContainer(IMAGE);
        container.start();
        Runtime.getRuntime().addShutdownHook(new Thread(container::stop, "e2e-postgres-shutdown"));
        return container;
    }

    public static boolean dockerAvailable() {
        return CONTAINER != null;
    }

    public static String jdbcUrl() {
        return require().getJdbcUrl();
    }

    public static String username() {
        return require().getUsername();
    }

    public static String password() {
        return require().getPassword();
    }

    private static PostgreSQLContainer require() {
        if (CONTAINER == null) {
            throw new IllegalStateException("Docker is not available; end-to-end tests are disabled");
        }
        return CONTAINER;
    }
}
