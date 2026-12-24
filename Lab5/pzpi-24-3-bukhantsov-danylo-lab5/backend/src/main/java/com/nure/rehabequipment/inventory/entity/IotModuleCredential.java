package com.nure.rehabequipment.inventory.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "iot_module_credentials")
@EntityListeners(AuditingEntityListener.class)
public class IotModuleCredential extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "iot_module_id")
    private IotModule iotModule;

    @Column(name = "key_digest", nullable = false)
    private byte[] keyDigest;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public Long getId() {
        return id;
    }

    public IotModule getIotModule() {
        return iotModule;
    }

    public void setIotModule(IotModule iotModule) {
        this.iotModule = iotModule;
    }

    public byte[] getKeyDigest() {
        return keyDigest == null ? null : keyDigest.clone();
    }

    public void setKeyDigest(byte[] keyDigest) {
        this.keyDigest = keyDigest == null ? null : keyDigest.clone();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }
}
