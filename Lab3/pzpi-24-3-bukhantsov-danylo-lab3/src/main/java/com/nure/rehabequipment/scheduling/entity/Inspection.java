package com.nure.rehabequipment.scheduling.entity;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "inspections")
@EntityListeners(AuditingEntityListener.class)
public class Inspection extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_item_id")
    private EquipmentItem equipmentItem;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "completed_by_staff_id")
    private StaffAccount completedByStaff;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public EquipmentItem getEquipmentItem() {
        return equipmentItem;
    }

    public void setEquipmentItem(EquipmentItem equipmentItem) {
        this.equipmentItem = equipmentItem;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public StaffAccount getCompletedByStaff() {
        return completedByStaff;
    }

    public void setCompletedByStaff(StaffAccount completedByStaff) {
        this.completedByStaff = completedByStaff;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
