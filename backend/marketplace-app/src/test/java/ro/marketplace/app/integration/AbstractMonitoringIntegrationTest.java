package ro.marketplace.app.integration;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import ro.marketplace.application.service.LeadService;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.model.Credits;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.LeadRepository;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.domain.port.WalletTransactionRepository;
import ro.marketplace.infrastructure.monitoring.ClaimProtocolMonitor;
import ro.marketplace.infrastructure.monitoring.LeadCapacityMonitor;
import ro.marketplace.infrastructure.monitoring.MonitoringActions;
import ro.marketplace.infrastructure.monitoring.PropertyViolationException;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadRepository;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Import(AbstractMonitoringIntegrationTest.FaultConfiguration.class)
abstract class AbstractMonitoringIntegrationTest {

    @Autowired private LeadService service;
    @Autowired private LeadRepository leads;
    @Autowired private UserRepository users;
    @Autowired private WalletTransactionRepository ledger;
    @Autowired private UnitOfWork unitOfWork;
    @Autowired private Faults faults;
    @MockitoSpyBean private MonitoringActions actions;

    private User professional;
    private Lead lead;

    @BeforeEach
    void createExistingApplicationResources() {
        User client = user(UserRole.CLIENT, 0);
        professional = user(UserRole.PRO, 1000);
        lead = createLead(client);
        clearInvocations(actions);
    }

    @AfterEach
    void clearFaults() {
        faults.workflow.remove();
        faults.corruptCapacity.remove();
    }

    @Test
    void validClaimCommitsBothMonitorsAndPersistentEffects() {
        service.claimLead(lead.getId(), professional.getId(), "Professional");
        assertThat(leads.findClaimsByLeadId(lead.getId())).hasSize(1);
        assertThat(leads.findById(lead.getId()).orElseThrow().getCurrentPros()).isEqualTo(1);
        assertThat(users.findById(professional.getId()).orElseThrow().getCreditsBalance().asInt())
                .isEqualTo(1000 - lead.getLeadPrice());
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, lead.getId(), "TRACE_COMPLETE");
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, lead.getId());
        verify(actions, atLeastOnce()).committed(LeadCapacityMonitor.PROPERTY, lead.getId());
    }

    @Test
    void missingPredecessorsAtFiniteBoundaryRollBackReservation() {
        faults.workflow.set(WorkflowFault.INCOMPLETE);
        assertThatThrownBy(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, lead.getId(), "INCOMPLETE_TRACE");
        assertNoPurchaseCommitted();
    }

    @Test
    void claimBeforeReservationIsRejectedThroughRealProxy() {
        faults.workflow.set(WorkflowFault.EARLY_CLAIM);
        assertThatThrownBy(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, lead.getId(), "CLAIMED");
        assertNoPurchaseCommitted();
    }

    @Test
    void repeatedTerminalEventRollsBackReservationDebitLedgerAndClaim() {
        faults.workflow.set(WorkflowFault.REPEAT_COMPLETION);
        assertThatThrownBy(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, lead.getId(), "COMPLETED");
        assertNoPurchaseCommitted();
    }

    @Test
    void invalidObservedCapacityRollsBackTheActualSqlReservation() {
        faults.corruptCapacity.set(true);
        assertThatThrownBy(() -> leads.reserveSlot(lead.getId())).isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(LeadCapacityMonitor.PROPERTY, lead.getId(), "reserveSlot");
        assertNoPurchaseCommitted();
    }

    @Test
    void failedExecutionCanBeRetriedWithoutLeakedMonitoringState() {
        faults.workflow.set(WorkflowFault.INCOMPLETE);
        assertThatThrownBy(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"))
                .isInstanceOf(PropertyViolationException.class);
        faults.workflow.remove();
        service.claimLead(lead.getId(), professional.getId(), "Professional");
        assertThat(leads.findById(lead.getId()).orElseThrow().getCurrentPros()).isEqualTo(1);
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, lead.getId());
    }

    @Test
    void outerTransactionRollbackNeverReportsFinalSatisfaction() {
        assertThatThrownBy(() -> unitOfWork.executeInTransaction(() -> {
            service.claimLead(lead.getId(), professional.getId(), "Professional");
            throw new ConflictException("Fail after the complete observed protocol");
        })).isInstanceOf(ConflictException.class);
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, lead.getId(), "TRACE_COMPLETE");
        assertNoPurchaseCommitted();
    }

    @Test
    void capacityBoundaryAndIndependentSequentialClaimsAreValid() {
        for (int count = 0; count < lead.getMaxPros(); count++) {
            User buyer = user(UserRole.PRO, 1000);
            service.claimLead(lead.getId(), buyer.getId(), "Professional");
        }
        assertThat(leads.findById(lead.getId()).orElseThrow().getCurrentPros()).isEqualTo(lead.getMaxPros());
        assertThatThrownBy(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"))
                .isInstanceOf(ConflictException.class);
        assertThat(leads.findClaimsByLeadId(lead.getId())).hasSize(lead.getMaxPros());
        verify(actions, times(lead.getMaxPros())).committed(ClaimProtocolMonitor.PROPERTY, lead.getId());
    }

    @Test
    void concurrentDifferentResourcesDoNotShareProtocolState() throws Exception {
        Lead second = createLead(user(UserRole.CLIENT, 0));
        User other = user(UserRole.PRO, 1000);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> service.claimLead(lead.getId(), professional.getId(), "Professional"));
            var next = pool.submit(() -> service.claimLead(second.getId(), other.getId(), "Professional"));
            assertThat(first.get(30, TimeUnit.SECONDS).getLeadId()).isEqualTo(lead.getId());
            assertThat(next.get(30, TimeUnit.SECONDS).getLeadId()).isEqualTo(second.getId());
        }
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, lead.getId());
        verify(actions).committed(ClaimProtocolMonitor.PROPERTY, second.getId());
    }

    @Test
    void invalidCreationIsRejectedByMonitorBeforeDatabaseConstraints() {
        lead.setId(UUID.randomUUID());
        lead.setCurrentPros(lead.getMaxPros() + 1);
        assertThatThrownBy(() -> leads.create(lead)).isInstanceOf(PropertyViolationException.class);
        assertThat(leads.findById(lead.getId())).isEmpty();
        verify(actions).violated(LeadCapacityMonitor.PROPERTY, lead.getId(), "CREATE_REQUEST");
    }

    private void assertNoPurchaseCommitted() {
        assertThat(leads.findById(lead.getId()).orElseThrow().getCurrentPros()).isZero();
        assertThat(leads.findClaimsByLeadId(lead.getId())).isEmpty();
        assertThat(ledger.findByUserIdAndLeadId(professional.getId(), lead.getId())).isEmpty();
        assertThat(users.findById(professional.getId()).orElseThrow().getCreditsBalance().asInt()).isEqualTo(1000);
        verify(actions, never()).committed(anyString(), eq(lead.getId()));
    }

    private User user(UserRole role, int credits) {
        UUID id = UUID.randomUUID();
        return users.create(User.builder().id(id).email(id + "@example.com").name("Monitor test user")
                .role(role).proVerified(role == UserRole.PRO).creditsBalance(Credits.of(credits))
                .rating(BigDecimal.ZERO).trustScore(BigDecimal.ZERO).build());
    }

    private Lead createLead(User client) {
        return service.createLead(Lead.builder().title("Monitoring integration lead").categoryId("it-software")
                .subcategory("Website").description("Runtime verification test").location("Bucharest")
                .budgetMin(BigDecimal.valueOf(1000)).budgetMax(BigDecimal.valueOf(2000)).budgetCurrency("RON")
                .timeline("Two weeks").clientId(client.getId()).clientCity("Bucharest").workMode(Lead.WorkMode.REMOTE)
                .passportCoherenceStatus("Undetermined").passportDuplicateRisk("Undetermined").build());
    }

    enum WorkflowFault { INCOMPLETE, EARLY_CLAIM, REPEAT_COMPLETION }

    static class Faults {
        final ThreadLocal<WorkflowFault> workflow = new ThreadLocal<>();
        final ThreadLocal<Boolean> corruptCapacity = new ThreadLocal<>();
    }

    @TestConfiguration
    static class FaultConfiguration {
        @Bean Faults monitoringFaults() { return new Faults(); }
        @Bean WorkflowFaultAspect workflowFaultAspect(Faults faults, LeadRepository leads) {
            return new WorkflowFaultAspect(faults, leads);
        }
        @Bean CapacityFaultAspect capacityFaultAspect(Faults faults, SpringDataLeadRepository leads) {
            return new CapacityFaultAspect(faults, leads);
        }
    }

    /** Test-only defects; never registered or packaged in the running application. */
    @Aspect
    @Order(5)
    static class WorkflowFaultAspect {
        private final Faults faults;
        private final LeadRepository leads;
        WorkflowFaultAspect(Faults faults, LeadRepository leads) { this.faults = faults; this.leads = leads; }

        @Around("execution(* ro.marketplace.application.service.LeadService+.claimLead(..))")
        public Object injectDefect(ProceedingJoinPoint invocation) throws Throwable {
            WorkflowFault fault = faults.workflow.get();
            UUID leadId = (UUID) invocation.getArgs()[0];
            UUID proId = (UUID) invocation.getArgs()[1];
            LeadClaim claim = LeadClaim.builder().leadId(leadId).proId(proId).build();
            if (fault == WorkflowFault.INCOMPLETE) {
                leads.reserveSlot(leadId);
                return claim;
            }
            if (fault == WorkflowFault.EARLY_CLAIM) {
                return leads.createClaim(claim);
            }
            Object result = invocation.proceed();
            if (fault == WorkflowFault.REPEAT_COMPLETION) {
                leads.markAssignedIfFull(leadId);
            }
            return result;
        }
    }

    @Aspect
    @Order(20)
    static class CapacityFaultAspect {
        private final Faults faults;
        private final SpringDataLeadRepository leads;
        CapacityFaultAspect(Faults faults, SpringDataLeadRepository leads) { this.faults = faults; this.leads = leads; }

        @Around("execution(* ro.marketplace.domain.port.LeadRepository+.reserveSlot(..))")
        public Object corruptObservedState(ProceedingJoinPoint invocation) throws Throwable {
            Object result = invocation.proceed();
            if (Boolean.TRUE.equals(faults.corruptCapacity.get())) {
                // Dirty managed state is visible to the monitor before flush; SQL constraints stay enabled.
                var entity = leads.findById((UUID) invocation.getArgs()[0]).orElseThrow();
                entity.setCurrentPros(entity.getMaxPros() + 1);
            }
            return result;
        }
    }
}
