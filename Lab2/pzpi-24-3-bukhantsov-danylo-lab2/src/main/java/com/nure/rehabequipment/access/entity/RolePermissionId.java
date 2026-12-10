package com.nure.rehabequipment.access.entity;

import jakarta.persistence.*;

import java.io.Serializable;

@Embeddable
public record RolePermissionId(
        @Column(name = "role_id") Long roleId, @Column(name = "permission_id") Long permissionId)
        implements Serializable {}
