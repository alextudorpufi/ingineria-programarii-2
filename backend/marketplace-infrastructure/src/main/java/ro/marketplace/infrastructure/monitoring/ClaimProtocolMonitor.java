package ro.marketplace.infrastructure.monitoring;

import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/** One finite-state monitor per synchronous claim invocation; no shared entity history. */
@Component
public class ClaimProtocolMonitor {
    public static final String PROPERTY = "lead-claim-protocol";
    private final MonitoringActions actions;

    public ClaimProtocolMonitor(MonitoringActions actions) {
        this.actions = Objects.requireNonNull(actions);
    }

    public Trace start(UUID leadId, UUID professionalId) {
        return new Trace(Objects.requireNonNull(leadId), Objects.requireNonNull(professionalId));
    }

    public void expect(Trace trace, ClaimEvent event) {
        if (trace.terminal || !trace.leadId.equals(event.leadId())
                || !trace.professionalId.equals(event.professionalId())
                || trace.next != event.kind().ordinal()) {
            actions.violated(PROPERTY, trace.leadId, event.kind().name());
        }
    }

    public void accept(Trace trace, ClaimEvent event) {
        expect(trace, event);
        trace.next++;
        actions.validated(PROPERTY, trace.leadId, event.kind().name());
    }

    public void finish(Trace trace) {
        if (trace.terminal || trace.next != ClaimEvent.Kind.values().length) {
            actions.violated(PROPERTY, trace.leadId, "INCOMPLETE_TRACE");
        }
        trace.terminal = true;
        actions.validated(PROPERTY, trace.leadId, "TRACE_COMPLETE");
    }

    public void abort(Trace trace) {
        trace.terminal = true;
    }

    public static final class Trace {
        private final UUID leadId;
        private final UUID professionalId;
        private int next;
        private boolean terminal;

        private Trace(UUID leadId, UUID professionalId) {
            this.leadId = leadId;
            this.professionalId = professionalId;
        }

        public UUID professionalId() {
            return professionalId;
        }
    }
}
