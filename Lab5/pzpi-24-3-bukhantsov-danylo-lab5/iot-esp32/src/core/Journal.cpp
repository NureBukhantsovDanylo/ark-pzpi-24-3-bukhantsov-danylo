#include "Journal.h"

#include <cstdio>
#include <utility>

namespace {
uint32_t crc32(const std::string& text) {
    uint32_t crc = 0xffffffffu;
    for (unsigned char byte : text) {
        crc ^= byte;
        for (unsigned bit = 0; bit < 8; ++bit)
            crc = (crc >> 1) ^ (0xedb88320u & (0u - (crc & 1u)));
    }
    return ~crc;
}
}

ReadResult Journal::load(std::string& payload) {
    bool hadFiles = false;
    for (unsigned slot = 0; slot < 2; ++slot) {
        std::string value;
        auto result = slots.read(slot, value);
        if (result == ReadResult::missing) continue;
        hadFiles = true;
        if (result != ReadResult::ok) continue;
        auto separator = value.find('\n');
        if (separator == std::string::npos || separator > 64) continue;
        unsigned long long version = 0;
        unsigned checksum = 0;
        if (std::sscanf(value.c_str(), "rehab-v1 %llu %x", &version, &checksum) != 2) continue;
        std::string candidate = value.substr(separator + 1);
        if (version > generation && crc32(candidate) == checksum) {
            generation = version;
            active = slot;
            payload = std::move(candidate);
        }
    }
    if (generation != 0) return ReadResult::ok;
    return hadFiles ? ReadResult::error : ReadResult::missing;
}

bool Journal::save(const std::string& payload) {
    unsigned target = 1 - active;
    char header[64];
    std::snprintf(header, sizeof(header), "rehab-v1 %llu %08x\n",
            static_cast<unsigned long long>(generation + 1), static_cast<unsigned>(crc32(payload)));
    if (!slots.write(target, header + payload)) return false;
    active = target;
    ++generation;
    return true;
}
