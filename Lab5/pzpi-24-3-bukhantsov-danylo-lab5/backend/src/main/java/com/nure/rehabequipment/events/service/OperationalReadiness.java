package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.events.repository.EventStreamRepository;
import com.nure.rehabequipment.events.repository.ReadinessFactsRepository;
import com.nure.rehabequipment.shared.ApiException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class OperationalReadiness {
    public enum Status {
        FAULTY, NEEDS_INSPECTION, BOOKED, ISSUED, OFF_BASE, READY, CHARGING, LOW_BATTERY, ON_BASE
    }

    public enum TelemetryFreshness { CURRENT, STALE, MISSING }

    public record Snapshot(long equipmentItemId, Status status, Boolean onBase, boolean charging,
            Integer batteryPercent, TelemetryFreshness telemetryFreshness, Instant observedAt) {}

    private final ReadinessFactsRepository facts;
    private final EventStreamRepository stream;
    private final Clock clock;

    public OperationalReadiness(ReadinessFactsRepository facts, EventStreamRepository stream, Clock clock) {
        this.facts = facts;
        this.stream = stream;
        this.clock = clock;
    }

    static Status blocker(HandoverPolicy.Facts facts, Instant at) {
        if (facts.faulty()) return Status.FAULTY;
        if (!facts.commissioned() || facts.dueAt() == null || !at.isBefore(facts.dueAt()))
            return Status.NEEDS_INSPECTION;
        return null;
    }

    public void requireBookable(long item, Instant at) {
        switch (blocker(facts.at(item, 0, at), at)) {
            case FAULTY -> throw ApiException.conflict("equipment_faulty", "The equipment has an open defect.");
            case NEEDS_INSPECTION -> throw ApiException.conflict("inspection_required", "The equipment requires an inspection.");
            case null -> { }
            default -> throw new IllegalStateException("Unexpected booking blocker.");
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Snapshot> fleet() {
        Instant now = clock.instant();
        return facts.activeItems().stream()
                .map(item -> snapshot(item, now, facts.at(item, 0, now), stream.stateAt(item, now, true)))
                .toList();
    }

    static Snapshot snapshot(long item, Instant at, HandoverPolicy.Facts facts,
            EventStreamRepository.State state) {
        var charge = state.charge();
        var presence = state.presence();
        Instant freshSince = at.minus(facts.maximumAge());
        var freshness = charge == null ? TelemetryFreshness.MISSING
                : charge.at().isBefore(freshSince) ? TelemetryFreshness.STALE : TelemetryFreshness.CURRENT;
        boolean charging = presence != null && presence.charging() && !presence.at().isBefore(freshSince);
        Integer percent = charge == null ? null : charge.percent();
        Status status = facts.itemActive() ? blocker(facts, at) : null;
        if (facts.itemActive() && status == null) {
            boolean sufficient = freshness == TelemetryFreshness.CURRENT && facts.minimum() != null;
            if (facts.booked()) status = Status.BOOKED;
            else if (state.holder() != null) status = Status.ISSUED;
            else if (Boolean.FALSE.equals(state.onBase())) status = Status.OFF_BASE;
            else if (Boolean.TRUE.equals(state.onBase())) {
                if (sufficient && percent >= facts.minimum()) status = Status.READY;
                else if (charging) status = Status.CHARGING;
                else if (sufficient) status = Status.LOW_BATTERY;
                else status = Status.ON_BASE;
            }
        }
        return new Snapshot(item, status, state.onBase(), charging, percent, freshness,
                presence == null ? null : presence.at());
    }
}
