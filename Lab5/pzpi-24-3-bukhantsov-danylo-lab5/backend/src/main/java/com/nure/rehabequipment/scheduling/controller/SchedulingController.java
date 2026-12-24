package com.nure.rehabequipment.scheduling.controller;

import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.*;
import com.nure.rehabequipment.scheduling.service.SchedulingService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SchedulingController {
    private final SchedulingService service;
    private final ReadService reads;

    public SchedulingController(SchedulingService service, ReadService reads) {
        this.service = service;
        this.reads = reads;
    }

    @PostMapping("/equipment-items/{equipmentId}/charge-thresholds")
    public ResponseEntity<ThresholdView> setThreshold(
            @PathVariable @Positive long equipmentId, @Valid @RequestBody ThresholdCreate body) {
        service.threshold(equipmentId, body);
        var result =
                reads.result(
                        Resource.Threshold, equipmentId, body.effectiveFrom(), ThresholdView.class);
        return HttpResult.created(
                "equipment-items"
                        + "/"
                        + equipmentId
                        + "/"
                        + "charge-thresholds"
                        + "/"
                        + body.effectiveFrom(),
                result);
    }

    @PostMapping("/reservations")
    public ResponseEntity<ReservationView> createReservation(
            @Valid @RequestBody ReservationCreate body) {
        long id = service.createReservation(body);
        var result = reads.result(Resource.Reservation, null, id, ReservationView.class);
        return HttpResult.created("reservations" + "/" + id, result);
    }

    @PutMapping("/reservations/{id}")
    public ResponseEntity<ReservationView> rescheduleReservation(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody ReservationPeriod body) {
        service.reservation(id, tag, body);
        var result = reads.result(Resource.Reservation, null, id, ReservationView.class);
        return HttpResult.detail(result, result.version());
    }

    @DeleteMapping("/reservations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelReservation(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.reservation(id, tag, null);
    }

    @PostMapping("/inspections")
    public ResponseEntity<InspectionView> scheduleInspection(
            @Valid @RequestBody InspectionCreate body) {
        long id = service.schedule(body);
        var result = reads.result(Resource.Inspection, null, id, InspectionView.class);
        return HttpResult.created("inspections" + "/" + id, result);
    }

    @PatchMapping("/inspections/{id}")
    public ResponseEntity<InspectionView> rescheduleInspection(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody InspectionDue body) {
        service.inspection(id, tag, body);
        var result = reads.result(Resource.Inspection, null, id, InspectionView.class);
        return HttpResult.detail(result, result.version());
    }

    @PutMapping("/inspections/{id}/completion")
    public ResponseEntity<InspectionView> completeInspection(@PathVariable @Positive long id) {
        service.inspection(id, null, null);
        var result = reads.result(Resource.Inspection, null, id, InspectionView.class);
        return HttpResult.detail(result, result.version());
    }
    @GetMapping("/inspections/due")
    public java.util.List<DueInspectionView> dueInspections() {
        return service.dueInspections();
    }
}

