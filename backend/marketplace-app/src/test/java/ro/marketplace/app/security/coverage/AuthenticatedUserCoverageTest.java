package ro.marketplace.app.security.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.security.AuthenticatedUser;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthenticatedUserCoverageTest {

    @Test
    @DisplayName("a missing token is rejected when authentication is mandatory")
    void missingToken() {
        assertThatThrownBy(() -> AuthenticatedUser.from(null))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class)
                .hasMessageContaining("Authentication is required");
        assertThat(AuthenticatedUser.optional(null)).isNull();
    }

    @Test
    @DisplayName("a non-UUID subject is rejected")
    void invalidSubject() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("not-a-uuid")
                .issuedAt(Instant.now())
                .build();

        assertThatThrownBy(() -> AuthenticatedUser.from(jwt))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class)
                .hasMessageContaining("UUID");
    }

    @Test
    @DisplayName("display name falls back to email and then the id")
    void displayNameFallbacks() {
        UUID id = UUID.randomUUID();
        Jwt withEmail = Jwt.withTokenValue("token").header("alg", "none")
                .subject(id.toString()).issuedAt(Instant.now())
                .claim("email", "pro@example.com").build();
        assertThat(AuthenticatedUser.from(withEmail).displayName()).isEqualTo("pro@example.com");

        Jwt withoutEmail = Jwt.withTokenValue("token").header("alg", "none")
                .subject(id.toString()).issuedAt(Instant.now()).build();
        assertThat(AuthenticatedUser.from(withoutEmail).displayName()).isEqualTo(id.toString());
    }

    @Test
    @DisplayName("role claims are normalized and null entries are ignored")
    void rolesNormalization() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .claim("roles", java.util.Arrays.asList(" admin ", null, "  "))
                .claim("role", " pro ")
                .build();

        AuthenticatedUser user = AuthenticatedUser.from(jwt);

        assertThat(user.roles()).containsExactlyInAnyOrder("ADMIN", "PRO");
        assertThat(user.isAdmin()).isTrue();
        assertThat(user.isProfessional()).isTrue();
    }

    @Test
    @DisplayName("a null role set becomes empty")
    void nullRolesBecomeEmpty() {
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "pro@example.com", "Pro", null);

        assertThat(user.roles()).isEmpty();
    }

    @Test
    @DisplayName("a blank name claim falls back to the email")
    void blankNameFallsBackToEmail() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .claim("name", "  ").claim("email", "pro@example.com").build();

        assertThat(AuthenticatedUser.from(jwt).displayName()).isEqualTo("pro@example.com");
    }

    @Test
    @DisplayName("a blank single role claim is ignored")
    void blankSingleRoleIgnored() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .claim("role", "  ").build();

        assertThat(AuthenticatedUser.from(jwt).roles()).isEmpty();
    }
}
