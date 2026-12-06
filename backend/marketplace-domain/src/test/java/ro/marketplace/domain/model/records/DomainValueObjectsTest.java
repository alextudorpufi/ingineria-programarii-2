package ro.marketplace.domain.model.records;

import ro.marketplace.domain.model.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DomainValueObjectsTest {

    @Test
    @DisplayName("credit bundles expose their components and total credits")
    void creditBundle() {
        CreditBundle bundle = new CreditBundle("starter", "Starter", "popular",
                40, 10, 5_000L, "RON", true);

        assertThat(bundle.id()).isEqualTo("starter");
        assertThat(bundle.name()).isEqualTo("Starter");
        assertThat(bundle.tag()).isEqualTo("popular");
        assertThat(bundle.credits()).isEqualTo(40);
        assertThat(bundle.bonusCredits()).isEqualTo(10);
        assertThat(bundle.amountMinor()).isEqualTo(5_000L);
        assertThat(bundle.currency()).isEqualTo("RON");
        assertThat(bundle.popular()).isTrue();
        assertThat(bundle.totalCredits()).isEqualTo(50);
    }

    @Test
    @DisplayName("credit bundles reject negative credits")
    void creditBundleRejectsNegativeCredits() {
        assertThatThrownBy(() -> new CreditBundle("starter", "Starter", null, -1, 0, 1L, "RON", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreditBundle("starter", "Starter", null, 0, -1, 1L, "RON", false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("credit grants expose their components")
    void creditGrant() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        LocalDateTime grantedAt = LocalDateTime.now();

        CreditGrant grant = new CreditGrant(id, userId, 10, adminId, grantedAt);

        assertThat(grant.id()).isEqualTo(id);
        assertThat(grant.userId()).isEqualTo(userId);
        assertThat(grant.amount()).isEqualTo(10);
        assertThat(grant.adminId()).isEqualTo(adminId);
        assertThat(grant.grantedAt()).isEqualTo(grantedAt);
    }

    @Test
    @DisplayName("stripe value objects expose their components")
    void stripeValueObjects() {
        StripeCheckoutSession session = new StripeCheckoutSession("cs_1", "https://checkout");
        assertThat(session.id()).isEqualTo("cs_1");
        assertThat(session.url()).isEqualTo("https://checkout");

        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.completed", "cs_1", "purchase-1",
                5_000L, "ron", "paid");

        assertThat(event.id()).isEqualTo("evt_1");
        assertThat(event.type()).isEqualTo("checkout.session.completed");
        assertThat(event.sessionId()).isEqualTo("cs_1");
        assertThat(event.purchaseId()).isEqualTo("purchase-1");
        assertThat(event.amountTotal()).isEqualTo(5_000L);
        assertThat(event.currency()).isEqualTo("ron");
        assertThat(event.paymentStatus()).isEqualTo("paid");
    }
}
