package ro.marketplace.infrastructure.monitoring;

import java.util.UUID;

/** Abstract events deliberately omit contact details, descriptions, and credentials. */
public record ClaimEvent(Kind kind, UUID leadId, UUID professionalId) {
    public enum Kind { RESERVED, DEBITED, CLAIMED, COMPLETED }
}
