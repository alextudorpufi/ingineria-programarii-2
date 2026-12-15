package ro.marketplace.app.exception.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ro.marketplace.app.exception.GlobalExceptionHandler;
import ro.marketplace.app.exception.PayloadTooLargeException;
import ro.marketplace.application.exception.StripeConfigurationException;
import ro.marketplace.application.exception.StripeProviderException;
import ro.marketplace.application.exception.StripeWebhookVerificationException;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.DomainException;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.exception.ValidationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerCoverageTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("payment failures map to their dedicated statuses")
    void paymentFailures() {
        assertThat(handler.handleStripeConfiguration(new StripeConfigurationException("missing")).getStatus())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(handler.handleStripeProvider(new StripeProviderException("failed", null)).getStatus())
                .isEqualTo(HttpStatus.BAD_GATEWAY.value());
        assertThat(handler.handleStripeWebhookVerification(
                new StripeWebhookVerificationException("bad", null)).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    @DisplayName("domain exceptions map to their HTTP status")
    void domainExceptions() {
        assertThat(handler.handleResourceNotFoundException(new ResourceNotFoundException("missing")).getStatus())
                .isEqualTo(404);
        assertThat(handler.handleConflictException(new ConflictException("conflict")).getStatus())
                .isEqualTo(409);
        assertThat(handler.handleValidationException(new ValidationException("invalid")).getStatus())
                .isEqualTo(422);
        assertThat(handler.handleDomainException(new DomainException("bad") { }).getStatus())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("bean validation failures expose the invalid parameters")
    void methodArgumentNotValid() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors())
                .thenReturn(List.of(new FieldError("request", "email", "must be valid")));

        ProblemDetail problem = handler.handleMethodArgumentNotValidException(ex);

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getProperties()).containsKey("invalidParams");
    }

    @Test
    @DisplayName("an oversized body hidden in the cause chain maps to 413")
    void unreadableOversizedBody() {
        HttpMessageNotReadableException ex = mock(HttpMessageNotReadableException.class);
        when(ex.getCause()).thenReturn(new PayloadTooLargeException("too big"));

        assertThat(handler.handleUnreadableBody(ex).getStatus()).isEqualTo(413);
    }

    @Test
    @DisplayName("a genuinely malformed body maps to 400")
    void unreadableMalformedBody() {
        HttpMessageNotReadableException ex = mock(HttpMessageNotReadableException.class);

        ProblemDetail problem = handler.handleUnreadableBody(ex);

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getTitle()).isEqualTo("Bad Request");
    }

    @Test
    @DisplayName("data constraint failures use the most specific cause")
    void dataIntegrity() {
        DataIntegrityViolationException withCause =
                new DataIntegrityViolationException("outer", new IllegalStateException("inner"));
        assertThat(handler.handleDataIntegrityViolation(withCause).getStatus()).isEqualTo(409);

        DataIntegrityViolationException withoutCause = mock(DataIntegrityViolationException.class);
        when(withoutCause.getMostSpecificCause()).thenReturn(null);
        when(withoutCause.getMessage()).thenReturn("outer");
        assertThat(handler.handleDataIntegrityViolation(withoutCause).getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("optimistic locking maps to conflict")
    void optimisticLock() {
        ProblemDetail problem = handler.handleOptimisticLock(
                new org.springframework.orm.ObjectOptimisticLockingFailureException("Entity", "id"));

        assertThat(problem.getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("security exceptions map to forbidden and unauthorized")
    void securityExceptions() {
        assertThat(handler.handleAccessDenied(
                new org.springframework.security.access.AccessDeniedException("denied")).getStatus())
                .isEqualTo(403);

        ProblemDetail withMessage = handler.handleBadCredentials(
                new org.springframework.security.authentication.BadCredentialsException("custom"));
        assertThat(withMessage.getStatus()).isEqualTo(401);
        assertThat(withMessage.getDetail()).isEqualTo("custom");

        ProblemDetail blank = handler.handleBadCredentials(
                new org.springframework.security.authentication.BadCredentialsException("  "));
        assertThat(blank.getDetail()).contains("valid bearer token");

        ProblemDetail missing = handler.handleBadCredentials(
                new org.springframework.security.authentication.BadCredentialsException((String) null));
        assertThat(missing.getDetail()).contains("valid bearer token");
    }

    @Test
    @DisplayName("request parsing failures map to client errors")
    void requestParsing() {
        MethodArgumentTypeMismatchException typeMismatch = mock(MethodArgumentTypeMismatchException.class);
        when(typeMismatch.getName()).thenReturn("id");
        assertThat(handler.handleTypeMismatch(typeMismatch).getStatus()).isEqualTo(400);

        assertThat(handler.handleBinding(mock(ServletRequestBindingException.class)).getStatus())
                .isEqualTo(400);
        assertThat(handler.handleConstraintViolation(mock(HandlerMethodValidationException.class)).getStatus())
                .isEqualTo(400);
        assertThat(handler.handleNoResource(mock(NoResourceFoundException.class)).getStatus())
                .isEqualTo(404);
        assertThat(handler.handleNoResource(mock(NoHandlerFoundException.class)).getStatus())
                .isEqualTo(404);
        assertThat(handler.handleMethodNotSupported(mock(HttpRequestMethodNotSupportedException.class)).getStatus())
                .isEqualTo(405);
        assertThat(handler.handleMediaTypeNotSupported(mock(HttpMediaTypeNotSupportedException.class)).getStatus())
                .isEqualTo(415);
        assertThat(handler.handlePayloadTooLarge(mock(PayloadTooLargeException.class)).getStatus())
                .isEqualTo(413);
        assertThat(handler.handlePayloadTooLarge(
                mock(org.springframework.web.multipart.MaxUploadSizeExceededException.class)).getStatus())
                .isEqualTo(413);
        assertThat(handler.handleIllegalArgument(new IllegalArgumentException("bad")).getStatus())
                .isEqualTo(400);
        assertThat(handler.handleGenericException(new RuntimeException("boom")).getStatus())
                .isEqualTo(500);
    }

    @Test
    @DisplayName("the payload exception carries its message")
    void payloadException() {
        assertThat(new PayloadTooLargeException("too large")).hasMessage("too large");
    }
}
