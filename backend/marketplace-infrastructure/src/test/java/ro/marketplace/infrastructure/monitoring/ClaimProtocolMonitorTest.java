package ro.marketplace.infrastructure.monitoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ClaimProtocolMonitorTest {
    private final MonitoringActions actions = spy(new MonitoringActions());
    private final ClaimProtocolMonitor monitor = new ClaimProtocolMonitor(actions);
    private final UUID leadId = UUID.randomUUID();
    private final UUID professionalId = UUID.randomUUID();
    private ClaimProtocolMonitor.Trace trace;

    @BeforeEach
    void startTrace() {
        trace = monitor.start(leadId, professionalId);
    }

    @Test
    void completeSequenceValidatesEachPrefixAndTheFiniteTrace() {
        complete(trace, leadId, professionalId);
        monitor.finish(trace);
        for (ClaimEvent.Kind kind : ClaimEvent.Kind.values()) {
            verify(actions).validated(ClaimProtocolMonitor.PROPERTY, leadId, kind.name());
        }
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, leadId, "TRACE_COMPLETE");
        verify(actions, never()).violated(anyString(), any(), anyString());
    }

    @Test
    void claimBeforeDebitTriggersViolationAction() {
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
        assertThatThrownBy(() -> monitor.accept(trace, event(ClaimEvent.Kind.CLAIMED)))
                .isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "CLAIMED");
    }

    @Test
    void debitBeforeReservationIsRejected() {
        assertThatThrownBy(() -> monitor.accept(trace, event(ClaimEvent.Kind.DEBITED)))
                .isInstanceOf(PropertyViolationException.class);
    }

    @Test
    void repeatedReservationIsRejectedWithoutAdvancingState() {
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
        assertThatThrownBy(() -> monitor.accept(trace, event(ClaimEvent.Kind.RESERVED)))
                .isInstanceOf(PropertyViolationException.class);
        monitor.accept(trace, event(ClaimEvent.Kind.DEBITED));
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, leadId, "DEBITED");
    }

    @Test
    void incompletePrefixIsNotAViolationUntilCompletionBoundary() {
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
        verify(actions, never()).violated(anyString(), any(), anyString());
        assertThatThrownBy(() -> monitor.finish(trace)).isInstanceOf(PropertyViolationException.class);
        verify(actions).violated(ClaimProtocolMonitor.PROPERTY, leadId, "INCOMPLETE_TRACE");
    }

    @Test
    void eventAfterTerminalStateIsRejected() {
        complete(trace, leadId, professionalId);
        monitor.finish(trace);
        assertThatThrownBy(() -> monitor.accept(trace, event(ClaimEvent.Kind.RESERVED)))
                .isInstanceOf(PropertyViolationException.class);
        assertThatThrownBy(() -> monitor.finish(trace)).isInstanceOf(PropertyViolationException.class);
    }

    @Test
    void differentResourcesCannotAdvanceTheTrace() {
        assertThatThrownBy(() -> monitor.accept(trace,
                new ClaimEvent(ClaimEvent.Kind.RESERVED, UUID.randomUUID(), professionalId)))
                .isInstanceOf(PropertyViolationException.class);
        assertThatThrownBy(() -> monitor.accept(trace,
                new ClaimEvent(ClaimEvent.Kind.RESERVED, leadId, UUID.randomUUID())))
                .isInstanceOf(PropertyViolationException.class);
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
    }

    @Test
    void independentInterleavedTracesDoNotShareState() {
        UUID secondLead = UUID.randomUUID();
        UUID secondPro = UUID.randomUUID();
        ClaimProtocolMonitor.Trace second = monitor.start(secondLead, secondPro);
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
        complete(second, secondLead, secondPro);
        monitor.finish(second);
        monitor.accept(trace, event(ClaimEvent.Kind.DEBITED));
        monitor.accept(trace, event(ClaimEvent.Kind.CLAIMED));
        monitor.accept(trace, event(ClaimEvent.Kind.COMPLETED));
        monitor.finish(trace);
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, secondLead, "TRACE_COMPLETE");
    }

    @Test
    void abortedTraceIsTerminalAndANewAttemptStartsCleanly() {
        monitor.accept(trace, event(ClaimEvent.Kind.RESERVED));
        monitor.abort(trace);
        assertThatThrownBy(() -> monitor.accept(trace, event(ClaimEvent.Kind.DEBITED)))
                .isInstanceOf(PropertyViolationException.class);
        ClaimProtocolMonitor.Trace retry = monitor.start(leadId, professionalId);
        complete(retry, leadId, professionalId);
        monitor.finish(retry);
        verify(actions).validated(ClaimProtocolMonitor.PROPERTY, leadId, "TRACE_COMPLETE");
    }

    private ClaimEvent event(ClaimEvent.Kind kind) {
        return new ClaimEvent(kind, leadId, professionalId);
    }

    private void complete(ClaimProtocolMonitor.Trace target, UUID lead, UUID professional) {
        for (ClaimEvent.Kind kind : ClaimEvent.Kind.values()) {
            monitor.accept(target, new ClaimEvent(kind, lead, professional));
        }
    }
}
