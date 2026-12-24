package com.nure.rehabequipment.admin.dto;

import com.nure.rehabequipment.shared.Times;

import jakarta.validation.constraints.*;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public final class AdminDtos {
    private AdminDtos() {}

    public record SystemSettingsView(
            int inspectionUpcomingDays,
            long maxFutureSkewSeconds,
            boolean readinessCacheEnabled,
            int authRateLimitPerMinute,
            Long updatedByStaffId,
            Instant updatedAt,
            long version) {}

    public record SystemSettingsWrite(
            @NotNull @Min(1) @Max(365) Integer inspectionUpcomingDays,
            @NotNull @Min(0) @Max(86400) Long maxFutureSkewSeconds,
            @NotNull Boolean readinessCacheEnabled,
            @NotNull @Min(1) @Max(1000) Integer authRateLimitPerMinute) {}

    public record CheckoutPolicyView(
            Long id,
            Instant effectiveFrom,
            long telemetryMaxAgeSeconds,
            Long createdByStaffId,
            Instant createdAt,
            long version) {}

    public record CheckoutPolicyCreate(
            @NotNull Instant effectiveFrom,
            @NotNull @Min(60) @Max(2592000) Long telemetryMaxAgeSeconds) {
        public CheckoutPolicyCreate {
            if (effectiveFrom != null) effectiveFrom = Times.micro(effectiveFrom);
        }
    }

    public record AuditLogView(
            Long id,
            Instant occurredAt,
            Long actorStaffId,
            String actorSource,
            String action,
            String targetUri,
            String requestId,
            JsonNode details) {}

    public record RejectedEventView(
            Long id,
            UUID eventId,
            String source,
            String reason,
            Integer decisionNo,
            Instant rejectedAt) {}

    public record ServerLogEntryView(
            long sequence,
            Instant timestamp,
            String level,
            String logger,
            String thread,
            String requestId,
            String message) {}

    public record ActivitySummaryView(
            Instant from,
            Instant to,
            Instant generatedAt,
            long activeStaffCount,
            long activeSessionsCount,
            long activeEquipmentCount,
            long checkedOutEquipmentCount,
            long openDefectsCount,
            long eventsInWindow,
            long rejectedEventsInWindow,
            long defectsReportedInWindow,
            long auditLogsInWindow) {}
}
