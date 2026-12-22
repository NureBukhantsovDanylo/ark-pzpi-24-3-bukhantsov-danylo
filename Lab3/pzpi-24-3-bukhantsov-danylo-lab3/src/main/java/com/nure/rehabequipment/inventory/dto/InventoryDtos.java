package com.nure.rehabequipment.inventory.dto;

import com.nure.rehabequipment.shared.Times;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class InventoryDtos {
    private InventoryDtos() {}

    public record BadgeView(
            String uid, Instant retiredAt, Instant createdAt, Instant updatedAt, long version) {}

    public record BadgeAssignmentView(
            Long id,
            String badgeUid,
            Long staffAccountId,
            Instant assignedAt,
            Instant unassignedAt,
            long version) {}

    public record EquipmentView(
            Long id,
            String inventoryNumber,
            String name,
            String nfcTagUid,
            Integer inspectionIntervalDays,
            Instant retiredAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record ModuleView(
            Long id,
            UUID deviceIdentifier,
            Instant retiredAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record ModuleAssignmentView(
            Long id,
            Long moduleId,
            Long equipmentItemId,
            Instant assignedAt,
            Instant unassignedAt,
            long version) {}

    public record CredentialView(
            Long credentialId, Long moduleId, Instant createdAt, Instant revokedAt, long version) {}

    public record BadgeCreate(@NotBlank @Pattern(regexp = "(?:[0-9a-f]{2})+") String uid) {}

    public record BadgeAssignmentCreate(
            @NotBlank @Pattern(regexp = "(?:[0-9a-f]{2})+") String badgeUid,
            @NotNull @Positive Long staffAccountId,
            @NotNull Instant assignedAt) {
        public BadgeAssignmentCreate {
            assignedAt = Times.micro(assignedAt);
        }
    }

    public record EndAssignment(@NotNull Instant unassignedAt) {
        public EndAssignment {
            unassignedAt = Times.micro(unassignedAt);
        }
    }

    public record EquipmentCreate(
            @NotBlank @Size(max = 64) String inventoryNumber,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Pattern(regexp = "(?:[0-9a-f]{2})+") String nfcTagUid,
            @NotNull @Positive Integer inspectionIntervalDays) {}

    public record EquipmentEdit(
            @Size(max = 160) String name,
            @Pattern(regexp = "(?:[0-9a-f]{2})+") String nfcTagUid,
            @Positive Integer inspectionIntervalDays) {}

    public record ModuleCreate(@NotNull UUID deviceIdentifier) {}

    public record ModuleAssignmentCreate(
            @NotNull @Positive Long moduleId,
            @NotNull @Positive Long equipmentItemId,
            @NotNull Instant assignedAt) {
        public ModuleAssignmentCreate {
            assignedAt = Times.micro(assignedAt);
        }
    }

    public record IssueCredential(@Positive Long expectedActiveId) {}

    public record IssuedCredential(CredentialView credential, String secret) {}
}
