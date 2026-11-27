package com.crawler.treasure;

import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreasureHuntTest {
    @Test
    void findsCaseInsensitivePhrase() {
        PageResult page = page("Java backend crawler");
        var matches = TreasureHunt.search(List.of(page), "BACKEND");
        assertEquals(1, matches.size());
        assertTrue(matches.get(0).snippet().contains("backend"));
    }

    @Test
    void returnsNoMatchesForBlankQuery() {
        assertTrue(TreasureHunt.search(List.of(page("some text")), "  ").isEmpty());
    }

    @Test
    void handlesUnicodeTextWithoutMisalignedSnippetOffsets() {
        String text = "İ" + "x".repeat(120) + " technical documentation is here";
        var matches = TreasureHunt.search(List.of(page(text)), "documentation");
        assertEquals(1, matches.size());
        assertTrue(matches.get(0).snippet().contains("documentation"));
    }

    private static PageResult page(String text) {
        URI url = URI.create("https://example.com/");
        return new PageResult(url, url, 0, 200, "text/html", "Title", text,
                List.of(), 1, "fingerprint", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);
    }
}
