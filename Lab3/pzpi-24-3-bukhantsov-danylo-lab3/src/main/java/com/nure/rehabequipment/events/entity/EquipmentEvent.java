package com.nure.rehabequipment.events.entity;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.events.dto.IngestionDtos.IncomingEvent;
import com.nure.rehabequipment.events.dto.IngestionDtos.TimeQuality;
import com.nure.rehabequipment.inventory.entity.BadgeAssignment;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.inventory.entity.IotModule;
import com.nure.rehabequipment.inventory.entity.IotModuleAssignment;
import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "equipment_events")
@EntityListeners(AuditingEntityListener.class)
public class EquipmentEvent extends Versioned {
    @Id private UUID id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "event_type", columnDefinition = "equipment_event_type", nullable = false)
    private EquipmentEventType eventType;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "iot_module_assignment_id")
    private IotModuleAssignment iotModuleAssignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "iot_module_id")
    private IotModule iotModule;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "reported_by_staff_id")
    private StaffAccount reportedByStaff;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "badge_assignment_id")
    private BadgeAssignment badgeAssignment;

    @Column(name = "unmatched_badge_uid")
    private byte[] unmatchedBadgeUid;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @CreatedDate
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_module_id")
    private IotModule sourceModule;

    @Column(name = "scanned_badge_uid")
    private byte[] scannedBadgeUid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_equipment_id")
    private EquipmentItem staffEquipment;

    @Column(name = "boot_id")
    private UUID bootId;

    @Column(name = "boot_sequence")
    private Long bootSequence;

    @Column(name = "uptime_ms")
    private Long uptimeMs;

    @Column(name = "ntp_synced")
    private Boolean ntpSynced;

    @Column(name = "supplied_timestamp")
    private Instant suppliedTimestamp;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_quality", columnDefinition = "text", nullable = false)
    private TimeQuality timeQuality = TimeQuality.CLIENT;

    public void setStaffEquipment(EquipmentItem item) {
        staffEquipment = item;
    }

    public void recordCapture(IncomingEvent input, TimeQuality quality) {
        bootId = input.bootId();
        bootSequence = input.sequence();
        uptimeMs = input.uptimeMs();
        ntpSynced = input.ntpSynced();
        suppliedTimestamp = input.occurredAt();
        timeQuality = quality;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public EquipmentEventType getEventType() {
        return eventType;
    }

    public void setEventType(EquipmentEventType eventType) {
        this.eventType = eventType;
    }

    public IotModuleAssignment getIotModuleAssignment() {
        return iotModuleAssignment;
    }

    public void setIotModuleAssignment(IotModuleAssignment iotModuleAssignment) {
        this.iotModuleAssignment = iotModuleAssignment;
    }

    public IotModule getIotModule() {
        return iotModule;
    }

    public void setIotModule(IotModule iotModule) {
        this.iotModule = iotModule;
    }

    public StaffAccount getReportedByStaff() {
        return reportedByStaff;
    }

    public void setReportedByStaff(StaffAccount reportedByStaff) {
        this.reportedByStaff = reportedByStaff;
    }

    public BadgeAssignment getBadgeAssignment() {
        return badgeAssignment;
    }

    public void setBadgeAssignment(BadgeAssignment badgeAssignment) {
        this.badgeAssignment = badgeAssignment;
    }

    public byte[] getUnmatchedBadgeUid() {
        return unmatchedBadgeUid == null ? null : unmatchedBadgeUid.clone();
    }

    public void setUnmatchedBadgeUid(byte[] unmatchedBadgeUid) {
        this.unmatchedBadgeUid = unmatchedBadgeUid == null ? null : unmatchedBadgeUid.clone();
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public IotModule getSourceModule() {
        return sourceModule;
    }

    public void setSourceModule(IotModule sourceModule) {
        this.sourceModule = sourceModule;
    }

    public byte[] getScannedBadgeUid() {
        return scannedBadgeUid == null ? null : scannedBadgeUid.clone();
    }

    public void setScannedBadgeUid(byte[] scannedBadgeUid) {
        this.scannedBadgeUid = scannedBadgeUid == null ? null : scannedBadgeUid.clone();
    }
}
