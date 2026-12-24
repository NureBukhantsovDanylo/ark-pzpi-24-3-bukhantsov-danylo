package com.nure.rehabequipment.inventory.controller;

import com.nure.rehabequipment.inventory.dto.InventoryDtos.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class InventoryReadController {
    private final ReadService reads;

    public InventoryReadController(ReadService reads) {
        this.reads = reads;
    }

    @GetMapping("/badges")
    @Operation(summary = "List badge records")
    public PageResult<BadgeView> listBadge(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Badge, null, query, BadgeView.class);
    }

    @GetMapping("/badges/{uid}")
    @Operation(summary = "Get badge details")
    public ResponseEntity<BadgeView> getBadge(
            @PathVariable @Pattern(regexp = "(?:[0-9a-f]{2})+") String uid) {
        var view = reads.visible(Resource.Badge, null, uid, BadgeView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/badge-assignments")
    @Operation(summary = "List badge assignment records")
    public PageResult<BadgeAssignmentView> listBadgeAssignment(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.BadgeAssignment, null, query, BadgeAssignmentView.class);
    }

    @GetMapping("/badge-assignments/{id}")
    @Operation(summary = "Get badge assignment details")
    public ResponseEntity<BadgeAssignmentView> getBadgeAssignment(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.BadgeAssignment, null, id, BadgeAssignmentView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/equipment-items")
    @Operation(summary = "List equipment records")
    public PageResult<EquipmentView> listEquipment(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Equipment, null, query, EquipmentView.class);
    }

    @GetMapping("/equipment-items/{id}")
    @Operation(summary = "Get equipment details")
    public ResponseEntity<EquipmentView> getEquipment(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Equipment, null, id, EquipmentView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/iot-modules")
    @Operation(summary = "List module records")
    public PageResult<ModuleView> listModule(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Module, null, query, ModuleView.class);
    }

    @GetMapping("/iot-modules/{id}")
    @Operation(summary = "Get module details")
    public ResponseEntity<ModuleView> getModule(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Module, null, id, ModuleView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/iot-module-assignments")
    @Operation(summary = "List module assignment records")
    public PageResult<ModuleAssignmentView> listModuleAssignment(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.ModuleAssignment, null, query, ModuleAssignmentView.class);
    }

    @GetMapping("/iot-module-assignments/{id}")
    @Operation(summary = "Get module assignment details")
    public ResponseEntity<ModuleAssignmentView> getModuleAssignment(
            @PathVariable @Positive long id) {
        var view = reads.visible(Resource.ModuleAssignment, null, id, ModuleAssignmentView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/iot-modules/{moduleId}/credentials")
    @Operation(summary = "List credential records")
    public PageResult<CredentialView> listCredential(
            @PathVariable @Positive long moduleId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Credential, moduleId, query, CredentialView.class);
    }

    @GetMapping("/iot-modules/{moduleId}/credentials/{credentialId}")
    @Operation(summary = "Get credential details")
    public ResponseEntity<CredentialView> getCredential(
            @PathVariable @Positive long moduleId, @PathVariable @Positive long credentialId) {
        var view = reads.visible(Resource.Credential, moduleId, credentialId, CredentialView.class);
        return HttpResult.detail(view, view.version());
    }
}
