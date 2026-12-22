package com.nure.rehabequipment.maintenance.entity;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "repair_changes")
@EntityListeners(AuditingEntityListener.class)
public class RepairChange extends Versioned {
    @EmbeddedId private RepairChangeId id;

    @MapsId("repairRequestId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repair_request_id")
    private RepairRequest repairRequest;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by_staff_id")
    private StaffAccount changedByStaff;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "new_status", columnDefinition = "repair_status")
    private RepairStatus newStatus;

    @Column(name = "new_draft_text", columnDefinition = "text")
    private String newDraftText;

    @CreatedDate
    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    public RepairChangeId getId() {
        return id;
    }

    public void setId(RepairChangeId id) {
        this.id = id;
    }

    public RepairRequest getRepairRequest() {
        return repairRequest;
    }

    public void setRepairRequest(RepairRequest repairRequest) {
        this.repairRequest = repairRequest;
    }

    public StaffAccount getChangedByStaff() {
        return changedByStaff;
    }

    public void setChangedByStaff(StaffAccount changedByStaff) {
        this.changedByStaff = changedByStaff;
    }

    public RepairStatus getNewStatus() {
        return newStatus;
    }

    public void setNewStatus(RepairStatus newStatus) {
        this.newStatus = newStatus;
    }

    public String getNewDraftText() {
        return newDraftText;
    }

    public void setNewDraftText(String newDraftText) {
        this.newDraftText = newDraftText;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public void setChangedAt(Instant changedAt) {
        this.changedAt = changedAt;
    }
}
