package com.nure.rehabequipment.events.controller;

import com.nure.rehabequipment.events.dto.EventSubmit;
import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.events.service.*;
import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.ReadinessView;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class EventController {
    private final EventService events;
    private final ReplayService replay;

    public EventController(EventService events, ReplayService replay) {
        this.events = events;
        this.replay = replay;
    }

    @PutMapping("/equipment-events/{eventId}")
    public ResponseEntity<EventView> submitEvent(
            @PathVariable UUID eventId, @Valid @RequestBody EventSubmit body) {
        var delivery = events.submit(eventId, body);
        var view = delivery.view();
        return delivery.created()
                ? HttpResult.created("equipment-events/" + eventId, view)
                : HttpResult.detail(view, view.version());
    }

    @GetMapping("/equipment-events/{eventId}/measurement")
    public ResponseEntity<MeasurementView> measurement(@PathVariable UUID eventId) {
        var result = events.measurement(eventId);
        return HttpResult.detail(result, result.version());
    }

    @GetMapping("/equipment-items/{id}/readiness")
    public ReadinessView readiness(
            @PathVariable @Positive long id, @RequestParam(required = false) Instant at) {
        return replay.readiness(id, at);
    }
}
