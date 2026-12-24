package com.nure.rehabequipment.events.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "event_measurements")
public class EventMeasurement extends Versioned {
    @Column(name = "charging_current_ma")
    private Integer chargingCurrentMa;

    public Integer getChargingCurrentMa() {
        return chargingCurrentMa;
    }

    public void setChargingCurrentMa(Integer chargingCurrentMa) {
        this.chargingCurrentMa = chargingCurrentMa;
    }
    @Id
    @Column(name = "event_id")
    private UUID id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private EquipmentEvent event;

    @Column(name = "charge_percent", nullable = false)
    private Short chargePercent;

    @Column(name = "on_base", nullable = false)
    private Boolean onBase;

    @Column(name = "charging_detected")
    private Boolean chargingDetected;

    @Column(name = "battery_voltage_mv")
    private Integer batteryVoltageMv;

    @Column(name = "buffered_event_count")
    private Integer bufferedEventCount;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public EquipmentEvent getEvent() {
        return event;
    }

    public void setEvent(EquipmentEvent event) {
        this.event = event;
    }

    public Short getChargePercent() {
        return chargePercent;
    }

    public void setChargePercent(Short chargePercent) {
        this.chargePercent = chargePercent;
    }

    public Boolean getOnBase() {
        return onBase;
    }

    public void setOnBase(Boolean onBase) {
        this.onBase = onBase;
    }

    public Boolean getChargingDetected() {
        return chargingDetected;
    }

    public void setChargingDetected(Boolean chargingDetected) {
        this.chargingDetected = chargingDetected;
    }

    public Integer getBatteryVoltageMv() {
        return batteryVoltageMv;
    }

    public void setBatteryVoltageMv(Integer batteryVoltageMv) {
        this.batteryVoltageMv = batteryVoltageMv;
    }

    public Integer getBufferedEventCount() {
        return bufferedEventCount;
    }

    public void setBufferedEventCount(Integer bufferedEventCount) {
        this.bufferedEventCount = bufferedEventCount;
    }
}
