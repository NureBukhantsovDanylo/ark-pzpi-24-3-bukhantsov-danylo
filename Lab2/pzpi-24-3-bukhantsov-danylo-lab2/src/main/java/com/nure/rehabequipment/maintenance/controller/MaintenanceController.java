package com.nure.rehabequipment.maintenance.controller;

import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.service.MaintenanceService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class MaintenanceController {
    private final MaintenanceService service;
    private final ReadService reads;

    public MaintenanceController(MaintenanceService service, ReadService reads) {
        this.service = service;
        this.reads = reads;
    }

    @PutMapping("/defect-reports/{reportId}")
    public ResponseEntity<DefectView> submitDefect(
            @PathVariable UUID reportId, @Valid @RequestBody DefectSubmit body) {
        var delivery = service.submit(reportId, body);
        var view = delivery.view();
        return delivery.created()
                ? HttpResult.created("defect-reports/" + reportId, view)
                : HttpResult.detail(view, view.version());
    }

    @PatchMapping("/defect-reports/{reportId}")
    public ResponseEntity<DefectView> editDefect(
            @PathVariable UUID reportId,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody DefectEdit body) {
        service.edit(reportId, tag, body);
        var result = reads.result(Resource.Defect, null, reportId, DefectView.class);
        return HttpResult.detail(result, result.version());
    }

    @PostMapping("/defect-reports/{reportId}/photos")
    public ResponseEntity<PhotoView> registerPhoto(
            @PathVariable UUID reportId, @Valid @RequestBody PhotoRegister body) {
        long id = service.photo(reportId, body);
        var result = reads.result(Resource.Photo, reportId, id, PhotoView.class);
        return HttpResult.created(
                "defect-reports" + "/" + reportId + "/" + "photos" + "/" + id, result);
    }

    @PostMapping("/repair-requests")
    public ResponseEntity<RepairView> createRepair(@Valid @RequestBody RepairCreate body) {
        long id = service.repair(body);
        var result = reads.result(Resource.Repair, null, id, RepairView.class);
        return HttpResult.created("repair-requests" + "/" + id, result);
    }

    @PostMapping("/repair-requests/{repairId}/changes")
    public ResponseEntity<RepairChangeView> reviseRepair(
            @PathVariable @Positive long repairId,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody RepairChangeCreate body) {
        int revision = service.change(repairId, body, tag);
        var result =
                reads.result(Resource.RepairChange, repairId, revision, RepairChangeView.class);
        return HttpResult.created(
                "repair-requests" + "/" + repairId + "/" + "changes" + "/" + revision, result);
    }
}
