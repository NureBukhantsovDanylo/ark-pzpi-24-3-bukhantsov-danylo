#include "Device.h"

#include <ArduinoJson.h>
#include <algorithm>
#include <cctype>
#include <cstdio>
#include <ctime>
#include <set>
#include <utility>

namespace {
constexpr uint64_t PresenceDebounceMs = 150;
constexpr uint64_t VoltageSampleMs = 1000;
constexpr uint64_t TelemetryMs = 30000;
constexpr size_t MaxBadges = 1024;

bool validBadge(const std::string& value) {
    return !value.empty() && value.size() <= 64 && value.size() % 2 == 0
            && std::all_of(value.begin(), value.end(), [](unsigned char c) { return std::isxdigit(c); });
}
}

Device::Device(Journal& journal, Post post, Log log, Uuid uuid, int emptyMv, int fullMv)
        : journal(journal), post(std::move(post)), log(std::move(log)), uuid(std::move(uuid)),
          emptyMv(emptyMv), fullMv(fullMv), state(std::make_unique<State>()) {}

bool Device::begin() {
    bootId = uuid();
    std::string saved;
    auto result = journal.load(saved);
    if (result == ReadResult::missing) return true;
    if (result != ReadResult::ok) return false;

    JsonDocument doc;
    if (deserializeJson(doc, saved) || !doc["head"].is<unsigned>() || !doc["events"].is<JsonArray>()
            || !doc["badges"].is<JsonArray>() || !doc["equipmentId"].is<uint64_t>()
            || !doc["issued"].is<bool>() || !doc["minimumPercent"].is<int>())
        return false;
    state->head = doc["head"].as<unsigned>();
    state->equipmentId = doc["equipmentId"].as<uint64_t>();
    state->minimumPercent = doc["minimumPercent"].as<int>();
    state->issued = doc["issued"].as<bool>();
    state->holder = doc["holder"] | "";
    auto events = doc["events"].as<JsonArray>();
    auto badges = doc["badges"].as<JsonArray>();
    if (state->head >= Capacity || events.size() > Capacity || badges.size() > MaxBadges
            || state->minimumPercent < 0 || state->minimumPercent > 100) return false;
    for (auto value : events) {
        if (!value.is<const char*>()) return false;
        state->ring[(state->head + state->count++) % Capacity] = value.as<const char*>();
    }
    for (auto badge : badges) {
        std::string value = badge | "";
        if (!validBadge(value)) return false;
        state->badges.push_back(std::move(value));
    }
    return true;
}

bool Device::commit(std::unique_ptr<State> next) {
    JsonDocument doc;
    doc["head"] = next->head;
    doc["equipmentId"] = next->equipmentId;
    doc["minimumPercent"] = next->minimumPercent;
    doc["issued"] = next->issued;
    doc["holder"] = next->holder;
    auto badges = doc["badges"].to<JsonArray>();
    for (const auto& badge : next->badges) badges.add(badge);
    auto events = doc["events"].to<JsonArray>();
    for (unsigned i = 0; i < next->count; ++i)
        events.add(next->ring[(next->head + i) % Capacity]);
    if (doc.overflowed()) return false;
    std::string data;
    serializeJson(doc, data);
    if (!journal.save(data)) {
        log("Storage write failed. Retaining the last committed queue.");
        return false;
    }
    state = std::move(next);
    return true;
}

int Device::battery() const {
    return std::clamp((voltageMv - emptyMv) * 100 / (fullMv - emptyMv), 0, 100);
}

void Device::poll(Sensors reading, const Capture& now) {
    if (!sampled) {
        sampled = true;
        rawPresence = reading.onBase;
        onBase = rawPresence;
        voltageMv = reading.voltageMv;
        lastVoltage = now.uptimeMs;
        telemetry(now);
        return;
    }
    if (rawPresence != reading.onBase) {
        rawPresence = reading.onBase;
        presenceSince = now.uptimeMs;
    }
    if (onBase != rawPresence && now.uptimeMs - presenceSince >= PresenceDebounceMs) {
        onBase = rawPresence;
        charging = false;
        voltageMv = reading.voltageMv;
        lastVoltage = now.uptimeMs;
        enqueue(onBase ? "DOCK" : "UNDOCK", now);
        if (!onBase && !state->issued) enqueue("UNAUTHORIZED_MOVEMENT", now);
        telemetry(now);
    }
    if (now.uptimeMs - lastVoltage >= VoltageSampleMs) {
        int filtered = (3 * voltageMv + reading.voltageMv) / 4;
        bool previouslyCharging = charging;
        charging = onBase && filtered - voltageMv >= 4;
        voltageMv = filtered;
        lastVoltage = now.uptimeMs;
        if (charging && !previouslyCharging) enqueue("CHARGING_STARTED", now);
        if (charging != previouslyCharging) telemetry(now);
    }
    if (now.uptimeMs - lastTelemetry >= TelemetryMs) telemetry(now);
}

void Device::scan(std::string badge, const Capture& now) {
    std::transform(badge.begin(), badge.end(), badge.begin(),
            [](unsigned char value) { return static_cast<char>(std::tolower(value)); });
    if (badge == lastBadge && now.uptimeMs - lastScan < 750) return;
    lastBadge = badge;
    lastScan = now.uptimeMs;
    if (!validBadge(badge) || std::find(state->badges.begin(), state->badges.end(), badge) == state->badges.end()) {
        log("Badge is absent from the local whitelist.");
        return;
    }
    if (state->issued && state->holder != badge) {
        log("Return requires the badge holding the equipment.");
        return;
    }
    if (!state->issued && (!sampled || !onBase || battery() < state->minimumPercent)) {
        log("Issue requires dock presence and sufficient battery.");
        return;
    }
    enqueue(state->issued ? "RETURN" : "ISSUE", now, badge);
}

void Device::telemetry(const Capture& now) {
    if (!sampled) return;
    lastTelemetry = now.uptimeMs;
    enqueue("TELEMETRY", now);
}

bool Device::enqueue(const char* type, const Capture& now, const std::string& badge) {
    if (state->count >= Capacity) {
        log(std::string("Queue full. Rejected new ") + type + " event.");
        return false;
    }
    JsonDocument event;
    event["eventId"] = uuid();
    event["type"] = type;
    if (state->equipmentId != 0) event["equipmentItemId"] = state->equipmentId;
    event["bootId"] = bootId;
    event["sequence"] = ++sequence;
    event["uptimeMs"] = now.uptimeMs;
    event["ntpSynced"] = !now.utc.empty();
    if (!now.utc.empty()) event["occurredAt"] = now.utc;
    if (!badge.empty()) event["badgeUid"] = badge;
    if (std::string(type) == "TELEMETRY") {
        auto measurement = event["measurement"].to<JsonObject>();
        measurement["chargePercent"] = battery();
        measurement["onBase"] = onBase;
        measurement["chargingDetected"] = charging;
        measurement["batteryVoltageMv"] = voltageMv;
        measurement["bufferedEventCount"] = state->count + 1;
    }
    auto next = std::make_unique<State>(*state);
    auto& slot = next->ring[(next->head + next->count++) % Capacity];
    slot.clear();
    serializeJson(event, slot);
    if (!badge.empty()) {
        next->issued = std::string(type) == "ISSUE";
        next->holder = next->issued ? badge : std::string();
    }
    if (!commit(std::move(next))) return false;
    log(std::string("Queued ") + type + " (" + std::to_string(state->count) + " pending)");
    return true;
}

bool Device::refresh(const Capture& now) {
    JsonDocument request;
    request["bootId"] = bootId;
    request["uptimeMs"] = now.uptimeMs;
    if (!now.utc.empty()) request["utcNow"] = now.utc;
    std::string body;
    serializeJson(request, body);
    auto response = post("/api/v1/devices/sync", body);
    if (response.status != 200) {
        log("Sync HTTP " + std::to_string(response.status));
        return false;
    }

    JsonDocument result;
    if (deserializeJson(result, response.body) || !result["equipmentItemId"].is<uint64_t>()
            || !result["allowedBadgeUids"].is<JsonArray>() || !result["issued"].is<bool>())
        return false;
    auto next = std::make_unique<State>(*state);
    next->equipmentId = result["equipmentItemId"].as<uint64_t>();
    next->minimumPercent = std::clamp(result["minimumPercent"] | 60, 0, 100);
    next->badges.clear();
    auto allowed = result["allowedBadgeUids"].as<JsonArray>();
    if (allowed.size() > MaxBadges) return false;
    for (auto badge : allowed) {
        std::string value = badge | "";
        if (!validBadge(value)) return false;
        next->badges.push_back(std::move(value));
    }
    if (next->count == 0) {
        next->issued = result["issued"].as<bool>();
        next->holder = result["holderBadgeUid"] | "";
    }
    if (next->equipmentId == state->equipmentId && next->minimumPercent == state->minimumPercent
            && next->badges == state->badges && next->issued == state->issued && next->holder == state->holder)
        return true;
    return commit(std::move(next));
}

bool Device::upload() {
    std::string body = "{\"events\":[";
    std::set<std::string> remaining;
    for (unsigned i = 0; i < state->count; ++i) {
        const auto& payload = state->ring[(state->head + i) % Capacity];
        JsonDocument event;
        if (deserializeJson(event, payload) || !event["eventId"].is<const char*>()) return false;
        remaining.insert(event["eventId"].as<const char*>());
        if (i > 0) body += ',';
        body += payload;
    }
    body += "]}";
    auto response = post("/api/v1/events/batch", body);
    if (response.status != 200) {
        log("Upload HTTP " + std::to_string(response.status) + ". Retaining queued events.");
        return false;
    }
    JsonDocument result;
    if (deserializeJson(result, response.body) || !result["events"].is<JsonArray>()) return false;
    for (auto item : result["events"].as<JsonArray>()) {
        std::string id = item["eventId"] | "";
        std::string disposition = item["disposition"] | "";
        if (remaining.erase(id) != 1
                || (disposition != "ACCEPTED" && disposition != "REJECTED" && disposition != "DUPLICATE"))
            return false;
        std::string reason = item["rejectionCode"] | "";
        std::string quality = item["timeQuality"] | "";
        log(disposition + " " + id + (reason.empty() ? "" : " " + reason)
                + (quality.empty() ? "" : " [" + quality + "]"));
    }
    if (!remaining.empty()) return false;
    auto next = std::make_unique<State>(*state);
    next->head = (next->head + next->count) % Capacity;
    next->count = 0;
    next->ring = {};
    return commit(std::move(next));
}

bool Device::sync(const Capture& now) {
    if (!refresh(now)) return false;
    if (state->count == 0) return true;
    if (!upload()) return false;
    return refresh(now);
}

Diagnostics Device::diagnostics() const {
    return {state->equipmentId, sampled ? battery() : 0, onBase, state->count, state->issued, charging};
}

std::string uuidV4(std::array<uint8_t, 16> bytes) {
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    constexpr char hex[] = "0123456789abcdef";
    std::string result;
    for (unsigned index = 0; index < bytes.size(); ++index) {
        if (index == 4 || index == 6 || index == 8 || index == 10) result += '-';
        result += hex[bytes[index] >> 4];
        result += hex[bytes[index] & 0x0f];
    }
    return result;
}

std::string utcTimestamp(int64_t seconds, int milliseconds) {
    std::time_t time = static_cast<std::time_t>(seconds);
    std::tm utc{};
#ifdef _WIN32
    if (gmtime_s(&utc, &time) != 0) return {};
#else
    if (gmtime_r(&time, &utc) == nullptr) return {};
#endif
    char date[24];
    if (std::strftime(date, sizeof(date), "%Y-%m-%dT%H:%M:%S", &utc) == 0) return {};
    char result[32];
    std::snprintf(result, sizeof(result), "%s.%03dZ", date, milliseconds);
    return result;
}
