package ro.marketplace.application.service.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuthServiceImpl;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.CreditGrantRepository;
import ro.marketplace.domain.port.PasswordHasher;
import ro.marketplace.domain.port.UserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UserRepository userRepository;
    @Mock
    private CreditGrantRepository creditGrantRepository;
    @Mock
    private WalletService walletService;
    @Mock
    private PasswordHasher passwordHasher;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(userRepository, creditGrantRepository, walletService,
                passwordHasher, new DirectUnitOfWork(), CLOCK);
    }

    @Test
    @DisplayName("an account without a password hash cannot authenticate")
    void accountWithoutPasswordHash() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).email("pro@example.com").passwordHash(null).build();
        when(userRepository.findByEmail("pro@example.com")).thenReturn(Optional.of(user));

        assertThat(authService.authenticate("pro@example.com", "Secret123!")).isEmpty();

        verify(passwordHasher, never()).matches(any(), any());
        verify(userRepository).registerFailedLogin(org.mockito.ArgumentMatchers.eq(userId),
                org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    @DisplayName("a successful login with a clean history does not reset anything")
    void successfulLoginWithCleanHistory() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).email("pro@example.com")
                .passwordHash("hash").loginAttemptsCount(0).build();
        when(userRepository.findByEmail("pro@example.com")).thenReturn(Optional.of(user));
        when(passwordHasher.matches("Secret123!", "hash")).thenReturn(true);

        assertThat(authService.authenticate("pro@example.com", "Secret123!")).contains(user);

        verify(userRepository, never()).resetLoginState(any());
    }

    @Test
    @DisplayName("an over-long password is rejected before composition checks")
    void registerRejectsOverLongPassword() {
        assertThatThrownBy(() -> authService.register("pro@example.com", "a".repeat(129),
                "Pro", "pro", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("between");
    }

    @Test
    @DisplayName("a missing role is rejected")
    void registerRejectsNullRole() {
        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!",
                "Pro", null, null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("client");
    }

    @Test
    @DisplayName("a client registration has no professional profile")
    void registerClientHasNoProfile() {
        when(passwordHasher.encode("Secret123!")).thenReturn("hash");
        when(userRepository.existsByEmail("client@example.com")).thenReturn(false);
        when(userRepository.create(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User created = authService.register("client@example.com", "Secret123!", "Client",
                "client", null, null);

        assertThat(created.getRole()).isEqualTo(UserRole.CLIENT);
        assertThat(created.getProfessionalProfile()).isNull();
    }

    @Test
    @DisplayName("a missing email is rejected as required")
    void registerRejectsNullEmail() {
        assertThatThrownBy(() -> authService.register(null, "Secret123!", "Pro", "pro", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Email");
    }

    @Test
    @DisplayName("a blank email is rejected as required")
    void registerRejectsBlankEmail() {
        assertThatThrownBy(() -> authService.register("   ", "Secret123!", "Pro", "pro", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Email");
    }
}
