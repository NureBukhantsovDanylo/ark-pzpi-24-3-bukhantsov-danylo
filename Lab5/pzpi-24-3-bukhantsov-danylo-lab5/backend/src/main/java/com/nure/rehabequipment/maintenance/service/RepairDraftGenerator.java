package com.nure.rehabequipment.maintenance.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Generates repair request drafts using an external OpenAI-compatible LLM API (such as Groq)
 * from anonymized technical defect data and equipment history (FE-7, FE-10), with automatic
 * fallback to a structured local template when the LLM is unconfigured or unavailable.
 */
@Component
@Slf4j
public class RepairDraftGenerator {
    private static final int MAX_DESCRIPTION_CHARS = 4000;
    private static final int MAX_HISTORY_ENTRY_CHARS = 300;
    private static final int MAX_DRAFT_CHARS = 16000;

    static final String SYSTEM_PROMPT = """
            You are a biomedical and rehabilitation equipment maintenance assistant.
            Generate a concise, practical repair request draft for a maintenance technician based ONLY on the anonymized technical details and history provided.
            Rules:
            - Do not invent personal data, parts not implied by the report, or unverified facts.
            - Respond in the same language as the observed defect description (for example, Ukrainian if the defect is described in Ukrainian, English if in English).
            - Output plain text (no markdown code fences) structured with:
              1. Problem summary
              2. Relevant technical context from telemetry, usage history, and prior defects/repairs (if any)
              3. Recommended diagnostic and repair steps
              4. Functional and safety verification checks before returning the equipment to service
            """;

    public record DraftContext(
            String equipmentName,
            String inventoryNumber,
            Instant reportedAt,
            String description,
            String latestTelemetry,
            List<String> recentHandovers,
            List<String> previousDefects,
            List<String> previousRepairs,
            List<String> staffIdentifiers) {}

    public record Config(
            boolean enabled,
            String apiKey,
            String baseUrl,
            String model,
            Duration connectTimeout,
            Duration timeout,
            int maxTokens,
            double temperature,
            boolean requireHttps) {}

    public record Result(String text, boolean usedLlm, String outcome) {}

    private final Config config;
    private final JsonMapper json;
    private final MeterRegistry meters;
    private final HttpClient http;

    @Autowired
    public RepairDraftGenerator(
            @Value("${rehab.llm.enabled:true}") boolean enabled,
            @Value("${rehab.llm.api-key:}") String apiKey,
            @Value("${rehab.llm.base-url:https://api.groq.com/openai/v1}") String baseUrl,
            @Value("${rehab.llm.model:llama-3.3-70b-versatile}") String model,
            @Value("${rehab.llm.connect-timeout:3s}") Duration connectTimeout,
            @Value("${rehab.llm.timeout:10s}") Duration timeout,
            @Value("${rehab.llm.max-tokens:700}") int maxTokens,
            @Value("${rehab.llm.temperature:0.2}") double temperature,
            @Value("${rehab.llm.require-https:true}") boolean requireHttps,
            JsonMapper json,
            MeterRegistry meters) {
        this(
                new Config(
                        enabled,
                        apiKey == null ? "" : apiKey.trim(),
                        baseUrl == null ? "" : baseUrl.trim(),
                        model == null ? "" : model.trim(),
                        connectTimeout,
                        timeout,
                        maxTokens,
                        temperature,
                        requireHttps),
                json,
                meters,
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
    }

    RepairDraftGenerator(Config config, JsonMapper json, MeterRegistry meters, HttpClient http) {
        this.config = config;
        this.json = json;
        this.meters = meters;
        this.http = http;
    }

    public String generate(DraftContext context) {
        return generateDetailed(context).text();
    }

    public Result generateDetailed(DraftContext context) {
        if (!config.enabled()) {
            return fallback(context, "fallback_disabled");
        }
        if (config.apiKey().isBlank()) {
            log.debug("LLM API key is not configured; using local repair draft template.");
            return fallback(context, "fallback_unconfigured");
        }
        URI endpoint = resolveEndpoint();
        if (endpoint == null) {
            return fallback(context, "fallback_insecure_url");
        }

        long started = System.nanoTime();
        try {
            String userPrompt = buildAnonymizedUserPrompt(context);
            var payload = new LinkedHashMap<String, Object>();
            payload.put("model", config.model());
            payload.put("temperature", config.temperature());
            payload.put("max_tokens", config.maxTokens());
            payload.put(
                    "messages",
                    List.of(
                            Map.of("role", "system", "content", SYSTEM_PROMPT),
                            Map.of("role", "user", "content", userPrompt)));

            var request =
                    HttpRequest.newBuilder(endpoint)
                            .timeout(config.timeout())
                            .header("Authorization", "Bearer " + config.apiKey())
                            .header("Content-Type", "application/json")
                            .header("Accept", "application/json")
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(payload),
                                            StandardCharsets.UTF_8))
                            .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            recordDuration(started);

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn(
                        "LLM draft generation returned HTTP {}; falling back to local template.",
                        response.statusCode());
                return fallback(context, "fallback_http_error");
            }

            String generated = extractContent(response.body());
            if (generated == null || generated.isBlank()) {
                log.warn("LLM returned an empty draft response; falling back to local template.");
                return fallback(context, "fallback_empty");
            }

            if (generated.length() > MAX_DRAFT_CHARS) {
                generated = generated.substring(0, MAX_DRAFT_CHARS).trim();
            }
            recordOutcome("llm");
            return new Result(generated, true, "llm");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            recordDuration(started);
            log.warn("LLM draft generation interrupted; falling back to local template.");
            return fallback(context, "fallback_error");
        } catch (IOException | RuntimeException failure) {
            recordDuration(started);
            log.warn(
                    "LLM draft generation failed ({}); falling back to local template.",
                    failure.getClass().getSimpleName());
            return fallback(context, "fallback_error");
        }
    }

    URI resolveEndpoint() {
        if (config.baseUrl().isBlank()) {
            log.warn("LLM base URL is blank; falling back to local template.");
            return null;
        }
        try {
            String normalized =
                    config.baseUrl().endsWith("/")
                            ? config.baseUrl().substring(0, config.baseUrl().length() - 1)
                            : config.baseUrl();
            URI uri = URI.create(normalized + "/chat/completions");
            String scheme = uri.getScheme();
            if (config.requireHttps() && !"https".equalsIgnoreCase(scheme)) {
                log.warn(
                        "Refusing to send defect data over non-HTTPS LLM endpoint scheme '{}'; falling back to local template.",
                        scheme);
                return null;
            }
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                log.warn("Unsupported LLM endpoint scheme '{}'; falling back to local template.", scheme);
                return null;
            }
            return uri;
        } catch (IllegalArgumentException invalid) {
            log.warn("Invalid LLM base URL configuration; falling back to local template.");
            return null;
        }
    }

    /**
     * Builds the anonymized user prompt sent to the external LLM. Excludes staff personal data,
     * badge UIDs, and all defect photos (FE-10).
     */
    static String buildAnonymizedUserPrompt(DraftContext context) {
        var staff = context.staffIdentifiers();
        String equipmentName = LlmTextSanitizer.sanitize(context.equipmentName(), staff, 200);
        String inventoryNumber = LlmTextSanitizer.sanitize(context.inventoryNumber(), staff, 100);
        String description =
                LlmTextSanitizer.sanitize(context.description(), staff, MAX_DESCRIPTION_CHARS);
        String telemetry =
                context.latestTelemetry() == null || context.latestTelemetry().isBlank()
                        ? "None recorded"
                        : LlmTextSanitizer.sanitize(context.latestTelemetry(), staff, 300);
        List<String> handovers =
                LlmTextSanitizer.sanitizeAll(context.recentHandovers(), staff, MAX_HISTORY_ENTRY_CHARS);
        List<String> previousDefects =
                LlmTextSanitizer.sanitizeAll(context.previousDefects(), staff, MAX_HISTORY_ENTRY_CHARS);
        List<String> previousRepairs =
                LlmTextSanitizer.sanitizeAll(context.previousRepairs(), staff, MAX_HISTORY_ENTRY_CHARS);

        return """
                Equipment: %s (Inventory #: %s)
                Defect reported at (UTC): %s
                Observed defect description:
                %s

                Latest technical telemetry:
                %s

                Recent issue/return intervals (anonymized timestamps):
                %s

                Previous defect reports on this unit:
                %s

                Previous repair records on this unit:
                %s
                """
                .formatted(
                        equipmentName,
                        inventoryNumber,
                        context.reportedAt(),
                        description,
                        telemetry,
                        bulletList(handovers),
                        bulletList(previousDefects),
                        bulletList(previousRepairs));
    }

    static String fallbackDraft(DraftContext context) {
        String description = context.description() == null ? "" : context.description();
        String truncated =
                description.substring(0, Math.min(MAX_DESCRIPTION_CHARS, description.length()));
        String telemetryLine =
                context.latestTelemetry() == null || context.latestTelemetry().isBlank()
                        ? ""
                        : "\nLatest telemetry: " + context.latestTelemetry();
        return """
                Equipment: %s (%s)
                Reported at: %s
                Observed defect: %s%s

                Recent usage: %s
                Previous defects: %s
                Previous repairs: %s

                Reproduce the reported symptom, inspect the affected components, and record findings and parts needed.
                Run the equipment's functional checks before completing the repair.
                """
                .formatted(
                        context.equipmentName(),
                        context.inventoryNumber(),
                        context.reportedAt(),
                        truncated,
                        telemetryLine,
                        summarize(context.recentHandovers()),
                        summarize(context.previousDefects()),
                        summarize(context.previousRepairs()));
    }

    private String extractContent(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return null;
        JsonNode root = json.readTree(responseBody);
        JsonNode choices = root.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) return null;
        JsonNode message = choices.get(0).get("message");
        if (message == null) return null;
        JsonNode content = message.get("content");
        if (content == null || !content.isString()) return null;
        return content.asString().trim();
    }

    private Result fallback(DraftContext context, String outcome) {
        recordOutcome(outcome);
        return new Result(fallbackDraft(context), false, outcome);
    }

    private void recordOutcome(String outcome) {
        meters.counter("rehab.llm.draft.requests", "outcome", outcome).increment();
    }

    private void recordDuration(long startedNanos) {
        meters.timer("rehab.llm.draft.duration")
                .record(Duration.ofNanos(System.nanoTime() - startedNanos));
    }

    private static String bulletList(List<String> entries) {
        if (entries == null || entries.isEmpty()) return "None recorded";
        return "- " + String.join("\n- ", entries);
    }

    private static String summarize(List<String> entries) {
        return entries == null || entries.isEmpty() ? "None recorded" : String.join("\n- ", entries);
    }
}
