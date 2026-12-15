package ro.marketplace.application.service.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuthServiceImpl;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Credits;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.CreditGrantRepository;
import ro.marketplace.domain.port.PasswordHasher;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.application.service.WalletService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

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
                passwordHasher, DIRECT, CLOCK);
    }

    @Test
    @DisplayName("blank credentials and over-long passwords never reach the repository")
    void authenticateRejectsInvalidCandidates() {
        assertThat(authService.authenticate(null, "Secret123!")).isEmpty();
        assertThat(authService.authenticate("  ", "Secret123!")).isEmpty();
        assertThat(authService.authenticate("pro@example.com", null)).isEmpty();
        assertThat(authService.authenticate("pro@example.com", "")).isEmpty();
        assertThat(authService.authenticate("pro@example.com", "a".repeat(73))).isEmpty();

        verify(userRepository, never()).findByEmail(anyString());
    }

    @Test
    @DisplayName("a successful login clears a previous failed-attempt counter")
    void successfulLoginResetsFailedAttempts() {
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email("pro@example.com")
                .passwordHash("stored-hash")
                .role(UserRole.PRO)
                .loginAttemptsCount(3)
                .build();
        when(userRepository.findByEmail("pro@example.com")).thenReturn(Optional.of(user));
        when(passwordHasher.matches("Secret123!", "stored-hash")).thenReturn(true);

        assertThat(authService.authenticate("pro@example.com", "Secret123!")).contains(user);

        verify(userRepository).resetLoginState(userId);
    }

    @Test
    @DisplayName("registration rejects passwords above the BCrypt byte limit")
    void registerRejectsPasswordAboveBcryptLimit() {
        String password = "a".repeat(72) + "1";

        assertThatThrownBy(() -> authService.register("pro@example.com", password, "Pro", "pro", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("72 bytes");
    }

    @Test
    @DisplayName("registration requires an explicit, non-admin role")
    void registerRejectsMissingAndAdminRoles() {
        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!", "Pro", " ", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("client");
        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!", "Pro", "admin", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("client");
        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!", "Pro", "superuser", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("client");
    }

    @Test
    @DisplayName("registration rejects an already existing email")
    void registerRejectsDuplicateEmail() {
        when(passwordHasher.encode("Secret123!")).thenReturn("hash");
        when(userRepository.existsByEmail("pro@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!", "Pro", "pro", null, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    @DisplayName("registration rejects a missing required text field")
    void registerRejectsMissingName() {
        assertThatThrownBy(() -> authService.register("pro@example.com", "Secret123!", null, "pro", null, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Name");
    }

    @Test
    @DisplayName("findById forwards to the repository and rejects null")
    void findById() {
        UUID id = UUID.randomUUID();
        User user = User.builder().id(id).build();
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        assertThat(authService.findById(id)).contains(user);
        assertThatThrownBy(() -> authService.findById(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("isVerifiedProfessional reports the repository state and tolerates missing users")
    void isVerifiedProfessional() {
        UUID verifiedId = UUID.randomUUID();
        UUID unverifiedId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(verifiedId))
                .thenReturn(Optional.of(User.builder().id(verifiedId).proVerified(true).build()));
        when(userRepository.findById(unverifiedId))
                .thenReturn(Optional.of(User.builder().id(unverifiedId).proVerified(false).build()));
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThat(authService.isVerifiedProfessional(verifiedId)).isTrue();
        assertThat(authService.isVerifiedProfessional(unverifiedId)).isFalse();
        assertThat(authService.isVerifiedProfessional(missingId)).isFalse();
        assertThatThrownBy(() -> authService.isVerifiedProfessional(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("verification rejects a non-positive credit grant")
    void verifyRejectsNonPositiveCredits() {
        assertThatThrownBy(() -> authService.verifyProfessionalAndGrantCredits(
                UUID.randomUUID(), 0, UUID.randomUUID()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("positive");
    }

    @Test
    @DisplayName("verification rejects non-professional accounts")
    void verifyRejectsNonProfessional() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().id(userId).role(UserRole.CLIENT).build()));

        assertThatThrownBy(() -> authService.verifyProfessionalAndGrantCredits(
                userId, 10, UUID.randomUUID()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Only professional");
    }

    @Test
    @DisplayName("verification enforces the lifetime free-credit cap")
    void verifyEnforcesLifetimeCap() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder()
                        .id(userId).role(UserRole.PRO).proVerified(false)
                        .creditsBalance(Credits.ZERO).build()));
        when(creditGrantRepository.sumAmountByUserId(userId)).thenReturn(25L);

        assertThatThrownBy(() -> authService.verifyProfessionalAndGrantCredits(
                userId, 10, UUID.randomUUID()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("lifetime");

        verify(walletService, never()).grantBonusCredits(any(), anyInt(), anyString(), anyString());
    }
}
