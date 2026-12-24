package com.nure.rehabequipment.inventory.controller;

import com.nure.rehabequipment.inventory.dto.InventoryDtos.*;
import com.nure.rehabequipment.inventory.service.InventoryService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1")
public class InventoryController {
    private final InventoryService service;
    private final ReadService reads;

    public InventoryController(InventoryService service, ReadService reads) {
        this.service = service;
        this.reads = reads;
    }

    @PostMapping("/badges")
    public ResponseEntity<BadgeView> registerBadge(@Valid @RequestBody BadgeCreate body) {
        service.badge(body);
        var result = reads.result(Resource.Badge, null, body.uid(), BadgeView.class);
        return HttpResult.created("badges" + "/" + body.uid(), result);
    }

    @DeleteMapping("/badges/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retireBadge(
            @PathVariable @Pattern(regexp = "(?:[0-9a-f]{2})+") String uid,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.retireBadge(uid, tag);
    }

    @PostMapping("/equipment-items")
    public ResponseEntity<EquipmentView> registerEquipment(
            @Valid @RequestBody EquipmentCreate body) {
        long id = service.equipment(body);
        var result = reads.result(Resource.Equipment, null, id, EquipmentView.class);
        return HttpResult.created("equipment-items" + "/" + id, result);
    }

    @PatchMapping("/equipment-items/{id}")
    public ResponseEntity<EquipmentView> editEquipment(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody EquipmentEdit body) {
        service.equipment(id, tag, body);
        var result = reads.result(Resource.Equipment, null, id, EquipmentView.class);
        return HttpResult.detail(result, result.version());
    }

    @DeleteMapping("/equipment-items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retireEquipment(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.equipment(id, tag, null);
    }

    @PostMapping("/iot-modules")
    public ResponseEntity<ModuleView> registerModule(@Valid @RequestBody ModuleCreate body) {
        long id = service.module(body);
        var result = reads.result(Resource.Module, null, id, ModuleView.class);
        return HttpResult.created("iot-modules" + "/" + id, result);
    }

    @DeleteMapping("/iot-modules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retireModule(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.retireModule(id, tag);
    }

    @PostMapping("/badge-assignments")
    public ResponseEntity<BadgeAssignmentView> assignBadge(
            @Valid @RequestBody BadgeAssignmentCreate body) {
        long id = service.badgeAssignment(body);
        var result = reads.result(Resource.BadgeAssignment, null, id, BadgeAssignmentView.class);
        return HttpResult.created("badge-assignments" + "/" + id, result);
    }

    @PatchMapping("/badge-assignments/{id}")
    public ResponseEntity<BadgeAssignmentView> endBadgeAssignment(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody EndAssignment body) {
        service.endBadge(id, tag, body);
        var result = reads.result(Resource.BadgeAssignment, null, id, BadgeAssignmentView.class);
        return HttpResult.detail(result, result.version());
    }

    @PostMapping("/iot-module-assignments")
    public ResponseEntity<ModuleAssignmentView> assignModule(
            @Valid @RequestBody ModuleAssignmentCreate body) {
        long id = service.moduleAssignment(body);
        var result = reads.result(Resource.ModuleAssignment, null, id, ModuleAssignmentView.class);
        return HttpResult.created("iot-module-assignments" + "/" + id, result);
    }

    @PatchMapping("/iot-module-assignments/{id}")
    public ResponseEntity<ModuleAssignmentView> endModuleAssignment(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody EndAssignment body) {
        service.endModule(id, tag, body);
        var result = reads.result(Resource.ModuleAssignment, null, id, ModuleAssignmentView.class);
        return HttpResult.detail(result, result.version());
    }

    @PostMapping("/iot-modules/{moduleId}/credentials")
    public ResponseEntity<IssuedCredential> issueCredential(
            @PathVariable @Positive long moduleId, @Valid @RequestBody IssueCredential body) {
        var issued = service.issue(moduleId, body);
        return ResponseEntity.created(
                        URI.create(
                                "/api/v1/iot-modules/"
                                        + moduleId
                                        + "/credentials/"
                                        + issued.credential().credentialId()))
                .cacheControl(CacheControl.noStore())
                .body(issued);
    }

    @DeleteMapping("/iot-modules/{moduleId}/credentials/{credentialId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeCredential(
            @PathVariable @Positive long moduleId,
            @PathVariable @Positive long credentialId,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.revoke(moduleId, credentialId, tag);
    }
}
