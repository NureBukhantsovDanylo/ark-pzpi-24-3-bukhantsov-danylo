package com.nure.rehabequipment.maintenance.controller;

import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.service.MaintenanceService;
import com.nure.rehabequipment.maintenance.service.LocalPhotos;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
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

    @PostMapping(value = "/defect-reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DefectView> uploadDefect(
            @RequestParam UUID reportId,
            @RequestParam @Positive long equipmentId,
            @RequestParam @Positive long authorId,
            @RequestParam Instant timestamp,
            @RequestParam @NotBlank @Size(max = 65535) String description,
            @RequestPart(required = false) List<MultipartFile> photos) {
        People.require("maintenance.report");
        var upload = LocalPhotos.read(photos == null ? List.of() : photos);
        var result = service.submitMultipart(reportId, authorId,
                new DefectSubmit(equipmentId, timestamp, description), upload);
        return result.created() ? HttpResult.created("defect-reports/" + reportId, result.view())
                : HttpResult.detail(result.view(), result.view().version());
    }

    @GetMapping("/defect-reports/{reportId}/photos/{photoId}/content")
    public ResponseEntity<org.springframework.core.io.Resource> downloadPhoto(
            @PathVariable UUID reportId, @PathVariable @Positive long photoId) {
        var photo = service.download(reportId, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(photo.resource());
    }

    @PostMapping("/defect-reports/{reportId}/repair-draft")
    public ResponseEntity<RepairView> generateRepairDraft(@PathVariable UUID reportId) {
        long id = service.generateDraft(reportId);
        var view = reads.result(Resource.Repair, null, id, RepairView.class);
        return HttpResult.detail(view, view.version());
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
