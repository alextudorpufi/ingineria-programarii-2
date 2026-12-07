package ro.marketplace.e2e.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticationE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("a client can register, log in, and read the authenticated profile")
    void registerLoginAndProfile() {
        Account account = registerClient();

        ApiResponse login = post("/api/auth/login",
                Map.of("email", account.email(), "password", account.password()));
        assertThat(login.status()).isEqualTo(200);
        String token = login.body().path("token").asText();
        assertThat(token).isNotBlank();
        assertThat(login.body().path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(login.body().path("user").path("email").asText()).isEqualTo(account.email());
        assertThat(login.body().path("user").path("role").asText()).isEqualTo("client");
        assertThat(login.body().path("user").path("creditsBalance").asInt()).isZero();

        ApiResponse me = get("/api/auth/me", token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body().path("id").asText()).isEqualTo(account.id().toString());
        assertThat(me.body().path("phone").asText()).isEqualTo(CLIENT_PHONE);
    }

    @Test
    @DisplayName("duplicate registration and invalid credentials are rejected")
    void duplicateAndInvalidCredentials() {
        Account account = registerClient();

        Map<String, Object> duplicate = new LinkedHashMap<>();
        duplicate.put("email", account.email());
        duplicate.put("password", DEFAULT_PASSWORD);
        duplicate.put("name", "Duplicate");
        duplicate.put("role", "client");
        ApiResponse duplicateResponse = post("/api/auth/register", duplicate);
        assertProblem(duplicateResponse, 409, "conflict");

        ApiResponse wrongPassword = post("/api/auth/login",
                Map.of("email", account.email(), "password", "WrongPass1"));
        assertProblem(wrongPassword, 401, "unauthorized");

        ApiResponse unknownAccount = post("/api/auth/login",
                Map.of("email", "nobody-" + account.id() + "@e2e.test",
                        "password", DEFAULT_PASSWORD));
        assertProblem(unknownAccount, 401, "unauthorized");
    }

    @Test
    @DisplayName("registration validation rejects weak passwords and administrator roles")
    void registrationValidation() {
        Map<String, Object> weak = new LinkedHashMap<>();
        weak.put("email", "weak-" + java.util.UUID.randomUUID() + "@e2e.test");
        weak.put("password", "Sh0rt");
        weak.put("name", "Weak");
        weak.put("role", "client");

        ApiResponse weakResponse = post("/api/auth/register", weak);
        assertProblem(weakResponse, 400, "validation");
        assertThat(weakResponse.body().path("invalidParams").path("password").asText())
                .contains("between 8 and 128");

        Map<String, Object> admin = new LinkedHashMap<>();
        admin.put("email", "admin-attempt-" + java.util.UUID.randomUUID() + "@e2e.test");
        admin.put("password", DEFAULT_PASSWORD);
        admin.put("name", "Admin attempt");
        admin.put("role", "admin");

        assertProblem(post("/api/auth/register", admin), 422, "validation");
    }

    @Test
    @DisplayName("refreshing a session revokes the token that was presented")
    void refreshRotatesAndRevokesToken() {
        Account account = registerClient();

        ApiResponse refreshed = post("/api/auth/refresh", account.token(), null);
        assertThat(refreshed.status()).isEqualTo(200);
        String newToken = refreshed.body().path("token").asText();
        assertThat(newToken).isNotBlank().isNotEqualTo(account.token());

        assertThat(get("/api/auth/me", account.token()).status()).isEqualTo(401);
        assertThat(get("/api/auth/me", newToken).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("logging out revokes the presented token and anonymous profile reads fail")
    void logoutRevokesToken() {
        Account account = registerClient();

        ApiResponse logout = post("/api/auth/logout", account.token(), null);
        assertThat(logout.status()).isEqualTo(204);

        assertThat(get("/api/auth/me", account.token()).status()).isEqualTo(401);
        assertProblem(get("/api/auth/me"), 401, "unauthorized");
    }

    @Test
    @DisplayName("the user profile exposes only non-sensitive account fields")
    void profileDoesNotExposeSecrets() {
        Account account = registerPro();
        JsonNode profile = get("/api/auth/me", account.token()).body();

        assertThat(profile.has("passwordHash")).isFalse();
        assertThat(profile.path("role").asText()).isEqualTo("pro");
        assertThat(profile.path("proVerified").asBoolean()).isFalse();
    }
}
