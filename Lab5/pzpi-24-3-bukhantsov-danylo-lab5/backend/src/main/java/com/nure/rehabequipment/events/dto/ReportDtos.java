package com.nure.rehabequipment.events.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ReportDtos {
    private ReportDtos() {}

    public record DowntimeView(long equipmentItemId, BigDecimal downtimeSeconds) {}

    public record UsageView(UUID checkoutEventId, long equipmentItemId, long staffAccountId,
            Instant checkedOutAt, Instant returnedAt, BigDecimal usageSecondsInRange) {}
}
