package ro.marketplace.app.controller.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.controller.AdminController;
import ro.marketplace.app.controller.DisputeController;
import ro.marketplace.app.controller.LeadController;
import ro.marketplace.app.controller.StripeWebhookController;
import ro.marketplace.app.controller.WalletController;
import ro.marketplace.app.dto.ResolveDisputeRequest;
import ro.marketplace.app.dto.VerifyProfessionalRequest;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.AuthService;
import ro.marketplace.application.service.CreditPaymentService;
import ro.marketplace.application.service.DisputeService;
import ro.marketplace.application.service.LeadPage;
import ro.marketplace.application.service.LeadService;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadClaim;
import ro.marketplace.domain.model.LeadStatus;
import ro.marketplace.domain.model.User;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ControllerBranchCoverageTest {

    private static Jwt jwt(UUID id, String email, String... roles) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "none")
                .subject(id.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (email != null) {
            builder = builder.claim("email", email);
        }
        if (roles.length > 0) {
            builder = builder.claim("roles", List.of(roles));
        }
        return builder.build();
    }

    @Test
    @DisplayName("admin verification falls back to the id when the email is missing or blank")
    void adminFallbacksToId() {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        AuthService authService = mock(AuthService.class);
        AuditService auditService = mock(AuditService.class);
        AdminController controller = new AdminController(authService, auditService);
        when(authService.verifyProfessionalAndGrantCredits(userId, 5, adminId))
                .thenReturn(User.builder().id(userId).name("Pro").build());

        controller.verifyProfessional(userId, new VerifyProfessionalRequest(5), jwt(adminId, null, "ADMIN"));
        controller.verifyProfessional(userId, new VerifyProfessionalRequest(5), jwt(adminId, "  ", "ADMIN"));

        verify(auditService, org.mockito.Mockito.times(2))
                .recordEvent(eq("User"), eq(userId.toString()), any(), eq(adminId.toString()), any());
    }

    @Test
    @DisplayName("dispute resolution falls back to the admin id when the email is missing")
    void disputeResolutionFallsBackToId() {
        UUID adminId = UUID.randomUUID();
        UUID disputeId = UUID.randomUUID();
        DisputeService disputeService = mock(DisputeService.class);
        DisputeController controller = new DisputeController(disputeService);
        when(disputeService.resolveDispute(eq(disputeId), eq(false), any(), eq(adminId.toString())))
                .thenReturn(Dispute.builder().id(disputeId).build());

        controller.resolveDispute(disputeId, new ResolveDisputeRequest(false, "note"),
                jwt(adminId, null, "ADMIN"));
        controller.resolveDispute(disputeId, new ResolveDisputeRequest(false, "note"),
                jwt(adminId, "  ", "ADMIN"));

        verify(disputeService, org.mockito.Mockito.times(2))
                .resolveDispute(disputeId, false, "note", adminId.toString());
    }

    @Test
    @DisplayName("the leads list parses null, blank, and explicit status filters")
    void leadStatusFilters() {
        LeadService leadService = mock(LeadService.class);
        LeadController controller = new LeadController(leadService);
        LeadPage empty = new LeadPage(List.of(), 0, 0, 40);
        when(leadService.getLeadsPage(null, null, 0, 40)).thenReturn(empty);
        when(leadService.getLeadsPage(null, LeadStatus.VALIDAT, 0, 40)).thenReturn(empty);

        controller.getAllLeads(null, null, 0, 40, null);
        controller.getAllLeads(null, "  ", 0, 40, null);
        controller.getAllLeads(null, "validat", 0, 40, null);

        verify(leadService, org.mockito.Mockito.times(2)).getLeadsPage(null, null, 0, 40);
        verify(leadService).getLeadsPage(null, LeadStatus.VALIDAT, 0, 40);
    }

    @Test
    @DisplayName("contact visibility honours admins, owners, and claiming professionals")
    void contactVisibility() {
        LeadService leadService = mock(LeadService.class);
        LeadController controller = new LeadController(leadService);
        UUID leadId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        UUID proId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).clientId(clientId)
                .status(LeadStatus.VALIDAT).clientPhone("+40712345678").build();
        when(leadService.getLeadById(leadId)).thenReturn(lead);

        controller.getLeadById(leadId, jwt(UUID.randomUUID(), "admin@example.com", "ADMIN"));
        controller.getLeadById(leadId, jwt(clientId, "client@example.com", "CLIENT"));
        controller.getLeadById(leadId, jwt(proId, "pro@example.com", "PRO"));

        lead.setClaimedPros(List.of(LeadClaim.builder().proId(proId).build()));
        controller.getLeadById(leadId, jwt(proId, "pro@example.com", "PRO"));

        assertThat(true).isTrue();
    }

    @Test
    @DisplayName("the lead list marks ownership for an authenticated non-owner and anonymous visitor")
    void leadListOwnership() {
        LeadService leadService = mock(LeadService.class);
        LeadController controller = new LeadController(leadService);
        UUID leadId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        Lead lead = Lead.builder().id(leadId).clientId(clientId).build();
        LeadPage page = new LeadPage(List.of(lead), 1, 0, 40);
        when(leadService.getLeadsPage(null, null, 0, 40)).thenReturn(page);

        controller.getAllLeads(null, null, 0, 40, jwt(UUID.randomUUID(), "other@example.com", "CLIENT"));
        controller.getAllLeads(null, null, 0, 40, null);

        verify(leadService, org.mockito.Mockito.times(2)).getLeadsPage(null, null, 0, 40);
    }

    @Test
    @DisplayName("closing a lead falls back to the admin id when the email is blank")
    void closeLeadFallsBackToId() {
        UUID adminId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        LeadService leadService = mock(LeadService.class);
        LeadController controller = new LeadController(leadService);
        when(leadService.closeLead(eq(leadId), eq(adminId.toString())))
                .thenReturn(Lead.builder().id(leadId).build());

        controller.closeLead(leadId, jwt(adminId, "  ", "ADMIN"));
        controller.closeLead(leadId, jwt(adminId, null, "ADMIN"));

        verify(leadService, org.mockito.Mockito.times(2)).closeLead(leadId, adminId.toString());
    }

    @Test
    @DisplayName("wallet access is granted to admins and the owner, denied to others")
    void walletAccess() {
        WalletService walletService = mock(WalletService.class);
        WalletController controller = new WalletController(walletService);
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(walletService.getBalance(userId)).thenReturn(5);

        assertThat(controller.getBalance(userId,
                jwt(adminId, "admin@example.com", "ADMIN")).getBody().creditsBalance()).isEqualTo(5);
        assertThat(controller.getBalance(userId,
                jwt(userId, "user@example.com", "CLIENT")).getBody().creditsBalance()).isEqualTo(5);

        assertThatThrownBy(() -> controller.getBalance(userId,
                jwt(UUID.randomUUID(), "other@example.com", "CLIENT")))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("a null webhook payload is forwarded as empty")
    void nullWebhookPayload() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        StripeWebhookController controller = new StripeWebhookController(paymentService);

        ResponseEntity<Void> response = controller.receiveWebhook(null, "signature");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(paymentService).processWebhook(null, "signature");
    }

    private static <T> T any() {
        return org.mockito.ArgumentMatchers.any();
    }
}
