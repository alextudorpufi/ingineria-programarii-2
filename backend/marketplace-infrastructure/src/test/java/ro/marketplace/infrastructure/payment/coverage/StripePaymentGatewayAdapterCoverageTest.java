package ro.marketplace.infrastructure.payment.coverage;

import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import ro.marketplace.application.exception.StripeConfigurationException;
import ro.marketplace.application.exception.StripeProviderException;
import ro.marketplace.application.exception.StripeWebhookVerificationException;
import ro.marketplace.domain.model.CreditBundle;
import ro.marketplace.domain.model.CreditPurchase;
import ro.marketplace.domain.model.CreditPurchaseStatus;
import ro.marketplace.domain.model.StripeCheckoutSession;
import ro.marketplace.domain.model.StripeWebhookEvent;
import ro.marketplace.infrastructure.payment.StripePaymentGatewayAdapter;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class StripePaymentGatewayAdapterCoverageTest {

    private static final CreditBundle BUNDLE = new CreditBundle(
            "professional", "Professional", "popular", 170, 10, 15_000, "RON", true);

    private static CreditPurchase purchase(UUID id) {
        return new CreditPurchase(id, UUID.randomUUID(), "professional", 180, 15_000, "RON",
                CreditPurchaseStatus.PENDING, "idem", "cs_1", null, null,
                LocalDateTime.of(2026, 1, 1, 10, 0), LocalDateTime.of(2026, 1, 1, 10, 0));
    }

    @Test
    @DisplayName("checkout requires a non-blank test-mode secret key")
    void checkoutRequiresTestKey() {
        assertThatThrownBy(() -> new StripePaymentGatewayAdapter(null, "whsec")
                .createCheckoutSession(purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                .isInstanceOf(StripeConfigurationException.class)
                .hasMessageContaining("secret key");
        assertThatThrownBy(() -> new StripePaymentGatewayAdapter("  ", "whsec")
                .createCheckoutSession(purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                .isInstanceOf(StripeConfigurationException.class);
        assertThatThrownBy(() -> new StripePaymentGatewayAdapter("sk_live_key", "whsec")
                .createCheckoutSession(purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                .isInstanceOf(StripeConfigurationException.class)
                .hasMessageContaining("test-mode");
    }

    @Test
    @DisplayName("a created session is mapped to a checkout session")
    void checkoutSuccess() throws Exception {
        UUID id = UUID.randomUUID();
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test_key", "whsec");
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_created");
        when(session.getUrl()).thenReturn("https://checkout.stripe.test/created");

        try (MockedStatic<Session> mocked = mockStatic(Session.class)) {
            mocked.when(() -> Session.create(any(SessionCreateParams.class), any(RequestOptions.class)))
                    .thenReturn(session);

            StripeCheckoutSession result = gateway.createCheckoutSession(
                    purchase(id), BUNDLE, "https://ok", "https://cancel");

            assertThat(result.id()).isEqualTo("cs_created");
            assertThat(result.url()).isEqualTo("https://checkout.stripe.test/created");
        }
    }

    @Test
    @DisplayName("a session without a URL fails explicitly")
    void checkoutWithoutUrl() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test_key", "whsec");
        Session session = mock(Session.class);
        when(session.getUrl()).thenReturn("  ");

        try (MockedStatic<Session> mocked = mockStatic(Session.class)) {
            mocked.when(() -> Session.create(any(SessionCreateParams.class), any(RequestOptions.class)))
                    .thenReturn(session);

            assertThatThrownBy(() -> gateway.createCheckoutSession(
                    purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                    .isInstanceOf(StripeProviderException.class)
                    .hasMessageContaining("Checkout URL");
        }
    }

    @Test
    @DisplayName("a session without any URL fails explicitly")
    void checkoutWithNullUrl() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test_key", "whsec");
        Session session = mock(Session.class);
        when(session.getUrl()).thenReturn(null);

        try (MockedStatic<Session> mocked = mockStatic(Session.class)) {
            mocked.when(() -> Session.create(any(SessionCreateParams.class), any(RequestOptions.class)))
                    .thenReturn(session);

            assertThatThrownBy(() -> gateway.createCheckoutSession(
                    purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                    .isInstanceOf(StripeProviderException.class)
                    .hasMessageContaining("Checkout URL");
        }
    }

    @Test
    @DisplayName("a Stripe failure is wrapped as a provider failure")
    void checkoutStripeException() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test_key", "whsec");
        StripeException failure = mock(StripeException.class);

        try (MockedStatic<Session> mocked = mockStatic(Session.class)) {
            mocked.when(() -> Session.create(any(SessionCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(failure);

            assertThatThrownBy(() -> gateway.createCheckoutSession(
                    purchase(UUID.randomUUID()), BUNDLE, "s", "c"))
                    .isInstanceOf(StripeProviderException.class)
                    .hasCause(failure);
        }
    }

    @Test
    @DisplayName("webhook verification requires a signing secret")
    void webhookRequiresSecret() {
        assertThatThrownBy(() -> new StripePaymentGatewayAdapter("sk_test", null)
                .verifyWebhook("payload", "signature"))
                .isInstanceOf(StripeConfigurationException.class);
        assertThatThrownBy(() -> new StripePaymentGatewayAdapter("sk_test", "  ")
                .verifyWebhook("payload", "signature"))
                .isInstanceOf(StripeConfigurationException.class);
    }

    @Test
    @DisplayName("unsupported events are returned without session data")
    void unsupportedEvent() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");
        when(event.getType()).thenReturn("customer.created");

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenReturn(event);

            StripeWebhookEvent result = gateway.verifyWebhook("payload", "signature");

            assertThat(result.type()).isEqualTo("customer.created");
            assertThat(result.sessionId()).isNull();
        }
    }

    @Test
    @DisplayName("an incompatible object falls back to unsafe deserialisation")
    void incompatibleObjectFallsBack() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");
        when(event.getType()).thenReturn("checkout.session.completed");
        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        when(deserializer.getObject()).thenReturn(Optional.empty());
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_1");
        when(deserializer.deserializeUnsafe()).thenReturn(session);

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenReturn(event);

            StripeWebhookEvent result = gateway.verifyWebhook("payload", "signature");

            assertThat(result.sessionId()).isEqualTo("cs_1");
            assertThat(result.purchaseId()).isNull();
        }
    }

    @Test
    @DisplayName("a deserialisation failure is translated")
    void deserialisationFailure() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");
        when(event.getType()).thenReturn("checkout.session.completed");
        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        when(deserializer.getObject()).thenReturn(Optional.empty());
        when(deserializer.deserializeUnsafe())
                .thenThrow(mock(EventDataObjectDeserializationException.class));

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenReturn(event);

            assertThatThrownBy(() -> gateway.verifyWebhook("payload", "signature"))
                    .isInstanceOf(StripeWebhookVerificationException.class);
        }
    }

    @Test
    @DisplayName("a non-session object is rejected")
    void nonSessionObject() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");
        when(event.getType()).thenReturn("checkout.session.completed");
        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        when(deserializer.getObject()).thenReturn(Optional.of(new Customer()));

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenReturn(event);

            assertThatThrownBy(() -> gateway.verifyWebhook("payload", "signature"))
                    .isInstanceOf(StripeWebhookVerificationException.class)
                    .hasMessageContaining("not a Checkout Session");
        }
    }

    @Test
    @DisplayName("a compatible session with null metadata yields no purchase id")
    void sessionWithoutMetadata() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        Event event = mock(Event.class);
        when(event.getId()).thenReturn("evt_1");
        when(event.getType()).thenReturn("checkout.session.completed");
        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_1");
        when(session.getMetadata()).thenReturn(null);
        when(deserializer.getObject()).thenReturn(Optional.of(session));

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenReturn(event);

            StripeWebhookEvent result = gateway.verifyWebhook("payload", "signature");

            assertThat(result.purchaseId()).isNull();
            assertThat(result.sessionId()).isEqualTo("cs_1");
        }
    }

    @Test
    @DisplayName("an invalid signature is translated")
    void invalidSignature() throws Exception {
        StripePaymentGatewayAdapter gateway = new StripePaymentGatewayAdapter("sk_test", "whsec");
        SignatureVerificationException failure = mock(SignatureVerificationException.class);

        try (MockedStatic<Webhook> mocked = mockStatic(Webhook.class)) {
            mocked.when(() -> Webhook.constructEvent(any(), any(), any())).thenThrow(failure);

            assertThatThrownBy(() -> gateway.verifyWebhook("payload", "signature"))
                    .isInstanceOf(StripeWebhookVerificationException.class)
                    .hasCause(failure);
        }
    }
}
