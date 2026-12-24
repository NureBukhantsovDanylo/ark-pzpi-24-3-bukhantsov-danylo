#pragma once

#include "Journal.h"

#include <array>
#include <functional>
#include <memory>
#include <string>
#include <vector>

struct Capture {
    uint64_t uptimeMs;
    std::string utc; // Empty until the wall clock is synchronized.
};

struct Sensors {
    bool onBase;
    int voltageMv;
};

struct Diagnostics {
    uint64_t equipmentId;
    int batteryPercent;
    bool isOnBase;
    unsigned bufferedEventsCount;
    bool issued;
    bool charging;
};

struct HttpReply {
    int status;
    std::string body;
};

class Device {
public:
    static constexpr unsigned Capacity = 64;
    using Post = std::function<HttpReply(const char*, const std::string&)>;
    using Log = std::function<void(const std::string&)>;
    using Uuid = std::function<std::string()>;

    Device(Journal& journal, Post post, Log log, Uuid uuid, int emptyMv = 3300, int fullMv = 4200);
    bool begin();
    void poll(Sensors reading, const Capture& now);
    void scan(std::string badge, const Capture& now);
    void telemetry(const Capture& now);
    bool sync(const Capture& now);
    Diagnostics diagnostics() const;
    int minimumPercent() const { return state->minimumPercent; }

private:
    struct State {
        std::array<std::string, Capacity> ring;
        unsigned head = 0;
        unsigned count = 0;
        std::vector<std::string> badges;
        uint64_t equipmentId = 0;
        int minimumPercent = 60;
        bool issued = false;
        std::string holder;
    };

    bool commit(std::unique_ptr<State> next);
    bool enqueue(const char* type, const Capture& now, const std::string& badge = {});
    bool refresh(const Capture& now);
    bool upload();
    int battery() const;

    Journal& journal;
    Post post;
    Log log;
    Uuid uuid;
    const int emptyMv;
    const int fullMv;
    std::unique_ptr<State> state;
    std::string bootId;
    uint64_t sequence = 0;
    uint64_t lastTelemetry = 0;
    uint64_t presenceSince = 0;
    uint64_t lastVoltage = 0;
    uint64_t lastScan = 0;
    std::string lastBadge;
    bool sampled = false;
    bool rawPresence = false;
    bool onBase = false;
    bool charging = false;
    int voltageMv = 0;
};

std::string uuidV4(std::array<uint8_t, 16> bytes);
std::string utcTimestamp(int64_t seconds, int milliseconds);
