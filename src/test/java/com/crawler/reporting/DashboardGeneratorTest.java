package com.crawler.reporting;

import com.crawler.metrics.CrawlMetrics;
import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class DashboardGeneratorTest {
    @TempDir Path directory;
    @Test void writesDashboardAndSafelyEncodesUntrustedPageContent() throws Exception {
        PageResult page = new PageResult(URI.create("https://example.com/"), URI.create("https://example.com/"),
                0, 200, "text/html", "<script>alert(1)</script>", "<img src=x onerror=alert(2)> & visible text",
                List.of(URI.create("https://example.com/next")), 4, "fingerprint", false,
                CrawlStatus.SUCCESS, 0, Instant.now(), null);
        CrawlMetrics metrics = new CrawlMetrics();
        metrics.page(200, 0, 4, true);
        Path output = new DashboardGenerator().generate(directory, List.of(page), List.of(), metrics, Map.of(), List.of());
        String html = Files.readString(output);
        assertTrue(html.contains("Static end-of-crawl snapshot"));
        assertTrue(html.contains("textContent"));
        assertTrue(html.contains("\\u003cscript\\u003e"));
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("outgoingUrls"));
        assertTrue(html.contains("linear-gradient(118deg"));
        assertTrue(html.contains("#f4e8c9"));
        assertTrue(html.contains("@media(max-width:680px)"));
        assertTrue(html.contains("#bd8b2f"));
        assertTrue(html.contains("#fbf8f0"));
        assertTrue(html.contains("#514126"));
        assertFalse(html.contains("#0f9f91"));
        assertFalse(html.contains("#4f6fe8"));
        assertTrue(html.contains("Visual Intelligence"));
    }
}
