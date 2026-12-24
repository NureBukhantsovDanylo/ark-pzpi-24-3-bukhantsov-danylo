package com.nure.rehabequipment.inventory.repository;

import com.nure.rehabequipment.inventory.entity.EquipmentItem;

import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentItemRepository extends JpaRepository<EquipmentItem, Long> {}
