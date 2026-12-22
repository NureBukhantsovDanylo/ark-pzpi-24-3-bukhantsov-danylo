package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@SpringBootTest
@AutoConfigureMockMvc
class LlmRepairDraftIntegrationTests extends PostgresSupport {
    private static final Path PHOTO_DIR;
    private static final byte[] PNG_PIXEL =
            Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==");

    private static final HttpServer MOCK_GROQ;
    private static final AtomicInteger GROQ_CALLS = new AtomicInteger();
    private static final AtomicReference<String> LAST_PROMPT = new AtomicReference<>();
    private static final AtomicReference<String> LAST_AUTH = new AtomicReference<>();
    private static final AtomicReference<Integer> NEXT_STATUS = new AtomicReference<>(200);
    private static final AtomicReference<String> NEXT_CONTENT =
            new AtomicReference<>(
                    "LLM Draft: Inspect battery connector and voltage regulator; run load test before clearing.");

    static {
        try {
            PHOTO_DIR = Files.createTempDirectory("rehab-llm-photos");
            MOCK_GROQ = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            MOCK_GROQ.createContext(
                    "/openai/v1/chat/completions",
                    exchange -> {
                        GROQ_CALLS.incrementAndGet();
                        LAST_AUTH.set(exchange.getRequestHeaders().getFirst("Authorization"));
                        LAST_PROMPT.set(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8));
                        int status = NEXT_STATUS.get();
                        byte[] body;
                        if (status >= 200 && status < 300) {
                            String content =
                                    NEXT_CONTENT.get().replace("\\", "\\\\").replace("\"", "\\\"");
                            body =
                                    ("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\""
                                                    + content
                                                    + "\"}}]}")
                                            .getBytes(StandardCharsets.UTF_8);
                        } else {
                            body = "{\"error\":\"upstream_unavailable\"}"
                                    .getBytes(StandardCharsets.UTF_8);
                        }
                        exchange.getResponseHeaders().add("Content-Type", "application/json");
                        exchange.sendResponseHeaders(status, body.length);
                        exchange.getResponseBody().write(body);
                        exchange.close();
                    });
            MOCK_GROQ.start();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start mock LLM server.", e);
        }
    }

    @DynamicPropertySource
    static void configureLlm(DynamicPropertyRegistry props) {
        props.add("rehab.media.root", () -> PHOTO_DIR.toString());
        props.add("rehab.llm.enabled", () -> true);
        props.add("rehab.llm.api-key", () -> "gsk_integration_test_key");
        props.add(
                "rehab.llm.base-url",
                () -> "http://127.0.0.1:" + MOCK_GROQ.getAddress().getPort() + "/openai/v1");
        props.add("rehab.llm.require-https", () -> false);
        props.add("rehab.llm.timeout", () -> "5s");
    }

    @AfterAll
    static void tearDown() throws IOException {
        MOCK_GROQ.stop(0);
        try (var stream = Files.walk(PHOTO_DIR)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    String adminBearer;

    @BeforeEach
    void setUp() throws Exception {
        GROQ_CALLS.set(0);
        LAST_PROMPT.set(null);
        LAST_AUTH.set(null);
        NEXT_STATUS.set(200);
        NEXT_CONTENT.set(
                "LLM Draft: Inspect battery connector and voltage regulator; run load test before clearing.");
        adminBearer =
                raw(
                                "POST",
                                "auth/tokens",
                                Map.of(
                                        "username",
                                        "integration-admin",
                                        "password",
                                        bootstrapPassword),
                                null,
                                null,
                                200)
                        .get("accessToken")
                        .asString();
    }

    @Test
    void multipartDefectAndRegenerationUseAnonymizedLlmDraftAndFallbackOnFailure() throws Exception {
        String staffUsername = "dr.olena." + UUID.randomUUID().toString().substring(0, 8);
        String staffDisplayName = "Olena Kovalenko";
        String staffPassword = UUID.randomUUID().toString();
        long staffId =
                raw(
                                "POST",
                                "staff-accounts",
                                Map.of(
                                        "username",
                                        staffUsername,
                                        "password",
                                        staffPassword,
                                        "displayName",
                                        staffDisplayName),
                                adminBearer,
                                null,
                                201)
                        .get("id")
                        .asLong();
        long doctorRole =
                raw("GET", "roles?code=doctor", null, adminBearer, null, 200)
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        raw("PUT", "staff-accounts/" + staffId + "/roles/" + doctorRole, null, adminBearer, null, 201);
        String doctorBearer =
                raw(
                                "POST",
                                "auth/tokens",
                                Map.of("username", staffUsername, "password", staffPassword),
                                null,
                                null,
                                200)
                        .get("accessToken")
                        .asString();

        String invNumber = "REHAB-LLM-" + UUID.randomUUID().toString().substring(0, 6);
        String tagUid = UUID.randomUUID().toString().replace("-", "");
        long equipmentId =
                raw(
                                "POST",
                                "equipment-items",
                                Map.of(
                                        "inventoryNumber",
                                        invNumber,
                                        "name",
                                        "Cryotherapy Unit",
                                        "nfcTagUid",
                                        tagUid,
                                        "inspectionIntervalDays",
                                        30),
                                adminBearer,
                                null,
                                201)
                        .get("id")
                        .asLong();
        long inspectionId =
                raw(
                                "GET",
                                "inspections?equipmentItemId=" + equipmentId + "&completed=false",
                                null,
                                adminBearer,
                                null,
                                200)
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        Instant start =
                Instant.parse(
                        raw(
                                        "PUT",
                                        "inspections/" + inspectionId + "/completion",
                                        null,
                                        adminBearer,
                                        null,
                                        200)
                                .get("completedAt")
                                .asString());
        raw(
                "POST",
                "equipment-items/" + equipmentId + "/charge-thresholds",
                Map.of("minimumPercent", 40, "effectiveFrom", start),
                adminBearer,
                null,
                201);

        UUID moduleIdentifier = UUID.randomUUID();
        long moduleId =
                raw(
                                "POST",
                                "iot-modules",
                                Map.of("deviceIdentifier", moduleIdentifier),
                                adminBearer,
                                null,
                                201)
                        .get("id")
                        .asLong();
        raw(
                "POST",
                "iot-module-assignments",
                Map.of(
                        "moduleId",
                        moduleId,
                        "equipmentItemId",
                        equipmentId,
                        "assignedAt",
                        start.minusSeconds(60)),
                adminBearer,
                null,
                201);
        String deviceKey =
                raw("POST", "iot-modules/" + moduleId + "/credentials", Map.of(), adminBearer, null, 201)
                        .get("secret")
                        .asString();
        raw(
                "PUT",
                "equipment-events/" + UUID.randomUUID(),
                Map.of(
                        "eventType",
                        "telemetry",
                        "occurredAt",
                        start.plusSeconds(1),
                        "measurement",
                        Map.of(
                                "chargePercent",
                                32,
                                "onBase",
                                true,
                                "chargingDetected",
                                false,
                                "batteryVoltageMv",
                                11100)),
                "device:" + deviceKey,
                null,
                201);

        UUID reportId = UUID.randomUUID();
        var photo =
                new MockMultipartFile(
                        "photos", "secret-patient-photo.png", "image/png", PNG_PIXEL);
        String descriptionWithPii =
                "Reported by "
                        + staffDisplayName
                        + " ("
                        + staffUsername
                        + ", olena.kovalenko@hospital.ua, +380671234567): "
                        + "Cryotherapy compressor stalls after 2 minutes and battery stays at 32%.";

        var uploadResponse =
                mvc.perform(
                                multipart("/api/v1/defect-reports")
                                        .file(photo)
                                        .param("reportId", reportId.toString())
                                        .param("equipmentId", Long.toString(equipmentId))
                                        .param("authorId", Long.toString(staffId))
                                        .param("timestamp", Instant.now().minusSeconds(5).toString())
                                        .param("description", descriptionWithPii)
                                        .header("Authorization", "Bearer " + doctorBearer))
                        .andReturn()
                        .getResponse();
        assertThat(uploadResponse.getStatus()).isEqualTo(201);
        assertThat(GROQ_CALLS.get()).isEqualTo(1);
        assertThat(LAST_AUTH.get()).isEqualTo("Bearer gsk_integration_test_key");

        String sentPayload = LAST_PROMPT.get();
        assertThat(sentPayload)
                .contains("Cryotherapy Unit")
                .contains(invNumber)
                .contains("11100 mV")
                .contains("compressor stalls")
                .doesNotContain(staffDisplayName)
                .doesNotContain(staffUsername)
                .doesNotContain("olena.kovalenko@hospital.ua")
                .doesNotContain("380671234567")
                .doesNotContain("secret-patient-photo.png")
                .doesNotContain("iVBORw0KGgo");

        // Retrieving the active repair draft returns the already generated LLM draft without re-calling LLM
        JsonNode activeDraft =
                raw(
                        "POST",
                        "defect-reports/" + reportId + "/repair-draft",
                        null,
                        adminBearer,
                        null,
                        200);
        assertThat(GROQ_CALLS.get()).isEqualTo(1);
        assertThat(activeDraft.get("status").asString()).isEqualTo("draft");
        assertThat(activeDraft.get("generatedText").asString())
                .isEqualTo(
                        "LLM Draft: Inspect battery connector and voltage regulator; run load test before clearing.");

        // Rejecting the first draft allows regenerating a new draft via LLM
        long firstRepairId = activeDraft.get("id").asLong();
        raw(
                "POST",
                "repair-requests/" + firstRepairId + "/changes",
                Map.of("newStatus", "rejected"),
                adminBearer,
                "0",
                201);
        NEXT_CONTENT.set("LLM Draft v2: Check compressor thermal relay and power board.");
        JsonNode regenerated =
                raw(
                        "POST",
                        "defect-reports/" + reportId + "/repair-draft",
                        null,
                        adminBearer,
                        null,
                        200);
        assertThat(GROQ_CALLS.get()).isEqualTo(2);
        assertThat(regenerated.get("id").asLong()).isNotEqualTo(firstRepairId);
        assertThat(regenerated.get("generatedText").asString())
                .isEqualTo("LLM Draft v2: Check compressor thermal relay and power board.");

        // When upstream LLM fails (503), draft generation falls back cleanly to local template
        UUID secondReportId = UUID.randomUUID();
        raw(
                "PUT",
                "defect-reports/" + secondReportId,
                Map.of(
                        "equipmentItemId",
                        equipmentId,
                        "reportedAt",
                        Instant.now().minusSeconds(2),
                        "description",
                        "Display backlight flickering"),
                doctorBearer,
                null,
                201);
        NEXT_STATUS.set(503);
        JsonNode fallbackDraft =
                raw(
                        "POST",
                        "defect-reports/" + secondReportId + "/repair-draft",
                        null,
                        adminBearer,
                        null,
                        200);
        assertThat(GROQ_CALLS.get()).isEqualTo(3);
        assertThat(fallbackDraft.get("status").asString()).isEqualTo("draft");
        assertThat(fallbackDraft.get("generatedText").asString())
                .contains("Display backlight flickering")
                .contains(invNumber);
    }

    private JsonNode raw(
            String method, String path, Object payload, String auth, String etag, int status)
            throws Exception {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), "/api/v1/" + path);
        if (auth != null && auth.startsWith("device:")) req.header("X-Device-Key", auth.substring(7));
        else if (auth != null) req.header("Authorization", "Bearer " + auth);
        if (etag != null) req.header("If-Match", "\"" + etag + "\"");
        if (payload != null)
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(payload));
        var response = mvc.perform(req).andReturn().getResponse();
        assertThat(response.getStatus())
                .as("%s %s -> %s", method, path, response.getContentAsString())
                .isEqualTo(status);
        return response.getContentAsByteArray().length == 0
                ? null
                : json.readTree(response.getContentAsByteArray());
    }
}
