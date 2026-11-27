package com.crawler.extract;

import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Saved extraction template that can be reused against later crawl runs. */
public record ExtractionRecipe(String name, String description, List<ExtractionField> fields) {
    public ExtractionRecipe {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Recipe name is required.");
        description = description == null ? "" : description;
        fields = fields == null ? List.of() : List.copyOf(fields);
        if (fields.isEmpty() || fields.size() > 30) throw new IllegalArgumentException("Recipe must contain 1-30 fields.");
        Set<String> names = new HashSet<>();
        for (ExtractionField field : fields) {
            if (!names.add(field.name().toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalArgumentException("Extraction field names must be unique: " + field.name());
            }
        }
    }
}
