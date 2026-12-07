package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.LeadStatus;
import ro.marketplace.domain.port.CurrentActorProvider;
import ro.marketplace.infrastructure.persistence.adapter.LeadRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.LeadEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadClaimRepository;
import ro.marketplace.infrastructure.persistence.repository.SpringDataLeadRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeadRepositoryAdapterCoverageTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SpringDataLeadRepository leadRepository;
    @Mock
    private SpringDataLeadClaimRepository claimRepository;
    @Mock
    private CurrentActorProvider currentActorProvider;

    private LeadRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new LeadRepositoryAdapter(leadRepository, claimRepository, currentActorProvider, CLOCK);
    }

    @Test
    @DisplayName("create rejects a null lead")
    void createRejectsNull() {
        assertThatThrownBy(() -> adapter.create(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("findById maps the entity and rejects a null id")
    void findById() {
        UUID id = UUID.randomUUID();
        when(leadRepository.findById(id)).thenReturn(Optional.of(LeadEntity.builder().id(id).build()));
        when(leadRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000001")))
                .thenReturn(Optional.empty());

        assertThat(adapter.findById(id)).isPresent();
        assertThat(adapter.findById(UUID.fromString("00000000-0000-0000-0000-000000000001"))).isEmpty();
        assertThatThrownBy(() -> adapter.findById(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("paged reads delegate to the repository with a stable page request")
    void pagedReads() {
        LeadEntity entity = LeadEntity.builder().id(UUID.randomUUID()).build();
        when(leadRepository.findAll(any(Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(entity, entity)));
        when(leadRepository.findByCategoryId(eq("it"), any(Pageable.class))).thenReturn(List.of(entity));
        when(leadRepository.findByStatus(eq("validat"), any(Pageable.class))).thenReturn(List.of(entity));

        assertThat(adapter.findPage(0, 10)).hasSize(2);
        assertThat(adapter.findPageByCategoryId("it", 0, 10)).hasSize(1);
        assertThat(adapter.findPageByStatus(LeadStatus.VALIDAT, 0, 10)).hasSize(1);
    }

    @Test
    @DisplayName("counts delegate to the repository using the domain status value")
    void counts() {
        when(leadRepository.count()).thenReturn(4L);
        when(leadRepository.countByCategoryId("it")).thenReturn(2L);
        when(leadRepository.countByStatus("validat")).thenReturn(1L);

        assertThat(adapter.countAll()).isEqualTo(4);
        assertThat(adapter.countByCategoryId("it")).isEqualTo(2);
        assertThat(adapter.countByStatus(LeadStatus.VALIDAT)).isEqualTo(1);
    }

    @Test
    @DisplayName("claim reads are mapped and support empty id collections")
    void claims() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        var claim = ro.marketplace.infrastructure.persistence.entity.LeadClaimEntity.builder()
                .id(UUID.randomUUID()).leadId(leadId).proId(proId).proName("Pro").build();
        when(claimRepository.findByLeadId(leadId)).thenReturn(List.of(claim));
        when(claimRepository.findByLeadIdIn(List.of(leadId))).thenReturn(List.of(claim));
        when(claimRepository.existsByLeadIdAndProId(leadId, proId)).thenReturn(true);

        assertThat(adapter.findClaimsByLeadId(leadId)).hasSize(1);
        assertThat(adapter.findClaimsByLeadIds(List.of(leadId))).hasSize(1);
        assertThat(adapter.findClaimsByLeadIds(List.of())).isEmpty();
        assertThat(adapter.existsClaimByLeadIdAndProId(leadId, proId)).isTrue();
    }

    @Test
    @DisplayName("claim reads reject null arguments")
    void claimReadsRejectNulls() {
        assertThatThrownBy(() -> adapter.createClaim(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.findClaimsByLeadId(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.findClaimsByLeadIds(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsClaimByLeadIdAndProId(null, UUID.randomUUID()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsClaimByLeadIdAndProId(UUID.randomUUID(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("guarded status updates report whether a row changed")
    void updateStatus() {
        UUID leadId = UUID.randomUUID();
        when(currentActorProvider.currentActor()).thenReturn(Optional.of("admin@example.com"));
        when(leadRepository.updateStatus(leadId, "validat", "finalizat", "admin@example.com", NOW))
                .thenReturn(1);
        when(leadRepository.updateStatus(leadId, "atribuit", "finalizat", "admin@example.com", NOW))
                .thenReturn(0);

        assertThat(adapter.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.FINALIZAT)).isTrue();
        assertThat(adapter.updateStatus(leadId, LeadStatus.ATRIBUIT, LeadStatus.FINALIZAT)).isFalse();

        verify(leadRepository, org.mockito.Mockito.times(2))
                .updateStatus(eq(leadId), any(), eq("finalizat"), eq("admin@example.com"), eq(NOW));
    }

    @Test
    @DisplayName("status updates reject null arguments")
    void updateStatusRejectsNulls() {
        assertThatThrownBy(() -> adapter.updateStatus(null, LeadStatus.VALIDAT, LeadStatus.FINALIZAT))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.updateStatus(UUID.randomUUID(), null, LeadStatus.FINALIZAT))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.updateStatus(UUID.randomUUID(), LeadStatus.VALIDAT, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("slot reservation and assignment reject a null id")
    void lifecycleRejectsNulls() {
        assertThatThrownBy(() -> adapter.reserveSlot(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.markAssignedIfFull(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a reservation that changes no row reports false")
    void reservationWithoutRowChange() {
        UUID leadId = UUID.randomUUID();
        when(currentActorProvider.currentActor()).thenReturn(Optional.of("admin@example.com"));
        when(leadRepository.reserveSlot(leadId, "validat", "in_asteptare",
                "admin@example.com", NOW)).thenReturn(0);

        assertThat(adapter.reserveSlot(leadId)).isFalse();
    }
}
