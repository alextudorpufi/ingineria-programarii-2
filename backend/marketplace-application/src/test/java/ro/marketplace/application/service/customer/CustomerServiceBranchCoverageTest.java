package ro.marketplace.application.service.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.CustomerServiceImpl;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.domain.port.CustomerRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Mock
    private CustomerRepository customerRepository;

    private CustomerServiceImpl customerService;

    @BeforeEach
    void setUp() {
        customerService = new CustomerServiceImpl(customerRepository, new DirectUnitOfWork(), CLOCK);
        org.mockito.Mockito.lenient().when(customerRepository.save(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("create keeps a supplied id and creation timestamp")
    void createKeepsSuppliedIdentity() {
        UUID id = UUID.randomUUID();
        Customer customer = Customer.builder().id(id).name("Ana").email("ana@example.com")
                .createdAt(NOW).build();

        Customer created = customerService.createCustomer(customer);

        assertThat(created.getId()).isEqualTo(id);
        assertThat(created.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("a blank phone is normalised to null")
    void blankPhoneBecomesNull() {
        Customer customer = Customer.builder().name("Ana").email("ana@example.com").phone("  ").build();

        assertThat(customerService.createCustomer(customer).getPhone()).isNull();
    }

    @Test
    @DisplayName("a missing name is rejected")
    void missingNameRejected() {
        Customer customer = Customer.builder().name(null).email("ana@example.com").build();

        assertThatThrownBy(() -> customerService.createCustomer(customer))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("an update without a version and with the same email is accepted")
    void updateWithoutVersionAndSameEmail() {
        UUID id = UUID.randomUUID();
        Customer existing = Customer.builder().id(id).name("Old").email("old@example.com")
                .version(2L).build();
        when(customerRepository.findById(id)).thenReturn(Optional.of(existing));

        Customer updated = customerService.updateCustomer(id, Customer.builder()
                .name("New").email("old@example.com").build());

        assertThat(updated.getName()).isEqualTo("New");
    }

    @Test
    @DisplayName("an update to an email already in use is rejected")
    void updateToTakenEmailRejected() {
        UUID id = UUID.randomUUID();
        Customer existing = Customer.builder().id(id).name("Old").email("old@example.com")
                .version(2L).build();
        when(customerRepository.findById(id)).thenReturn(Optional.of(existing));
        when(customerRepository.existsByEmail("taken@example.com")).thenReturn(true);

        assertThatThrownBy(() -> customerService.updateCustomer(id, Customer.builder()
                .name("New").email("taken@example.com").version(2L).build()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already in use");
    }

    @Test
    @DisplayName("an update to a free email is accepted")
    void updateToFreeEmailAccepted() {
        UUID id = UUID.randomUUID();
        Customer existing = Customer.builder().id(id).name("Old").email("old@example.com")
                .version(2L).build();
        when(customerRepository.findById(id)).thenReturn(Optional.of(existing));
        when(customerRepository.existsByEmail("new@example.com")).thenReturn(false);

        Customer updated = customerService.updateCustomer(id, Customer.builder()
                .name("New").email("new@example.com").version(2L).build());

        assertThat(updated.getEmail()).isEqualTo("new@example.com");
    }
}
