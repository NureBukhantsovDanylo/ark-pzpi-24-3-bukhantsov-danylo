package com.nure.rehabequipment.events.controller;

import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class EventsReadController {
    private final ReadService reads;

    public EventsReadController(ReadService reads) {
        this.reads = reads;
    }

    @GetMapping("/equipment-events")
    @Operation(summary = "List event records")
    public PageResult<EventView> listEvent(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Event, null, query, EventView.class);
    }

    @GetMapping("/equipment-events/{eventId}")
    @Operation(summary = "Get event details")
    public ResponseEntity<EventView> getEvent(@PathVariable UUID eventId) {
        var view = reads.visible(Resource.Event, null, eventId, EventView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/equipment-events/{eventId}/decisions")
    @Operation(summary = "List decision records")
    public PageResult<DecisionView> listDecision(
            @PathVariable UUID eventId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Decision, eventId, query, DecisionView.class);
    }

    @GetMapping("/equipment-events/{eventId}/decisions/{decisionNo}")
    @Operation(summary = "Get decision details")
    public ResponseEntity<DecisionView> getDecision(
            @PathVariable UUID eventId, @PathVariable @Positive int decisionNo) {
        var view = reads.visible(Resource.Decision, eventId, decisionNo, DecisionView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/usage-intervals")
    @Operation(summary = "List usage interval records")
    public PageResult<UsageIntervalView> listUsageInterval(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.UsageInterval, null, query, UsageIntervalView.class);
    }

    @GetMapping("/usage-intervals/{checkoutEventId}")
    @Operation(summary = "Get usage interval details")
    public ResponseEntity<UsageIntervalView> getUsageInterval(@PathVariable UUID checkoutEventId) {
        var view = reads.usage(checkoutEventId);
        return ResponseEntity.ok(view);
    }
}
