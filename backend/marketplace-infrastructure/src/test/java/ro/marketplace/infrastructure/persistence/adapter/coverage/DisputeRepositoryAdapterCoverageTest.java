package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.DisputeReason;
import ro.marketplace.domain.model.DisputeStatus;
import ro.marketplace.infrastructure.persistence.adapter.DisputeRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.DisputeEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataDisputeRepository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DisputeRepositoryAdapterCoverageTest {

    @Mock
    private SpringDataDisputeRepository repository;

    private DisputeRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new DisputeRepositoryAdapter(repository);
    }

    private Dispute dispute(UUID id) {
        return Dispute.builder()
                .id(id)
                .leadId(UUID.randomUUID())
                .leadTitle("Title")
                .proId(UUID.randomUUID())
                .proName("Pro")
                .reason(DisputeReason.WRONG_CATEGORY)
                .details("details")
                .creditsRequested(10)
                .status(DisputeStatus.IN_ANALIZA)
                .adminDecisionNote("note")
                .resolvedAt(LocalDateTime.of(2026, 1, 1, 10, 0))
                .build();
    }

    private DisputeEntity entity(UUID id) {
        return DisputeEntity.builder()
                .id(id)
                .leadId(UUID.randomUUID())
                .leadTitle("Title")
                .proId(UUID.randomUUID())
                .proName("Pro")
                .reason("wrong_category")
                .details("details")
                .creditsRequested(10)
                .status("in_analiza")
                .adminDecisionNote("note")
                .resolvedAt(LocalDateTime.of(2026, 1, 1, 10, 0))
                .build();
    }

    @Test
    @DisplayName("saving an existing dispute updates the managed entity")
    void saveUpdatesManagedEntity() {
        UUID id = UUID.randomUUID();
        DisputeEntity existing = entity(id);
        when(repository.findById(id)).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        Dispute saved = adapter.save(dispute(id));

        assertThat(existing.getLeadTitle()).isEqualTo("Title");
        assertThat(existing.getReason()).isEqualTo("wrong_category");
        assertThat(existing.getStatus()).isEqualTo("in_analiza");
        assertThat(saved.getStatus()).isEqualTo(DisputeStatus.IN_ANALIZA);
        verify(repository).save(existing);
    }

    @Test
    @DisplayName("saving a new dispute inserts it")
    void saveInsertsNewDispute() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());
        when(repository.save(any(DisputeEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Dispute saved = adapter.save(dispute(id));

        assertThat(saved.getId()).isEqualTo(id);
        verify(repository).save(any(DisputeEntity.class));
    }

    @Test
    @DisplayName("dispute lookups and open-dispute checks are delegated")
    void lookupsAndChecks() {
        UUID id = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(entity(id)));
        when(repository.existsByLeadIdAndProIdAndStatus(leadId, proId, "in_analiza")).thenReturn(true);
        when(repository.existsByLeadIdAndStatus(leadId, "in_analiza")).thenReturn(true);

        assertThat(adapter.findById(id)).isPresent();
        assertThat(adapter.existsOpenDispute(leadId, proId)).isTrue();
        assertThat(adapter.existsOpenDisputeForLead(leadId)).isTrue();

        assertThatThrownBy(() -> adapter.findById(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsOpenDispute(null, proId))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsOpenDisputeForLead(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a missing dispute is not found")
    void missingDispute() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThat(adapter.findById(id)).isEmpty();
    }
}
