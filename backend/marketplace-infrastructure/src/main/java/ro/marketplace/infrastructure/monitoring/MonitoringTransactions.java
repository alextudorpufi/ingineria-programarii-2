package ro.marketplace.infrastructure.monitoring;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

final class MonitoringTransactions {
    private MonitoringTransactions() { }

    static void reportCompletion(MonitoringActions actions, String property, UUID resourceId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    actions.committed(property, resourceId);
                } else {
                    actions.aborted(property, resourceId);
                }
            }
        });
    }
}
