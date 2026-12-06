package ro.marketplace.infrastructure.persistence.entity.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.infrastructure.persistence.entity.AuditLogEntity;
import ro.marketplace.infrastructure.persistence.entity.CreditGrantEntity;
import ro.marketplace.infrastructure.persistence.entity.LeadClaimEntity;
import ro.marketplace.infrastructure.persistence.entity.LeadEntity;
import ro.marketplace.infrastructure.persistence.entity.StripeWebhookEventEntity;
import ro.marketplace.infrastructure.persistence.entity.WalletTransactionEntity;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EntityPersistableCoverageTest {

    @Test
    @DisplayName("append-only entities always report themselves as new")
    void appendOnlyEntitiesAreNew() {
        assertThat(AuditLogEntity.builder().build().isNew()).isTrue();
        assertThat(CreditGrantEntity.builder().build().isNew()).isTrue();
        assertThat(LeadClaimEntity.builder().build().isNew()).isTrue();
        assertThat(LeadEntity.builder().build().isNew()).isTrue();
        assertThat(WalletTransactionEntity.builder().build().isNew()).isTrue();
        assertThat(StripeWebhookEventEntity.builder().build().isNew()).isTrue();
    }

    @Test
    @DisplayName("the webhook inbox primary key is the Stripe event id")
    void webhookEventId() {
        UUID id = UUID.randomUUID();
        StripeWebhookEventEntity entity = StripeWebhookEventEntity.builder()
                .eventId("evt_" + id)
                .build();

        assertThat(entity.getId()).isEqualTo("evt_" + id);
    }
}
