#include "Simulation.h"

#include <ArduinoJson.h>
#include <algorithm>
#include <cstdlib>

Sensors Simulation::sample(uint64_t uptime) const {
    auto elapsed = static_cast<int64_t>(uptime - rampStarted);
    auto mv = static_cast<int64_t>(voltage) + slope * elapsed / 1000;
    return {docked, static_cast<int>(std::clamp<int64_t>(mv, 0, 60000))};
}

bool Simulation::command(const std::string& line, Device& device,
        const Capture& now, const Device::Log& log) {
    auto separator = line.find(' ');
    auto action = line.substr(0, separator);
    auto argument = separator == std::string::npos ? "" : line.substr(separator + 1);
    if (action == "base" && (argument == "on" || argument == "off")) {
        docked = argument == "on";
    } else if (action == "mv" || action == "ramp") {
        char* end = nullptr;
        const long value = std::strtol(argument.c_str(), &end, 10);
        long minimum = action == "mv" ? 0 : -10000;
        long maximum = action == "mv" ? 60000 : 10000;
        if (argument.empty() || *end != '\0' || value < minimum || value > maximum) return false;
        voltage = action == "mv" ? static_cast<int>(value) : sample(now.uptimeMs).voltageMv;
        slope = action == "ramp" ? static_cast<int>(value) : 0;
        rampStarted = now.uptimeMs;
    } else if (action == "badge" && !argument.empty()) {
        device.scan(argument, now);
    } else if (line == "offline" || line == "online") {
        online = line == "online";
    } else if (action == "clock" && (argument == "on" || argument == "off")) {
        clockSynced = argument == "on";
    } else if (line == "status") {
        log("STATE " + diagnosticsJson(device.diagnostics()));
    } else if (line == "telemetry") {
        device.telemetry(now);
    } else if (line == "help") {
        log("badge UID | base on/off | mv N | ramp N | offline | online | clock on/off | telemetry | sync | status | reboot");
    } else {
        return false;
    }
    return true;
}

std::string diagnosticsJson(Diagnostics value) {
    JsonDocument doc;
    doc["equipmentId"] = value.equipmentId;
    doc["batteryPercent"] = value.batteryPercent;
    doc["isOnBase"] = value.isOnBase;
    doc["bufferedEventsCount"] = value.bufferedEventsCount;
    doc["issued"] = value.issued;
    doc["charging"] = value.charging;
    std::string result;
    serializeJson(doc, result);
    return result;
}
