package ro.marketplace.app.security.coverage;

import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.app.security.JwtTokenProvider;
import ro.marketplace.app.security.RevokedTokenStore;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class JwtAndRevocationCoverageTest {

    private static final String SECRET = "unit-test-secret-key-with-at-least-32-bytes";

    @Test
    @DisplayName("short and placeholder secrets are rejected at startup")
    void invalidSecrets() {
        assertThatThrownBy(() -> new JwtTokenProvider("short", "iss", "aud", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtTokenProvider(null, "iss", "aud", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtTokenProvider("changeme-but-long-enough-secret-key-32b", "iss", "aud", 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");
        assertThatThrownBy(() -> new JwtTokenProvider(
                "dev-only-marketplace-jwt-secret-change-me-32b", "iss", "aud", 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");
    }

    @Test
    @DisplayName("a user without a role defaults to CLIENT")
    void nullRoleDefaultsToClient() throws Exception {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, "iss", "aud", 1);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getRole()).thenReturn(null);

        SignedJWT token = SignedJWT.parse(provider.generateToken(user));

        assertThat(token.getJWTClaimsSet().getStringClaim("role")).isEqualTo("CLIENT");
    }

    @Test
    @DisplayName("a user without an id cannot be signed")
    void missingIdFails() {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, "iss", "aud", 1);

        assertThatThrownBy(() -> provider.generateToken(User.builder().role(UserRole.CLIENT).build()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to generate");
    }

    @Test
    @DisplayName("the advertised expiry matches the token validity")
    void expiry() {
        assertThat(new JwtTokenProvider(SECRET, "iss", "aud", 1).getExpiresInSeconds())
                .isEqualTo(86_400);
    }

    @Test
    @DisplayName("blank token ids are ignored and expired revocations are purged")
    void revocationEdgeCases() {
        RevokedTokenStore store = new RevokedTokenStore();

        store.revoke(null, Instant.now());
        store.revoke("  ", Instant.now());
        assertThat(store.isRevoked("unknown")).isFalse();

        store.revoke("expired", Instant.now().plusMillis(5));
        try {
            Thread.sleep(20);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        assertThat(store.isRevoked("expired")).isFalse();

        store.revoke("missing-expiry", null);
        assertThat(store.isRevoked("missing-expiry")).isTrue();

        store.revoke("active", Instant.now().plusSeconds(60));
        assertThat(store.isRevoked("active")).isTrue();
    }
}
