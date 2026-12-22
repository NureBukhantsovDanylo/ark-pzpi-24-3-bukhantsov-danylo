package com.nure.rehabequipment.shared.entity;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

@MappedSuperclass
public abstract class Versioned {
    @Version private long version;

    public long getVersion() {
        return version;
    }
}
