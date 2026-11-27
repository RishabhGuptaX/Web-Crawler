package com.crawler.integration;

import com.crawler.config.CrawlerConfig;
import com.crawler.core.CrawlCoordinator;
import com.crawler.model.CrawlStatus;
import com.crawler.storage.InMemoryCrawlRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class CrawlCoordinatorIntegrationTest {
    @Test void crawlsBreadthFirstAndHonorsDepthBoundaryAndContentDedup() throws Exception {
        HttpServer server = server();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        addText(server, "/", 200, "<title>Root</title><a href='/a'>A</a><a href='/b'>B</a>", "text/html");
        addText(server, "/a", 200, "<title>Shared</title><p>same page body</p><a href='/deep' aria-label='Deep'></a>", "text/html");
        addText(server, "/b", 200, "<title>Shared</title><p>same page body</p>", "text/html");
        addText(server, "/deep", 200, "<title>Deep</title>", "text/html");
        server.start();
        try {
            CrawlCoordinator crawler = new CrawlCoordinator(config(seed(server, "/"), 1, 10, 3, 0, 0), new InMemoryCrawlRepository());
            var pages = crawler.crawl();
            assertEquals(3, pages.size());
            assertTrue(pages.stream().allMatch(p -> p.successful()));
            assertTrue(pages.stream().anyMatch(p -> p.depth() == 1));
            assertFalse(pages.stream().anyMatch(p -> p.url().getPath().equals("/deep")));
            assertEquals(1, pages.stream().filter(p -> p.duplicateContent()).count());
            assertTrue(crawler.edges().stream().anyMatch(e -> e.target().getPath().equals("/deep")));
        } finally { server.stop(0); }
    }

    @Test void robotsDisallowBlocksPageBeforeFetch() throws Exception {
        HttpServer server = server();
        AtomicInteger blockedRequests = new AtomicInteger();
        addText(server, "/robots.txt", 200, "User-agent: *\nDisallow: /private\n", "text/plain");
        server.createContext("/private", exchange -> {
            blockedRequests.incrementAndGet();
            byte[] body = "secret".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var crawler = new CrawlCoordinator(config(seed(server, "/private"), 0, 5, 2, 0, 0), new InMemoryCrawlRepository());
            var pages = crawler.crawl();
            assertEquals(1, pages.size());
            assertEquals(CrawlStatus.ROBOTS_BLOCKED, pages.get(0).status());
            assertEquals(0, blockedRequests.get());
        } finally { server.stop(0); }
    }

    @Test void maxPagesCapsTotalScheduledUrls() throws Exception {
        HttpServer server = server();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        addText(server, "/", 200, "<a href='/a'>A</a><a href='/b'>B</a><a href='/c'>C</a>", "text/html");
        addText(server, "/a", 200, "A", "text/html");
        addText(server, "/b", 200, "B", "text/html");
        server.start();
        try {
            var crawler = new CrawlCoordinator(config(seed(server, "/"), 2, 2, 2, 0, 0), new InMemoryCrawlRepository());
            assertEquals(2, crawler.crawl().size());
            assertEquals(2, crawler.deduplication().uniqueCount());
        } finally { server.stop(0); }
    }

    @Test void retriesTransientServerError() throws Exception {
        HttpServer server = server();
        AtomicInteger attempts = new AtomicInteger();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        server.createContext("/flaky", exchange -> {
            int attempt = attempts.incrementAndGet();
            if (attempt == 1) {
                exchange.getResponseHeaders().add("Retry-After", "0");
                exchange.sendResponseHeaders(503, -1);
            } else {
                byte[] body = "<title>Recovered</title>".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/html");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        try {
            var crawler = new CrawlCoordinator(config(seed(server, "/flaky"), 0, 3, 1, 1, 0), new InMemoryCrawlRepository());
            var page = crawler.crawl().get(0);
            assertTrue(page.successful());
            assertEquals(1, page.retryCount());
            assertEquals(2, attempts.get());
        } finally { server.stop(0); }
    }

    @Test void depthBarrierWaitsForEveryPageAtCurrentDepth() throws Exception {
        HttpServer server = server();
        AtomicInteger secondDepthStarted = new AtomicInteger();
        AtomicLong secondDepthStartAt = new AtomicLong();
        AtomicLong siblingFinishedAt = new AtomicLong();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        addText(server, "/", 200, "<a href='/a'>A</a><a href='/b'>B</a>", "text/html");
        server.createContext("/a", exchange -> {
            byte[] body = "<a href='/deep' aria-label='Deep'></a>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/b", exchange -> {
            java.util.concurrent.locks.LockSupport.parkNanos(java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(200));
            byte[] body = "<title>Sibling</title>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            siblingFinishedAt.set(System.nanoTime());
            exchange.close();
        });
        server.createContext("/deep", exchange -> {
            secondDepthStarted.incrementAndGet();
            secondDepthStartAt.set(System.nanoTime());
            byte[] body = "Deep".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var crawler = new CrawlCoordinator(config(seed(server, "/"), 2, 10, 3, 0, 0), new InMemoryCrawlRepository());
            var pages = crawler.crawl();
            assertEquals(4, pages.size());
            assertEquals(1, secondDepthStarted.get());
            assertTrue(secondDepthStartAt.get() >= siblingFinishedAt.get());
        } finally { server.stop(0); }
    }

    @Test void oversizedResponseIsRejectedAndNotParsed() throws Exception {
        HttpServer server = server();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        addText(server, "/large", 200, "x".repeat(2048), "text/html");
        server.start();
        try {
            String seed = seed(server, "/large");
            CrawlerConfig base = config(seed, 0, 2, 1, 0, 0);
            CrawlerConfig limited = new CrawlerConfig(base.seedUrls(), base.maxDepth(), base.maxPages(),
                    base.workerThreads(), base.maxConcurrentPerHost(), base.allowedHosts(), base.includeSubdomains(),
                    base.keyword(), base.outputDirectory(), base.requestDelay(), base.requestTimeout(),
                    base.maxRetries(), base.maxRedirects(), 1024, base.maxTextChars(), base.maxTotalTextChars(),
                    base.bloomExpectedInsertions(), base.bloomFalsePositiveProbability(), base.persistToSqlite(),
                    base.sqliteFile(), base.userAgent(), true);
            var page = new CrawlCoordinator(limited, new InMemoryCrawlRepository()).crawl().get(0);
            assertEquals(CrawlStatus.FETCH_ERROR, page.status());
            assertTrue(page.error().contains("exceeded configured maximum"));
        } finally { server.stop(0); }
    }

    @Test void permanentClientErrorIsNotRetried() throws Exception {
        HttpServer server = server();
        AtomicInteger attempts = new AtomicInteger();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        server.createContext("/missing", exchange -> {
            attempts.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        try {
            var page = new CrawlCoordinator(config(seed(server, "/missing"), 0, 2, 1, 3, 0),
                    new InMemoryCrawlRepository()).crawl().get(0);
            assertEquals(CrawlStatus.HTTP_ERROR, page.status());
            assertEquals(0, page.retryCount());
            assertEquals(1, attempts.get());
        } finally { server.stop(0); }
    }

    @Test void redirectOutsideConfiguredHostIsRejected() throws Exception {
        HttpServer server = server();
        addText(server, "/robots.txt", 200, "User-agent: *\nAllow: /\n", "text/plain");
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://localhost:" + server.getAddress().getPort() + "/landing");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();
        try {
            var crawler = new CrawlCoordinator(config(seed(server, "/redirect"), 0, 2, 1, 0, 0), new InMemoryCrawlRepository());
            var page = crawler.crawl().get(0);
            assertEquals(CrawlStatus.SECURITY_BLOCKED, page.status());
        } finally { server.stop(0); }
    }

    private static HttpServer server() throws Exception {
        return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }
    private static void addText(HttpServer server, String path, int status, String body, String type) {
        server.createContext(path, exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", type + "; charset=utf-8");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }
    private static String seed(HttpServer server, String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }
    private static CrawlerConfig config(String seed, int depth, int pages, int workers, int retries, long delay) {
        return new CrawlerConfig(List.of(seed), depth, pages, workers, Math.min(2, workers), Set.of(), false, "", Path.of("reports"),
                Duration.ofMillis(delay), Duration.ofSeconds(3), retries, 3, 1024 * 1024, 5000, 100_000, 1000, .01,
                false, Path.of("data/test.db"), "TestCrawler/1.0", true);
    }
}
