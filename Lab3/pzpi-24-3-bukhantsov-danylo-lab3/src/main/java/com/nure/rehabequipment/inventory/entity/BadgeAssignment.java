package com.nure.rehabequipment.inventory.entity;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "badge_assignments")
public class BadgeAssignment extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "badge_uid")
    private NfcBadge badge;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_account_id")
    private StaffAccount staffAccount;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "unassigned_at")
    private Instant unassignedAt;

    public Long getId() {
        return id;
    }

    public NfcBadge getBadge() {
        return badge;
    }

    public void setBadge(NfcBadge badge) {
        this.badge = badge;
    }

    public StaffAccount getStaffAccount() {
        return staffAccount;
    }

    public void setStaffAccount(StaffAccount staffAccount) {
        this.staffAccount = staffAccount;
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
