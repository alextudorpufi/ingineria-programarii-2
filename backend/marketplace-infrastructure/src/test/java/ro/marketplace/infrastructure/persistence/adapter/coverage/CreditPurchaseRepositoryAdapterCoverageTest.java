package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.CreditPurchaseStatus;
import ro.marketplace.infrastructure.persistence.adapter.CreditPurchaseRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.CreditPurchaseEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataCreditPurchaseRepository;
import ro.marketplace.infrastructure.persistence.repository.SpringDataStripeWebhookEventRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditPurchaseRepositoryAdapterCoverageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);

    @Mock
    private SpringDataCreditPurchaseRepository purchaseRepository;
    @Mock
    private SpringDataStripeWebhookEventRepository webhookEventRepository;

    private CreditPurchaseRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new CreditPurchaseRepositoryAdapter(purchaseRepository, webhookEventRepository, CLOCK);
    }

    private CreditPurchase purchase(UUID id) {
        return new CreditPurchase(id, UUID.randomUUID(), "professional", 170, 15_000, "RON",
                CreditPurchaseStatus.PENDING, "idem", "cs_1", "https://checkout", UUID.randomUUID(),
                NOW, NOW);
    }

    private CreditPurchaseEntity entity(UUID id) {
        return CreditPurchaseEntity.builder()
                .id(id)
                .userId(UUID.randomUUID())
                .bundleId("professional")
                .credits(170)
                .amountMinor(15_000)
                .currency("RON")
                .status("pending")
                .idempotencyKey("idem")
                .stripeSessionId("cs_1")
                .checkoutUrl("https://checkout")
                .walletTransactionId(UUID.randomUUID())
                .createdAt(NOW)
                .updatedAt(NOW)
                .build();
    }

    @Test
    @DisplayName("saving maps every purchase field to and from the entity")
    void saveMapsAllFields() {
        UUID id = UUID.randomUUID();
        CreditPurchase purchase = purchase(id);
        when(purchaseRepository.save(any(CreditPurchaseEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CreditPurchase saved = adapter.save(purchase);

        assertThat(saved.id()).isEqualTo(purchase.id());
        assertThat(saved.userId()).isEqualTo(purchase.userId());
        assertThat(saved.bundleId()).isEqualTo("professional");
        assertThat(saved.credits()).isEqualTo(170);
        assertThat(saved.amountMinor()).isEqualTo(15_000);
        assertThat(saved.currency()).isEqualTo("RON");
        assertThat(saved.status()).isEqualTo(CreditPurchaseStatus.PENDING);
        assertThat(saved.idempotencyKey()).isEqualTo("idem");
        assertThat(saved.stripeSessionId()).isEqualTo("cs_1");
        assertThat(saved.checkoutUrl()).isEqualTo("https://checkout");
        assertThat(saved.walletTransactionId()).isEqualTo(purchase.walletTransactionId());
        assertThat(saved.createdAt()).isEqualTo(NOW);
        assertThat(saved.updatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("lookups map persisted entities back to the domain")
    void lookups() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        CreditPurchaseEntity entity = entity(id);
        when(purchaseRepository.findByUserIdAndIdempotencyKey(userId, "idem"))
                .thenReturn(Optional.of(entity));
        when(purchaseRepository.findByIdAndUserId(id, userId)).thenReturn(Optional.of(entity));
        when(purchaseRepository.findByStripeSessionIdForUpdate("cs_1")).thenReturn(Optional.of(entity));

        assertThat(adapter.findByUserIdAndIdempotencyKey(userId, "idem")).isPresent();
        assertThat(adapter.findByIdAndUserId(id, userId)).isPresent();
        assertThat(adapter.findByStripeSessionIdForUpdate("cs_1")).isPresent();
    }

    @Test
    @DisplayName("missing lookups return empty optionals")
    void missingLookups() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(purchaseRepository.findByUserIdAndIdempotencyKey(userId, "idem")).thenReturn(Optional.empty());
        when(purchaseRepository.findByIdAndUserId(id, userId)).thenReturn(Optional.empty());
        when(purchaseRepository.findByStripeSessionIdForUpdate("cs_1")).thenReturn(Optional.empty());

        assertThat(adapter.findByUserIdAndIdempotencyKey(userId, "idem")).isEmpty();
        assertThat(adapter.findByIdAndUserId(id, userId)).isEmpty();
        assertThat(adapter.findByStripeSessionIdForUpdate("cs_1")).isEmpty();
    }

    @Test
    @DisplayName("webhook processing state is delegated to the inbox repository")
    void webhookState() {
        when(webhookEventRepository.existsById("evt")).thenReturn(true);

        assertThat(adapter.hasProcessedWebhookEvent("evt")).isTrue();
        verify(webhookEventRepository).existsById("evt");
    }
}
