#pragma once

#include "../core/Device.h"
#include <Arduino.h>
#include <LiquidCrystal_I2C.h>
#include <WiFi.h>
#include <Wire.h>

// Wokwi has SPI and ADC but no Bluetooth. Show the same diagnostics locally.
namespace wokwi {
constexpr int WifiPin = 32;
inline LiquidCrystal_I2C lcd(0x27, 20, 4);
inline bool wifiEnabled = false;
inline bool synced = false;
inline bool dropAck = false;

inline void begin() {
    pinMode(WifiPin, INPUT_PULLUP);
    Wire.setPins(21, 26); // GPIO22 is reserved for MFRC522 reset.
    lcd.init();
    lcd.backlight();
    WiFi.mode(WIFI_STA);
}

inline void updateWifi(const std::string& ssid, const std::string& password) {
    bool enabled = digitalRead(WifiPin) == LOW;
    if (enabled == wifiEnabled) return;
    wifiEnabled = enabled;
    synced = false;
    WiFi.setAutoReconnect(enabled);
    if (enabled) {
        Serial.println("WiFi connecting to Wokwi-GUEST...");
        WiFi.begin(ssid.c_str(), password.c_str(), 6);
    } else {
        WiFi.disconnect();
        Serial.println("OFFLINE | queue in LittleFS");
    }
}

inline void syncResult(bool success, Diagnostics state, bool ntp) {
    if (success && !synced) {
        Serial.printf("API OK | equipment=%llu | clock=%s\n",
                      static_cast<unsigned long long>(state.equipmentId), ntp ? "NTP" : "boot time");
    }
    synced = success;
}

// The slide control may change rapidly. Publish once it settles and when
// crossing the configured threshold instead of waiting up to 30s for periodic data.
inline void reportBattery(Device& device, const Capture& now) {
    static int previous = -1;
    static uint64_t changedAt = 0;
    int percent = device.diagnostics().batteryPercent;
    if (previous < 0) previous = percent;
    if (percent != previous) {
        int minimum = device.minimumPercent();
        if ((previous < minimum) != (percent < minimum)) device.telemetry(now);
        previous = percent;
        changedAt = now.uptimeMs;
    } else if (changedAt && now.uptimeMs - changedAt >= 1500) {
        device.telemetry(now);
        changedAt = 0;
    }
}

inline void display(Diagnostics state, bool online) {
    static std::array<std::string, 4> last;
    const char* link = !wifiEnabled ? "OFFLINE" : !online ? "WIFI..." : synced ? "API OK" : "SYNC...";
    char rows[4][21];
    snprintf(rows[0], 21, "DEMO-01      %s", link);
    snprintf(rows[1], 21, "BAT %3d%%   %s", state.batteryPercent, state.charging ? "CHARGING" : "");
    snprintf(rows[2], 21, "%-9s  %s", state.isOnBase ? "ON BASE" : "OFF BASE", state.issued ? "ISSUED" : "FREE");
    snprintf(rows[3], 21, "QUEUE %2u / %u", state.bufferedEventsCount, Device::Capacity);
    for (unsigned i = 0; i < last.size(); ++i) {
        if (last[i] == rows[i]) continue;
        last[i] = rows[i];
        lcd.setCursor(0, i);
        lcd.print((last[i] + std::string(20 - last[i].size(), ' ')).c_str());
    }
}
} // namespace wokwi
