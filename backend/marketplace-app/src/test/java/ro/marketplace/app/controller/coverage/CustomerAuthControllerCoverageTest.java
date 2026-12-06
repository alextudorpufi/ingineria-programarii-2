package ro.marketplace.app.controller.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.controller.AuthController;
import ro.marketplace.app.controller.CustomerController;
import ro.marketplace.app.dto.AuthDtos.AuthResponse;
import ro.marketplace.app.dto.CustomerResponse;
import ro.marketplace.app.dto.UpdateCustomerRequest;
import ro.marketplace.app.security.JwtTokenProvider;
import ro.marketplace.app.security.RevokedTokenStore;
import ro.marketplace.application.service.AuthService;
import ro.marketplace.application.service.CustomerService;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerAuthControllerCoverageTest {

    private static Jwt jwt(UUID userId, String email, String role) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("email", email)
                .claim("roles", List.of(role))
                .build();
    }

    @Test
    @DisplayName("customer read, update, and delete endpoints delegate to the service")
    void customerEndpoints() {
        CustomerService service = mock(CustomerService.class);
        CustomerController controller = new CustomerController(service);
        UUID id = UUID.randomUUID();
        Customer customer = Customer.builder()
                .id(id).name("Ana").email("ana@example.com").version(3L).build();
        Customer updated = Customer.builder()
                .id(id).name("Ana Updated").email("ana@example.com").version(4L).build();

        when(service.getCustomerById(id)).thenReturn(customer);
        when(service.updateCustomer(eq(id), any(Customer.class))).thenReturn(updated);

        ResponseEntity<CustomerResponse> found = controller.getCustomerById(id);
        assertThat(found.getBody().name()).isEqualTo("Ana");

        ResponseEntity<CustomerResponse> result = controller.updateCustomer(id,
                new UpdateCustomerRequest("Ana Updated", "ana@example.com", "0711", 3L));
        assertThat(result.getBody().name()).isEqualTo("Ana Updated");

        controller.deleteCustomer(id);
        verify(service).deleteCustomer(id);
    }

    @Test
    @DisplayName("refresh rotates the presented token and logout revokes it")
    void refreshAndLogout() {
        AuthService authService = mock(AuthService.class);
        JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
        RevokedTokenStore revokedTokenStore = mock(RevokedTokenStore.class);
        AuthController controller = new AuthController(authService, tokenProvider, revokedTokenStore);
        UUID userId = UUID.randomUUID();
        Jwt jwt = jwt(userId, "pro@example.com", "PRO");
        User user = User.builder().id(userId).email("pro@example.com").name("Pro")
                .role(UserRole.PRO).build();
        when(authService.findById(userId)).thenReturn(Optional.of(user));
        when(tokenProvider.generateToken(user)).thenReturn("new-token");
        when(tokenProvider.getExpiresInSeconds()).thenReturn(86_400L);

        ResponseEntity<AuthResponse> refreshed = controller.refresh(jwt);
        assertThat(refreshed.getBody().token()).isEqualTo("new-token");
        verify(revokedTokenStore).revoke(jwt.getId(), jwt.getExpiresAt());

        controller.logout(jwt);
        verify(revokedTokenStore, org.mockito.Mockito.times(2)).revoke(jwt.getId(), jwt.getExpiresAt());

        ResponseEntity<Void> anonymousLogout = controller.logout(null);
        assertThat(anonymousLogout.getStatusCode().value()).isEqualTo(204);

        assertThatThrownBy(() -> controller.refresh(null))
                .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class)
                .hasMessageContaining("bearer token");
    }
}
