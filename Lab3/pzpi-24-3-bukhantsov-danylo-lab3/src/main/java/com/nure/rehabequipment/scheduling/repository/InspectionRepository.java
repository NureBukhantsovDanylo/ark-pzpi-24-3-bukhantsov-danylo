package com.nure.rehabequipment.scheduling.repository;

import com.nure.rehabequipment.scheduling.entity.Inspection;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InspectionRepository extends JpaRepository<Inspection, Long> {
    Optional<Inspection> findByEquipmentItemIdAndCompletedAtIsNull(Long equipmentItemId);
}
