package com.nure.rehabequipment.maintenance.dto;

import com.nure.rehabequipment.maintenance.entity.RepairStatus;
import com.nure.rehabequipment.shared.Times;

import jakarta.validation.constraints.*;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public final class MaintenanceDtos {
    private MaintenanceDtos() {}

    public record DefectView(
            UUID reportId,
            Long equipmentItemId,
            Long reportedByStaffId,
            Instant reportedAt,
            String description,
            long photoCount,
            Instant resolvedAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record PhotoView(
            Long photoId, UUID reportId, String objectKey, String contentType, Instant createdAt, long version) {}

    public record RepairView(
            Long id,
            UUID defectReportId,
            String generatedText,
            String currentText,
            RepairStatus status,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record RepairChangeView(
            Long repairRequestId,
            Integer revisionNo,
            Long changedByStaffId,
            RepairStatus newStatus,
            String newDraftText,
            Instant changedAt,
            long version) {}

    public record CorrectionView(
            Long correctionId,
            String targetType,
            String targetUri,
            Long actorId,
            String action,
            String reason,
            JsonNode beforeValue,
            JsonNode afterValue,
            Instant correctedAt) {}

    public record DefectSubmit(
            @NotNull @Positive Long equipmentItemId,
            @NotNull Instant reportedAt,
            @NotBlank @Size(max = 65535) String description) {
        public DefectSubmit {
            reportedAt = Times.micro(reportedAt);
        }
    }

    public record DefectEdit(@NotBlank @Size(max = 65535) String description) {}

    public record PhotoRegister(@NotBlank @Size(max = 2048) String objectKey) {}

    public record RepairCreate(
            @NotNull UUID defectReportId, @NotBlank @Size(max = 65535) String generatedText) {}

    public record RepairChangeCreate(
            RepairStatus newStatus, @Size(max = 65535) String newDraftText) {}

    public record CorrectionCreate(
            @NotBlank @Size(max = 512) String targetUri,
            @NotNull @PositiveOrZero Long targetVersion,
            @NotNull CorrectionAction action,
            @NotBlank @Size(max = 2048) String reason,
            JsonNode replacement) {}

    public enum CorrectionAction {
        replace,
        delete
    }
}
