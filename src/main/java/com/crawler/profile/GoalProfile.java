package com.crawler.profile;

import java.util.List;

/** User-oriented workflow profile layered on top of the shared crawler engine. */
public record GoalProfile(String id, String label, String description, List<String> modules) {
    public GoalProfile {
        if (id == null || !id.matches("[a-z0-9][a-z0-9_-]{1,40}")) {
            throw new IllegalArgumentException("Profile id must be 2-41 lowercase letters, digits, '_' or '-'.");
        }
        if (label == null || label.isBlank()) throw new IllegalArgumentException("Profile label is required.");
        description = description == null ? "" : description;
        modules = modules == null ? List.of() : List.copyOf(modules);
        for (String module : modules) {
            if (!List.of("monitor", "extract", "audit", "research").contains(module)) {
                throw new IllegalArgumentException("Unsupported profile module: " + module);
            }
        }
    }
}
