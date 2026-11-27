package com.crawler.monitor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** User-editable page/selector and alert filters for the website watchtower. */
public record MonitorRules(List<String> includeKeywords, List<String> excludeKeywords,
                           int minimumChangedCharacters, boolean alertOnNewPages, String selector) {
    public MonitorRules(List<String> includeKeywords, List<String> excludeKeywords,
                        int minimumChangedCharacters, boolean alertOnNewPages) {
        this(includeKeywords, excludeKeywords, minimumChangedCharacters, alertOnNewPages, "");
    }

    public MonitorRules {
        includeKeywords = validateKeywords(includeKeywords);
        excludeKeywords = validateKeywords(excludeKeywords);
        minimumChangedCharacters = Math.max(0, Math.min(100_000, minimumChangedCharacters));
        selector = selector == null ? "" : selector.trim();
        if (selector.length() > 500) throw new IllegalArgumentException("Monitoring CSS selector is too long.");
    }

    public static MonitorRules defaults() {
        return new MonitorRules(List.of(), List.of(), 10, true, "");
    }

    public static MonitorRules load(Path file) throws IOException {
        if (file == null || !Files.exists(file)) return defaults();
        JsonNode node = new ObjectMapper().readTree(file.toFile());
        return new MonitorRules(strings(node.path("includeKeywords")), strings(node.path("excludeKeywords")),
                node.path("minimumChangedCharacters").asInt(10), node.path("alertOnNewPages").asBoolean(true),
                node.path("selector").asText(""));
    }

    private static List<String> validateKeywords(List<String> values) {
        if (values == null) return List.of();
        if (values.size() > 50) throw new IllegalArgumentException("A monitoring rule can contain at most 50 keywords.");
        List<String> cleaned = values.stream().filter(v -> v != null && !v.isBlank())
                .map(String::trim).toList();
        if (cleaned.stream().anyMatch(v -> v.length() > 100)) {
            throw new IllegalArgumentException("Monitoring keywords must be at most 100 characters.");
        }
        return List.copyOf(cleaned);
    }

    private static List<String> strings(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node.isArray()) node.forEach(item -> { if (item.isTextual() && !item.asText().isBlank()) result.add(item.asText()); });
        return result;
    }
}
