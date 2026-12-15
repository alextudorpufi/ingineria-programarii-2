package ro.marketplace.nonfunctional.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security non-functional test for brute-force protection.
 *
 * <p>The rest of the end-to-end suite disables rate limiting so its repeated
 * sign-ins do not consume a shared budget. This class opts back in through a
 * dedicated test context and a small login budget, then proves that the
 * limiter eventually answers with 429 and a Retry-After hint.</p>
 */
@TestPropertySource(properties = {
        "app.security.rate-limit.enabled=true",
        "app.security.rate-limit.login.capacity=2",
        "app.security.rate-limit.login.window=PT1H",
        "app.security.rate-limit.register.capacity=100",
        "app.security.rate-limit.refresh.capacity=100"
})
class LoginRateLimitNonFunctionalTest extends AbstractNonFunctionalTest {

    @Test
    @DisplayName("repeated failed logins exhaust the per-IP budget and are throttled")
    void repeatedFailedLoginsAreThrottled() {
        Account client = registerClient();
        Map<String, Object> wrongPassword = Map.of(
                "email", client.email(),
                "password", "definitely-not-the-password");

        int first = post("/api/auth/login", wrongPassword).status();
        int second = post("/api/auth/login", wrongPassword).status();
        assertThat(first).isEqualTo(401);
        assertThat(second).isEqualTo(401);

        ApiResponse limited = post("/api/auth/login",
                Map.of("email", client.email(), "password", client.password()));

        assertProblem(limited, 429, "rate-limited");
        assertThat(limited.header("Retry-After"))
                .as("the throttled caller is told when to retry")
                .isNotNull()
                .matches("\\d+");

        record("security", "login brute force", "login_budget", 2, "attempts", 2, true,
                "per-IP capacity");
        record("security", "login brute force", "failed_login_status", first, "http", 401,
                first == 401, "before the budget is spent");
        record("security", "login brute force", "throttled_status", limited.status(), "http", 429,
                limited.status() == 429, "after the budget is spent");
        record("security", "login brute force", "retry_after_present",
                limited.header("Retry-After") != null, "boolean", true,
                limited.header("Retry-After") != null, limited.header("Retry-After") + " seconds");
    }
}
