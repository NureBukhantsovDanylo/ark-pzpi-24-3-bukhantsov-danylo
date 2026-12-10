package com.nure.rehabequipment.maintenance.controller;

import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class MaintenanceReadController {
    private final ReadService reads;

    public MaintenanceReadController(ReadService reads) {
        this.reads = reads;
    }

    @GetMapping("/defect-reports")
    @Operation(summary = "List defect records")
    public PageResult<DefectView> listDefect(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Defect, null, query, DefectView.class);
    }

    @GetMapping("/defect-reports/{reportId}")
    @Operation(summary = "Get defect details")
    public ResponseEntity<DefectView> getDefect(@PathVariable UUID reportId) {
        var view = reads.visible(Resource.Defect, null, reportId, DefectView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/defect-reports/{reportId}/photos")
    @Operation(summary = "List photo records")
    public PageResult<PhotoView> listPhoto(
            @PathVariable UUID reportId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Photo, reportId, query, PhotoView.class);
    }

    @GetMapping("/defect-reports/{reportId}/photos/{photoId}")
    @Operation(summary = "Get photo details")
    public ResponseEntity<PhotoView> getPhoto(
            @PathVariable UUID reportId, @PathVariable @Positive long photoId) {
        var view = reads.visible(Resource.Photo, reportId, photoId, PhotoView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/repair-requests")
    @Operation(summary = "List repair records")
    public PageResult<RepairView> listRepair(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Repair, null, query, RepairView.class);
    }

    @GetMapping("/repair-requests/{id}")
    @Operation(summary = "Get repair details")
    public ResponseEntity<RepairView> getRepair(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Repair, null, id, RepairView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/repair-requests/{repairId}/changes")
    @Operation(summary = "List repair change records")
    public PageResult<RepairChangeView> listRepairChange(
            @PathVariable @Positive long repairId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.RepairChange, repairId, query, RepairChangeView.class);
    }

    @GetMapping("/repair-requests/{repairId}/changes/{revisionNo}")
    @Operation(summary = "Get repair change details")
    public ResponseEntity<RepairChangeView> getRepairChange(
            @PathVariable @Positive long repairId, @PathVariable @Positive int revisionNo) {
        var view =
                reads.visible(Resource.RepairChange, repairId, revisionNo, RepairChangeView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/admin/corrections")
    @Operation(summary = "List correction records")
    public PageResult<CorrectionView> listCorrection(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Correction, null, query, CorrectionView.class);
    }

    @GetMapping("/admin/corrections/{correctionId}")
    @Operation(summary = "Get correction details")
    public ResponseEntity<CorrectionView> getCorrection(@PathVariable @Positive long correctionId) {
        var view = reads.visible(Resource.Correction, null, correctionId, CorrectionView.class);
        return ResponseEntity.ok(view);
    }
}
