package ro.marketplace.app.security.coverage;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import ro.marketplace.app.exception.PayloadTooLargeException;
import ro.marketplace.app.security.RequestSizeLimitConfig;
import ro.marketplace.app.security.RequestSizeLimitFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RequestSizeLimitFilterCoverageTest {

    @Test
    @DisplayName("invalid configuration is rejected")
    void configuration() {
        assertThatThrownBy(() -> new RequestSizeLimitFilter(0, new ObjectMapper()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequestSizeLimitFilter(10, null))
                .isInstanceOf(NullPointerException.class);

        var registration = new RequestSizeLimitConfig()
                .requestSizeLimitFilter(2_097_152, new ObjectMapper());
        assertThat(registration.getUrlPatterns()).containsExactly("/*");
        assertThat(registration.getOrder()).isEqualTo(Integer.MIN_VALUE + 5);
    }

    @Test
    @DisplayName("a declared body above the cap is rejected without reaching the chain")
    void declaredBodyTooLarge() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10, new ObjectMapper());
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentLengthLong()).thenReturn(11L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).contains("Payload Too Large");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("a streamed body below the cap is forwarded and readable")
    void streamedBodyBelowCap() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10, new ObjectMapper());
        HttpServletRequest request = requestWithBody("hello");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        FilterChain chain = chainCapturing(wrapped);

        filter.doFilter(request, response, chain);

        assertThat(new String(wrapped.get().getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                .isEqualTo("hello");
    }

    @Test
    @DisplayName("the single-byte read path aborts once the cap is crossed")
    void singleByteOverflow() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(1, new ObjectMapper());
        HttpServletRequest request = requestWithBody("ab");
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(wrapped));

        ServletInputStream stream = wrapped.get().getInputStream();
        assertThat(stream.read()).isEqualTo('a');
        assertThatThrownBy(stream::read).isInstanceOf(PayloadTooLargeException.class);
    }

    @Test
    @DisplayName("the buffered read path aborts once the cap is crossed")
    void bufferedOverflow() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(1, new ObjectMapper());
        HttpServletRequest request = requestWithBody("abc");
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(wrapped));

        ServletInputStream stream = wrapped.get().getInputStream();
        assertThatThrownBy(() -> stream.read(new byte[3], 0, 3))
                .isInstanceOf(PayloadTooLargeException.class);
    }

    @Test
    @DisplayName("the reader honours the request charset and defaults to UTF-8")
    void readerEncoding() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10, new ObjectMapper());
        HttpServletRequest request = requestWithBody("hello");
        when(request.getCharacterEncoding()).thenReturn("ISO-8859-1");
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(wrapped));

        assertThat(wrapped.get().getReader().readLine()).isEqualTo("hello");

        HttpServletRequest defaultEncoding = requestWithBody("hello");
        AtomicReference<HttpServletRequest> defaultWrapped = new AtomicReference<>();
        filter.doFilter(defaultEncoding, new MockHttpServletResponse(), chainCapturing(defaultWrapped));
        assertThat(defaultWrapped.get().getReader().readLine()).isEqualTo("hello");
    }

    @Test
    @DisplayName("the async and listener methods delegate to the underlying stream")
    void asyncDelegation() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10, new ObjectMapper());
        HttpServletRequest request = requestWithBody("hello");
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(wrapped));
        ServletInputStream stream = wrapped.get().getInputStream();
        ReadListener listener = mock(ReadListener.class);

        stream.setReadListener(listener);
        assertThat(stream.isReady()).isTrue();

        stream.readAllBytes();
        assertThat(stream.isFinished()).isTrue();
    }

    @Test
    @DisplayName("the end of the stream is reported without counting")
    void endOfStream() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10, new ObjectMapper());
        HttpServletRequest request = requestWithBody("a");
        AtomicReference<HttpServletRequest> wrapped = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(wrapped));

        ServletInputStream stream = wrapped.get().getInputStream();
        assertThat(stream.read()).isEqualTo('a');
        assertThat(stream.read()).isEqualTo(-1);
    }

    private static HttpServletRequest requestWithBody(String body) throws IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentLengthLong()).thenReturn(0L);
        when(request.getInputStream()).thenReturn(new ByteServletInputStream(
                body.getBytes(StandardCharsets.UTF_8)));
        return request;
    }

    private static FilterChain chainCapturing(AtomicReference<HttpServletRequest> wrapped) throws Exception {
        FilterChain chain = mock(FilterChain.class);
        doAnswer(invocation -> {
            wrapped.set((HttpServletRequest) invocation.getArgument(0));
            return null;
        }).when(chain).doFilter(any(), any());
        return chain;
    }

    private static final class ByteServletInputStream extends ServletInputStream {
        private final ByteArrayInputStream delegate;
        private boolean finished;
        private ReadListener readListener;

        private ByteServletInputStream(byte[] bytes) {
            this.delegate = new ByteArrayInputStream(bytes);
        }

        @Override
        public int read() {
            int value = delegate.read();
            finished = value == -1;
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            int read = delegate.read(buffer, offset, length);
            finished = read == -1;
            return read;
        }

        @Override
        public boolean isFinished() {
            return finished;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            this.readListener = readListener;
        }

        @SuppressWarnings("unused")
        private ReadListener readListener() {
            return readListener;
        }
    }
}
