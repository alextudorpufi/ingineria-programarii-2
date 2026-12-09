package ro.marketplace.infrastructure.monitoring;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LeadCapacityMonitorTest {
    private final MonitoringActions actions = spy(new MonitoringActions());
    private final LeadCapacityMonitor monitor = new LeadCapacityMonitor(actions);
    private final UUID leadId = UUID.randomUUID();

    @Test
    void belowAndAtCapacityTriggerValidation() {
        for (int slots : new int[]{0, 1, 3, 4}) {
            monitor.verify(snapshot(slots, 4));
        }
        verify(actions, times(4)).validated(LeadCapacityMonitor.PROPERTY, leadId, "reserveSlot");
        verify(actions, never()).violated(anyString(), any(), anyString());
    }

    @Test
    void exceedingCapacityTriggersViolationAction() {
        assertThatThrownBy(() -> monitor.verify(snapshot(5, 4))).isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(LeadCapacityMonitor.PROPERTY, leadId, "reserveSlot");
        verify(actions, never()).validated(anyString(), any(), anyString());
    }

    @Test
    void negativeReservationsAreRejected() {
        assertThatThrownBy(() -> monitor.verify(snapshot(-1, 4))).isInstanceOf(PropertyViolationException.class);
    }

    @Test
    void nonPositiveMaximumIsRejected() {
        for (int maximum : new int[]{0, -1, Integer.MIN_VALUE}) {
            assertThatThrownBy(() -> monitor.verify(snapshot(0, maximum)))
                    .isInstanceOf(PropertyViolationException.class);
        }
    }

    @Test
    void consecutiveReservationsCollectivelyExceedTheLimit() {
        for (int slots = 1; slots <= 4; slots++) {
            monitor.verify(snapshot(slots, 4));
        }
        assertThatThrownBy(() -> monitor.verify(snapshot(5, 4))).isInstanceOf(PropertyViolationException.class);
        monitor.verify(snapshot(4, 4));
        verify(actions, times(5)).validated(LeadCapacityMonitor.PROPERTY, leadId, "reserveSlot");
    }

    @Test
    void differentLeadsAndLargeBoundsAreIndependent() {
        UUID other = UUID.randomUUID();
        monitor.verify(snapshot(Integer.MAX_VALUE, Integer.MAX_VALUE));
        monitor.verify(new CapacitySnapshot(other, 1, 1, "create"));
        assertThatThrownBy(() -> monitor.verify(snapshot(2, 1))).isInstanceOf(PropertyViolationException.class);
        monitor.verify(new CapacitySnapshot(other, 1, 1, "updateStatus"));
        verify(actions).validated(LeadCapacityMonitor.PROPERTY, other, "updateStatus");
    }

    private CapacitySnapshot snapshot(int slots, int maximum) {
        return new CapacitySnapshot(leadId, slots, maximum, "reserveSlot");
    }
}
