package com.nure.rehabequipment.access.controller;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.access.service.AccessService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AccessController {
    private final AccessService service;
    private final ReadService reads;

    public AccessController(AccessService service, ReadService reads) {
        this.service = service;
        this.reads = reads;
    }

    @PostMapping("/staff-accounts")
    public ResponseEntity<StaffView> createStaff(@Valid @RequestBody StaffCreate body) {
        long id = service.createStaff(body);
        var result = reads.result(Resource.Staff, null, id, StaffView.class);
        return HttpResult.created("staff-accounts" + "/" + id, result);
    }

    @PatchMapping("/staff-accounts/{id}")
    public ResponseEntity<StaffView> editStaff(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody StaffEdit body) {
        service.editStaff(id, tag, body);
        var result = reads.result(Resource.Staff, null, id, StaffView.class);
        return HttpResult.detail(result, result.version());
    }

    @DeleteMapping("/staff-accounts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateStaff(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.deactivate(id, tag);
    }

    @PostMapping("/roles")
    public ResponseEntity<RoleView> createRole(@Valid @RequestBody RoleCreate body) {
        long id = service.createRole(body);
        var result = reads.result(Resource.Role, null, id, RoleView.class);
        return HttpResult.created("roles" + "/" + id, result);
    }

    @PostMapping("/permissions")
    public ResponseEntity<PermissionView> createPermission(
            @Valid @RequestBody PermissionCreate body) {
        long id = service.createPermission(body);
        var result = reads.result(Resource.Permission, null, id, PermissionView.class);
        return HttpResult.created("permissions" + "/" + id, result);
    }

    @PutMapping("/roles/{id}")
    public ResponseEntity<RoleView> renameRole(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody NameWrite body) {
        service.role(id, tag, body);
        var result = reads.result(Resource.Role, null, id, RoleView.class);
        return HttpResult.detail(result, result.version());
    }

    @DeleteMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRole(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.role(id, tag, null);
    }

    @PutMapping("/permissions/{id}")
    public ResponseEntity<PermissionView> renamePermission(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody NameWrite body) {
        service.permission(id, tag, body);
        var result = reads.result(Resource.Permission, null, id, PermissionView.class);
        return HttpResult.detail(result, result.version());
    }

    @DeleteMapping("/permissions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePermission(
            @PathVariable @Positive long id,
            @RequestHeader(value = "If-Match", required = false) String tag) {
        service.permission(id, tag, null);
    }

    @PutMapping("/staff-accounts/{staffId}/roles/{roleId}")
    public ResponseEntity<Void> grantStaffRole(
            @PathVariable @Positive long staffId, @PathVariable @Positive long roleId) {
        boolean created = service.staffRole(staffId, roleId, true);
        return created
                ? HttpResult.created(
                        "staff-accounts" + "/" + staffId + "/" + "roles" + "/" + roleId, null)
                : ResponseEntity.noContent().build();
    }

    @DeleteMapping("/staff-accounts/{staffId}/roles/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeStaffRole(
            @PathVariable @Positive long staffId, @PathVariable @Positive long roleId) {
        service.staffRole(staffId, roleId, false);
    }

    @PutMapping("/roles/{roleId}/permissions/{permissionId}")
    public ResponseEntity<Void> grantRolePermission(
            @PathVariable @Positive long roleId, @PathVariable @Positive long permissionId) {
        boolean created = service.rolePermission(roleId, permissionId, true);
        return created
                ? HttpResult.created(
                        "roles" + "/" + roleId + "/" + "permissions" + "/" + permissionId, null)
                : ResponseEntity.noContent().build();
    }

    @DeleteMapping("/roles/{roleId}/permissions/{permissionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRolePermission(
            @PathVariable @Positive long roleId, @PathVariable @Positive long permissionId) {
        service.rolePermission(roleId, permissionId, false);
    }
}
