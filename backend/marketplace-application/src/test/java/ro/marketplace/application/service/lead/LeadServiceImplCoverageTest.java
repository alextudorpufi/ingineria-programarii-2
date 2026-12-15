package ro.marketplace.application.service.lead;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.application.service.LeadPage;
import ro.marketplace.application.service.LeadServiceImpl;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.exception.ValidationException;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeadServiceImplCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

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
                walletService, auditService, DIRECT, CLOCK);
    }

    @Test
    @DisplayName("lead creation requires a client id")
    void createRequiresClientId() {
        Lead lead = Lead.builder().title("Lead").workMode(Lead.WorkMode.ONSITE).build();

        assertThatThrownBy(() -> leadService.createLead(lead))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("clientId");
    }

    @Test
    @DisplayName("a missing category id is treated as an unknown category")
    void createRejectsMissingCategory() {
        Lead lead = Lead.builder()
                .title("Lead")
                .clientId(UUID.randomUUID())
                .workMode(Lead.WorkMode.ONSITE)
                .build();

        assertThatThrownBy(() -> leadService.createLead(lead))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Unknown service category");
    }

    @Test
    @DisplayName("only client and admin accounts may publish leads")
    void createRejectsProfessionalPublisher() {
        UUID clientId = UUID.randomUUID();
        Lead lead = Lead.builder()
                .title("Lead")
                .categoryId("it")
                .clientId(clientId)
                .workMode(Lead.WorkMode.ONSITE)
                .build();
        when(serviceCategoryRepository.findAvgLeadPriceById("it")).thenReturn(java.util.OptionalInt.of(50));
        when(userRepository.findById(clientId)).thenReturn(Optional.of(User.builder()
                .id(clientId).role(UserRole.PRO).build()));

        assertThatThrownBy(() -> leadService.createLead(lead))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Only client accounts");

        verify(leadRepository, never()).create(any());
    }

    @Test
    @DisplayName("getLeadById loads the lead and its claims")
    void getLeadByIdLoadsClaims() {
        UUID id = UUID.randomUUID();
        Lead lead = Lead.builder().id(id).build();
        LeadClaim claim = LeadClaim.builder().id(UUID.randomUUID()).leadId(id).build();
        when(leadRepository.findById(id)).thenReturn(Optional.of(lead));
        when(leadRepository.findClaimsByLeadId(id)).thenReturn(List.of(claim));

        assertThat(leadService.getLeadById(id).getClaimedPros()).containsExactly(claim);
        assertThatThrownBy(() -> leadService.getLeadById(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("getLeadById fails for an unknown lead")
    void getLeadByIdMissing() {
        UUID id = UUID.randomUUID();
        when(leadRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> leadService.getLeadById(id))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("the page filters by category and attaches claims")
    void pageByCategory() {
        UUID leadId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).build();
        LeadClaim claim = LeadClaim.builder().id(UUID.randomUUID()).leadId(leadId).build();
        when(leadRepository.findPageByCategoryId("it", 0, 100)).thenReturn(List.of(lead));
        when(leadRepository.countByCategoryId("it")).thenReturn(1L);
        when(leadRepository.findClaimsByLeadIds(List.of(leadId))).thenReturn(List.of(claim));

        LeadPage page = leadService.getLeadsPage("it", null, -1, 500);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(lead.getClaimedPros()).containsExactly(claim);
    }

    @Test
    @DisplayName("the page filters by status")
    void pageByStatus() {
        when(leadRepository.findPageByStatus(LeadStatus.VALIDAT, 0, 10)).thenReturn(List.of());
        when(leadRepository.countByStatus(LeadStatus.VALIDAT)).thenReturn(0L);

        LeadPage page = leadService.getLeadsPage("  ", LeadStatus.VALIDAT, 0, 10);

        assertThat(page.leads()).isEmpty();
    }

    @Test
    @DisplayName("an unfiltered page uses the count of all leads")
    void pageWithoutFilters() {
        when(leadRepository.findPage(0, 10)).thenReturn(List.of());
        when(leadRepository.countAll()).thenReturn(0L);

        LeadPage page = leadService.getLeadsPage(null, null, 0, 10);

        assertThat(page.totalElements()).isZero();
    }

    @Test
    @DisplayName("only verified professionals may claim a lead")
    void claimRequiresVerifiedProfessional() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder().id(leadId).build()));
        when(userRepository.findById(proId))
                .thenReturn(Optional.of(User.builder().id(proId).proVerified(false).build()));

        assertThatThrownBy(() -> leadService.claimLead(leadId, proId, "Pro"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not been verified");
    }

    @Test
    @DisplayName("a professional cannot claim their own lead")
    void claimRejectsOwnLead() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).clientId(proId).status(LeadStatus.VALIDAT).build()));
        when(userRepository.findById(proId))
                .thenReturn(Optional.of(User.builder().id(proId).proVerified(true).build()));

        assertThatThrownBy(() -> leadService.claimLead(leadId, proId, "Pro"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("own lead");
    }

    @Test
    @DisplayName("a closed lead rejects new claims and names its status")
    void claimRejectsClosedLead() {
        UUID leadId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(Lead.builder()
                .id(leadId).clientId(UUID.randomUUID()).status(LeadStatus.FINALIZAT).build()));
        when(userRepository.findById(proId))
                .thenReturn(Optional.of(User.builder().id(proId).proVerified(true).build()));

        assertThatThrownBy(() -> leadService.claimLead(leadId, proId, "Pro"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("finalizat");
    }

    @Test
    @DisplayName("closing a lead that changed concurrently fails")
    void closeRejectsConcurrentChange() {
        UUID leadId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).status(LeadStatus.ATRIBUIT).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(lead));
        when(leadRepository.updateStatus(leadId, LeadStatus.ATRIBUIT, LeadStatus.FINALIZAT)).thenReturn(false);

        assertThatThrownBy(() -> leadService.closeLead(leadId, "admin"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("concurrently");
    }

    @Test
    @DisplayName("closing a lead records the fallback actor and reloads the updated lead")
    void closeUsesFallbackActor() {
        UUID leadId = UUID.randomUUID();
        Lead claimable = Lead.builder().id(leadId).status(LeadStatus.VALIDAT).build();
        Lead closed = Lead.builder().id(leadId).status(LeadStatus.FINALIZAT).build();
        when(leadRepository.findById(leadId)).thenReturn(Optional.of(claimable), Optional.of(closed));
        when(leadRepository.updateStatus(leadId, LeadStatus.VALIDAT, LeadStatus.FINALIZAT)).thenReturn(true);

        assertThat(leadService.closeLead(leadId, "  ").getStatus()).isEqualTo(LeadStatus.FINALIZAT);

        verify(auditService).recordEvent(eq("Lead"), eq(leadId.toString()), any(), eq("admin"), any());
    }
}
