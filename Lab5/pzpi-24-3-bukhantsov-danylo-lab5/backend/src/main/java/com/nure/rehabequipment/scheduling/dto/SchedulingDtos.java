package com.nure.rehabequipment.scheduling.dto;

import com.nure.rehabequipment.shared.Times;
import com.nure.rehabequipment.events.service.OperationalReadiness.Status;
import com.nure.rehabequipment.events.service.OperationalReadiness.TelemetryFreshness;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class SchedulingDtos {
    private SchedulingDtos() {}

    public record ThresholdView(
            Long equipmentItemId,
            Instant effectiveFrom,
            Integer minimumPercent,
            Instant createdAt,
            long version) {}

    public record ReservationView(
            Long id,
            Long equipmentItemId,
            Long staffAccountId,
            Instant startsAt,
            Instant endsAt,
            Instant cancelledAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record InspectionView(
            Long id,
            Long equipmentItemId,
            Instant dueAt,
            Instant completedAt,
            Long completedByStaffId,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record ThresholdCreate(
            @NotNull Instant effectiveFrom, @NotNull @Min(0) @Max(100) Integer minimumPercent) {
        public ThresholdCreate {
            effectiveFrom = Times.micro(effectiveFrom);
        }
    }

    public record ReservationCreate(
            @NotNull @Positive Long equipmentItemId,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt) {
        public ReservationCreate {
            startsAt = Times.micro(startsAt);
            endsAt = Times.micro(endsAt);
        }
    }

    public record ReservationPeriod(@NotNull Instant startsAt, @NotNull Instant endsAt) {
        public ReservationPeriod {
            startsAt = Times.micro(startsAt);
            endsAt = Times.micro(endsAt);
        }
    }

    public record InspectionCreate(
            @NotNull @Positive Long equipmentItemId, @NotNull Instant dueAt) {
        public InspectionCreate {
            dueAt = Times.micro(dueAt);
        }
    }

    public record InspectionDue(@NotNull Instant dueAt) {
        public InspectionDue {
            dueAt = Times.micro(dueAt);
        }
    }

    public enum InspectionUrgency { UPCOMING, OVERDUE }

    public record DueInspectionView(long id, long equipmentItemId, Instant dueAt, InspectionUrgency urgency) {}

    public record ReadinessView(
            Long equipmentItemId,
            Instant at,
            Boolean eligible,
            List<String> reasons,
            Integer minimumPercent,
            Integer chargePercent,
            Instant telemetryAt,
            Instant inspectionDueAt,
            Long holderStaffId,
            Status status,
            Boolean onBase,
            boolean charging,
            TelemetryFreshness telemetryFreshness,
            Instant observedAt) {}
}
