package com.nure.rehabequipment.events.mapper;

import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.shared.ApiException;

public final class MeasurementMapper {
    private MeasurementMapper() {}

    public static EventMeasurement toEntity(EquipmentEvent event, Measurement dto) {
        validate(dto);
        var m = new EventMeasurement();
        m.setEvent(event);
        m.setChargePercent(dto.chargePercent().shortValue());
        m.setOnBase(dto.onBase());
        m.setChargingDetected(dto.chargingDetected());
        m.setBatteryVoltageMv(dto.batteryVoltageMv());
        m.setBufferedEventCount(dto.bufferedEventCount());
        m.setChargingCurrentMa(dto.chargingCurrentMa());
        return m;
    }

    public static void validate(Measurement dto) {
        if (!dto.onBase() && (Boolean.TRUE.equals(dto.chargingDetected())
                || (dto.chargingCurrentMa() != null && dto.chargingCurrentMa() > 0)))
            throw ApiException.bad("Charging requires onBase=true.");
    }

    public static MeasurementView view(EventMeasurement m) {
        return new MeasurementView(
                m.getId(),
                m.getChargePercent().intValue(),
                m.getOnBase(),
                m.getChargingDetected(),
                m.getBatteryVoltageMv(),
                m.getBufferedEventCount(),
                m.getChargingCurrentMa(),
                m.getVersion());
    }

    public static Measurement input(EventMeasurement m) {
        return new Measurement(
                m.getChargePercent().intValue(),
                m.getOnBase(),
                m.getChargingDetected(),
                m.getBatteryVoltageMv(),
                m.getBufferedEventCount(),
                m.getChargingCurrentMa());
    }
}
