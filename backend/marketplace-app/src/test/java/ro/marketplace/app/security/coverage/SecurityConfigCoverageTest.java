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

    @Test
    @DisplayName("origins without a host, scheme, or http scheme are rejected")
    void originShapeBranches() {
        assertThatThrownBy(() -> config.corsConfigurationSource("http:///nohost",
                environment("dev")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("absolute http(s)");
        assertThatThrownBy(() -> config.corsConfigurationSource("//example.com",
                environment("dev")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("absolute http(s)");
        assertThatThrownBy(() -> config.corsConfigurationSource("ftp://example.com",
                environment("dev")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("absolute http(s)");
    }

    @Test
    @DisplayName("a non-loopback origin is allowed in production")
    void productionAllowsRemoteOrigin() {
        var source = config.corsConfigurationSource("https://example.com", environment("prod"));

        assertThat(source).isNotNull();
    }

    @Test
    @DisplayName("the JWT decoder rejects a null secret")
    void nullJwtSecret() {
        assertThatThrownBy(() -> config.jwtDecoder(null, "issuer", "audience", 1,
                config.revokedTokenStore()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    @DisplayName("tokens without an audience or token version are rejected")
    void missingAudienceAndVersion() {
        var decoder = (org.springframework.security.oauth2.jwt.NimbusJwtDecoder) config.jwtDecoder(
                "unit-test-secret-key-with-at-least-32-bytes", "issuer", "audience", 1,
                config.revokedTokenStore());

        Jwt noAudience = Jwt.withTokenValue("t").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .claim("token_version", 1).build();
        Jwt noVersion = Jwt.withTokenValue("t").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .audience(List.of("audience")).build();

        var validator = validator(decoder);
        assertThat(validator.validate(noAudience).hasErrors()).isTrue();
        assertThat(validator.validate(noVersion).hasErrors()).isTrue();
    }

    @SuppressWarnings("unchecked")
    private static org.springframework.security.oauth2.core.OAuth2TokenValidator<Jwt> validator(
            org.springframework.security.oauth2.jwt.NimbusJwtDecoder decoder) {
        try {
            var field = org.springframework.security.oauth2.jwt.NimbusJwtDecoder.class
                    .getDeclaredField("jwtValidator");
            field.setAccessible(true);
            return (org.springframework.security.oauth2.core.OAuth2TokenValidator<Jwt>) field.get(decoder);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Environment environment(String... profiles) {
        Environment environment = mock(Environment.class);
        when(environment.getActiveProfiles()).thenReturn(profiles);
        return environment;
    }
}
