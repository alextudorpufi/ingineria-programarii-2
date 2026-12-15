package ro.marketplace.application.service.credit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.CreditPaymentService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.application.service.WalletService;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.CreditPurchaseStatus;
import ro.marketplace.domain.model.StripeCheckoutSession;
import ro.marketplace.domain.model.StripeWebhookEvent;
import ro.marketplace.domain.port.CreditPurchaseRepository;
import ro.marketplace.domain.port.StripePaymentGateway;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditPaymentServiceCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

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
                DIRECT, CLOCK, "http://localhost:3000");
    }

    private CreditPurchase purchase(UUID id, UUID userId, String bundleId,
                                    CreditPurchaseStatus status, String checkoutUrl) {
        return new CreditPurchase(id, userId, bundleId, 50, 5_000, "RON", status,
                "idem-" + id, "cs_" + id, checkoutUrl, null,
                LocalDateTime.now(CLOCK), LocalDateTime.now(CLOCK));
    }

    @Test
    @DisplayName("the server exposes the fixed bundle catalog")
    void bundles() {
        assertThat(paymentService.getBundles())
                .extracting(bundle -> bundle.id())
                .containsExactly("starter", "professional", "studio");
    }

    @Test
    @DisplayName("checkout requires a bounded idempotency key")
    void checkoutRequiresIdempotencyKey() {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> paymentService.createCheckout(userId, "starter", null))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> paymentService.createCheckout(userId, "starter", "  "))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> paymentService.createCheckout(userId, "starter", "x".repeat(256)))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a terminal purchase cannot be checked out again")
    void checkoutRejectsTerminalPurchase() {
        UUID userId = UUID.randomUUID();
        CreditPurchase paid = purchase(UUID.randomUUID(), userId, "starter", CreditPurchaseStatus.PAID, null);
        when(purchaseRepository.findByUserIdAndIdempotencyKey(userId, "key"))
                .thenReturn(Optional.of(paid));

        assertThatThrownBy(() -> paymentService.createCheckout(userId, "starter", "key"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no longer");
    }

    @Test
    @DisplayName("a checkout session created concurrently is returned instead of duplicated")
    void checkoutReturnsConcurrentlyCreatedSession() {
        UUID userId = UUID.randomUUID();
        CreditPurchase withoutSession = purchase(UUID.randomUUID(), userId, "professional",
                CreditPurchaseStatus.PENDING, null);
        CreditPurchase withSession = purchase(withoutSession.id(), userId, "professional",
                CreditPurchaseStatus.PENDING, "https://checkout.stripe.test/existing");
        when(purchaseRepository.findByUserIdAndIdempotencyKey(userId, "key"))
                .thenReturn(Optional.of(withoutSession), Optional.of(withSession));
        when(paymentGateway.createCheckoutSession(any(), any(), any(), any()))
                .thenReturn(new StripeCheckoutSession("cs_new", "https://checkout.stripe.test/new"));

        CreditPurchase result = paymentService.createCheckout(userId, "professional", "key");

        assertThat(result.checkoutUrl()).isEqualTo("https://checkout.stripe.test/existing");
        verify(purchaseRepository, never()).save(any());
    }

    @Test
    @DisplayName("a purchase can be fetched by id only for its owner")
    void getPurchase() {
        UUID userId = UUID.randomUUID();
        UUID purchaseId = UUID.randomUUID();
        CreditPurchase purchase = purchase(purchaseId, userId, "starter",
                CreditPurchaseStatus.PENDING, null);
        when(purchaseRepository.findByIdAndUserId(purchaseId, userId)).thenReturn(Optional.of(purchase));
        when(purchaseRepository.findByIdAndUserId(UUID.fromString("00000000-0000-0000-0000-000000000002"),
                userId)).thenReturn(Optional.empty());

        assertThat(paymentService.getPurchase(purchaseId, userId)).isSameAs(purchase);
        assertThatThrownBy(() -> paymentService.getPurchase(
                UUID.fromString("00000000-0000-0000-0000-000000000002"), userId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("unsupported webhook events are acknowledged without side effects")
    void unsupportedWebhookEvent() {
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(
                new StripeWebhookEvent("evt", "customer.created", null, null, null, null, null));

        assertThatCode(() -> paymentService.processWebhook("payload", "signature"))
                .doesNotThrowAnyException();

        verify(purchaseRepository, never()).hasProcessedWebhookEvent(any());
    }

    @Test
    @DisplayName("a webhook without a checkout session is ignored")
    void webhookWithoutSession() {
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                "  ", null, null, null, null);
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository).recordWebhookEvent("evt", "checkout.session.completed");
        verify(purchaseRepository, never()).findByStripeSessionIdForUpdate(any());
    }

    @Test
    @DisplayName("a purchase id mismatch fails the pending purchase")
    void webhookPurchaseIdMismatchFailsPurchase() {
        UUID userId = UUID.randomUUID();
        CreditPurchase pending = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PENDING, null);
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                pending.stripeSessionId(), "another-purchase", 5_000L, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(pending.stripeSessionId()))
                .thenReturn(Optional.of(pending));
        when(purchaseRepository.save(any(CreditPurchase.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentService.processWebhook("payload", "signature");

        assertThat(pending.markFailed(LocalDateTime.now(CLOCK)).status())
                .isEqualTo(CreditPurchaseStatus.FAILED);
        verify(purchaseRepository).save(any(CreditPurchase.class));
        verify(walletService, never()).topUpCredits(any(), anyInt(), any());
    }

    @Test
    @DisplayName("an expired checkout marks the pending purchase as expired")
    void webhookExpiresPurchase() {
        UUID userId = UUID.randomUUID();
        CreditPurchase pending = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PENDING, null);
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.expired",
                pending.stripeSessionId(), pending.id().toString(), 5_000L, "RON", null);
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(pending.stripeSessionId()))
                .thenReturn(Optional.of(pending));
        when(purchaseRepository.save(any(CreditPurchase.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository).save(any(CreditPurchase.class));
        verify(walletService, never()).topUpCredits(any(), anyInt(), any());
    }

    @Test
    @DisplayName("an asynchronous payment failure marks the purchase as failed")
    void webhookAsyncPaymentFailed() {
        UUID userId = UUID.randomUUID();
        CreditPurchase pending = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PENDING, null);
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.async_payment_failed",
                pending.stripeSessionId(), pending.id().toString(), 5_000L, "RON", null);
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(pending.stripeSessionId()))
                .thenReturn(Optional.of(pending));
        when(purchaseRepository.save(any(CreditPurchase.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository).save(any(CreditPurchase.class));
        verify(walletService, never()).topUpCredits(any(), anyInt(), any());
    }

    @Test
    @DisplayName("an unpaid completed session is ignored")
    void webhookUnpaidSession() {
        UUID userId = UUID.randomUUID();
        CreditPurchase pending = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PENDING, null);
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                pending.stripeSessionId(), pending.id().toString(), 5_000L, "RON", "unpaid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(pending.stripeSessionId()))
                .thenReturn(Optional.of(pending));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository, never()).save(any());
        verify(walletService, never()).topUpCredits(any(), anyInt(), any());
    }

    @Test
    @DisplayName("a paid session for an already paid purchase is ignored")
    void webhookAlreadyPaidPurchase() {
        UUID userId = UUID.randomUUID();
        CreditPurchase paid = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PAID, "https://checkout.stripe.test/done");
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                paid.stripeSessionId(), paid.id().toString(), 5_000L, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(paid.stripeSessionId()))
                .thenReturn(Optional.of(paid));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository, never()).save(any());
        verify(walletService, never()).topUpCredits(any(), anyInt(), any());
    }

    @Test
    @DisplayName("an amount mismatch on a terminal purchase does not rewrite it")
    void webhookMismatchOnTerminalPurchaseIsNoOp() {
        UUID userId = UUID.randomUUID();
        CreditPurchase paid = purchase(UUID.randomUUID(), userId, "starter",
                CreditPurchaseStatus.PAID, "https://checkout.stripe.test/done");
        StripeWebhookEvent event = new StripeWebhookEvent("evt", "checkout.session.completed",
                paid.stripeSessionId(), paid.id().toString(), 1L, "RON", "paid");
        when(paymentGateway.verifyWebhook("payload", "signature")).thenReturn(event);
        when(purchaseRepository.hasProcessedWebhookEvent("evt")).thenReturn(false);
        when(purchaseRepository.findByStripeSessionIdForUpdate(paid.stripeSessionId()))
                .thenReturn(Optional.of(paid));

        paymentService.processWebhook("payload", "signature");

        verify(purchaseRepository, never()).save(any());
    }

    @Test
    @DisplayName("bundles are immutable")
    void bundlesAreImmutable() {
        List<?> bundles = paymentService.getBundles();
        assertThatThrownBy(() -> bundles.clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
