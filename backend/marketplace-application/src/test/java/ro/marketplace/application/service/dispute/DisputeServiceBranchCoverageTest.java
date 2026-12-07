package ro.marketplace.application.service.dispute;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.DisputeServiceImpl;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.DisputeReason;
import ro.marketplace.domain.model.DisputeStatus;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadStatus;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DisputeServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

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
                walletTransactionRepository, walletService, auditService, new DirectUnitOfWork(), CLOCK);
    }

    private void existingProfessional(UUID proId) {
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).role(UserRole.PRO).proVerified(true).build()));
    }

    private void claimableLead(UUID leadId, int leadPrice, String title) {
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).title(title).status(LeadStatus.ATRIBUIT).leadPrice(leadPrice).build()));
        when(leadRepository.existsClaimByLeadIdAndProId(eq(leadId), any())).thenReturn(true);
        org.mockito.Mockito.lenient().when(leadRepository.updateStatus(any(), any(), any())).thenReturn(true);
        when(walletTransactionRepository.findByUserIdAndLeadId(any(), any())).thenReturn(List.of());
        org.mockito.Mockito.lenient().when(disputeRepository.save(any(Dispute.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("a refund above the refundable amount is rejected")
    void refundAboveMaximum() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        existingProfessional(proId);
        claimableLead(leadId, 10, "  ");
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro",
                "wrong_category", "details", 100))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("between 1 and");
    }

    @Test
    @DisplayName("a zero refund with no refundable amount is rejected")
    void refundBelowMinimum() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        existingProfessional(proId);
        claimableLead(leadId, 0, "  ");
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);

        assertThatThrownBy(() -> disputeService.raiseDispute(leadId, proId, "Pro",
                "wrong_category", "details", 0))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a blank lead title uses the default title")
    void blankLeadTitleUsesDefault() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        existingProfessional(proId);
        claimableLead(leadId, 10, "  ");
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);

        Dispute dispute = disputeService.raiseDispute(leadId, proId, "Pro",
                "wrong_category", "details", 10);

        assertThat(dispute.getLeadTitle()).isEqualTo("Solicitare Servicii");
    }

    @Test
    @DisplayName("a null lead title uses the default title")
    void nullLeadTitleUsesDefault() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        existingProfessional(proId);
        claimableLead(leadId, 10, null);
        when(disputeRepository.existsOpenDispute(leadId, proId)).thenReturn(false);

        Dispute dispute = disputeService.raiseDispute(leadId, proId, "Pro",
                "wrong_category", "details", 10);

        assertThat(dispute.getLeadTitle()).isEqualTo("Solicitare Servicii");
    }

    @Test
    @DisplayName("a missing reason is rejected")
    void missingReasonRejected() {
        assertThatThrownBy(() -> disputeService.raiseDispute(UUID.randomUUID(), UUID.randomUUID(),
                "Pro", null, "details", 10))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a blank admin actor falls back to admin and an unchanged lead is not rewritten")
    void resolveWithBlankActorAndUnchangedLead() {
        UUID disputeId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        Dispute dispute = Dispute.builder().id(disputeId).leadId(leadId).proId(proId)
                .reason(DisputeReason.WRONG_CATEGORY).status(DisputeStatus.IN_ANALIZA)
                .creditsRequested(10).build();
        when(disputeRepository.findById(disputeId)).thenReturn(Optional.of(dispute));
        when(disputeRepository.save(any(Dispute.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).status(LeadStatus.VALIDAT).build()));
        when(disputeRepository.existsOpenDisputeForLead(leadId)).thenReturn(false);

        disputeService.resolveDispute(disputeId, false, "note", "  ");

        verify(auditService).recordEvent(eq("Dispute"), eq(disputeId.toString()), any(), eq("admin"), any());
        verify(leadRepository, org.mockito.Mockito.never()).updateStatus(any(), any(), any());
    }

    @Test
    @DisplayName("a null admin actor falls back to admin")
    void resolveWithNullActor() {
        UUID disputeId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        Dispute dispute = Dispute.builder().id(disputeId).leadId(leadId).proId(proId)
                .reason(DisputeReason.WRONG_CATEGORY).status(DisputeStatus.IN_ANALIZA)
                .creditsRequested(10).build();
        when(disputeRepository.findById(disputeId)).thenReturn(Optional.of(dispute));
        when(disputeRepository.save(any(Dispute.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).status(LeadStatus.VALIDAT).build()));
        when(disputeRepository.existsOpenDisputeForLead(leadId)).thenReturn(false);

        disputeService.resolveDispute(disputeId, false, "note", null);

        verify(auditService).recordEvent(eq("Dispute"), eq(disputeId.toString()), any(), eq("admin"), any());
    }
}
