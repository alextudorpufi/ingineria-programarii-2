package ro.marketplace.infrastructure.monitoring;

import java.util.UUID;

public record CapacitySnapshot(UUID leadId, int reservedSlots, int maximumSlots, String operation) { }
