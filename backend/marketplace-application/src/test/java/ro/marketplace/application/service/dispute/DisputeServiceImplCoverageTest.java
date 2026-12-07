package ro.marketplace.application.service.dispute;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.application.service.DisputeServiceImpl;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadStatus;
import ro.marketplace.domain.model.PageResult;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.DisputeRepository;
import ro.marketplace.domain.port.LeadRepository;
import ro.marketplace.domain.port.UserRepository;
import ro.marketplace.domain.port.WalletTransactionRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DisputeServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

    @Mock
    private DisputeRepository disputeRepository;
    @Mock
    private LeadRepository leadRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private WalletTransactionRepository walletTransactionRepository;
    @Mock
    private WalletService walletService;
    @Mock
    private AuditService auditService;

    private DisputeServiceImpl disputeService;

    @BeforeEach
    void setUp() {
        disputeService = new DisputeServiceImpl(disputeRepository, leadRepository, userRepository,
                walletTransactionRepository, walletService, auditService, DIRECT, CLOCK);
    }

    private void verifiedPro(UUID proId) {
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).role(UserRole.PRO).proVerified(true).build()));
    }

    @Test
    @DisplayName("only professional accounts may raise a dispute")
    void raiseRejectsNonProfessional() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).role(UserRole.CLIENT).proVerified(true).build()));

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro", "wrong_category", null, 10))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Only professional");
    }

    @Test
    @DisplayName("unverified professionals may not raise a dispute")
    void raiseRejectsUnverifiedProfessional() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).role(UserRole.PRO).proVerified(false).build()));

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro", "wrong_category", null, 10))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not been verified");
    }

    @Test
    @DisplayName("a dispute requires a purchased lead")
    void raiseRequiresPurchasedLead() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        verifiedPro(proId);
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder().id(leadId).build()));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(false);

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro", "wrong_category", null, 10))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("only be raised");
    }

    @Test
    @DisplayName("an open dispute for the same lead blocks a duplicate")
    void raiseRejectsDuplicateOpenDispute() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        verifiedPro(proId);
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder().id(leadId).build()));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(true);
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(true);

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro", "wrong_category", null, 10))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    @DisplayName("a blank reason is rejected before the transaction")
    void raiseRejectsBlankReason() {
        assertThatThrownBy(() -> disputeService.raiseDispute(
                UUID.randomUUID(), UUID.randomUUID(), "Pro", "  ", null, 10))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Motivul");

        verify(userRepository, never()).findById(any());
    }

    @Test
    @DisplayName("a lead without a title falls back to the platform label and uses the list price as refund")
    void raiseUsesFallbacks() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        verifiedPro(proId);
        Lead lead = Lead.builder().id(leadId).title("  ").status(LeadStatus.VALIDAT).leadPrice(30).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(lead));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(true);
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);
        when(walletTransactionRepository.findByUserIdAndLeadId(proId, leadId)).thenReturn(List.of());
        when(leadRepository.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.DISPUTAT)).thenReturn(true);
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Dispute dispute = disputeService.raiseDispute(leadId, proId, null, "wrong_category", null, 0);

        assertThat(dispute.getLeadTitle()).isEqualTo("Solicitare Servicii");
        assertThat(dispute.getProName()).isEqualTo("Professional");
        assertThat(dispute.getDetails()).isEmpty();
        assertThat(dispute.getCreditsRequested()).isEqualTo(30);
    }

    @Test
    @DisplayName("a concurrent lead status change aborts the dispute")
    void raiseRejectsConcurrentLeadChange() {
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        verifiedPro(proId);
        Lead lead = Lead.builder().id(leadId).title("Title").status(LeadStatus.VALIDAT).leadPrice(30).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(lead));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(true);
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);
        when(walletTransactionRepository.findByUserIdAndLeadId(proId, leadId)).thenReturn(List.of());
        when(leadRepository.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.DISPUTAT)).thenReturn(false);

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro", "wrong_category", "details", 10))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("concurrently");
    }

    @Test
    @DisplayName("dispute pages are clamped and filtered by professional")
    void getDisputesClampsAndFilters() {
        UUID proId = UUID.randomUUID();
        PageResult<Dispute> page = new PageResult<>(List.of(), 0, 0, 1);
        when(disputeRepository.findPage(0, 1)).thenReturn(page);
        when(disputeRepository.findPageByProId(proId, 0, 1)).thenReturn(page);

        assertThat(disputeService.getDisputes(null, -5, 0)).isSameAs(page);
        assertThat(disputeService.getDisputes(proId, -5, 0)).isSameAs(page);

        verify(disputeRepository).findPage(0, 1);
        verify(disputeRepository).findPageByProId(proId, 0, 1);
    }
}
