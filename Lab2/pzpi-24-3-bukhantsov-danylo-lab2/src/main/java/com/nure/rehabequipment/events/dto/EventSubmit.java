package com.nure.rehabequipment.events.dto;

import com.fasterxml.jackson.annotation.*;
import com.nure.rehabequipment.events.dto.EventsDtos.Measurement;
import com.nure.rehabequipment.events.entity.EquipmentEventType;
import com.nure.rehabequipment.shared.Times;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXISTING_PROPERTY,
        property = "eventType",
        visible = true)
@JsonSubTypes({
    @JsonSubTypes.Type(
            value = EventSubmit.Handover.class,
            names = {"checkout", "return_to_stock"}),
    @JsonSubTypes.Type(
            value = EventSubmit.Observation.class,
            names = {
                "dock_arrival",
                "dock_departure",
                "charging_started",
                "unauthorized_movement"
            }),
    @JsonSubTypes.Type(value = EventSubmit.Telemetry.class, name = "telemetry"),
    @JsonSubTypes.Type(value = EventSubmit.Diagnostic.class, name = "ble_diagnostic")
})
@Schema(
        oneOf = {
            EventSubmit.Handover.class,
            EventSubmit.Observation.class,
            EventSubmit.Telemetry.class,
            EventSubmit.Diagnostic.class
        },
        discriminatorProperty = "eventType")
public sealed interface EventSubmit {
    EquipmentEventType eventType();

    Instant occurredAt();

    record Handover(
            @NotNull @Schema(allowableValues = {"checkout", "return_to_stock"})
                    EquipmentEventType eventType,
            @NotNull Instant occurredAt,
            @NotBlank @Pattern(regexp = "(?:[0-9a-f]{2})+") String badgeUid)
            implements EventSubmit {
        public Handover {
            occurredAt = Times.micro(occurredAt);
        }
    }

    record Observation(
            @NotNull
                    @Schema(
                            allowableValues = {
                                "dock_arrival",
                                "dock_departure",
                                "charging_started",
                                "unauthorized_movement"
                            })
                    EquipmentEventType eventType,
            @NotNull Instant occurredAt)
            implements EventSubmit {
        public Observation {
            occurredAt = Times.micro(occurredAt);
        }
    }

    record Telemetry(
            @NotNull @Schema(allowableValues = "telemetry") EquipmentEventType eventType,
            @NotNull Instant occurredAt,
            @NotNull @Valid Measurement measurement)
            implements EventSubmit {
        public Telemetry {
            occurredAt = Times.micro(occurredAt);
        }
    }

    record Diagnostic(
            @NotNull @Schema(allowableValues = "ble_diagnostic") EquipmentEventType eventType,
            @NotNull Instant occurredAt,
            @NotNull UUID deviceIdentifier,
            @NotNull @Valid Measurement measurement)
            implements EventSubmit {
        public Diagnostic {
            occurredAt = Times.micro(occurredAt);
        }
    }
}
