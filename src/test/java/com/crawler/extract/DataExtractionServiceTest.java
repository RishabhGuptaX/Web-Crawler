package com.crawler.extract;

import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import com.crawler.util.HtmlSnapshotStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DataExtractionServiceTest {
    @TempDir Path temp;

    @Test void extractsCustomCssFieldsFromArchivedHtml() throws Exception {
        URI url = URI.create("https://example.org/job/1");
        Path snapshot = HtmlSnapshotStore.pathFor(temp, url);
        Files.createDirectories(snapshot.getParent());
        Files.writeString(snapshot, "<html><head><title>Java Intern</title></head><body><h1>Java Intern</h1><span class='city'>Remote</span><a class='apply' href='/apply'>Apply</a></body></html>");
        var page = new PageResult(url, url, 0, 200, "text/html", "Java Intern", "Java Intern Remote", List.of(), 10,
                "fingerprint", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);
        var recipe = new ExtractionRecipe("jobs", "Test", List.of(
                new ExtractionField("role", "h1", "text", false, true, ""),
                new ExtractionField("location", ".city", "text", false, false, ""),
                new ExtractionField("apply", "a.apply", "href", false, false, "")));
        var result = new DataExtractionService().extract(temp, List.of(page), recipe);
        assertEquals(1, result.records());
        String csv = Files.readString(temp.resolve("extracted-data.csv"));
        assertTrue(csv.contains("Java Intern"));
        assertTrue(csv.contains("Remote"));
        assertTrue(csv.contains("/apply"));
    }

    @Test void skipsMissingArchivedPages() throws Exception {
        URI url = URI.create("https://example.org/no-snapshot");
        var page = new PageResult(url, url, 0, 200, "text/html", "Page", "Text", List.of(), 1,
                "hash", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);
        var result = new DataExtractionService().extract(temp, List.of(page), new DataExtractionService().defaultRecipe());
        assertEquals(0, result.records());
        assertEquals(1, result.missingSnapshots());
    }
    @Test void rejectsDuplicateFieldNames() {
        assertThrows(IllegalArgumentException.class, () -> new ExtractionRecipe("duplicate", "Test", List.of(
                new ExtractionField("role", "h1", "text", false, false, ""),
                new ExtractionField("ROLE", ".role", "text", false, false, ""))));
    }

}
