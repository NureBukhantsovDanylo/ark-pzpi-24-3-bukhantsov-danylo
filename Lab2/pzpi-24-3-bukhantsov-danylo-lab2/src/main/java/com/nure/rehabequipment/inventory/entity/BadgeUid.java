package com.nure.rehabequipment.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Arrays;
import java.util.HexFormat;

@Embeddable
public class BadgeUid implements Serializable {
    @Column(name = "uid", nullable = false)
    private byte[] value;

    protected BadgeUid() {}

    public BadgeUid(byte[] value) {
        if (value == null || value.length == 0)
            throw new IllegalArgumentException("Empty badge UID");
        this.value = value.clone();
    }

    public byte[] bytes() {
        return value.clone();
    }

    @Override
    public String toString() {
        return HexFormat.of().formatHex(value);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BadgeUid uid && Arrays.equals(value, uid.value);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(value);
    }
}
