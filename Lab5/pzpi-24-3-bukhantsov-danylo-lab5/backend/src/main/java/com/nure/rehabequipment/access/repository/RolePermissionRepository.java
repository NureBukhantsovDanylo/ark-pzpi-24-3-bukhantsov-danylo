package com.nure.rehabequipment.access.repository;

import com.nure.rehabequipment.access.entity.RolePermission;
import com.nure.rehabequipment.access.entity.RolePermissionId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermission, RolePermissionId> {}
