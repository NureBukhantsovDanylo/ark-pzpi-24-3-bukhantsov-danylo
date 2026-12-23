#pragma once

#include <cstdint>
#include <string>

enum class ReadResult { missing, ok, error };

class Slots {
public:
    virtual ~Slots() = default;
    virtual ReadResult read(unsigned slot, std::string& value) = 0;
    virtual bool write(unsigned slot, const std::string& value) = 0;
};

class Journal {
public:
    explicit Journal(Slots& slots) : slots(slots) {}
    ReadResult load(std::string& payload);
    bool save(const std::string& payload);

private:
    Slots& slots;
    unsigned active = 1;
    uint64_t generation = 0;
};
