package com.nure.rehabequipment.maintenance.entity;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "defect_reports")
@EntityListeners(AuditingEntityListener.class)
public class DefectReport extends Versioned {
    @Id private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "equipment_item_id")
    private EquipmentItem equipmentItem;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reported_by_staff_id")
    private StaffAccount reportedByStaff;

    @Column(name = "reported_at", nullable = false)
    private Instant reportedAt;

    @Column(name = "description", columnDefinition = "text", nullable = false)
    private String description;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public EquipmentItem getEquipmentItem() {
        return equipmentItem;
    }

    public void setEquipmentItem(EquipmentItem equipmentItem) {
        this.equipmentItem = equipmentItem;
    }

    public StaffAccount getReportedByStaff() {
        return reportedByStaff;
    }

    public void setReportedByStaff(StaffAccount reportedByStaff) {
        this.reportedByStaff = reportedByStaff;
    }

    public Instant getReportedAt() {
        return reportedAt;
    }

    public void setReportedAt(Instant reportedAt) {
        this.reportedAt = reportedAt;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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
