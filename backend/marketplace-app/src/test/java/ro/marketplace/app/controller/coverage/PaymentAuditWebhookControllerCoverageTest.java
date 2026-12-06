package ro.marketplace.app.controller.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import ro.marketplace.app.controller.AuditController;
import ro.marketplace.app.controller.CreditPaymentController;
import ro.marketplace.app.controller.StripeWebhookController;
import ro.marketplace.app.dto.AuditLogResponse;
import ro.marketplace.app.dto.CreditBundleResponse;
import ro.marketplace.app.dto.CreditCheckoutResponse;
import ro.marketplace.app.dto.CreditPurchaseStatusResponse;
import ro.marketplace.app.dto.CreateCreditCheckoutRequest;
import ro.marketplace.application.service.AuthService;
import ro.marketplace.application.service.AuditService;
import ro.marketplace.application.service.CreditPaymentService;
import ro.marketplace.domain.model.AuditAction;
import ro.marketplace.domain.model.AuditLog;
import ro.marketplace.domain.model.CreditBundle;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.CreditPurchaseStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentAuditWebhookControllerCoverageTest {

    private static Jwt jwt(UUID userId, String role) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(userId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("email", "pro@example.com")
                .claim("roles", List.of(role))
                .build();
    }

    @Test
    @DisplayName("the entity audit trail is mapped to responses")
    void auditTrail() {
        AuditService service = mock(AuditService.class);
        AuditController controller = new AuditController(service);
        AuditLog log = AuditLog.builder()
                .id(UUID.randomUUID())
                .entityName("Lead")
                .entityId("lead-1")
                .action(AuditAction.CREATE)
                .changedBy("admin")
                .createdAt(LocalDateTime.now())
                .build();
        when(service.getEntityAuditTrail("Lead", "lead-1", 200)).thenReturn(List.of(log));

        List<AuditLogResponse> logs = controller.getEntityAuditTrail("Lead", "lead-1", 200).getBody();

        assertThat(logs).singleElement()
                .satisfies(response -> assertThat(response.entityName()).isEqualTo("Lead"));
    }

    @Test
    @DisplayName("bundles are exposed to professionals")
    void bundles() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        AuthService authService = mock(AuthService.class);
        CreditPaymentController controller = new CreditPaymentController(paymentService, authService);
        when(paymentService.getBundles()).thenReturn(List.of(
                new CreditBundle("starter", "Starter", "tag", 10, 2, 1_000, "RON", true)));

        List<CreditBundleResponse> bundles = controller.getBundles();

        assertThat(bundles).singleElement()
                .satisfies(bundle -> assertThat(bundle.totalCredits()).isEqualTo(12));
    }

    @Test
    @DisplayName("purchases require a verified professional")
    void purchasesRequireVerifiedProfessional() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        AuthService authService = mock(AuthService.class);
        CreditPaymentController controller = new CreditPaymentController(paymentService, authService);
        UUID clientId = UUID.randomUUID();

        assertThatThrownBy(() -> controller.createCheckout(jwt(clientId, "CLIENT"), "key",
                new CreateCreditCheckoutRequest("starter")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("professional");

        UUID proId = UUID.randomUUID();
        when(authService.isVerifiedProfessional(proId)).thenReturn(false);
        assertThatThrownBy(() -> controller.createCheckout(jwt(proId, "PRO"), "key",
                new CreateCreditCheckoutRequest("starter")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("verified");

        verify(paymentService, never()).createCheckout(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("checkout and status endpoints delegate for verified professionals")
    void checkoutAndStatus() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        AuthService authService = mock(AuthService.class);
        CreditPaymentController controller = new CreditPaymentController(paymentService, authService);
        UUID proId = UUID.randomUUID();
        UUID purchaseId = UUID.randomUUID();
        CreditPurchase purchase = new CreditPurchase(purchaseId, proId, "starter", 12, 1_000, "RON",
                CreditPurchaseStatus.PENDING, "key", "cs_1", "https://checkout",
                null, LocalDateTime.now(), LocalDateTime.now());
        when(authService.isVerifiedProfessional(proId)).thenReturn(true);
        when(paymentService.createCheckout(proId, "starter", "key")).thenReturn(purchase);
        when(paymentService.getPurchase(purchaseId, proId)).thenReturn(purchase);

        CreditCheckoutResponse checkout = controller.createCheckout(jwt(proId, "PRO"), "key",
                new CreateCreditCheckoutRequest("starter"));
        assertThat(checkout.purchaseId()).isEqualTo(purchaseId);

        CreditPurchaseStatusResponse status = controller.getPurchaseStatus(purchaseId, jwt(proId, "PRO"));
        assertThat(status.credits()).isEqualTo(12);
    }

    @Test
    @DisplayName("an oversized webhook is rejected before processing")
    void oversizedWebhook() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        StripeWebhookController controller = new StripeWebhookController(paymentService);

        var response = controller.receiveWebhook("x".repeat(65_537), "signature");

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        verify(paymentService, never()).processWebhook(any(), anyString());
    }

    @Test
    @DisplayName("a normal webhook is accepted")
    void normalWebhook() {
        CreditPaymentService paymentService = mock(CreditPaymentService.class);
        StripeWebhookController controller = new StripeWebhookController(paymentService);

        var response = controller.receiveWebhook("{}", "signature");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(paymentService).processWebhook("{}", "signature");
    }
}
