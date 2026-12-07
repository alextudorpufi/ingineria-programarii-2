package ro.marketplace.infrastructure.persistence.mapper.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.WalletTransaction;
import ro.marketplace.domain.model.AuditLog;
import ro.marketplace.infrastructure.persistence.entity.AuditLogEntity;
import ro.marketplace.infrastructure.persistence.entity.CreditGrantEntity;
import ro.marketplace.infrastructure.persistence.entity.CustomerEntity;
import ro.marketplace.infrastructure.persistence.entity.DisputeEntity;
import ro.marketplace.infrastructure.persistence.entity.LeadClaimEntity;
import ro.marketplace.infrastructure.persistence.entity.LeadEntity;
import ro.marketplace.infrastructure.persistence.entity.UserEntity;
import ro.marketplace.infrastructure.persistence.entity.WalletTransactionEntity;
import ro.marketplace.infrastructure.persistence.mapper.EntityMapper;

import static org.assertj.core.api.Assertions.assertThat;

class EntityMapperBranchCoverageTest {

    @Test
    @DisplayName("every mapper returns null for a null source")
    void nullSourcesMapToNull() {
        assertThat(EntityMapper.toDomain((CustomerEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((Customer) null)).isNull();
        assertThat(EntityMapper.toDomain((UserEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((User) null)).isNull();
        assertThat(EntityMapper.toDomain((LeadEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((Lead) null)).isNull();
        assertThat(EntityMapper.toDomain((LeadClaimEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((LeadClaim) null)).isNull();
        assertThat(EntityMapper.toDomain((WalletTransactionEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((WalletTransaction) null)).isNull();
        assertThat(EntityMapper.toDomain((DisputeEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((Dispute) null)).isNull();
        assertThat(EntityMapper.toDomain((AuditLogEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((AuditLog) null)).isNull();
        assertThat(EntityMapper.toDomain((CreditGrantEntity) null)).isNull();
        assertThat(EntityMapper.toEntity((ro.marketplace.domain.model.CreditGrant) null)).isNull();
    }

    @Test
    @DisplayName("null enum and status columns map to null domain values")
    void nullColumns() {
        assertThat(EntityMapper.toDomain(UserEntity.builder().build()).getRole()).isNull();
        assertThat(EntityMapper.toEntity(User.builder().role(null).build()).getRole()).isNull();
        assertThat(EntityMapper.toEntity(User.builder().creditsBalance(null).build()).getCreditsBalance())
                .isZero();
        assertThat(EntityMapper.toDomain(LeadEntity.builder().build()).getStatus()).isNull();
        assertThat(EntityMapper.toEntity(Lead.builder().status(null).build()).getStatus()).isNull();
        assertThat(EntityMapper.toDomain(WalletTransactionEntity.builder().build()).getType()).isNull();
        assertThat(EntityMapper.toEntity(WalletTransaction.builder().type(null).build()).getType()).isNull();
        assertThat(EntityMapper.toDomain(DisputeEntity.builder().build()).getReason()).isNull();
        assertThat(EntityMapper.toDomain(DisputeEntity.builder().build()).getStatus()).isNull();
        assertThat(EntityMapper.toEntity(Dispute.builder().build()).getReason()).isNull();
        assertThat(EntityMapper.toEntity(Dispute.builder().build()).getStatus()).isNull();
        assertThat(EntityMapper.toDomain(AuditLogEntity.builder().build()).getAction()).isNull();
        assertThat(EntityMapper.toEntity(AuditLog.builder().build()).getAction()).isNull();
    }

    @Test
    @DisplayName("copying a dispute with null values clears the entity columns")
    void updateDisputeWithNulls() {
        DisputeEntity entity = DisputeEntity.builder().leadId(java.util.UUID.randomUUID()).build();

        EntityMapper.updateEntity(Dispute.builder().build(), entity);

        assertThat(entity.getReason()).isNull();
        assertThat(entity.getStatus()).isNull();
    }
}
