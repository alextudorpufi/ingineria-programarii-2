package ro.marketplace.application.service.wallet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.WalletServiceImpl;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.model.Credits;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.WalletTransaction;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.domain.port.WalletTransactionRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UserRepository userRepository;
    @Mock
    private WalletTransactionRepository walletTransactionRepository;
    @Mock
    private AuditService auditService;

    private WalletServiceImpl walletService;

    @BeforeEach
    void setUp() {
        walletService = new WalletServiceImpl(userRepository, walletTransactionRepository,
                auditService, new DirectUnitOfWork(), CLOCK);
        when(walletTransactionRepository.append(any(WalletTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void existingUser(UUID userId) {
        when(userRepository.findById(userId)).thenReturn(Optional.of(User.builder()
                .id(userId).email("user@example.com").creditsBalance(Credits.of(100)).build()));
    }

    @Test
    @DisplayName("a null amount description falls back to friendly defaults")
    void defaultDescriptions() {
        UUID userId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        existingUser(userId);
        when(userRepository.addCredits(userId, 10)).thenReturn(OptionalInt.of(110));
        when(userRepository.deductCredits(userId, 10)).thenReturn(OptionalInt.of(90));

        WalletTransaction topUp = walletService.topUpCredits(userId, 10, null);
        WalletTransaction purchase = walletService.deductCredits(userId, 10, null, leadId);
        WalletTransaction refund = walletService.refundCredits(userId, 10, null, leadId, "admin");
        WalletTransaction bonus = walletService.grantBonusCredits(userId, 10, null, "admin");

        assertThat(topUp.getDescription()).isEqualTo("Top-up 10 credits");
        assertThat(purchase.getDescription()).isEqualTo("Purchased lead with 10 credits");
        assertThat(refund.getDescription()).isEqualTo("Refund 10 credits");
        assertThat(bonus.getDescription()).isEqualTo("Bonus 10 credits");
    }

    @Test
    @DisplayName("blank actors fall back to admin and system respectively")
    void blankActorsFallBack() {
        UUID userId = UUID.randomUUID();
        existingUser(userId);
        when(userRepository.addCredits(userId, 10)).thenReturn(OptionalInt.of(110));

        walletService.refundCredits(userId, 10, "refund", null, "  ");
        walletService.refundCredits(userId, 10, "refund", null, null);
        walletService.grantBonusCredits(userId, 10, "bonus", null);
        walletService.grantBonusCredits(userId, 10, "bonus", "  ");

        verify(auditService, org.mockito.Mockito.times(2))
                .recordEvent(eq("User"), eq(userId.toString()), any(), eq("admin"), any());
        verify(auditService, org.mockito.Mockito.times(2))
                .recordEvent(eq("User"), eq(userId.toString()), any(), eq("system"), any());
    }
}
