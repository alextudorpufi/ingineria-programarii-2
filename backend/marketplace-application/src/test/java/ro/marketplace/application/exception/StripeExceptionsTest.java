package ro.marketplace.application.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StripeExceptionsTest {

    @Test
    @DisplayName("stripe exceptions carry a message and an optional cause")
    void constructors() {
        IllegalStateException cause = new IllegalStateException("root");

        StripeConfigurationException configuration = new StripeConfigurationException("misconfigured");
        StripeProviderException provider = new StripeProviderException("provider failed", cause);
        StripeWebhookVerificationException verification = new StripeWebhookVerificationException("bad signature", cause);

        assertThat(configuration).hasMessage("misconfigured").hasNoCause();
        assertThat(provider).hasMessage("provider failed").hasCause(cause);
        assertThat(verification).hasMessage("bad signature").hasCause(cause);
    }
}
