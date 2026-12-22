package com.nure.rehabequipment.maintenance.entity;

import jakarta.persistence.*;

import java.io.Serializable;

@Embeddable
public record RepairChangeId(
        @Column(name = "repair_request_id") Long repairRequestId,
        @Column(name = "revision_no") Integer revisionNo)
        implements Serializable {}
