package com.nure.rehabequipment.access.controller;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class AccessReadController {
    private final ReadService reads;

    public AccessReadController(ReadService reads) {
        this.reads = reads;
    }

    @GetMapping("/staff-accounts")
    @Operation(summary = "List staff records")
    public PageResult<StaffView> listStaff(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Staff, null, query, StaffView.class);
    }

    @GetMapping("/staff-accounts/{id}")
    @Operation(summary = "Get staff details")
    public ResponseEntity<StaffView> getStaff(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Staff, null, id, StaffView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/roles")
    @Operation(summary = "List role records")
    public PageResult<RoleView> listRole(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Role, null, query, RoleView.class);
    }

    @GetMapping("/roles/{id}")
    @Operation(summary = "Get role details")
    public ResponseEntity<RoleView> getRole(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Role, null, id, RoleView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/permissions")
    @Operation(summary = "List permission records")
    public PageResult<PermissionView> listPermission(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.Permission, null, query, PermissionView.class);
    }

    @GetMapping("/permissions/{id}")
    @Operation(summary = "Get permission details")
    public ResponseEntity<PermissionView> getPermission(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.Permission, null, id, PermissionView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/staff-accounts/{staffId}/roles")
    @Operation(summary = "List staff role records")
    public PageResult<StaffRoleView> listStaffRole(
            @PathVariable @Positive long staffId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.StaffRole, staffId, query, StaffRoleView.class);
    }

    @GetMapping("/staff-accounts/{staffId}/roles/{roleId}")
    @Operation(summary = "Get staff role details")
    public ResponseEntity<StaffRoleView> getStaffRole(
            @PathVariable @Positive long staffId, @PathVariable @Positive long roleId) {
        var view = reads.visible(Resource.StaffRole, staffId, roleId, StaffRoleView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/roles/{roleId}/permissions")
    @Operation(summary = "List role permission records")
    public PageResult<RolePermissionView> listRolePermission(
            @PathVariable @Positive long roleId,
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.RolePermission, roleId, query, RolePermissionView.class);
    }

    @GetMapping("/roles/{roleId}/permissions/{permissionId}")
    @Operation(summary = "Get role permission details")
    public ResponseEntity<RolePermissionView> getRolePermission(
            @PathVariable @Positive long roleId, @PathVariable @Positive long permissionId) {
        var view =
                reads.visible(
                        Resource.RolePermission, roleId, permissionId, RolePermissionView.class);
        return HttpResult.detail(view, view.version());
    }
}
