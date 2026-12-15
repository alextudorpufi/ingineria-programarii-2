package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import ro.marketplace.infrastructure.persistence.adapter.AuditLogRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.AuditLogEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataAuditLogRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogRepositoryAdapterCoverageTest {

    @Mock
    private SpringDataAuditLogRepository repository;

    private AuditLogEntity entity() {
        return AuditLogEntity.builder()
                .id(UUID.randomUUID())
                .entityName("Lead")
                .entityId("lead-1")
                .action("create")
                .changedBy("admin")
                .details("{}")
                .createdAt(LocalDateTime.of(2026, 1, 1, 10, 0))
                .build();
    }

    @Test
    @DisplayName("entity history is mapped and requires both identifiers")
    void entityHistory() {
        AuditLogRepositoryAdapter adapter = new AuditLogRepositoryAdapter(repository);
        when(repository.findByEntityNameAndEntityIdOrderByCreatedAtDescIdDesc(
                eq("Lead"), eq("lead-1"), any(Pageable.class))).thenReturn(List.of(entity()));

        assertThat(adapter.findRecentByEntityNameAndEntityId("Lead", "lead-1", 500))
                .singleElement()
                .satisfies(log -> assertThat(log.getAction().name()).isEqualTo("CREATE"));

        assertThatThrownBy(() -> adapter.findRecentByEntityNameAndEntityId(null, "lead-1", 10))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.findRecentByEntityNameAndEntityId("Lead", null, 10))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("recent history is mapped")
    void recentHistory() {
        AuditLogRepositoryAdapter adapter = new AuditLogRepositoryAdapter(repository);
        when(repository.findRecentAuditLogs(any(Pageable.class))).thenReturn(List.of(entity()));

        assertThat(adapter.findRecent(-1)).hasSize(1);
    }
}
