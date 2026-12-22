package com.nure.rehabequipment.scheduling.entity;

import jakarta.persistence.*;

import java.io.Serializable;
import java.time.Instant;

@Embeddable
public record ChargeThresholdId(
        @Column(name = "equipment_item_id") Long equipmentItemId,
        @Column(name = "effective_from") Instant effectiveFrom)
        implements Serializable {}
