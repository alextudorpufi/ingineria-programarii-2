package ro.marketplace.application.service.lead;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.LeadServiceImpl;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.LeadStatus;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.LeadRepository;
import ro.marketplace.domain.port.ServiceCategoryRepository;
import ro.marketplace.domain.port.UserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeadServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Mock
    private LeadRepository leadRepository;
    @Mock
    private ServiceCategoryRepository serviceCategoryRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private WalletService walletService;
    @Mock
    private AuditService auditService;

    private LeadServiceImpl leadService;

    @BeforeEach
    void setUp() {
        leadService = new LeadServiceImpl(leadRepository, serviceCategoryRepository, userRepository,
                walletService, auditService, new DirectUnitOfWork(), CLOCK);
    }

    @Test
    @DisplayName("an admin account can publish a lead that keeps its supplied id and timestamp")
    void adminPublishesLead() {
        UUID clientId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).createdAt(NOW)
                .title("Website").categoryId("it").clientId(clientId)
                .workMode(Lead.WorkMode.ONSITE).build();
        when(serviceCategoryRepository.findAvgLeadPriceById("it")).thenReturn(OptionalInt.of(50));
        when(userRepository.findById(clientId)).thenReturn(Optional.of(User.builder()
                .id(clientId).role(UserRole.ADMIN).email("admin@example.com").name("Admin").build()));
        when(leadRepository.create(any(Lead.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Lead saved = leadService.createLead(lead);

        assertThat(saved.getId()).isEqualTo(leadId);
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("a lead without a status reports an unknown status when claimed")
    void claimLeadWithoutStatus() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).clientId(UUID.randomUUID()).status(null).build()));
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).proVerified(true).build()));

        assertThatThrownBy(() -> leadService.claimLead(leadId, proId, "Pro"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("unknown");
    }

    @Test
    @DisplayName("a blank professional name falls back to a generic name on a successful claim")
    void claimWithBlankProfessionalName() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).clientId(UUID.randomUUID())
                .status(LeadStatus.VALIDAT).leadPrice(30).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(lead));
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).proVerified(true).build()));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(false);
        when(leadRepository.reserveSlot(leadId)).thenReturn(true);
        when(leadRepository.createClaim(any(LeadClaim.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        LeadClaim claim = leadService.claimLead(leadId, proId, "  ");

        assertThat(claim.getProName()).isEqualTo("Professional");
        verify(leadRepository).markAssignedIfFull(leadId);
    }

    @Test
    @DisplayName("a null professional name falls back to a generic name on a successful claim")
    void claimWithNullProfessionalName() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).clientId(UUID.randomUUID())
                .status(LeadStatus.VALIDAT).leadPrice(30).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(lead));
        when(userRepository.findById(proId)).thenReturn(Optional.of(User.builder()
                .id(proId).proVerified(true).build()));
        when(leadRepository.existsClaimByLeadIdAndProId(leadId, proId)).thenReturn(false);
        when(leadRepository.reserveSlot(leadId)).thenReturn(true);
        when(leadRepository.createClaim(any(LeadClaim.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        LeadClaim claim = leadService.claimLead(leadId, proId, null);

        assertThat(claim.getProName()).isEqualTo("Professional");
    }

    @Test
    @DisplayName("closing a lead without an actor falls back to admin")
    void closeLeadWithoutActor() {
        UUID leadId = UUID.randomUUID();
        Lead claimable = Lead.builder().id(leadId).status(LeadStatus.VALIDAT).build();
        Lead closed = Lead.builder().id(leadId).status(LeadStatus.FINALIZAT).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(claimable), Optional.of(closed));
        when(leadRepository.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.FINALIZAT)).thenReturn(true);

        leadService.closeLead(leadId, null);

        verify(auditService).recordEvent(eq("Lead"), eq(leadId.toString()), any(), eq("admin"), any());
    }
}
