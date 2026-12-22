package com.nure.rehabequipment.scheduling.controller;

import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class SchedulingReadController {
    private final ReadService reads;

    public SchedulingReadController(ReadService reads) {
        this.reads = reads;
    }

    @GetMapping("/equipment-items/{equipmentId}/charge-thresholds")
    @Operation(summary = "List threshold records")
    public PageResult<ThresholdView> listThreshold(
            @PathVariable @Positive long equipmentId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Threshold, equipmentId, query, ThresholdView.class);
    }

    @GetMapping("/equipment-items/{equipmentId}/charge-thresholds/{effectiveFrom}")
    @Operation(summary = "Get threshold details")
    public ResponseEntity<ThresholdView> getThreshold(
            @PathVariable @Positive long equipmentId, @PathVariable Instant effectiveFrom) {
        var view =
                reads.visible(Resource.Threshold, equipmentId, effectiveFrom, ThresholdView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/reservations")
    @Operation(summary = "List reservation records")
    public PageResult<ReservationView> listReservation(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Reservation, null, query, ReservationView.class);
    }

    @GetMapping("/reservations/{id}")
    @Operation(summary = "Get reservation details")
    public ResponseEntity<ReservationView> getReservation(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Reservation, null, id, ReservationView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/inspections")
    @Operation(summary = "List inspection records")
    public PageResult<InspectionView> listInspection(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Inspection, null, query, InspectionView.class);
    }

    @GetMapping("/inspections/{id}")
    @Operation(summary = "Get inspection details")
    public ResponseEntity<InspectionView> getInspection(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Inspection, null, id, InspectionView.class);
        return HttpResult.detail(view, view.version());
    }
}
