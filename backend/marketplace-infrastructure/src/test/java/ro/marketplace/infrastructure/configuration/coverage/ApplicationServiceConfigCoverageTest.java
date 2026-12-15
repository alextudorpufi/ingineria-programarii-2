package ro.marketplace.infrastructure.configuration.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.AuthService;
import ro.marketplace.application.service.CreditPaymentService;
import ro.marketplace.application.service.CustomerService;
import ro.marketplace.application.service.DisputeService;
import ro.marketplace.application.service.LeadService;
import ro.marketplace.application.service.ProfessionalProfileService;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.domain.port.AuditLogRepository;
import ro.marketplace.domain.port.CreditGrantRepository;
import ro.marketplace.domain.port.CreditPurchaseRepository;
import ro.marketplace.domain.port.CurrentActorProvider;
import ro.marketplace.domain.port.CustomerRepository;
import ro.marketplace.domain.port.DisputeRepository;
import ro.marketplace.domain.port.LeadRepository;
import ro.marketplace.domain.port.PasswordHasher;
import ro.marketplace.domain.port.ServiceCategoryRepository;
import ro.marketplace.domain.port.StripePaymentGateway;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.domain.port.WalletTransactionRepository;
import ro.marketplace.infrastructure.configuration.ApplicationServiceConfig;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ApplicationServiceConfigCoverageTest {

    private final ApplicationServiceConfig config = new ApplicationServiceConfig();

    @Test
    @DisplayName("the shared clock is pinned to UTC")
    void clockIsUtc() {
        Clock clock = config.clock();

        assertThat(clock.getZone()).isEqualTo(java.time.ZoneOffset.UTC);
    }

    @Test
    @DisplayName("every application service bean is constructed")
    void serviceBeans() {
        UserRepository users = mock(UserRepository.class);
        CreditGrantRepository grants = mock(CreditGrantRepository.class);
        WalletTransactionRepository transactions = mock(WalletTransactionRepository.class);
        CustomerRepository customers = mock(CustomerRepository.class);
        AuditLogRepository auditLogs = mock(AuditLogRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        DisputeRepository disputes = mock(DisputeRepository.class);
        ServiceCategoryRepository categories = mock(ServiceCategoryRepository.class);
        CreditPurchaseRepository purchases = mock(CreditPurchaseRepository.class);
        StripePaymentGateway gateway = mock(StripePaymentGateway.class);
        PasswordHasher passwordHasher = mock(PasswordHasher.class);
        UnitOfWork unitOfWork = mock(UnitOfWork.class);
        CurrentActorProvider actorProvider = mock(CurrentActorProvider.class);
        Clock clock = config.clock();

        AuditService auditService = config.auditService(auditLogs, clock, actorProvider);
        WalletService walletService = config.walletService(users, transactions, auditService, unitOfWork, clock);

        assertThat(config.customerService(customers, unitOfWork, clock)).isInstanceOf(CustomerService.class);
        assertThat(config.authService(users, grants, walletService, passwordHasher, unitOfWork, clock))
                .isInstanceOf(AuthService.class);
        assertThat(config.professionalProfileService(users, categories, unitOfWork))
                .isInstanceOf(ProfessionalProfileService.class);
        assertThat(auditService).isInstanceOf(AuditService.class);
        assertThat(walletService).isInstanceOf(WalletService.class);
        assertThat(config.creditPaymentService(purchases, gateway, walletService, unitOfWork, clock,
                "http://localhost:3000")).isInstanceOf(CreditPaymentService.class);
        assertThat(config.leadService(leads, categories, users, walletService, auditService, unitOfWork, clock))
                .isInstanceOf(LeadService.class);
        assertThat(config.disputeService(disputes, leads, users, transactions, walletService, auditService,
                unitOfWork, clock)).isInstanceOf(DisputeService.class);
    }
}
