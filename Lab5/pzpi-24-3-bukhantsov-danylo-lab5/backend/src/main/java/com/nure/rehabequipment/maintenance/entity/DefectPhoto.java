package com.nure.rehabequipment.maintenance.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "defect_photos")
@EntityListeners(AuditingEntityListener.class)
public class DefectPhoto extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "defect_report_id")
    private DefectReport defectReport;

    @Column(name = "object_key", columnDefinition = "text", nullable = false)
    private String objectKey;

    @Column(name = "content_type", columnDefinition = "text")
    private String contentType;

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public DefectReport getDefectReport() {
        return defectReport;
    }

    public void setDefectReport(DefectReport defectReport) {
        this.defectReport = defectReport;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
