package com.nure.rehabequipment.access.repository;

import com.nure.rehabequipment.access.entity.Permission;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<Permission, Long> {}
