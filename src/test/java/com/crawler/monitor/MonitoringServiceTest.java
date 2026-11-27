package com.crawler.monitor;

import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import com.crawler.util.HtmlSnapshotStore;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MonitoringServiceTest {
    @TempDir Path temp;

    private PageResult page(String text, String fingerprint) {
        return new PageResult(URI.create("https://example.org/careers"), URI.create("https://example.org/careers"),
                0, 200, "text/html", "Careers", text, List.of(), 10, fingerprint, false,
                CrawlStatus.SUCCESS, 0, Instant.now(), null);
    }

    @Test void firstRunCreatesBaselineWithoutAlertAndSecondRunDetectsChange() throws Exception {
        var service = new MonitoringService();
        Path state = temp.resolve("state"); Path output = temp.resolve("reports");
        var baseline = service.compareAndStore(state, output, List.of(page("Java internship", "hash-a")), MonitorRules.defaults());
        assertEquals(1, baseline.changes());
        assertEquals(0, baseline.alerts());
        var second = service.compareAndStore(state, output, List.of(page("Java internship deadline updated", "hash-b")), MonitorRules.defaults());
        assertEquals(1, second.changes());
        assertEquals(1, second.alerts());
        assertTrue(Files.readString(output.resolve("monitoring-changes.csv")).contains("CONTENT_CHANGED"));
    }

    @Test void includeAndExcludeRulesFilterNotifications() throws Exception {
        var rules = new MonitorRules(List.of("java"), List.of("expired"), 0, true);
        var service = new MonitoringService();
        Path state = temp.resolve("s"); Path output = temp.resolve("o");
        service.compareAndStore(state, output, List.of(page("Java role", "a")), rules);
        var result = service.compareAndStore(state, output, List.of(page("Java role is expired", "b")), rules);
        assertEquals(0, result.alerts());
    }
    @Test void selectorRestrictsMonitoringToSelectedDocumentRegion() throws Exception {
        URI url = URI.create("https://example.org/careers");
        Path archive = HtmlSnapshotStore.pathFor(temp.resolve("reports"), url);
        Files.createDirectories(archive.getParent());
        Files.writeString(archive, "<html><body><header>Stable header</header><main><section class='jobs'>Java role</section></main></body></html>");
        var page = new PageResult(url, url, 0, 200, "text/html", "Careers", "Stable header Java role", List.of(), 1,
                "whole-page-a", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);
        var service = new MonitoringService();
        var rules = new MonitorRules(List.of(), List.of(), 0, true, "main .jobs");
        service.compareAndStore(temp.resolve("state"), temp.resolve("reports"), List.of(page), rules);
        Files.writeString(archive, "<html><body><header>Changed header ignored</header><main><section class='jobs'>Java role new listing</section></main></body></html>");
        var changed = service.compareAndStore(temp.resolve("state"), temp.resolve("reports"), List.of(page), rules);
        assertEquals(1, changed.changes());
        assertTrue(Files.readString(temp.resolve("reports/monitoring-changes.csv")).contains("Java role new listing"));
    }

    @Test void detectsChangesBeyondTheRetainedExcerpt() throws Exception {
        var service = new MonitoringService();
        Path state = temp.resolve("long-state"); Path output = temp.resolve("long-out");
        String prefix = "x".repeat(13_000);
        service.compareAndStore(state, output, List.of(page(prefix + " old", "long-a")), MonitorRules.defaults());
        var result = service.compareAndStore(state, output, List.of(page(prefix + " new", "long-b")), MonitorRules.defaults());
        assertEquals(1, result.alerts());
    }

}
