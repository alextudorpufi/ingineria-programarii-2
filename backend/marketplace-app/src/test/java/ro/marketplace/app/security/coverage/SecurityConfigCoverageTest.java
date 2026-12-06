package ro.marketplace.app.security.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.security.SecurityConfig;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityConfigCoverageTest {

    private final SecurityConfig config = new SecurityConfig(new ObjectMapper());

    @Test
    @DisplayName("malformed origins are rejected with a helpful message")
    void malformedOrigin() {
        assertThatThrownBy(() -> config.corsConfigurationSource("http://exa mple.com",
                environment("dev")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid CORS origin");
    }

    @Test
    @DisplayName("production rejects loopback IPv4 addresses")
    void productionRejectsLoopbackVariants() {
        assertThatThrownBy(() -> config.corsConfigurationSource("http://127.0.0.1:3000",
                environment("prod")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("localhost");
        assertThatThrownBy(() -> config.corsConfigurationSource("http://0.0.0.0:3000",
                environment("prod")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("localhost");
    }

    @Test
    @DisplayName("loopback detection understands every supported literal")
    void loopbackDetection() throws Exception {
        var method = SecurityConfig.class.getDeclaredMethod("isLoopback", String.class);
        method.setAccessible(true);

        assertThat(method.invoke(null, "localhost")).isEqualTo(true);
        assertThat(method.invoke(null, "LOCALHOST")).isEqualTo(true);
        assertThat(method.invoke(null, "127.0.0.1")).isEqualTo(true);
        assertThat(method.invoke(null, "::1")).isEqualTo(true);
        assertThat(method.invoke(null, "0.0.0.0")).isEqualTo(true);
        assertThat(method.invoke(null, "example.com")).isEqualTo(false);
    }

    @Test
    @DisplayName("the JWT decoder refuses a short signing secret")
    void shortJwtSecret() {
        assertThatThrownBy(() -> config.jwtDecoder("short", "issuer", "audience", 1,
                config.revokedTokenStore()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    @DisplayName("JWT roles become ROLE_ authorities")
    void jwtRolesBecomeAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .claim("roles", List.of("PRO", "ADMIN"))
                .build();

        var authorities = config.jwtAuthenticationConverter()
                .convert(jwt).getAuthorities();

        assertThat(authorities)
                .extracting(Object::toString)
                .filteredOn(authority -> authority.startsWith("ROLE_"))
                .containsExactlyInAnyOrder("ROLE_PRO", "ROLE_ADMIN");
    }

    private static Environment environment(String... profiles) {
        Environment environment = mock(Environment.class);
        when(environment.getActiveProfiles()).thenReturn(profiles);
        return environment;
    }
}
