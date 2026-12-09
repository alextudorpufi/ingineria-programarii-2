package ro.marketplace.infrastructure.monitoring;

import ro.marketplace.domain.exception.ConflictException;

/** Mapped by the existing conflict handler; an unchecked failure rolls back the transaction. */
public class PropertyViolationException extends ConflictException {
    private static final long serialVersionUID = 1L;

    public PropertyViolationException() {
        super("A runtime safety property was violated; the operation was rolled back.");
    }
}
