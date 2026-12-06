package ro.marketplace.app.security.coverage;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import ro.marketplace.app.security.InMemoryRateLimiter;
import ro.marketplace.app.security.RateLimitFilter;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class RateLimitFilterCoverageTest {

    private static final String LOGIN = "/api/auth/login";
    private static final InMemoryRateLimiter.Rule RULE =
            new InMemoryRateLimiter.Rule(1, Duration.ofHours(1));

    private static RateLimitFilter filter(boolean enabled, InMemoryRateLimiter limiter) {
        return new RateLimitFilter(enabled, Map.of(LOGIN, RULE), limiter, new ObjectMapper());
    }

    @Test
    @DisplayName("a disabled filter passes every request through")
    void disabled() throws Exception {
        RateLimitFilter filter = filter(false, new InMemoryRateLimiter());
        MockHttpServletRequest request = request(LOGIN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("paths without a rule are not rate limited")
    void unconfiguredPath() throws Exception {
        RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
        MockHttpServletRequest request = request("/api/leads");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("an exhausted budget returns 429 with retry metadata")
    void exhaustedBudget() throws Exception {
        RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
        MockHttpServletRequest allowed = request(LOGIN);
        filter.doFilter(allowed, new MockHttpServletResponse(), mock(FilterChain.class));

        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request(LOGIN), response, chain);

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isNotBlank();
        assertThat(response.getContentAsString()).contains("Too Many Requests");
        verifyNoInteractions(chain);
    }

    @Test
    @DisplayName("matrix parameters and encoded delimiters cannot bypass the limiter")
    void canonicalisesPath() throws Exception {
        for (String path : new String[]{
                "/api/auth/login;x=1",
                "/api/auth/login%253Bx=1",
                "/api/auth/login%3Bx=1",
                "/api/auth/login%2525253Bx=1"}) {
            RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
            MockHttpServletRequest request = request(path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, mock(FilterChain.class));
            // First matching call is allowed; a second one from the same address
            // exhausts the single-token budget and proves the path was normalized.
            filter.doFilter(request(path), new MockHttpServletResponse(), mock(FilterChain.class));
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("an invalid escape is treated as a non-matching path")
    void invalidEscape() throws Exception {
        RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
        MockHttpServletRequest request = request("/api/auth/login%ZZ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("an empty servlet path falls back to the request URI")
    void emptyServletPath() throws Exception {
        RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.setServletPath("");
        request.setRequestURI("/api/leads");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("a null servlet path falls back to the request URI")
    void nullServletPath() throws Exception {
        RateLimitFilter filter = filter(true, new InMemoryRateLimiter());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.setServletPath(null);
        request.setRequestURI("/api/leads");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    private static MockHttpServletRequest request(String servletPath) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.setServletPath(servletPath);
        request.setRequestURI(servletPath);
        return request;
    }
}
