package ro.marketplace.domain.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DomainExceptionsTest {

    @Test
    @DisplayName("domain exceptions carry a message and an optional cause")
    void constructors() {
        IllegalStateException cause = new IllegalStateException("root");

        DomainException domain = new DomainException("domain", cause);
        ConflictException conflict = new ConflictException("conflict", cause);
        ResourceNotFoundException notFound = new ResourceNotFoundException("missing", cause);
        ResourceNotFoundException notFoundWithoutCause = new ResourceNotFoundException("missing");
        ValidationException validation = new ValidationException("invalid", cause);
        ValidationException validationWithoutCause = new ValidationException("invalid");

        assertThat(domain).hasMessage("domain").hasCause(cause);
        assertThat(conflict).hasMessage("conflict").hasCause(cause);
        assertThat(notFound).hasMessage("missing").hasCause(cause);
        assertThat(notFoundWithoutCause).hasMessage("missing").hasNoCause();
        assertThat(validation).hasMessage("invalid").hasCause(cause);
        assertThat(validationWithoutCause).hasMessage("invalid").hasNoCause();
    }
}
