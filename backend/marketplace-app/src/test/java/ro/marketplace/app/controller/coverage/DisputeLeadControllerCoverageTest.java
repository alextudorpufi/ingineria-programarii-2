package ro.marketplace.app.controller.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.controller.DisputeController;
import ro.marketplace.app.controller.LeadController;
import ro.marketplace.app.dto.DisputeResponse;
import ro.marketplace.app.dto.LeadResponse;
import ro.marketplace.app.dto.RaiseDisputeRequest;
import ro.marketplace.app.security.AuthenticatedUser;
import ro.marketplace.application.service.DisputeService;
import ro.marketplace.application.service.LeadService;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.DisputeReason;
import ro.marketplace.domain.model.DisputeStatus;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.LeadStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DisputeLeadControllerCoverageTest {

    private static Jwt jwt(UUID userId, String email, String role) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("email", email)
                .claim("roles", List.of(role))
                .build();
    }

    @Test
    @DisplayName("a professional can read their own dispute but not another one")
    void disputeReadAuthorization() {
        DisputeService service = mock(DisputeService.class);
        DisputeController controller = new DisputeController(service);
        UUID proId = UUID.randomUUID();
        UUID disputeId = UUID.randomUUID();
        Dispute dispute = Dispute.builder()
                .id(disputeId)
                .proId(proId)
                .reason(DisputeReason.WRONG_CATEGORY)
                .status(DisputeStatus.IN_ANALIZA)
                .build();
        when(service.getDisputeById(disputeId)).thenReturn(dispute);

        ResponseEntity<DisputeResponse> response = controller.getDisputeById(
                disputeId, jwt(proId, "pro@example.com", "PRO"));
        assertThat(response.getBody().id()).isEqualTo(disputeId);

        UUID otherId = UUID.randomUUID();
        assertThatThrownBy(() -> controller.getDisputeById(
                disputeId, jwt(otherId, "other@example.com", "PRO")))
                .isInstanceOf(AccessDeniedException.class);

        ResponseEntity<DisputeResponse> adminResponse = controller.getDisputeById(
                disputeId, jwt(UUID.randomUUID(), "admin@example.com", "ADMIN"));
        assertThat(adminResponse.getBody().id()).isEqualTo(disputeId);
    }

    @Test
    @DisplayName("raising a dispute derives the professional identity from the token")
    void raiseDispute() {
        DisputeService service = mock(DisputeService.class);
        DisputeController controller = new DisputeController(service);
        UUID proId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        RaiseDisputeRequest request = new RaiseDisputeRequest(leadId, "title", "wrong_category",
                "details", 10);
        Dispute dispute = Dispute.builder()
                .id(UUID.randomUUID()).leadId(leadId).proId(proId)
                .reason(DisputeReason.WRONG_CATEGORY).status(DisputeStatus.IN_ANALIZA).build();
        when(service.raiseDispute(eq(leadId), eq(proId), anyString(), eq("wrong_category"),
                eq("details"), eq(10))).thenReturn(dispute);

        ResponseEntity<DisputeResponse> response = controller.raiseDispute(
                request, jwt(proId, "pro@example.com", "PRO"));

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody().id()).isEqualTo(dispute.getId());
    }

    @Test
    @DisplayName("admin lead closure records the email, falling back to the id")
    void closeLeadActor() {
        LeadService service = mock(LeadService.class);
        LeadController controller = new LeadController(service);
        UUID adminId = UUID.randomUUID();
        UUID leadId = UUID.randomUUID();
        Lead closed = Lead.builder().id(leadId).status(LeadStatus.FINALIZAT).build();
        when(service.closeLead(eq(leadId), anyString())).thenReturn(closed);

        ResponseEntity<LeadResponse> withEmail = controller.closeLead(
                leadId, jwt(adminId, "admin@example.com", "ADMIN"));
        assertThat(withEmail.getStatusCode().value()).isEqualTo(200);
        verify(service).closeLead(leadId, "admin@example.com");

        controller.closeLead(leadId, jwt(adminId, "", "ADMIN"));
        verify(service).closeLead(leadId, adminId.toString());
    }

    @Test
    @DisplayName("anonymous visitors cannot view lead contact details")
    void anonymousLeadRead() {
        LeadService service = mock(LeadService.class);
        LeadController controller = new LeadController(service);
        UUID leadId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        Lead lead = Lead.builder()
                .id(leadId)
                .clientId(clientId)
                .clientPhone("+40712345678")
                .clientEmail("ana@example.com")
                .status(LeadStatus.VALIDAT)
                .build();
        when(service.getLeadById(leadId)).thenReturn(lead);

        ResponseEntity<LeadResponse> response = controller.getLeadById(leadId, null);

        assertThat(response.getBody().client().phone()).startsWith("••••");
        assertThat(AuthenticatedUser.optional(null)).isNull();
    }

    @Test
    @DisplayName("creating a lead uses the authenticated client id")
    void createLead() {
        LeadService service = mock(LeadService.class);
        LeadController controller = new LeadController(service);
        UUID clientId = UUID.randomUUID();
        when(service.createLead(any(Lead.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var request = new ro.marketplace.app.dto.CreateLeadRequest("Title", "it", "Web", "Desc",
                "Iasi", java.math.BigDecimal.ONE, java.math.BigDecimal.TEN, "RON", true, true,
                "Timeline", "Iasi", Lead.WorkMode.REMOTE, List.of(), List.of());
        var response = controller.createLead(request, jwt(clientId, "client@example.com", "CLIENT"));

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody().client().id()).isEqualTo(clientId);
    }
}
