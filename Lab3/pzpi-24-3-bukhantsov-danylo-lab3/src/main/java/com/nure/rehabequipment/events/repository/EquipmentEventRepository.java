package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.entity.EquipmentEvent;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EquipmentEventRepository extends JpaRepository<EquipmentEvent, UUID> {}
