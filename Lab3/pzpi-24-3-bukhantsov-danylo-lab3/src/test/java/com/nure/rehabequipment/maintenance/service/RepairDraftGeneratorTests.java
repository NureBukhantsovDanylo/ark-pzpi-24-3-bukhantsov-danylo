package com.nure.rehabequipment.maintenance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

class RepairDraftGeneratorTests {
    private static final Instant REPORTED_AT = Instant.parse("2026-10-15T09:30:00Z");
    private final JsonMapper json = JsonMapper.builder().build();

    private static RepairDraftGenerator.DraftContext sampleContext(String description) {
        return new RepairDraftGenerator.DraftContext(
                "Electrotherapy Unit",
                "REHAB-042",
                REPORTED_AT,
                description,
                "2026-10-15T09:15:00Z, charge 38%, on base, not charging, 11420 mV, 0 mA",
                List.of("2026-10-14T08:00:00Z (return 2026-10-14T10:30:00Z)"),
                List.of("2026-09-01T11:00:00Z (resolved): Battery connector loose, reported by Olena Kovalenko"),
                List.of("2026-09-02T14:00:00Z (closed): Resoldered power jack"),
                List.of("Olena Kovalenko", "dr.kovalenko", "Коваленко Олена"));
    }

    @Test
    void sanitizesStaffPiiUrlsMediaAndBadgeUidsWhilePreservingTechnicalFacts() {
        String raw =
                "Dr. Olena Kovalenko (dr.kovalenko / Коваленко Олена) reported power drop on REHAB-042 "
                        + "at 11420 mV (38%). Contact olena.kovalenko@clinic.ua or +380 (67) 123-45-67 / "
                        + "(050) 987-65-43. Badge: deadbeef01. Photo: https://internal.local/p/1.png "
                        + "data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==";

        String sanitized =
                LlmTextSanitizer.sanitize(
                        raw, List.of("Olena Kovalenko", "dr.kovalenko", "Коваленко Олена"), 4000);

        assertThat(sanitized)
                .contains("REHAB-042")
                .contains("11420 mV")
                .contains("38%")
                .contains("[STAFF]")
                .contains("[REDACTED_EMAIL]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_BADGE]")
                .contains("[REDACTED_URL]")
                .contains("[REDACTED_MEDIA]")
                .doesNotContain("Olena Kovalenko")
                .doesNotContain("dr.kovalenko")
                .doesNotContain("Коваленко Олена")
                .doesNotContain("olena.kovalenko@clinic.ua")
                .doesNotContain("123-45-67")
                .doesNotContain("987-65-43")
                .doesNotContain("deadbeef01")
                .doesNotContain("internal.local")
                .doesNotContain("iVBORw0KGgo");
    }

    @Test
    void generatesDraftViaOpenAiCompatibleGroqEndpointWithAnonymizedPayload() throws Exception {
        var authHeader = new AtomicReference<String>();
        var requestBody = new AtomicReference<String>();
        var hits = new AtomicInteger();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/openai/v1/chat/completions",
                exchange -> {
                    hits.incrementAndGet();
                    authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
                    requestBody.set(
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    byte[] body =
                            """
                            {
                              "id": "chatcmpl-test",
                              "choices": [
                                {
                                  "index": 0,
                                  "message": {
                                    "role": "assistant",
                                    "content": "1. Problem summary\\nDevice fails to charge on base.\\n2. Recommended steps\\nInspect power jack and charging circuit."
                                  }
                                }
                              ]
                            }
                            """
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        try {
            var meters = new SimpleMeterRegistry();
            var config =
                    new RepairDraftGenerator.Config(
                            true,
                            "gsk_test_secret_123",
                            "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1",
                            "llama-3.3-70b-versatile",
                            Duration.ofSeconds(2),
                            Duration.ofSeconds(5),
                            500,
                            0.2,
                            false);
            var generator =
                    new RepairDraftGenerator(
                            config,
                            json,
                            meters,
                            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());

            var context =
                    sampleContext(
                            "Olena Kovalenko (olena@clinic.ua, +380671234567) observed no charging when docked.");
            var result = generator.generateDetailed(context);

            assertThat(hits.get()).isEqualTo(1);
            assertThat(result.usedLlm()).isTrue();
            assertThat(result.outcome()).isEqualTo("llm");
            assertThat(result.text()).contains("Device fails to charge on base.");
            assertThat(authHeader.get()).isEqualTo("Bearer gsk_test_secret_123");

            JsonNode sent = json.readTree(requestBody.get());
            assertThat(sent.get("model").asString()).isEqualTo("llama-3.3-70b-versatile");
            assertThat(sent.get("max_tokens").asInt()).isEqualTo(500);
            String userMessage = sent.get("messages").get(1).get("content").asString();
            assertThat(userMessage)
                    .contains("Electrotherapy Unit")
                    .contains("REHAB-042")
                    .contains("11420 mV")
                    .contains("2026-10-14T08:00:00Z")
                    .contains("Resoldered power jack")
                    .doesNotContain("Olena Kovalenko")
                    .doesNotContain("olena@clinic.ua")
                    .doesNotContain("380671234567");
            assertThat(meters.counter("rehab.llm.draft.requests", "outcome", "llm").count())
                    .isEqualTo(1.0);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void refusesNonHttpsEndpointWhenHttpsIsRequired() throws Exception {
        var hits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/openai/v1/chat/completions",
                exchange -> {
                    hits.incrementAndGet();
                    exchange.sendResponseHeaders(200, -1);
                    exchange.close();
                });
        server.start();
        try {
            var meters = new SimpleMeterRegistry();
            var config =
                    new RepairDraftGenerator.Config(
                            true,
                            "gsk_test_secret_123",
                            "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1",
                            "llama-3.3-70b-versatile",
                            Duration.ofSeconds(2),
                            Duration.ofSeconds(5),
                            500,
                            0.2,
                            true);
            var generator =
                    new RepairDraftGenerator(
                            config, json, meters, HttpClient.newHttpClient());

            var result = generator.generateDetailed(sampleContext("Loose handrail bolt"));
            assertThat(hits.get()).isZero();
            assertThat(result.usedLlm()).isFalse();
            assertThat(result.outcome()).isEqualTo("fallback_insecure_url");
            assertThat(result.text()).contains("Loose handrail bolt").contains("REHAB-042");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fallsBackToLocalTemplateOnUnconfiguredDisabledHttpErrorAndEmptyResponse()
            throws Exception {
        var context = sampleContext("Motor vibrates under load");

        var unconfiguredMeters = new SimpleMeterRegistry();
        var unconfigured =
                new RepairDraftGenerator(
                        new RepairDraftGenerator.Config(
                                true,
                                "",
                                "https://api.groq.com/openai/v1",
                                "llama-3.3-70b-versatile",
                                Duration.ofSeconds(2),
                                Duration.ofSeconds(5),
                                500,
                                0.2,
                                true),
                        json,
                        unconfiguredMeters,
                        HttpClient.newHttpClient());
        var unconfiguredResult = unconfigured.generateDetailed(context);
        assertThat(unconfiguredResult.usedLlm()).isFalse();
        assertThat(unconfiguredResult.outcome()).isEqualTo("fallback_unconfigured");
        assertThat(unconfiguredResult.text()).contains("Motor vibrates under load");

        var disabled =
                new RepairDraftGenerator(
                        new RepairDraftGenerator.Config(
                                false,
                                "gsk_test",
                                "https://api.groq.com/openai/v1",
                                "llama-3.3-70b-versatile",
                                Duration.ofSeconds(2),
                                Duration.ofSeconds(5),
                                500,
                                0.2,
                                true),
                        json,
                        new SimpleMeterRegistry(),
                        HttpClient.newHttpClient());
        assertThat(disabled.generateDetailed(context).outcome()).isEqualTo("fallback_disabled");

        var mode = new AtomicReference<>("error");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/openai/v1/chat/completions",
                exchange -> {
                    if ("error".equals(mode.get())) {
                        byte[] err = "{\"error\":\"rate_limited\"}".getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(429, err.length);
                        exchange.getResponseBody().write(err);
                    } else {
                        byte[] empty =
                                "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}"
                                        .getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(200, empty.length);
                        exchange.getResponseBody().write(empty);
                    }
                    exchange.close();
                });
        server.start();
        try {
            var generator =
                    new RepairDraftGenerator(
                            new RepairDraftGenerator.Config(
                                    true,
                                    "gsk_test",
                                    "http://127.0.0.1:"
                                            + server.getAddress().getPort()
                                            + "/openai/v1",
                                    "llama-3.3-70b-versatile",
                                    Duration.ofSeconds(2),
                                    Duration.ofSeconds(5),
                                    500,
                                    0.2,
                                    false),
                            json,
                            new SimpleMeterRegistry(),
                            HttpClient.newHttpClient());

            var errorResult = generator.generateDetailed(context);
            assertThat(errorResult.usedLlm()).isFalse();
            assertThat(errorResult.outcome()).isEqualTo("fallback_http_error");
            assertThat(errorResult.text()).contains("Motor vibrates under load");

            mode.set("empty");
            var emptyResult = generator.generateDetailed(context);
            assertThat(emptyResult.usedLlm()).isFalse();
            assertThat(emptyResult.outcome()).isEqualTo("fallback_empty");
            assertThat(emptyResult.text()).contains("Motor vibrates under load");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fallsBackOnMalformedJsonAndRequestTimeoutAndCapsOversizedDrafts() throws Exception {
        var mode = new AtomicReference<>("malformed");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext(
                "/openai/v1/chat/completions",
                exchange -> {
                    switch (mode.get()) {
                        case "malformed" -> {
                            byte[] bad = "{not-json".getBytes(StandardCharsets.UTF_8);
                            exchange.sendResponseHeaders(200, bad.length);
                            exchange.getResponseBody().write(bad);
                            exchange.close();
                        }
                        case "timeout" -> {
                            try {
                                Thread.sleep(600);
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                            }
                            exchange.close();
                        }
                        case "huge" -> {
                            String giant = "A".repeat(20_000);
                            byte[] ok =
                                    ("{\"choices\":[{\"message\":{\"content\":\"" + giant + "\"}}]}")
                                            .getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().add("Content-Type", "application/json");
                            exchange.sendResponseHeaders(200, ok.length);
                            exchange.getResponseBody().write(ok);
                            exchange.close();
                        }
                    }
                });
        server.start();
        try {
            var generator =
                    new RepairDraftGenerator(
                            new RepairDraftGenerator.Config(
                                    true,
                                    "gsk_test",
                                    "http://127.0.0.1:"
                                            + server.getAddress().getPort()
                                            + "/openai/v1",
                                    "llama-3.3-70b-versatile",
                                    Duration.ofSeconds(1),
                                    Duration.ofMillis(250),
                                    500,
                                    0.2,
                                    false),
                            json,
                            new SimpleMeterRegistry(),
                            HttpClient.newHttpClient());
            var context = sampleContext("Пошкоджено кабель живлення тренажера");

            var malformed = generator.generateDetailed(context);
            assertThat(malformed.usedLlm()).isFalse();
            assertThat(malformed.outcome()).isEqualTo("fallback_error");
            assertThat(malformed.text()).contains("Пошкоджено кабель живлення тренажера");

            mode.set("huge");
            var capped = generator.generateDetailed(context);
            assertThat(capped.usedLlm()).isTrue();
            assertThat(capped.text()).hasSize(16_000);

            mode.set("timeout");
            var timedOut = generator.generateDetailed(context);
            assertThat(timedOut.usedLlm()).isFalse();
            assertThat(timedOut.outcome()).isEqualTo("fallback_error");
            assertThat(timedOut.text()).contains("Пошкоджено кабель живлення тренажера");
        } finally {
            server.stop(0);
        }
    }
}
