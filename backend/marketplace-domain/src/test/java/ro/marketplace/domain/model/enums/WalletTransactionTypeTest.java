package ro.marketplace.domain.model.enums;

import ro.marketplace.domain.model.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WalletTransactionTypeTest {

    @Test
    @DisplayName("db values round-trip and ignore case and surrounding spaces")
    void fromDbValue() {
        assertThat(WalletTransactionType.LEAD_PURCHASE.getDbValue()).isEqualTo("lead_purchase");
        assertThat(WalletTransactionType.fromDbValue("lead_purchase"))
                .isEqualTo(WalletTransactionType.LEAD_PURCHASE);
        assertThat(WalletTransactionType.fromDbValue(" REFUND "))
                .isEqualTo(WalletTransactionType.REFUND);
        assertThat(WalletTransactionType.fromDbValue("Top_Up"))
                .isEqualTo(WalletTransactionType.TOP_UP);
        assertThat(WalletTransactionType.fromDbValue("bonus"))
                .isEqualTo(WalletTransactionType.BONUS);
    }

    @Test
    @DisplayName("unknown values are rejected")
    void rejectsUnknownValues() {
        assertThatThrownBy(() -> WalletTransactionType.fromDbValue("chargeback"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
