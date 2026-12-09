package ro.marketplace.infrastructure.monitoring;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadRepository;

import java.util.Objects;
import java.util.UUID;

@Aspect
@Component
@Order(10)
public class LeadCapacityAspect {
    private final LeadCapacityMonitor monitor;
    private final MonitoringActions actions;
    private final SpringDataLeadRepository leads;
    private final TransactionTemplate transactions;

    public LeadCapacityAspect(LeadCapacityMonitor monitor, MonitoringActions actions,
                              SpringDataLeadRepository leads, PlatformTransactionManager transactionManager) {
        this.monitor = Objects.requireNonNull(monitor);
        this.actions = Objects.requireNonNull(actions);
        this.leads = Objects.requireNonNull(leads);
        this.transactions = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Around("execution(* ro.marketplace.domain.port.LeadRepository+.create(..)) || "
            + "execution(* ro.marketplace.domain.port.LeadRepository+.reserveSlot(..)) || "
            + "execution(* ro.marketplace.domain.port.LeadRepository+.markAssignedIfFull(..)) || "
            + "execution(* ro.marketplace.domain.port.LeadRepository+.updateStatus(..))")
    public Object observeMutation(ProceedingJoinPoint invocation) {
        return transactions.execute(status -> {
            String operation = invocation.getSignature().getName();
            Object argument = invocation.getArgs()[0];
            UUID leadId;
            if (argument instanceof Lead lead) {
                leadId = lead.getId();
                monitor.verify(new CapacitySnapshot(leadId, lead.getCurrentPros(), lead.getMaxPros(), "CREATE_REQUEST"));
            } else {
                leadId = (UUID) argument;
            }
            Object result = ClaimMonitoringAspect.proceed(invocation);
            leads.findById(leadId).ifPresent(lead -> monitor.verify(
                    new CapacitySnapshot(leadId, lead.getCurrentPros(), lead.getMaxPros(), operation)));
            MonitoringTransactions.reportCompletion(actions, LeadCapacityMonitor.PROPERTY, leadId);
            return result;
        });
    }
}
