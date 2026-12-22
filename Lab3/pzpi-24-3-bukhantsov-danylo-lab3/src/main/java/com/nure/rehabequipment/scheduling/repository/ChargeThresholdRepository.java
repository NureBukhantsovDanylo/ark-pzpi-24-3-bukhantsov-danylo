package com.nure.rehabequipment.scheduling.repository;

import com.nure.rehabequipment.scheduling.entity.ChargeThreshold;
import com.nure.rehabequipment.scheduling.entity.ChargeThresholdId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ChargeThresholdRepository
        extends JpaRepository<ChargeThreshold, ChargeThresholdId> {}
