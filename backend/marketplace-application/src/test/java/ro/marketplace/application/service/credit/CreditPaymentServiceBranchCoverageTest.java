package ro.marketplace.application.service.credit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.CreditPaymentService;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.CreditPurchaseStatus;
import ro.marketplace.domain.model.StripeWebhookEvent;
import ro.marketplace.domain.port.CreditPurchaseRepository;
import ro.marketplace.domain.port.StripePaymentGateway;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditPaymentServiceBranchCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CreditPurchaseRepository purchaseRepository;
    @Mock
    private StripePaymentGateway paymentGateway;
    @Mock
    private WalletService walletService;

    private CreditPaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new CreditPaymentService(purchaseRepository, paymentGateway, walletService,
                new DirectUnitOfWork(), CLOCK, "http://localhost:3000");
        org.mockito.Mockito.lenient().when(purchaseRepository.save(any(CreditPurchase.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CreditPurchase pendingPurchase() {
        UUID userId = UUID.randomUUID();
        return new CreditPurchase(UUID.randomUUID(), userId, "starter", 50, 5_000, "RON",
                CreditPurchaseStatus.PENDING, "idem", "cs_test", null, null,
                LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK));
    }

    @Test
    @DisplayName("a completed event without a session id is ignored")
    void eventWithoutSession() {
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                null, UUID.randomUUID().toString(), 5_000L, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository, never()).findByStripeSessionIdForUpdate(any());
    }

    @Test
    @DisplayName("an event without an amount fails the pending purchase")
    void eventWithoutAmount() {
        CreditPurchase purchase = pendingPurchase();
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                purchase.stripeSessionId(), purchase.id().toString(), null, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(purchase.stripeSessionId()))
                .thenReturn(Optional.of(purchase));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository).save(any(CreditPurchase.class));
        verify(walletService, never()).topUpCredits(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("a currency mismatch fails the pending purchase")
    void eventWithCurrencyMismatch() {
        CreditPurchase purchase = pendingPurchase();
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                purchase.stripeSessionId(), purchase.id().toString(), 5_000L, "USD", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(purchase.stripeSessionId()))
                .thenReturn(Optional.of(purchase));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository).save(any(CreditPurchase.class));
        verify(walletService, never()).topUpCredits(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("an event without a type is unsupported")
    void eventWithoutType() {
        StripeWebhookEvent event = new StripeWebhookEvent("evt", null,
                "cs_test", UUID.randomUUID().toString(), 5_000L, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository, never()).hasProcessedWebhookEvent(any());
    }
}
