package com.crawler.reporting;

import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CsvReporterTest {
    @TempDir Path directory;
    @Test void escapesQuotesNewlinesAndFormulae() throws Exception {
        PageResult page = new PageResult(URI.create("https://e.com"), URI.create("https://e.com"), 0, 200,
                "text/html", "=SUM(1,2) \"hi\"\nline1\nline2", "body text", List.of(), 3, "abc", false,
                CrawlStatus.SUCCESS, 0, Instant.now(), null);
        String csv = Files.readString(new CsvReporter().writePages(directory, List.of(page)));
        assertTrue(csv.contains("'=SUM"));
        assertTrue(csv.contains("\"\"hi\"\""));
        assertTrue(csv.contains("line1\nline2"));
    }
}
