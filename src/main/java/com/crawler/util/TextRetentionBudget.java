package com.crawler.util;

import java.util.concurrent.atomic.AtomicLong;

/** Caps retained extracted text across the whole crawl run, not just per page. */
public final class TextRetentionBudget {
    private final AtomicLong remainingCharacters;

    public TextRetentionBudget(long maximumCharacters) {
        if (maximumCharacters < 0) {
            throw new IllegalArgumentException("Text retention budget cannot be negative.");
        }
        this.remainingCharacters = new AtomicLong(maximumCharacters);
    }

    /**
     * Retains at most the remaining number of UTF-16 characters. Concurrent
     * workers reserve their portions atomically, preventing a memory spike.
     */
    public String retain(String text) {
        if (text == null || text.isEmpty()) return "";
        while (true) {
            long remaining = remainingCharacters.get();
            if (remaining <= 0) return "";

            int retained = (int) Math.min(remaining, text.length());
            if (retained < text.length() && retained > 0
                    && Character.isHighSurrogate(text.charAt(retained - 1))) {
                retained--;
            }
            if (remainingCharacters.compareAndSet(remaining, remaining - retained)) {
                return text.substring(0, retained);
            }
        }
    }

    public long remainingCharacters() {
        return remainingCharacters.get();
    }
}
