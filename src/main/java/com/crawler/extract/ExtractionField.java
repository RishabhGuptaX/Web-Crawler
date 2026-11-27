package com.crawler.extract;

/** One user-defined CSS-selector extraction field. attribute='text' reads visible text. */
public record ExtractionField(String name, String selector, String attribute, boolean multiple,
                               boolean required, String regex) {
    public ExtractionField {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_ -]{0,49}")) {
            throw new IllegalArgumentException("Extraction field name must be 1-50 safe characters.");
        }
        if (selector == null || selector.isBlank() || selector.length() > 500) {
            throw new IllegalArgumentException("CSS selector is required and must be at most 500 characters.");
        }
        attribute = attribute == null || attribute.isBlank() ? "text" : attribute.trim();
        regex = regex == null ? "" : regex;
        if (!regex.isBlank() && regex.length() > 300) throw new IllegalArgumentException("Regex is too long.");
    }
}
