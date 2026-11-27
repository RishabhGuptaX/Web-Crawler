package com.crawler.audit;

import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import com.crawler.util.HtmlSnapshotStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WebsiteAuditServiceTest {
    @TempDir Path temp;

    @Test void findsMissingMetadataHeadingAndAltText() throws Exception {
        URI url = URI.create("https://example.org/page");
        Path snapshot = HtmlSnapshotStore.pathFor(temp, url);
        Files.createDirectories(snapshot.getParent());
        Files.writeString(snapshot, "<html><head><title></title></head><body><img src='/a.png'><p>Body</p></body></html>");
        var page = new PageResult(url, url, 0, 200, "text/html", "", "Body", List.of(), 1,
                "fingerprint", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);
        var result = new WebsiteAuditService().audit(temp, List.of(page));
        assertTrue(result.findingCount() >= 4);
        assertTrue(Files.readString(temp.resolve("website-audit.csv")).contains("MISSING_TITLE"));
    }
}
