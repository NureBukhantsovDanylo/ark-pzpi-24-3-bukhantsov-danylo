package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.entity.EventMeasurement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EventMeasurementRepository extends JpaRepository<EventMeasurement, UUID> {}
