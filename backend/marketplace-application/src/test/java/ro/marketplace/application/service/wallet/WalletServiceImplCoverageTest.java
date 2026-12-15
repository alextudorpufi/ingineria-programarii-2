package ro.marketplace.application.service.wallet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.application.service.WalletServiceImpl;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Credits;
import ro.marketplace.domain.model.PageResult;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.WalletTransaction;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.domain.port.WalletTransactionRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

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
                auditService, DIRECT, CLOCK);
    }

    private void existingUser(UUID userId) {
        when(userRepository.findById(userId)).thenReturn(Optional.of(User.builder()
                .id(userId).email("user@example.com").creditsBalance(Credits.of(100)).build()));
    }

    @Test
    @DisplayName("a credit operation fails when the repository cannot update the balance")
    void topUpFailsWhenBalanceUpdateMisses() {
        UUID userId = UUID.randomUUID();
        existingUser(userId);
        when(userRepository.addCredits(userId, 10)).thenReturn(OptionalInt.empty());

        assertThatThrownBy(() -> walletService.topUpCredits(userId, 10, "top up"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a refund fails when the repository cannot update the balance")
    void refundFailsWhenBalanceUpdateMisses() {
        UUID userId = UUID.randomUUID();
        existingUser(userId);
        when(userRepository.addCredits(userId, 10)).thenReturn(OptionalInt.empty());

        assertThatThrownBy(() -> walletService.refundCredits(userId, 10, "refund", null, "admin"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a bonus fails when the repository cannot update the balance")
    void bonusFailsWhenBalanceUpdateMisses() {
        UUID userId = UUID.randomUUID();
        existingUser(userId);
        when(userRepository.addCredits(userId, 10)).thenReturn(OptionalInt.empty());

        assertThatThrownBy(() -> walletService.grantBonusCredits(userId, 10, "bonus", "admin"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("transaction pages are clamped and reject a missing user id")
    void transactionPagesAreClamped() {
        UUID userId = UUID.randomUUID();
        PageResult<WalletTransaction> page = new PageResult<>(List.of(), 0, 0, 1);
        when(walletTransactionRepository.findPageByUserId(userId, 0, 1)).thenReturn(page);

        assertThat(walletService.getUserTransactions(userId, -3, 0)).isSameAs(page);
        assertThatThrownBy(() -> walletService.getUserTransactions(null, 0, 10))
                .isInstanceOf(NullPointerException.class);

        verify(walletTransactionRepository).findPageByUserId(userId, 0, 1);
    }

    @Test
    @DisplayName("the balance is read from the user's value object")
    void balance() {
        UUID userId = UUID.randomUUID();
        existingUser(userId);

        assertThat(walletService.getBalance(userId)).isEqualTo(100);
    }

    @Test
    @DisplayName("credits per operation are capped")
    void creditsAreCappedPerOperation() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> walletService.topUpCredits(userId, 10_001, "too many"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("10000");
        assertThatThrownBy(() -> walletService.topUpCredits(userId, 0, "zero"))
                .isInstanceOf(ValidationException.class);
    }
}
