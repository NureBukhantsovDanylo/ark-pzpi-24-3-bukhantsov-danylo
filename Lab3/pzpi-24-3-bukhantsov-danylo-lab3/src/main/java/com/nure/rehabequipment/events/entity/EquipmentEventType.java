package com.nure.rehabequipment.events.entity;

public enum EquipmentEventType {
    checkout,
    return_to_stock,
    dock_arrival,
    dock_departure,
    charging_started,
    unauthorized_movement,
    telemetry,
    ble_diagnostic
}
