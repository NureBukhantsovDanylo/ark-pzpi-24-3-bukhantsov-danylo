#include "../core/Device.h"
#include "../core/Simulation.h"

#include <Arduino.h>
#include <ArduinoJson.h>
#include <HTTPClient.h>
#include <LittleFS.h>
#if REHAB_WOKWI
#include "Wokwi.h"
#else
#include <NimBLEDevice.h>
#endif
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <esp_random.h>
#include <esp_sntp.h>
#include <esp_task_wdt.h>
#include <esp_timer.h>
#include <sys/time.h>
#include <atomic>

#if !SIMULATION_MODE
#include <MFRC522.h>
#include <SPI.h>
#endif

namespace {
constexpr int PresencePin = 27;
constexpr int BatteryPin = 34;
#if REHAB_WOKWI
constexpr uint32_t WatchdogTimeoutMs = 45000;
#else
constexpr uint32_t WatchdogTimeoutMs = 25000;
#endif
#if !REHAB_WOKWI
constexpr char ServiceId[] = "6e79c570-2a1e-49b7-afd8-9d1e906c8610";
constexpr char EquipmentId[] = "6e79c570-2a1e-49b7-afd8-9d1e906c8611";
constexpr char BatteryId[] = "6e79c570-2a1e-49b7-afd8-9d1e906c8612";
constexpr char PresenceId[] = "6e79c570-2a1e-49b7-afd8-9d1e906c8613";
constexpr char PendingId[] = "6e79c570-2a1e-49b7-afd8-9d1e906c8614";
#endif

struct Config {
    std::string ssid;
    std::string password;
    std::string url;
    std::string key;
    std::string ca;
    int passkey;
    int emptyMv;
    int fullMv;
    float divider;
} config;

#if REHAB_WOKWI
std::string alternateUrl;
std::string alternateCa;
#endif

class Flash : public Slots {
public:
    ReadResult read(unsigned slot, std::string& value) override {
        const char* path = filename(slot);
        if (!LittleFS.exists(path)) return ReadResult::missing;
        File file = LittleFS.open(path, "r");
        if (!file || file.size() > 128 * 1024) return ReadResult::error;
        value.resize(file.size());
        return file.read(reinterpret_cast<uint8_t*>(value.data()), value.size()) == value.size()
                ? ReadResult::ok : ReadResult::error;
    }

    bool write(unsigned slot, const std::string& value) override {
        File file = LittleFS.open(filename(slot), "w");
        if (!file) return false;
        size_t written = file.write(reinterpret_cast<const uint8_t*>(value.data()), value.size());
        file.flush();
        file.close();
        return written == value.size();
    }

private:
    static const char* filename(unsigned slot) {
        return slot == 0 ? "/queue-0.bin" : "/queue-1.bin";
    }
} flash;

Journal journal(flash);
std::unique_ptr<Device> device;
#if !REHAB_WOKWI
std::array<NimBLECharacteristic*, 4> characteristics{};
#endif
std::string serialLine;
uint64_t nextSync = 0;
uint64_t nextDiagnostics = 0;
uint64_t retryMs = 1000;
bool watch = false;
bool wasConnected = false;
bool forceSync = true;
std::atomic<bool> ntpSynchronized = false;
#if SIMULATION_MODE
Simulation sim;
#else
MFRC522 reader(5, 22);
#endif

void info(const std::string& message) {
    Serial.println(message.c_str());
}

bool readConfig() {
    auto file = LittleFS.open("/device.json", "r");
    JsonDocument doc;
    if (!file || deserializeJson(doc, file)) return false;
    config = {
        doc["ssid"] | "", doc["password"] | "", doc["url"] | "", doc["deviceKey"] | "",
        doc["caPem"] | "", doc["blePasskey"] | 0, doc["emptyMv"] | 3300,
        doc["fullMv"] | 4200, doc["divider"] | 2.0f
    };
    while (!config.url.empty() && config.url.back() == '/') config.url.pop_back();
#if REHAB_WOKWI
    // An offline lab may block public NTP. Seed only the TLS clock and let
    // the API anchor events by boot/uptime until SNTP actually succeeds.
    timeval initial{doc["buildEpoch"].as<time_t>(), 0};
    if (initial.tv_sec < 1704067200) return false;
    settimeofday(&initial, nullptr);
    bool validPrimary = config.url.rfind("https://", 0) == 0
            && config.ca.find("-----BEGIN CERTIFICATE-----") != std::string::npos;
    std::string relayCa = doc["relayCaPem"] | "";
    if (validPrimary && relayCa.find("-----BEGIN CERTIFICATE-----") != std::string::npos) {
        alternateUrl = std::move(config.url);
        alternateCa = std::move(config.ca);
        config.url = "https://host.wokwi.internal:8445";
        config.ca = std::move(relayCa);
    }
#endif
    return !config.ssid.empty() && config.url.rfind("https://", 0) == 0
            && !config.key.empty() && config.ca.find("-----BEGIN CERTIFICATE-----") != std::string::npos
#if !REHAB_WOKWI
            && config.passkey >= 100000 && config.passkey <= 999999
#endif
            && config.emptyMv >= 0 && config.fullMv > config.emptyMv && config.fullMv <= 60000
            && config.divider >= 1 && config.divider <= 40;
}

Capture clockSample() {
    timeval value{};
    gettimeofday(&value, nullptr);
    std::string utc;
    bool enabled = true;
#if SIMULATION_MODE
    enabled = sim.clockSynced;
#elif REHAB_WOKWI
    enabled = wokwi::wifiEnabled;
#endif
    if (enabled && ntpSynchronized.load() && value.tv_sec >= 1704067200)
        utc = utcTimestamp(value.tv_sec, value.tv_usec / 1000);
    return {static_cast<uint64_t>(esp_timer_get_time() / 1000), std::move(utc)};
}

std::string newUuid() {
    std::array<uint8_t, 16> bytes{};
    esp_fill_random(bytes.data(), bytes.size());
    return uuidV4(bytes);
}

HttpReply httpsPost(const char* path, const std::string& payload) {
    timeval wall{};
    gettimeofday(&wall, nullptr);
    if (WiFi.status() != WL_CONNECTED || wall.tv_sec < 1704067200) return {0, {}};
    if (watch) esp_task_wdt_reset();
    WiFiClientSecure tls;
    tls.setCACert(config.ca.c_str());
    HTTPClient http;
#if REHAB_WOKWI
    tls.setHandshakeTimeout(10);
    http.setConnectTimeout(8000);
    http.setTimeout(10000);
#else
    tls.setHandshakeTimeout(3);
    http.setConnectTimeout(1500);
    http.setTimeout(2000);
#endif
    if (!http.begin(tls, (config.url + path).c_str())) return {0, {}};
    http.addHeader("Content-Type", "application/json");
    http.addHeader("X-Device-Key", config.key.c_str());
    int code = http.POST(reinterpret_cast<uint8_t*>(const_cast<char*>(payload.data())), payload.size());
    if (code < 0) {
        char errBuf[128] = {};
        int tlsErr = tls.lastError(errBuf, sizeof(errBuf));
        if (tlsErr != 0) {
            info("TLS error (" + std::to_string(tlsErr) + "): " + errBuf);
        }
    }
    std::string body = code == 200 ? http.getString().c_str() : "";
    http.end();
    if (watch) esp_task_wdt_reset();
#if REHAB_WOKWI
    // Retry through the other verified endpoint on the next sync. Never
    // acknowledge or discard queued events when the connection fails.
    const bool gatewayFailure = code == 502 || code == 503 || code == 504;
    if ((code < 0 || gatewayFailure) && !alternateUrl.empty()) {
        config.url.swap(alternateUrl);
        config.ca.swap(alternateCa);
        info("Next sync via " + config.url);
    }
    if (code == 200 && wokwi::dropAck && strcmp(path, "/api/v1/events/batch") == 0) {
        wokwi::dropAck = false;
        info("Lost ACK simulated after HTTP 200. Retrying the same event IDs.");
        return {0, {}};
    }
#endif
    return {code, std::move(body)};
}

void setupWatchdog() {
    const esp_task_wdt_config_t options = {
        .timeout_ms = WatchdogTimeoutMs,
        .idle_core_mask = 0,
        .trigger_panic = true
    };
    const auto status = esp_task_wdt_status(nullptr);
    const auto result = status == ESP_ERR_INVALID_STATE
            ? esp_task_wdt_init(&options)
            : esp_task_wdt_reconfigure(&options);
    watch = result == ESP_OK && (status == ESP_OK || esp_task_wdt_add(nullptr) == ESP_OK);
    if (!watch) info("Could not enable task watchdog.");
}

#if !REHAB_WOKWI
void diagnostics() {
    auto value = device->diagnostics();
    characteristics[0]->setValue(std::to_string(value.equipmentId));
    characteristics[1]->setValue(std::to_string(value.batteryPercent));
    characteristics[2]->setValue(value.isOnBase ? "1" : "0");
    characteristics[3]->setValue(std::to_string(value.bufferedEventsCount));
}

void setupBle() {
    NimBLEDevice::init("Rehab Device");
    NimBLEDevice::setSecurityAuth(true, true, true);
    NimBLEDevice::setSecurityIOCap(BLE_HS_IO_DISPLAY_ONLY);
    NimBLEDevice::setSecurityPasskey(config.passkey);
    auto* server = NimBLEDevice::createServer();
    server->advertiseOnDisconnect(true);
    auto* service = server->createService(ServiceId);
    auto properties = NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::READ_ENC | NIMBLE_PROPERTY::READ_AUTHEN;
    const char* ids[] = {EquipmentId, BatteryId, PresenceId, PendingId};
    for (unsigned i = 0; i < characteristics.size(); ++i)
        characteristics[i] = service->createCharacteristic(ids[i], properties);
    diagnostics();
    server->start();
    auto* advertising = NimBLEDevice::getAdvertising();
    advertising->setName("Rehab Device");
    advertising->addServiceUUID(ServiceId);
    advertising->enableScanResponse(true);
    advertising->start();
}
#endif

void readSerial(const Capture& now) {
    while (Serial.available() > 0) {
        char value = static_cast<char>(Serial.read());
        if (value != '\n' && value != '\r') {
            if (serialLine.size() < 120) serialLine += value;
            continue;
        }
        if (serialLine == "reboot") ESP.restart();
        else if (serialLine == "sync") forceSync = true;
#if REHAB_WOKWI
        else if (serialLine == "telemetry" || serialLine == "dropack") {
            if (serialLine == "dropack") wokwi::dropAck = true;
            device->telemetry(now);
            forceSync = true;
        }
#endif
#if SIMULATION_MODE
        else if (sim.command(serialLine, *device, now, info)) {
            if (serialLine == "online") forceSync = true;
        }
#else
        else if (serialLine == "status") info("STATE " + diagnosticsJson(device->diagnostics()));
#endif
        else if (!serialLine.empty()) info("Unknown command. Use status, sync or reboot.");
        serialLine.clear();
    }
}

#if !SIMULATION_MODE
void pollCard(const Capture& now) {
    if (!reader.PICC_IsNewCardPresent() || !reader.PICC_ReadCardSerial()) return;
    constexpr char hex[] = "0123456789abcdef";
    std::string badge;
    for (byte i = 0; i < reader.uid.size; ++i) {
        auto value = reader.uid.uidByte[i];
        badge += hex[value >> 4];
        badge += hex[value & 0x0f];
    }
    reader.PICC_HaltA();
    reader.PCD_StopCrypto1();
#if REHAB_WOKWI
    info("RFID " + badge);
#endif
    device->scan(badge, now);
    forceSync = true;
}
#endif
}

void setup() {
    Serial.begin(115200);
    if (!LittleFS.begin(false) || !readConfig()) {
        info("Provision LittleFS with a valid device.json. Existing queue files were preserved.");
        return;
    }
#if REHAB_WOKWI
    wokwi::begin();
    wokwi::updateWifi(config.ssid, config.password);
#else
    WiFi.mode(WIFI_STA);
    WiFi.setAutoReconnect(true);
    WiFi.begin(config.ssid.c_str(), config.password.c_str());
#endif
    esp_sntp_set_time_sync_notification_cb([](timeval*) {
        ntpSynchronized.store(true);
#if REHAB_WOKWI
        info("Clock synchronized by NTP.");
#endif
    });
    configTime(0, 0, "pool.ntp.org", "time.cloudflare.com");
    device = std::make_unique<Device>(journal, httpsPost, info, newUuid, config.emptyMv, config.fullMv);
    if (!device->begin()) {
        info("Queue recovery failed. Both storage slots were preserved.");
        device.reset();
        return;
    }
#if !SIMULATION_MODE
    pinMode(PresencePin, INPUT_PULLUP);
    analogSetPinAttenuation(BatteryPin, ADC_11db);
    SPI.begin(18, 19, 23, 5);
    reader.PCD_Init();
#endif
#if REHAB_WOKWI
    info("Wokwi | status, telemetry, sync, reboot, dropack");
    info("Endpoint: " + config.url);
    info("Recovered queue: " + std::to_string(device->diagnostics().bufferedEventsCount));
#else
    setupBle();
#endif
    setupWatchdog();
#if REHAB_WOKWI
    if (watch) info("Watchdog active (" + std::to_string(WatchdogTimeoutMs / 1000) + " s).");
#endif
    info("Device ready. Use status, sync or reboot.");
}

void loop() {
    if (!device) {
        delay(500);
        return;
    }
    if (watch) esp_task_wdt_reset();
#if REHAB_WOKWI
    wokwi::updateWifi(config.ssid, config.password);
#endif
    auto now = clockSample();
    readSerial(now);
    bool online = WiFi.status() == WL_CONNECTED;
#if SIMULATION_MODE
    device->poll(sim.sample(now.uptimeMs), now);
    online = online && sim.online;
#else
#if REHAB_WOKWI
    online = online && wokwi::wifiEnabled;
    auto mv = map(analogRead(BatteryPin), 0, 4095, config.emptyMv, config.fullMv);
#else
    auto mv = static_cast<int>(analogReadMilliVolts(BatteryPin) * config.divider);
#endif
    device->poll({digitalRead(PresencePin) == LOW, static_cast<int>(mv)}, now);
#if REHAB_WOKWI
    wokwi::reportBattery(*device, now);
#endif
    pollCard(now);
#endif
    if (now.uptimeMs >= nextDiagnostics) {
#if REHAB_WOKWI
        wokwi::display(device->diagnostics(), online);
#else
        diagnostics();
#endif
        nextDiagnostics = now.uptimeMs + 250;
    }
    if (online && (!wasConnected || forceSync || now.uptimeMs >= nextSync)) {
        bool successful = device->sync(now);
#if REHAB_WOKWI
        wokwi::syncResult(successful, device->diagnostics(), ntpSynchronized.load());
#endif
        forceSync = false;
        nextSync = clockSample().uptimeMs + (successful ? 3000 : retryMs);
        retryMs = successful ? 1000 : std::min<uint64_t>(retryMs * 2, 30000);
    }
    wasConnected = online;
    delay(20);
}
