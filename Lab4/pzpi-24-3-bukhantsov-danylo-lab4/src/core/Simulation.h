#pragma once

#include "Device.h"

class Simulation {
public:
    bool online = true;
    bool clockSynced = true;

    Sensors sample(uint64_t uptime) const;
    bool command(const std::string& line, Device& device, const Capture& now, const Device::Log& log);

private:
    bool docked = true;
    int voltage = 4050;
    int slope = 0;
    uint64_t rampStarted = 0;
};

std::string diagnosticsJson(Diagnostics diagnostics);
