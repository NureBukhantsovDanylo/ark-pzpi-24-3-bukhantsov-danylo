#include "../core/Device.h"
#include "../core/Simulation.h"

#include <ArduinoJson.h>
#include <chrono>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <random>

#ifdef _WIN32
#include <io.h>
#else
#include <unistd.h>
#endif

namespace {
using namespace std::chrono;

class Files : public Slots {
public:
    explicit Files(std::filesystem::path root) : root(std::move(root)) {}

    ReadResult read(unsigned slot, std::string& value) override {
        auto path = file(slot);
        std::error_code error;
        if (!std::filesystem::exists(path, error))
            return error ? ReadResult::error : ReadResult::missing;
        std::ifstream input(path, std::ios::binary);
        if (!input) return ReadResult::error;
        value.assign(std::istreambuf_iterator<char>(input), {});
        return input.bad() ? ReadResult::error : ReadResult::ok;
    }

    bool write(unsigned slot, const std::string& value) override {
        auto path = file(slot);
#ifdef _WIN32
        auto* output = _wfopen(path.c_str(), L"wb");
#else
        auto* output = std::fopen(path.c_str(), "wb");
#endif
        if (!output) return false;
        bool written = std::fwrite(value.data(), 1, value.size(), output) == value.size()
                && std::fflush(output) == 0;
#ifdef _WIN32
        written = written && _commit(_fileno(output)) == 0;
#else
        written = written && fsync(fileno(output)) == 0;
#endif
        return std::fclose(output) == 0 && written;
    }

private:
    std::filesystem::path file(unsigned slot) const {
        return root / ("queue-" + std::to_string(slot) + ".bin");
    }
    std::filesystem::path root;
};

std::string newUuid() {
    static std::random_device random;
    std::array<uint8_t, 16> bytes{};
    for (auto& byte : bytes) byte = static_cast<uint8_t>(random());
    return uuidV4(bytes);
}

HttpReply request(const char* path, const std::string& body) {
    // The Python launcher owns the HTTPS connection and certificate validation.
    std::cout << "HTTP " << path << ' ' << body << std::endl;
    std::string line;
    if (!std::getline(std::cin, line)) return {0, {}};
    JsonDocument result;
    if (deserializeJson(result, line)) return {0, {}};
    return {result["status"] | 0, result["body"] | ""};
}
}

int main(int argc, char** argv) {
    if (argc != 2) {
        std::cerr << "Usage: program <queue-directory>\n";
        return 2;
    }
    auto directory = std::filesystem::absolute(argv[1]);
    std::filesystem::create_directories(directory);
    Files slots(directory);
    Journal journal(slots);
    auto log = [](const std::string& message) { std::cout << "LOG " << message << std::endl; };
    Device device(journal, request, log, newUuid);
    Simulation sim;
    if (!device.begin()) {
        log("Queue recovery failed.");
        return 1;
    }
    auto started = steady_clock::now();
    auto capture = [&]() -> Capture {
        auto uptime = duration_cast<milliseconds>(steady_clock::now() - started).count();
        auto epoch = duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count();
        return {static_cast<uint64_t>(uptime), sim.clockSynced ? utcTimestamp(epoch / 1000, epoch % 1000) : ""};
    };
    std::cout << "READY" << std::endl;
    std::string line;
    while (std::getline(std::cin, line)) {
        if (line == "quit") break;
        if (line == "clock on" || line == "clock off") {
            sim.command(line, device, capture(), log);
            std::cout << "DONE ok" << std::endl;
            continue;
        }
        auto now = capture();
        if (line != "status") device.poll(sim.sample(now.uptimeMs), now);
        std::string result = "ok";
        if (line == "sync") {
            if (!sim.online || !device.sync(now)) result = "sync_failed";
        } else if (line != "tick" && !sim.command(line, device, now, log)) {
            result = "unknown_command";
        }
        std::cout << "DONE " << result << std::endl;
    }
}
