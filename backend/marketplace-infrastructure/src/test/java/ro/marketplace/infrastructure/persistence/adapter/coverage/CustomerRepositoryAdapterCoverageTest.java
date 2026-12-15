package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.infrastructure.persistence.adapter.CustomerRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.CustomerEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataCustomerRepository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerRepositoryAdapterCoverageTest {

    @Mock
    private SpringDataCustomerRepository repository;

    private CustomerRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new CustomerRepositoryAdapter(repository);
    }

    @Test
    @DisplayName("updating a missing versioned customer fails explicitly")
    void updateMissingCustomer() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter.save(Customer.builder()
                .id(id).name("Name").email("e@example.com").version(1L).build()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("reads and existence checks are delegated")
    void reads() {
        UUID id = UUID.randomUUID();
        CustomerEntity entity = CustomerEntity.builder()
                .id(id).name("Name").email("e@example.com")
                .createdAt(LocalDateTime.of(2026, 1, 1, 10, 0)).version(2L).build();
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(repository.existsByEmail("e@example.com")).thenReturn(true);

        assertThat(adapter.findById(id)).isPresent();
        assertThat(adapter.existsByEmail("e@example.com")).isTrue();
        assertThatThrownBy(() -> adapter.findById(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsByEmail(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("deletion is delegated and requires an id")
    void deletion() {
        UUID id = UUID.randomUUID();

        adapter.deleteById(id);

        verify(repository).deleteById(id);
        assertThatThrownBy(() -> adapter.deleteById(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a customer without an id or a version is inserted rather than looked up")
    void insertsWhenIdentityOrVersionMissing() {
        UUID id = UUID.randomUUID();
        when(repository.save(org.mockito.ArgumentMatchers.any(CustomerEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Customer withoutVersion = adapter.save(Customer.builder()
                .id(id).name("Name").email("e@example.com").version(null).build());
        Customer withoutId = adapter.save(Customer.builder()
                .name("Name").email("e@example.com").version(1L).build());

        assertThat(withoutVersion.getId()).isEqualTo(id);
        assertThat(withoutId.getId()).isNull();
        verify(repository, org.mockito.Mockito.never()).findById(id);
    }
}
