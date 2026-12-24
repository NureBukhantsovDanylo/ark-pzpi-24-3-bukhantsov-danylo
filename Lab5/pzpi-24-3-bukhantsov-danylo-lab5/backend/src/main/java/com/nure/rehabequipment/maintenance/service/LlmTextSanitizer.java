package com.nure.rehabequipment.maintenance.service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Strips staff PII, embedded media, and URLs from free-text maintenance inputs before sending
 * anonymized technical context to an external LLM (FE-10).
 */
public final class LlmTextSanitizer {
    private static final Pattern DATA_URI =
            Pattern.compile("data:[a-zA-Z0-9.+/-]+;base64,[A-Za-z0-9+/=\\s]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL =
            Pattern.compile("\\b(?:https?|ftp)://\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL =
            Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");
    private static final Pattern INTL_PHONE =
            Pattern.compile("(?<!\\w)\\+\\d[\\d\\s\\-()]{7,16}\\d(?!\\w)");
    private static final Pattern UA_LOCAL_PHONE =
            Pattern.compile("(?<!\\w)\\(?0\\d{2}\\)?[\\s\\-]?\\d{3}[\\s\\-]?\\d{2}[\\s\\-]?\\d{2}(?!\\w)");
    private static final Pattern SEPARATED_PHONE =
            Pattern.compile("(?<!\\w)\\(?\\d{3}\\)?[\\s\\-]+\\d{3}[\\s\\-]+\\d{4}(?!\\w)");
    private static final Pattern BADGE_UID =
            Pattern.compile("(?iu)\\b(badge|бейдж|nfc[\\s_-]?uid|картк[аи])([\\s:#=-]+)([0-9a-f]{6,32})\\b");
    private static final Pattern CONTROL_CHARS =
            Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
    private static final Pattern EXCESS_BLANK_LINES =
            Pattern.compile("\\n{3,}");

    private LlmTextSanitizer() {}

    public static String sanitize(String input, Collection<String> staffIdentifiers, int maxLength) {
        if (input == null || input.isBlank()) return "";
        String cleaned = input.replace("\r\n", "\n").replace('\r', '\n');
        cleaned = CONTROL_CHARS.matcher(cleaned).replaceAll("");
        cleaned = DATA_URI.matcher(cleaned).replaceAll("[REDACTED_MEDIA]");
        cleaned = URL.matcher(cleaned).replaceAll("[REDACTED_URL]");
        cleaned = EMAIL.matcher(cleaned).replaceAll("[REDACTED_EMAIL]");
        cleaned = INTL_PHONE.matcher(cleaned).replaceAll("[REDACTED_PHONE]");
        cleaned = UA_LOCAL_PHONE.matcher(cleaned).replaceAll("[REDACTED_PHONE]");
        cleaned = SEPARATED_PHONE.matcher(cleaned).replaceAll("[REDACTED_PHONE]");
        cleaned = BADGE_UID.matcher(cleaned).replaceAll("$1$2[REDACTED_BADGE]");

        if (staffIdentifiers != null && !staffIdentifiers.isEmpty()) {
            var ordered = staffIdentifiers.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(s -> s.length() >= 4)
                    .distinct()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .toList();
            for (String identifier : ordered) {
                var pattern = Pattern.compile(
                        "(?iu)(?<![\\p{L}\\p{N}_])" + Pattern.quote(identifier) + "(?![\\p{L}\\p{N}_])");
                cleaned = pattern.matcher(cleaned).replaceAll("[STAFF]");
            }
        }

        cleaned = EXCESS_BLANK_LINES.matcher(cleaned).replaceAll("\n\n").trim();
        if (maxLength > 0 && cleaned.length() > maxLength) {
            cleaned = cleaned.substring(0, maxLength).trim();
        }
        return cleaned;
    }

    public static List<String> sanitizeAll(
            List<String> entries, Collection<String> staffIdentifiers, int maxLength) {
        if (entries == null || entries.isEmpty()) return List.of();
        return entries.stream()
                .map(entry -> sanitize(entry, staffIdentifiers, maxLength))
                .filter(entry -> !entry.isBlank())
                .toList();
    }
}
