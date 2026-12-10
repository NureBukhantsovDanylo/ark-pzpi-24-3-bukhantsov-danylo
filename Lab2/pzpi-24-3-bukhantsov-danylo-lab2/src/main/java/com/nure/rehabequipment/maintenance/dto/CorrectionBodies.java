package com.nure.rehabequipment.maintenance.dto;

import com.nure.rehabequipment.events.entity.EventOutcome;
import com.nure.rehabequipment.maintenance.entity.RepairStatus;

import jakarta.validation.constraints.*;

import java.time.Instant;

public final class CorrectionBodies {
    private CorrectionBodies() {}

    public record BadgeAssignmentReplacement(
            @NotBlank @Pattern(regexp = "(?:[0-9a-f]{2})+") String badgeUid,
            @NotNull @Positive Long staffAccountId,
            @NotNull Instant assignedAt,
            Instant unassignedAt) {}

    public record ModuleAssignmentReplacement(
            @NotNull @Positive Long moduleId,
            @NotNull @Positive Long equipmentItemId,
            @NotNull Instant assignedAt,
            Instant unassignedAt) {}

    public record ThresholdReplacement(@NotNull @Min(0) @Max(100) Integer minimumPercent) {}

    public record CredentialReplacement(@NotNull Instant revokedAt) {}

    public record ReservationReplacement(
            @NotNull Instant startsAt, @NotNull Instant endsAt, Instant cancelledAt) {}

    public record InspectionReplacement(
            @NotNull Instant dueAt, Instant completedAt, @Positive Long completedByStaffId) {}

    public record DecisionReplacement(
            @NotNull EventOutcome outcome, @Size(min = 1, max = 65535) String rejectionCode) {}

    public record MeasurementReplacement(
            @NotNull @Min(0) @Max(100) Integer chargePercent,
            @NotNull Boolean onBase,
            Boolean chargingDetected,
            @PositiveOrZero Integer batteryVoltageMv,
            @PositiveOrZero Integer bufferedEventCount) {}

    public record DefectReplacement(
            @NotNull @Positive Long equipmentItemId,
            @NotNull Instant reportedAt,
            @NotNull @Size(min = 1, max = 65535) String description) {}

    public record PhotoReplacement(@NotNull @Size(min = 1, max = 65535) String objectKey) {}

    public record RepairReplacement(@NotNull @Size(min = 1, max = 65535) String generatedText) {}

    public record RepairChangeReplacement(
            RepairStatus newStatus, @Size(min = 1, max = 65535) String newDraftText) {}
}
