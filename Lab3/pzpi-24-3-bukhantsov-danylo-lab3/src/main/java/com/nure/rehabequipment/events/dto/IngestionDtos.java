package com.nure.rehabequipment.events.dto;

import com.nure.rehabequipment.events.dto.EventsDtos.Measurement;
import com.nure.rehabequipment.events.entity.EquipmentEventType;
import com.nure.rehabequipment.events.entity.EventOutcome;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class IngestionDtos {
    private IngestionDtos() {}

    public static final int MAX_BATCH = 100;
    public static final long MAX_UPTIME_MS = 315_576_000_000L;

    public enum Type {
        ISSUE(EquipmentEventType.checkout),
        RETURN(EquipmentEventType.return_to_stock),
        DOCK(EquipmentEventType.dock_arrival),
        UNDOCK(EquipmentEventType.dock_departure),
        TELEMETRY(EquipmentEventType.telemetry),
        CHARGING_STARTED(EquipmentEventType.charging_started),
        UNAUTHORIZED_MOVEMENT(EquipmentEventType.unauthorized_movement);

        public final EquipmentEventType stored;

        Type(EquipmentEventType stored) {
            this.stored = stored;
        }

        public boolean handover() {
            return this == ISSUE || this == RETURN;
        }
    }

    public enum TimeQuality { CLIENT, BOOT_ANCHORED, ESTIMATED }
    public enum Disposition { ACCEPTED, REJECTED, DUPLICATE }

    public record IncomingEvent(
            @NotNull UUID eventId,
            @NotNull Type type,
            @Positive Long equipmentItemId,
            Instant occurredAt,
            Boolean ntpSynced,
            UUID bootId,
            @Positive Long sequence,
            @PositiveOrZero @Max(MAX_UPTIME_MS) Long uptimeMs,
            @Size(max = 64) @Pattern(regexp = "(?:[0-9a-fA-F]{2})+") String badgeUid,
            @Valid Measurement measurement) {}

    public record EventBatch(@NotEmpty @Size(max = MAX_BATCH) List<IncomingEvent> events) {}

    public record EventAck(UUID eventId, Disposition disposition, EventOutcome outcome,
            String rejectionCode, Instant occurredAt, TimeQuality timeQuality) {}

    public record BatchAck(List<EventAck> events) {}

    public record SyncRequest(@NotNull UUID bootId,
            @NotNull @PositiveOrZero @Max(MAX_UPTIME_MS) Long uptimeMs, Instant utcNow) {}

    public record DeviceSync(long equipmentItemId, Instant serverTime, List<String> allowedBadgeUids,
            boolean issued, String holderBadgeUid, Integer minimumPercent) {}
}
