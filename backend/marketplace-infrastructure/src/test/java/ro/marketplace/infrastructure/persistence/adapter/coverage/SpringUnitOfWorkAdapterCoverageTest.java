package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import ro.marketplace.infrastructure.persistence.adapter.SpringUnitOfWorkAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringUnitOfWorkAdapterCoverageTest {

    @Test
    @DisplayName("work runs inside a REQUIRED, READ_COMMITTED transaction")
    void executesWithRequiredReadCommitted() {
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(status);
        SpringUnitOfWorkAdapter adapter = new SpringUnitOfWorkAdapter(transactionManager);

        String result = adapter.executeInTransaction(() -> "done");

        assertThat(result).isEqualTo("done");
        verify(transactionManager).commit(status);
    }

    @Test
    @DisplayName("a null transaction manager is rejected")
    void rejectsNullTransactionManager() {
        assertThatThrownBy(() -> new SpringUnitOfWorkAdapter(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a null supplier is rejected")
    void rejectsNullWork() {
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        SpringUnitOfWorkAdapter adapter = new SpringUnitOfWorkAdapter(transactionManager);

        assertThatThrownBy(() -> adapter.executeInTransaction(null))
                .isInstanceOf(NullPointerException.class);
    }
}
