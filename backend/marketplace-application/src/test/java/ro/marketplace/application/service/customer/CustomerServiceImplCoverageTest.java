package ro.marketplace.application.service.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.CustomerServiceImpl;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.domain.port.CustomerRepository;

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
class CustomerServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

    @Mock
    private CustomerRepository customerRepository;

    private CustomerServiceImpl customerService;

    @BeforeEach
    void setUp() {
        customerService = new CustomerServiceImpl(customerRepository, DIRECT, CLOCK);
    }

    @Test
    @DisplayName("update copies the mutable fields onto the managed customer")
    void updateCopiesMutableFields() {
        UUID id = UUID.randomUUID();
        Customer existing = Customer.builder()
                .id(id).name("Ion").email("ion@example.com").phone("0700").version(2L).build();
        when(customerRepository.findById(id)).thenReturn(Optional.of(existing));
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Customer updated = Customer.builder()
                .name(" Ion Updated ")
                .email("ION@example.com")
                .phone(" 0711 ")
                .version(2L)
                .build();

        Customer result = customerService.updateCustomer(id, updated);

        assertThat(result.getName()).isEqualTo("Ion Updated");
        assertThat(result.getEmail()).isEqualTo("ion@example.com");
        assertThat(result.getPhone()).isEqualTo("0711");
        verify(customerRepository).save(existing);
    }

    @Test
    @DisplayName("changing the email to one already in use is rejected")
    void updateRejectsEmailAlreadyInUse() {
        UUID id = UUID.randomUUID();
        Customer existing = Customer.builder()
                .id(id).name("Ion").email("ion@example.com").version(1L).build();
        when(customerRepository.findById(id)).thenReturn(Optional.of(existing));
        when(customerRepository.existsByEmail("other@example.com")).thenReturn(true);

        Customer updated = Customer.builder()
                .name("Ion").email("other@example.com").version(1L).build();

        assertThatThrownBy(() -> customerService.updateCustomer(id, updated))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already in use");

        verify(customerRepository, never()).save(any());
    }

    @Test
    @DisplayName("a blank email is rejected before storage")
    void blankEmailIsRejected() {
        assertThatThrownBy(() -> customerService.updateCustomer(UUID.randomUUID(),
                Customer.builder().name("Ion").email("  ").build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Emailul");

        assertThatThrownBy(() -> customerService.createCustomer(
                Customer.builder().name("Ion").email(null).build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Emailul");
    }

    @Test
    @DisplayName("deleting a missing customer fails explicitly")
    void deleteMissingCustomer() {
        UUID id = UUID.randomUUID();
        when(customerRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.deleteCustomer(id))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(customerRepository, never()).deleteById(any());
    }
}
