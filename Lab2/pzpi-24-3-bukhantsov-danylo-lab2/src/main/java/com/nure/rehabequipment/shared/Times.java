package com.nure.rehabequipment.shared;

import java.time.*;
import java.time.temporal.ChronoUnit;

public final class Times {
    private Times() {}

    public static Instant micro(Instant at) {
        return at == null ? null : at.truncatedTo(ChronoUnit.MICROS);
    }

    public static OffsetDateTime sql(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }
}
