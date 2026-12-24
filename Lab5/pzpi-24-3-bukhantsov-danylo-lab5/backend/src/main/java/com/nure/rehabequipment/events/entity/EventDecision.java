package com.nure.rehabequipment.events.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "event_decisions")
@EntityListeners(AuditingEntityListener.class)
public class EventDecision extends Versioned {
    @EmbeddedId private EventDecisionId id;

    @MapsId("eventId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private EquipmentEvent event;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "outcome", columnDefinition = "event_outcome", nullable = false)
    private EventOutcome outcome;

    @Column(name = "rejection_code", length = 64)
    private String rejectionCode;

    @CreatedDate
    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    public EventDecisionId getId() {
        return id;
    }

    public void setId(EventDecisionId id) {
        this.id = id;
    }

    public EquipmentEvent getEvent() {
        return event;
    }

    public void setEvent(EquipmentEvent event) {
        this.event = event;
    }

    public EventOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(EventOutcome outcome) {
        this.outcome = outcome;
    }

    public String getRejectionCode() {
        return rejectionCode;
    }

    public void setRejectionCode(String rejectionCode) {
        this.rejectionCode = rejectionCode;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }
}
