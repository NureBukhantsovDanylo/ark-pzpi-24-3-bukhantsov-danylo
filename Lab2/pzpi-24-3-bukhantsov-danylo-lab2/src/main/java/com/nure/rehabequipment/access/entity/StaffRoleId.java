package com.nure.rehabequipment.access.entity;

import jakarta.persistence.*;

import java.io.Serializable;

@Embeddable
public record StaffRoleId(
        @Column(name = "staff_account_id") Long staffAccountId,
        @Column(name = "role_id") Long roleId)
        implements Serializable {}
