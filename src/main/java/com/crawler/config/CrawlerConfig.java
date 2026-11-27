package com.crawler.config;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/** Immutable settings for one crawl run. */
public record CrawlerConfig(
        List<String> seedUrls,
        int maxDepth,
        int maxPages,
        int workerThreads,
        int maxConcurrentPerHost,
        Set<String> allowedHosts,
        boolean includeSubdomains,
        String keyword,
        Path outputDirectory,
        Duration requestDelay,
        Duration requestTimeout,
        int maxRetries,
        int maxRedirects,
        int maxResponseBytes,
        int maxTextChars,
        long maxTotalTextChars,
        long bloomExpectedInsertions,
        double bloomFalsePositiveProbability,
        boolean persistToSqlite,
        Path sqliteFile,
        String userAgent,
        boolean allowPrivateAddressesForLocalTests) {

    public CrawlerConfig {
        seedUrls = seedUrls == null ? List.of() : List.copyOf(seedUrls);
        allowedHosts = allowedHosts == null ? Set.of() : Set.copyOf(allowedHosts);
        outputDirectory = outputDirectory == null ? Path.of("reports") : outputDirectory;
        requestDelay = requestDelay == null ? Duration.ofMillis(750) : requestDelay;
        requestTimeout = requestTimeout == null ? Duration.ofSeconds(12) : requestTimeout;
        sqliteFile = sqliteFile == null ? Path.of("data", "crawler.db") : sqliteFile;
        userAgent = userAgent == null || userAgent.isBlank()
                ? "AdvancedWebCrawler/1.0 (+educational project)" : userAgent;
    }

    public static CrawlerConfig defaults(List<String> seeds) {
        int workers = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors()));
        return new CrawlerConfig(
                seeds, 2, 100, workers, Math.min(2, workers), Set.of(), false, "",
                Path.of("reports"), Duration.ofMillis(750), Duration.ofSeconds(12),
                2, 5, 2 * 1024 * 1024, 250_000, 10_000_000, 250_000, 0.01,
                true, Path.of("data", "crawler.db"),
                "AdvancedWebCrawler/1.0 (+educational project)", false);
    }

    public CrawlerConfig withSeeds(List<String> seeds) {
        return new CrawlerConfig(
                seeds, maxDepth, maxPages, workerThreads, maxConcurrentPerHost, allowedHosts,
                includeSubdomains, keyword, outputDirectory, requestDelay, requestTimeout,
                maxRetries, maxRedirects, maxResponseBytes, maxTextChars, maxTotalTextChars,
                bloomExpectedInsertions, bloomFalsePositiveProbability, persistToSqlite,
                sqliteFile, userAgent, allowPrivateAddressesForLocalTests);
    }
}
