package ro.marketplace.infrastructure.monitoring;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.WalletTransaction;

import java.util.Objects;
import java.util.UUID;

@Aspect
@Component
@Order(0)
public class ClaimMonitoringAspect {
    private final ClaimProtocolMonitor monitor;
    private final MonitoringActions actions;
    private final TransactionTemplate transactions;
    private final ThreadLocal<ClaimProtocolMonitor.Trace> activeTrace = new ThreadLocal<>();

    public ClaimMonitoringAspect(ClaimProtocolMonitor monitor, MonitoringActions actions,
                                 PlatformTransactionManager transactionManager) {
        this.monitor = Objects.requireNonNull(monitor);
        this.actions = Objects.requireNonNull(actions);
        this.transactions = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Around("execution(* ro.marketplace.application.service.LeadService+.claimLead(..))")
    public Object observeClaim(ProceedingJoinPoint invocation) {
        UUID leadId = (UUID) invocation.getArgs()[0];
        UUID professionalId = (UUID) invocation.getArgs()[1];
        if (activeTrace.get() != null) {
            actions.violated(ClaimProtocolMonitor.PROPERTY, leadId, "NESTED_CLAIM");
        }
        return transactions.execute(status -> {
            ClaimProtocolMonitor.Trace trace = monitor.start(leadId, professionalId);
            activeTrace.set(trace);
            MonitoringTransactions.reportCompletion(actions, ClaimProtocolMonitor.PROPERTY, leadId);
            try {
                Object result = proceed(invocation);
                if (!(result instanceof LeadClaim claim) || !leadId.equals(claim.getLeadId())
                        || !professionalId.equals(claim.getProId())) {
                    actions.violated(ClaimProtocolMonitor.PROPERTY, leadId, "CLAIM_RESULT");
                }
                monitor.finish(trace);
                return result;
            } catch (RuntimeException | Error failure) {
                monitor.abort(trace);
                throw failure;
            } finally {
                activeTrace.remove();
            }
        });
    }

    @Around("execution(* ro.marketplace.domain.port.LeadRepository+.reserveSlot(..)) || "
            + "execution(* ro.marketplace.domain.port.LeadRepository+.createClaim(..)) || "
            + "execution(* ro.marketplace.domain.port.LeadRepository+.markAssignedIfFull(..)) || "
            + "execution(* ro.marketplace.application.service.WalletService+.deductCredits(..))")
    public Object observeStep(ProceedingJoinPoint invocation) {
        ClaimProtocolMonitor.Trace trace = activeTrace.get();
        if (trace == null) {
            return proceed(invocation);
        }
        ClaimEvent event = abstractEvent(invocation, trace);
        monitor.expect(trace, event);
        Object result = proceed(invocation);
        if (event.kind() == ClaimEvent.Kind.RESERVED && !Boolean.TRUE.equals(result)) {
            return result;
        }
        if (event.kind() == ClaimEvent.Kind.DEBITED) {
            if (!(result instanceof WalletTransaction transaction)
                    || !event.leadId().equals(transaction.getLeadId())
                    || !event.professionalId().equals(transaction.getUserId())) {
                actions.violated(ClaimProtocolMonitor.PROPERTY, event.leadId(), "DEBIT_RESULT");
            }
        }
        monitor.accept(trace, event);
        return result;
    }

    private ClaimEvent abstractEvent(ProceedingJoinPoint invocation, ClaimProtocolMonitor.Trace trace) {
        Object[] arguments = invocation.getArgs();
        return switch (invocation.getSignature().getName()) {
            case "reserveSlot" -> new ClaimEvent(ClaimEvent.Kind.RESERVED, (UUID) arguments[0], trace.professionalId());
            case "deductCredits" -> new ClaimEvent(ClaimEvent.Kind.DEBITED, (UUID) arguments[3], (UUID) arguments[0]);
            case "createClaim" -> {
                LeadClaim claim = (LeadClaim) arguments[0];
                yield new ClaimEvent(ClaimEvent.Kind.CLAIMED, claim.getLeadId(), claim.getProId());
            }
            case "markAssignedIfFull" -> new ClaimEvent(ClaimEvent.Kind.COMPLETED, (UUID) arguments[0], trace.professionalId());
            default -> throw new IllegalStateException("Unsupported claim observation");
        };
    }

    static Object proceed(ProceedingJoinPoint invocation) {
        try {
            return invocation.proceed();
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Observed operation failed", failure);
        }
    }
}
