package ro.marketplace.infrastructure.monitoring;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import ro.marketplace.application.service.*;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.model.*;
import ro.marketplace.domain.port.*;
import ro.marketplace.infrastructure.persistence.adapter.LeadRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.adapter.SpringUnitOfWorkAdapter;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadClaimRepository;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadRepository;
import ro.marketplace.infrastructure.persistence.entity.LeadEntity;

import java.time.Clock;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real Spring proxies and production services/adapters; persistence is stubbed for deterministic faults. */
class MonitoringObservationTest {
    private final UUID leadId = UUID.randomUUID();
    private final UUID professionalId = UUID.randomUUID();
    private final MonitoringActions actions = spy(new MonitoringActions());
    private final SpringDataLeadRepository storage = mock(SpringDataLeadRepository.class);
    private final SpringDataLeadClaimRepository claims = mock(SpringDataLeadClaimRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final WalletTransactionRepository ledger = mock(WalletTransactionRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final TestTransactions transactions = new TestTransactions();
    private final LeadEntity entity = LeadEntity.builder().id(leadId).maxPros(4).currentPros(0)
            .leadPrice(30).status(LeadStatus.VALIDAT.getDbValue()).build();
    private AnnotationConfigApplicationContext context;
    private LeadRepository leads;
    private LeadService service;

    @BeforeEach
    void startApplicationContext() {
        when(storage.findById(leadId)).thenAnswer(invocation -> Optional.of(entity));
        when(storage.reserveSlot(eq(leadId), anyString(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            if (entity.getCurrentPros() >= entity.getMaxPros()) {
                return 0;
            }
            entity.setCurrentPros(entity.getCurrentPros() + 1);
            return 1;
        });
        when(claims.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(users.findById(professionalId)).thenReturn(Optional.of(User.builder().id(professionalId)
                .email("monitor-test@example.com").proVerified(true).creditsBalance(Credits.of(100)).build()));
        when(users.deductCredits(professionalId, 30)).thenReturn(OptionalInt.of(70));
        when(ledger.append(any())).thenAnswer(invocation -> invocation.getArgument(0));
        context = new AnnotationConfigApplicationContext();
        context.register(ProxyConfiguration.class, ClaimMonitoringAspect.class, LeadCapacityAspect.class,
                ClaimProtocolMonitor.class, LeadCapacityMonitor.class);
        context.registerBean(MonitoringActions.class, () -> actions);
        context.registerBean(PlatformTransactionManager.class, () -> transactions);
        context.registerBean(SpringDataLeadRepository.class, () -> storage);
        context.registerBean(LeadRepository.class, () -> new LeadRepositoryAdapter(storage, claims,
                Optional::<String>empty, Clock.systemUTC()));
        context.registerBean(WalletService.class, () -> new WalletServiceImpl(users, ledger, audit,
                new SpringUnitOfWorkAdapter(transactions), Clock.systemUTC()));
        context.registerBean(LeadService.class, () -> new LeadServiceImpl(context.getBean(LeadRepository.class),
                mock(ServiceCategoryRepository.class), users, context.getBean(WalletService.class), audit,
                new SpringUnitOfWorkAdapter(transactions), Clock.systemUTC()));
        context.refresh();
        leads = context.getBean(LeadRepository.class);
        service = context.getBean(LeadService.class);
    }

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void realServicesAndRepositoryProxiesEmitBothPropertiesAndCommitActions() {
        assertThat(AopUtils.isAopProxy(service)).isTrue();
        assertThat(AopUtils.isAopProxy(leads)).isTrue();
        assertThat(AopUtils.isAopProxy(context.getBean(WalletService.class))).isTrue();
        service.claimLead(leadId, professionalId, "Professional");
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, leadId, "TRACE_COMPLETE");
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, leadId);
        verify(actions, atLeastOnce()).validated(eq(LeadCapacityMonitor.PROPERTY), eq(leadId), anyString());
        verify(actions, atLeastOnce()).committed(LeadCapacityMonitor.PROPERTY, leadId);
        assertThat(transactions.commits.get()).isEqualTo(1);
    }

    @Test
    void outOfOrderRealRepositoryInvocationIsRejectedAndRollsBack() {
        when(users.deductCredits(professionalId, 30)).thenAnswer(invocation -> {
            leads.createClaim(LeadClaim.builder().leadId(leadId).proId(professionalId).build());
            return OptionalInt.of(70);
        });
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "CLAIMED");
        verify(claims, never()).save(any());
        verify(actions, never()).committed(anyString(), any());
        assertThat(transactions.rollbacks.get()).isEqualTo(1);
    }

    @Test
    void failedDebitDoesNotAdvanceTheMonitorAndRetryStartsFresh() {
        when(users.deductCredits(professionalId, 30)).thenReturn(OptionalInt.empty(), OptionalInt.of(70));
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(ConflictException.class);
        verify(actions, never()).validated(ClaimProtocolMonitor.PROPERTY, leadId, "DEBITED");
        verify(actions, never()).committed(ClaimProtocolMonitor.PROPERTY, leadId);
        // This fixture has no database: explicitly restore the storage snapshot; SQL rollback is tested separately.
        entity.setCurrentPros(0);
        service.claimLead(leadId, professionalId, "Professional");
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, leadId);
        assertThat(transactions.rollbacks.get()).isEqualTo(1);
        assertThat(transactions.commits.get()).isEqualTo(1);
    }

    @Test
    void failedReservationDoesNotEmitAReservedEvent() {
        entity.setCurrentPros(4);
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(ConflictException.class);
        verify(actions, never()).validated(ClaimProtocolMonitor.PROPERTY, leadId, "RESERVED");
    }

    @Test
    void repeatedClaimsHaveIndependentFiniteTraces() {
        service.claimLead(leadId, professionalId, "Professional");
        service.claimLead(leadId, professionalId, "Professional");
        verify(actions, times(2)).validated(ClaimProtocolMonitor.PROPERTY, leadId, "TRACE_COMPLETE");
        verify(actions, times(2)).committed(ClaimProtocolMonitor.PROPERTY, leadId);
    }

    @Test
    void invalidPersistedCapacityIsDetectedBeforeStandaloneCommit() {
        entity.setCurrentPros(3);
        when(storage.reserveSlot(eq(leadId), anyString(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            entity.setCurrentPros(5);
            return 1;
        });
        assertThatThrownBy(() -> leads.reserveSlot(leadId)).isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(LeadCapacityMonitor.PROPERTY, leadId, "reserveSlot");
        verify(actions, never()).committed(anyString(), any());
        assertThat(transactions.rollbacks.get()).isEqualTo(1);
    }

    @Test
    void invalidCreationIsRejectedBeforePersistence() {
        Lead invalid = Lead.builder().id(leadId).currentPros(5).maxPros(4).build();
        assertThatThrownBy(() -> leads.create(invalid)).isInstanceOf(PropertyViolationException.class);
        verify(storage, never()).save(any());
        verify(actions).violated(LeadCapacityMonitor.PROPERTY, leadId, "CREATE_REQUEST");
    }

    @Test
    void allExistingLeadMutationPathsAreIntercepted() {
        when(storage.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        leads.create(Lead.builder().id(leadId).status(LeadStatus.VALIDAT).maxPros(4).build());
        leads.reserveSlot(leadId);
        leads.markAssignedIfFull(leadId);
        leads.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.FINALIZAT);
        for (String operation : new String[]{"create", "reserveSlot", "markAssignedIfFull", "updateStatus"}) {
            verify(actions).validated(LeadCapacityMonitor.PROPERTY, leadId, operation);
        }
    }

    @Test
    void consecutiveRealReservationsReachTheBoundaryWithoutOverflow() {
        for (int count = 0; count < 4; count++) {
            assertThat(leads.reserveSlot(leadId)).isTrue();
        }
        assertThat(leads.reserveSlot(leadId)).isFalse();
        assertThat(entity.getCurrentPros()).isEqualTo(4);
        verify(actions, times(5)).validated(LeadCapacityMonitor.PROPERTY, leadId, "reserveSlot");
    }

    @Test
    void failedPersistenceDoesNotReportValidationOrCommit() {
        when(storage.reserveSlot(eq(leadId), anyString(), anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("Storage failure"));
        assertThatThrownBy(() -> leads.reserveSlot(leadId)).isInstanceOf(IllegalStateException.class);
        verify(actions, never()).validated(anyString(), any(), anyString());
        verify(actions, never()).committed(anyString(), any());
        assertThat(transactions.rollbacks.get()).isEqualTo(1);
    }

    @Test
    void nestedClaimCannotReplaceTheActiveTrace() {
        when(users.deductCredits(professionalId, 30)).thenAnswer(invocation -> {
            service.claimLead(leadId, professionalId, "Nested professional");
            return OptionalInt.of(70);
        });
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "NESTED_CLAIM");
        verify(claims, never()).save(any());
        verify(actions, never()).committed(anyString(), any());
    }

    @Test
    void unrelatedDebitResultCannotAdvanceTheProtocol() {
        when(ledger.append(any())).thenReturn(WalletTransaction.builder()
                .leadId(leadId).userId(UUID.randomUUID()).build());
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "DEBIT_RESULT");
        verify(actions, never()).validated(ClaimProtocolMonitor.PROPERTY, leadId, "DEBITED");
        verify(claims, never()).save(any());
    }

    @Test
    void unrelatedReturnedClaimCannotCompleteTheTrace() {
        when(claims.save(any())).thenAnswer(invocation -> {
            ro.marketplace.infrastructure.persistence.entity.LeadClaimEntity claim = invocation.getArgument(0);
            claim.setProId(UUID.randomUUID());
            return claim;
        });
        assertThatThrownBy(() -> service.claimLead(leadId, professionalId, "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "CLAIM_RESULT");
        verify(actions, never()).validated(ClaimProtocolMonitor.PROPERTY, leadId, "TRACE_COMPLETE");
        verify(actions, never()).committed(anyString(), any());
    }

    @Configuration
    @EnableAspectJAutoProxy
    static class ProxyConfiguration { }

    /** Transaction synchronization only; never used as evidence of database rollback. */
    static class TestTransactions extends AbstractPlatformTransactionManager {
        private final ThreadLocal<Transaction> active = new ThreadLocal<>();
        private final AtomicInteger commits = new AtomicInteger();
        private final AtomicInteger rollbacks = new AtomicInteger();

        @Override
        protected Object doGetTransaction() {
            Transaction transaction = active.get();
            return transaction != null ? transaction : new Transaction();
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return ((Transaction) transaction).started;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            ((Transaction) transaction).started = true;
            active.set((Transaction) transaction);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits.incrementAndGet();
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks.incrementAndGet();
        }

        @Override
        protected void doSetRollbackOnly(DefaultTransactionStatus status) { }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            active.remove();
        }

        private static class Transaction {
            private boolean started;
        }
    }
}
