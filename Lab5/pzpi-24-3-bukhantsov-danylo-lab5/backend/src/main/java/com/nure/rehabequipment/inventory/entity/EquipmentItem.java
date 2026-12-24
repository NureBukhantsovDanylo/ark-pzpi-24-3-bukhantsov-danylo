package com.nure.rehabequipment.inventory.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "equipment_items")
@EntityListeners(AuditingEntityListener.class)
public class EquipmentItem extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "inventory_number", length = 64, nullable = false)
    private String inventoryNumber;

    @Column(name = "name", length = 160, nullable = false)
    private String name;

    @Column(name = "nfc_tag_uid", nullable = false)
    private byte[] nfcTagUid;

    @Column(name = "inspection_interval_days", nullable = false)
    private Integer inspectionIntervalDays;

    @Column(name = "retired_at")
    private Instant retiredAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public String getInventoryNumber() {
        return inventoryNumber;
    }

    public void setInventoryNumber(String inventoryNumber) {
        this.inventoryNumber = inventoryNumber;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public byte[] getNfcTagUid() {
        return nfcTagUid == null ? null : nfcTagUid.clone();
    }

    public void setNfcTagUid(byte[] nfcTagUid) {
        this.nfcTagUid = nfcTagUid == null ? null : nfcTagUid.clone();
    }

    public Integer getInspectionIntervalDays() {
        return inspectionIntervalDays;
    }

    public void setInspectionIntervalDays(Integer inspectionIntervalDays) {
        this.inspectionIntervalDays = inspectionIntervalDays;
    }

    public Instant getRetiredAt() {
        return retiredAt;
    }

    public void setRetiredAt(Instant retiredAt) {
        this.retiredAt = retiredAt;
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
