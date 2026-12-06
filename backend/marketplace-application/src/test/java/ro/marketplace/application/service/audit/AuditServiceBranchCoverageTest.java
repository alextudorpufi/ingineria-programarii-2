package ro.marketplace.application.service.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditServiceImpl;
import ro.marketplace.domain.model.AuditAction;
import ro.marketplace.domain.model.AuditLog;
import ro.marketplace.domain.port.AuditLogRepository;
import ro.marketplace.domain.port.CurrentActorProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private CurrentActorProvider currentActorProvider;

    private AuditServiceImpl auditService;

    @BeforeEach
    void setUp() {
        when(auditLogRepository.append(any())).thenAnswer(invocation -> invocation.getArgument(0));
        auditService = new AuditServiceImpl(auditLogRepository, CLOCK, currentActorProvider);
    }

    private String changedByFor(String changedBy) {
        AuditLog log = auditService.recordEvent("Lead", "lead-1", AuditAction.CREATE, changedBy, null);
        return log.getChangedBy();
    }

    @Test
    @DisplayName("a blank authenticated actor falls back to the explicit or system actor")
    void blankAuthenticatedActorFallsBack() {
        when(currentActorProvider.currentActor()).thenReturn(Optional.of("  "));

        assertThat(changedByFor("admin@example.com")).isEqualTo("admin@example.com");
        assertThat(changedByFor(null)).isEqualTo("system");
        assertThat(changedByFor("  ")).isEqualTo("system");
    }

    @Test
    @DisplayName("a long identifier is truncated to the column width")
    void truncatesLongIdentifiers() {
        when(currentActorProvider.currentActor()).thenReturn(Optional.empty());

        AuditLog log = auditService.recordEvent("x".repeat(300), "y".repeat(300),
                AuditAction.CREATE, "admin", null);

        assertThat(log.getEntityName()).hasSize(100);
        assertThat(log.getEntityId()).hasSize(100);
    }
}
