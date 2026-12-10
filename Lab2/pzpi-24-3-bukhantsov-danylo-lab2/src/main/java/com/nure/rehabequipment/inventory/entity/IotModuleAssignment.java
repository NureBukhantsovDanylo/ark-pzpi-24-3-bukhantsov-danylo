package com.nure.rehabequipment.inventory.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "iot_module_assignments")
public class IotModuleAssignment extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "iot_module_id")
    private IotModule iotModule;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_item_id")
    private EquipmentItem equipmentItem;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "unassigned_at")
    private Instant unassignedAt;

    public Long getId() {
        return id;
    }

    public IotModule getIotModule() {
        return iotModule;
    }

    public void setIotModule(IotModule iotModule) {
        this.iotModule = iotModule;
    }

    public EquipmentItem getEquipmentItem() {
        return equipmentItem;
    }

    public void setEquipmentItem(EquipmentItem equipmentItem) {
        this.equipmentItem = equipmentItem;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(Instant assignedAt) {
        this.assignedAt = assignedAt;
    }

    public Instant getUnassignedAt() {
        return unassignedAt;
    }

    public void setUnassignedAt(Instant unassignedAt) {
        this.unassignedAt = unassignedAt;
    }
}
