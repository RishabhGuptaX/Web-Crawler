package com.crawler.storage;

import com.crawler.model.CrawlEdge;
import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SqliteCrawlRepositoryTest {
    @TempDir
    Path directory;

    @Test
    void persistsPagesAndDirectedEdgesAcrossRepositoryInstances() {
        Path database = directory.resolve("test.db");
        URI source = URI.create("https://example.com/");
        URI target = URI.create("https://example.com/next");
        PageResult page = new PageResult(source, source, 0, 200, "text/html", "Home", "hello world",
                List.of(target), 12, "fingerprint", false, CrawlStatus.SUCCESS, 0, Instant.now(), null);

        try (SqliteCrawlRepository repository = new SqliteCrawlRepository(database)) {
            repository.savePageAndEdges(page, List.of(new CrawlEdge(source, target)));
        }
        try (SqliteCrawlRepository repository = new SqliteCrawlRepository(database)) {
            assertEquals(1, repository.pages().size());
            assertEquals(List.of(target), repository.pages().get(0).outgoingLinks());
            assertEquals(1, repository.edges().size());
        }
    }
}
