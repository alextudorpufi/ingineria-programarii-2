package ro.marketplace.infrastructure.monitoring;

import org.springframework.stereotype.Component;

import java.util.Objects;

/** Evaluates G(maximumSlots > 0 && 0 <= reservedSlots <= maximumSlots) at mutation boundaries. */
@Component
public class LeadCapacityMonitor {
    public static final String PROPERTY = "lead-capacity";
    private final MonitoringActions actions;

    public LeadCapacityMonitor(MonitoringActions actions) {
        this.actions = Objects.requireNonNull(actions);
    }

    public void verify(CapacitySnapshot snapshot) {
        if (snapshot.maximumSlots() <= 0 || snapshot.reservedSlots() < 0
                || snapshot.reservedSlots() > snapshot.maximumSlots()) {
            actions.violated(PROPERTY, snapshot.leadId(), snapshot.operation());
        }
        actions.validated(PROPERTY, snapshot.leadId(), snapshot.operation());
    }
}
