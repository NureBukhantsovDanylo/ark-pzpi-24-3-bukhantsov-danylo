package com.nure.rehabequipment.events.entity;

import jakarta.persistence.*;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
public record EventDecisionId(
        @Column(name = "event_id") UUID eventId, @Column(name = "decision_no") Integer decisionNo)
        implements Serializable {}
