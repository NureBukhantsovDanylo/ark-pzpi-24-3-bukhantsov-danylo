package com.nure.rehabequipment.maintenance.repository;

import com.nure.rehabequipment.maintenance.entity.RepairChange;
import com.nure.rehabequipment.maintenance.entity.RepairChangeId;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RepairChangeRepository extends JpaRepository<RepairChange, RepairChangeId> {
    List<RepairChange> findByIdRepairRequestIdOrderByIdRevisionNo(Long repairRequestId);
}
