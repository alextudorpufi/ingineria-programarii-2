package ro.marketplace.application.service.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditServiceImpl;
import ro.marketplace.domain.model.AuditLog;
import ro.marketplace.domain.port.AuditLogRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AuditLogRepository auditLogRepository;

    private AuditServiceImpl auditService;

    @BeforeEach
    void setUp() {
        auditService = new AuditServiceImpl(auditLogRepository, CLOCK, Optional::empty);
    }

    @Test
    @DisplayName("a non-positive limit falls back to fifty rows")
    void recentLogsDefaultLimit() {
        when(auditLogRepository.findRecent(50)).thenReturn(List.of());

        assertThat(auditService.getRecentAuditLogs(0)).isEmpty();

        verify(auditLogRepository).findRecent(50);
    }

    @Test
    @DisplayName("a limit above two hundred is capped")
    void recentLogsCappedLimit() {
        when(auditLogRepository.findRecent(200)).thenReturn(List.of());

        assertThat(auditService.getRecentAuditLogs(500)).isEmpty();

        verify(auditLogRepository).findRecent(200);
    }

    @Test
    @DisplayName("a valid limit is forwarded unchanged")
    void recentLogsForwardsLimit() {
        AuditLog log = AuditLog.builder().id(java.util.UUID.randomUUID()).build();
        when(auditLogRepository.findRecent(10)).thenReturn(List.of(log));

        assertThat(auditService.getRecentAuditLogs(10)).containsExactly(log);
    }
}
