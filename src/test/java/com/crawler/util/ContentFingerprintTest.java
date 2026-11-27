package com.crawler.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ContentFingerprintTest {
    @Test
    void whitespaceNormalizationIsStable() {
        assertEquals(ContentFingerprint.sha256NormalizedText("one  two\nthree"),
                ContentFingerprint.sha256NormalizedText("one two three"));
    }

    @Test
    void collapsesUnicodeWhitespace() {
        assertEquals(ContentFingerprint.sha256NormalizedText("one\u00a0two\u2003three"),
                ContentFingerprint.sha256NormalizedText("one two three"));
    }

    @Test
    void preservesCase() {
        assertNotEquals(ContentFingerprint.sha256NormalizedText("Java"),
                ContentFingerprint.sha256NormalizedText("java"));
    }
}
