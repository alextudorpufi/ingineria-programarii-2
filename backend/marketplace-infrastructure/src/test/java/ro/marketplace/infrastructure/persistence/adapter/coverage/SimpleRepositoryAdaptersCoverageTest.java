package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.infrastructure.persistence.adapter.CreditGrantRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.adapter.ServiceCategoryRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.adapter.WalletTransactionRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.WalletTransactionEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataCreditGrantRepository;
import ro.marketplace.infrastructure.persistence.repository.SpringDataServiceCategoryRepository;
import ro.marketplace.infrastructure.persistence.repository.SpringDataWalletTransactionRepository;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SimpleRepositoryAdaptersCoverageTest {

    @Mock
    private SpringDataCreditGrantRepository grantRepository;
    @Mock
    private SpringDataServiceCategoryRepository categoryRepository;
    @Mock
    private SpringDataWalletTransactionRepository walletTransactionRepository;

    @Test
    @DisplayName("credit grant sums are delegated and the user id is required")
    void grantSums() {
        UUID userId = UUID.randomUUID();
        CreditGrantRepositoryAdapter adapter = new CreditGrantRepositoryAdapter(grantRepository);
        when(grantRepository.sumAmountByUserId(userId)).thenReturn(12L);

        assertThat(adapter.sumAmountByUserId(userId)).isEqualTo(12);
        assertThatThrownBy(() -> adapter.sumAmountByUserId(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("service categories exist and expose an optional average price")
    void categories() {
        ServiceCategoryRepositoryAdapter adapter = new ServiceCategoryRepositoryAdapter(categoryRepository);
        when(categoryRepository.existsById("it")).thenReturn(true);
        when(categoryRepository.findAvgLeadPriceById("it")).thenReturn(Optional.of(45));

        assertThat(adapter.existsById("it")).isTrue();
        assertThat(adapter.findAvgLeadPriceById("it")).hasValue(45);
        assertThatThrownBy(() -> adapter.existsById(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("an unknown category has an empty average price")
    void unknownCategory() {
        ServiceCategoryRepositoryAdapter adapter = new ServiceCategoryRepositoryAdapter(categoryRepository);
        when(categoryRepository.findAvgLeadPriceById("unknown")).thenReturn(Optional.empty());

        OptionalInt price = adapter.findAvgLeadPriceById("unknown");

        assertThat(price).isEmpty();
    }

    @Test
    @DisplayName("ledger entries for a lead are mapped in chronological order")
    void ledgerByLead() {
        UUID userId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        WalletTransactionRepositoryAdapter adapter = new WalletTransactionRepositoryAdapter(walletTransactionRepository);
        WalletTransactionEntity entity = WalletTransactionEntity.builder()
                .id(UUID.randomUUID()).userId(userId).leadId(leadId).type("lead_purchase")
                .amount(-30).description("lead").balanceAfter(70).build();
        when(walletTransactionRepository.findByUserIdAndLeadIdOrderByCreatedAtAscIdAsc(userId, leadId))
                .thenReturn(List.of(entity));

        assertThat(adapter.findByUserIdAndLeadId(userId, leadId))
                .singleElement()
                .satisfies(transaction -> assertThat(transaction.getAmount()).isEqualTo(-30));

        verify(walletTransactionRepository)
                .findByUserIdAndLeadIdOrderByCreatedAtAscIdAsc(userId, leadId);
        assertThatThrownBy(() -> adapter.findByUserIdAndLeadId(null, leadId))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.findByUserIdAndLeadId(userId, null))
                .isInstanceOf(NullPointerException.class);
    }
}
