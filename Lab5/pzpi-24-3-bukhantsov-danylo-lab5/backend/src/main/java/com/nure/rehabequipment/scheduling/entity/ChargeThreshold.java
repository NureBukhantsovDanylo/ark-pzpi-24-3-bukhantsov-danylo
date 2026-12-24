package com.nure.rehabequipment.scheduling.entity;

import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "charge_thresholds")
@EntityListeners(AuditingEntityListener.class)
public class ChargeThreshold extends Versioned {
    @EmbeddedId private ChargeThresholdId id;

    @MapsId("equipmentItemId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_item_id")
    private EquipmentItem equipmentItem;

    @Column(name = "minimum_percent", nullable = false)
    private Short minimumPercent;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ChargeThresholdId getId() {
        return id;
    }

    public void setId(ChargeThresholdId id) {
        this.id = id;
    }

    public EquipmentItem getEquipmentItem() {
        return equipmentItem;
    }

    public void setEquipmentItem(EquipmentItem equipmentItem) {
        this.equipmentItem = equipmentItem;
    }

    public Short getMinimumPercent() {
        return minimumPercent;
    }

    public void setMinimumPercent(Short minimumPercent) {
        this.minimumPercent = minimumPercent;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
