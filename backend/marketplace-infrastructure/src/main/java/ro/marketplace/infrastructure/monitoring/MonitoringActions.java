package ro.marketplace.infrastructure.monitoring;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Steering actions use only fixed property/event names and resource identifiers. */
@Component
public class MonitoringActions {
    private static final Logger LOG = LoggerFactory.getLogger(MonitoringActions.class);

    public void validated(String property, UUID resourceId, String event) {
        LOG.info("MOP result=VALIDATED property={} resourceId={} event={}", property, resourceId, event);
    }

    public void committed(String property, UUID resourceId) {
        LOG.info("MOP result=COMMITTED property={} resourceId={}", property, resourceId);
    }

    public void aborted(String property, UUID resourceId) {
        LOG.info("MOP result=ABORTED property={} resourceId={}", property, resourceId);
    }

    public void violated(String property, UUID resourceId, String event) {
        LOG.warn("MOP result=VIOLATED property={} resourceId={} event={}", property, resourceId, event);
        throw new PropertyViolationException();
    }
}
