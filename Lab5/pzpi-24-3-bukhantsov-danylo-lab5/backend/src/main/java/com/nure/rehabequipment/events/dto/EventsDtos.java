package com.nure.rehabequipment.events.dto;

import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.dto.IngestionDtos.TimeQuality;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class EventsDtos {
    private EventsDtos() {}

    public record EventView(
            UUID eventId,
            Long equipmentItemId,
            EquipmentEventType eventType,
            Instant occurredAt,
            Instant receivedAt,
            Instant updatedAt,
            Long moduleId,
            Long reportedByStaffId,
            Long badgeAssignmentId,
            String unmatchedBadgeUid,
            EventOutcome outcome,
            String rejectionCode,
            UUID bootId,
            Long bootSequence,
            Long uptimeMs,
            Boolean ntpSynced,
            Instant suppliedTimestamp,
            TimeQuality timeQuality,
            long version) {}

    public record DecisionView(
            UUID eventId,
            Integer decisionNo,
            EventOutcome outcome,
            String rejectionCode,
            Instant decidedAt,
            long version) {}

    public record UsageIntervalView(
            UUID checkoutEventId,
            Long equipmentItemId,
            Long staffAccountId,
            Instant checkedOutAt,
            UUID returnEventId,
            Instant returnedAt) {}

    public record Measurement(
            @NotNull @Min(0) @Max(100) Integer chargePercent,
            @NotNull Boolean onBase,
            @Schema(description = "Charging can be true only when the equipment is on its base.")
                    Boolean chargingDetected,
            @PositiveOrZero Integer batteryVoltageMv,
            @PositiveOrZero Integer bufferedEventCount,
            @JsonInclude(JsonInclude.Include.NON_NULL) @PositiveOrZero Integer chargingCurrentMa) {
        public Measurement(Integer chargePercent, Boolean onBase, Boolean chargingDetected,
                Integer batteryVoltageMv, Integer bufferedEventCount) {
            this(chargePercent, onBase, chargingDetected, batteryVoltageMv, bufferedEventCount, null);
        }
    }

    public record MeasurementView(
            UUID eventId,
            Integer chargePercent,
            Boolean onBase,
            Boolean chargingDetected,
            Integer batteryVoltageMv,
            Integer bufferedEventCount,
            Integer chargingCurrentMa,
            long version) {}
}
