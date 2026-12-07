package ro.marketplace.domain.model.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.Credits;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.PageResult;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.model.WalletTransaction;
import ro.marketplace.domain.model.WalletTransactionType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Targets defensive branches (null/default guards) that the happy-path domain
 * tests do not exercise.
 */
class DomainBranchCoverageTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Test
    @DisplayName("a purchase without a status reports an unknown status when mutated")
    void purchaseWithoutStatus() {
        CreditPurchase purchase = new CreditPurchase(UUID.randomUUID(), UUID.randomUUID(), "starter",
                10, 1_000, "RON", null, "key", null, null, null, NOW, NOW);

        assertThatThrownBy(() -> purchase.markPaid(UUID.randomUUID(), NOW))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("unknown");
    }

    @Test
    @DisplayName("a dispute without a status reports an unknown status when resolved")
    void disputeWithoutStatus() {
        Dispute dispute = new Dispute();

        assertThatThrownBy(() -> dispute.resolve(true, "note", NOW))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("unknown");
    }

    @Test
    @DisplayName("null preferred capabilities are exposed as an empty list")
    void nullPreferredCapabilities() {
        Lead lead = new Lead();
        lead.setPreferredCapabilities(List.of("web"));
        assertThat(lead.getPreferredCapabilities()).containsExactly("web");

        lead.setPreferredCapabilities(null);
        assertThat(lead.getPreferredCapabilities()).isEmpty();
    }

    @Test
    @DisplayName("negative budgets are rejected in every combination")
    void negativeBudgetCombinations() {
        assertThatThrownBy(() -> leadWith(null, BigDecimal.ONE.negate()).validateForCreation())
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> leadWith(BigDecimal.ONE.negate(), null).validateForCreation())
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> leadWith(BigDecimal.ONE.negate(), BigDecimal.ONE).validateForCreation())
                .isInstanceOf(ValidationException.class);

        assertThatCode(() -> leadWith(null, BigDecimal.ONE).validateForCreation())
                .doesNotThrowAnyException();
        assertThatCode(() -> leadWith(BigDecimal.ONE, null).validateForCreation())
                .doesNotThrowAnyException();
    }

    private static Lead leadWith(BigDecimal min, BigDecimal max) {
        return Lead.builder().budgetMin(min).budgetMax(max).build();
    }

    @Test
    @DisplayName("an overflow-sized total element count caps the page count")
    void totalPagesOverflow() {
        PageResult<String> page = new PageResult<>(List.of(), Long.MAX_VALUE, 0, 1);

        assertThat(page.totalPages()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("role checks return false for the other roles")
    void roleChecks() {
        assertThat(UserRole.PRO.isClient()).isFalse();
        assertThat(UserRole.ADMIN.isClient()).isFalse();
        assertThat(UserRole.CLIENT.isPro()).isFalse();
        assertThat(UserRole.ADMIN.isPro()).isFalse();
    }

    @Test
    @DisplayName("zero credits reuse the shared zero value")
    void zeroCredits() {
        assertThat(Credits.of(0)).isSameAs(Credits.ZERO);
        assertThat(Credits.of(5).asInt()).isEqualTo(5);
    }

    @Test
    @DisplayName("each ledger type validates its sign and description")
    void walletTransactionBranches() {
        assertThat(WalletTransaction.builder().type(WalletTransactionType.LEAD_PURCHASE)
                .amount(-1).balanceAfter(5).description("bought").build().validate())
                .isNotNull();

        for (WalletTransactionType type : List.of(WalletTransactionType.REFUND,
                WalletTransactionType.TOP_UP, WalletTransactionType.BONUS)) {
            assertThat(WalletTransaction.builder().type(type).amount(1).balanceAfter(5)
                    .description("credit").build().validate()).isNotNull();
        }

        assertThatThrownBy(() -> WalletTransaction.builder()
                .type(WalletTransactionType.LEAD_PURCHASE).amount(-1).balanceAfter(5)
                .description(" ").build().validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("description");

        assertThatThrownBy(() -> WalletTransaction.builder()
                .type(WalletTransactionType.LEAD_PURCHASE).amount(-1).balanceAfter(5)
                .description(null).build().validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("description");
    }
}
