package ro.marketplace.app.security.coverage;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import ro.marketplace.app.security.CidrBlock;
import ro.marketplace.app.security.StripeWebhookFilterConfig;
import ro.marketplace.app.security.StripeWebhookIpFilter;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StripeWebhookIpFilterCoverageTest {

    @Test
    @DisplayName("blank CIDR configuration fails fast")
    void blankConfiguration() {
        assertThatThrownBy(() -> new StripeWebhookIpFilter(List.of(), new ObjectMapper()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StripeWebhookFilterConfig()
                .stripeWebhookIpFilter(" , ", new ObjectMapper()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("the webhook filter is registered at the webhook path")
    void registration() {
        var registration = new StripeWebhookFilterConfig()
                .stripeWebhookIpFilter("3.18.12.63/32, 10.0.0.0/8", new ObjectMapper());

        assertThat(registration.getFilter()).isNotNull();
        assertThat(registration.getUrlPatterns()).containsExactly("/api/payments/stripe/webhook");
        assertThat(registration.getOrder()).isEqualTo(Integer.MIN_VALUE);
    }

    @Test
    @DisplayName("an allowed source reaches the downstream chain")
    void allowedSource() throws Exception {
        StripeWebhookIpFilter filter = new StripeWebhookIpFilter(
                List.of(CidrBlock.parse("10.0.0.0/8")), new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("an unauthorized source receives a forbidden ProblemDetail")
    void deniedSource() throws Exception {
        StripeWebhookIpFilter filter = new StripeWebhookIpFilter(
                List.of(CidrBlock.parse("10.0.0.0/8")), new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("8.8.8.8");
        request.addHeader("X-Forwarded-For", "10.1.2.3");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"title\":\"Forbidden\"");
    }

    @Test
    @DisplayName("missing and unresolvable sources are rejected")
    void invalidSources() throws Exception {
        StripeWebhookIpFilter filter = new StripeWebhookIpFilter(
                List.of(CidrBlock.parse("10.0.0.0/8")), new ObjectMapper());

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.setRemoteAddr("  ");
        MockHttpServletResponse blankResponse = new MockHttpServletResponse();
        filter.doFilter(blank, blankResponse, mock(FilterChain.class));
        assertThat(blankResponse.getStatus()).isEqualTo(403);

        MockHttpServletRequest unresolvable = new MockHttpServletRequest();
        unresolvable.setRemoteAddr("300.300.300.300");
        MockHttpServletResponse unresolvableResponse = new MockHttpServletResponse();
        filter.doFilter(unresolvable, unresolvableResponse, mock(FilterChain.class));
        assertThat(unresolvableResponse.getStatus()).isEqualTo(403);

        MockHttpServletRequest noAddress = new MockHttpServletRequest();
        noAddress.setRemoteAddr(null);
        MockHttpServletResponse noAddressResponse = new MockHttpServletResponse();
        filter.doFilter(noAddress, noAddressResponse, mock(FilterChain.class));
        assertThat(noAddressResponse.getStatus()).isEqualTo(403);
    }
}
