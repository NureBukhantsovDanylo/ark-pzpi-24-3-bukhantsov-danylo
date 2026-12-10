package com.nure.rehabequipment.access.repository;

import com.nure.rehabequipment.access.entity.StaffRole;
import com.nure.rehabequipment.access.entity.StaffRoleId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffRoleRepository extends JpaRepository<StaffRole, StaffRoleId> {}
