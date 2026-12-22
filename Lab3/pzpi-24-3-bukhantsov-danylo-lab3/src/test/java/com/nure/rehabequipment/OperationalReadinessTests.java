package com.nure.rehabequipment.events.service;

import static com.nure.rehabequipment.events.service.OperationalReadiness.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.nure.rehabequipment.events.repository.EventStreamRepository.Presence;
import com.nure.rehabequipment.events.repository.EventStreamRepository.State;
import com.nure.rehabequipment.events.service.HandoverPolicy.Charge;
import com.nure.rehabequipment.events.service.HandoverPolicy.Facts;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

class OperationalReadinessTests {
    private final Instant now = Instant.parse("2026-10-01T12:00:00Z");
    private final Instant due = now.plusSeconds(60);

    private OperationalReadiness.Status status(boolean defect, boolean booked, Instant dueAt,
            Long holder, boolean docked, boolean charging, Integer battery, boolean stale) {
        var facts = new Facts(true, true, false, true, dueAt, 60, Duration.ofMinutes(5), booked, defect);
        Instant observedAt = stale ? now.minusSeconds(301) : now;
        return OperationalReadiness.snapshot(1, now, facts,
                new State(holder, battery == null ? null : new Charge(observedAt, battery),
                        new Presence(observedAt, docked, charging))).status();
    }

    @Test
    void evaluatesPriorityAndTreatsThresholdEqualityAsReady() {
        assertThat(status(true, true, now, 2L, true, true, 100, false)).isEqualTo(FAULTY);
        assertThat(status(false, true, now, 2L, true, true, 100, false)).isEqualTo(NEEDS_INSPECTION);
        assertThat(status(false, true, due, 2L, false, false, 15, false)).isEqualTo(BOOKED);
        assertThat(status(false, false, due, 2L, false, false, 15, false)).isEqualTo(ISSUED);
        assertThat(status(false, false, due, null, false, false, 100, false)).isEqualTo(OFF_BASE);
        assertThat(status(false, false, due, null, true, true, 60, false)).isEqualTo(READY);
        assertThat(status(false, false, due, null, true, true, 59, false)).isEqualTo(CHARGING);
        assertThat(status(false, false, due, null, true, false, 59, false)).isEqualTo(LOW_BATTERY);
        assertThat(status(false, false, due, null, true, true, 100, true)).isEqualTo(ON_BASE);
        assertThat(status(false, false, due, null, true, false, null, false)).isEqualTo(ON_BASE);
    }
}
