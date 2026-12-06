package ro.marketplace.infrastructure.security.coverage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import ro.marketplace.infrastructure.security.BCryptPasswordHasher;
import ro.marketplace.infrastructure.security.SecurityContextCurrentActorProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityAndHashingCoverageTest {

    private final SecurityContextCurrentActorProvider provider = new SecurityContextCurrentActorProvider();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("an authenticated principal is exposed as the current actor")
    void authenticatedActor() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@example.com", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_ADMIN")));

        assertThat(provider.currentActor()).contains("admin@example.com");
    }

    @Test
    @DisplayName("an empty context yields no actor")
    void noAuthentication() {
        assertThat(provider.currentActor()).isEmpty();
    }

    @Test
    @DisplayName("an unauthenticated principal is ignored")
    void unauthenticatedPrincipal() {
        Authentication authentication = mock(Authentication.class);
        when(authentication.isAuthenticated()).thenReturn(false);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        assertThat(provider.currentActor()).isEmpty();
    }

    @Test
    @DisplayName("an anonymous principal is ignored")
    void anonymousPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anonymous",
                        AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertThat(provider.currentActor()).isEmpty();
    }

    @Test
    @DisplayName("password encoding and matching delegate to the encoder")
    void passwordHasher() {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode("raw")).thenReturn("encoded");
        when(encoder.matches("raw", "encoded")).thenReturn(true);
        BCryptPasswordHasher hasher = new BCryptPasswordHasher(encoder);

        assertThat(hasher.encode("raw")).isEqualTo("encoded");
        assertThat(hasher.matches("raw", "encoded")).isTrue();
    }

    @Test
    @DisplayName("a null encoder is rejected")
    void nullEncoder() {
        assertThatThrownBy(() -> new BCryptPasswordHasher(null))
                .isInstanceOf(NullPointerException.class);
    }
}
