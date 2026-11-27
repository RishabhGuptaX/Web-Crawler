package com.crawler.cli;

import com.crawler.config.ConfigValidator;
import com.crawler.config.CrawlerConfig;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.CancellationException;

/** Small dependency-free interactive configuration wizard. */
public final class CrawlerWizard {
    private final Scanner input;

    public CrawlerWizard(Scanner input) {
        this.input = input;
    }

    public CrawlerConfig run() {
        System.out.println("\n=== Advanced Web Crawler setup ===");
        System.out.println("Enter public HTTP(S) URLs that you own or are authorized to crawl.");

        List<String> seeds = Arrays.stream(prompt("Seed URLs, comma-separated [https://example.com]",
                        "https://example.com").split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .toList();

        int maxDepth = integer("Maximum crawl depth [2]", 2, 0, 100);
        int maxPages = integer("Maximum scheduled URLs [100]", 100, 1, 1_000_000);
        int workers = integer("Worker threads [4]", 4, 1, 128);
        int perHostConcurrency = integer("Maximum concurrent requests per host [2]", Math.min(2, workers), 1, workers);

        String allowedInput = prompt("Additional allowed hostnames, comma-separated (optional)", "");
        Set<String> extraHosts = new HashSet<>();
        for (String host : allowedInput.split(",")) {
            if (!host.isBlank()) extraHosts.add(host.trim());
        }

        boolean includeSubdomains = prompt("Include subdomains? [y/N]", "n").equalsIgnoreCase("y");
        String keyword = prompt("Treasure Hunt keyword or phrase (optional)", "");
        Path outputDirectory = Path.of(prompt("Output directory [reports]", "reports"));
        long delayMillis = integer("Minimum delay between requests to a hostname, ms [750]", 750, 0, 300_000);
        int timeoutSeconds = integer("Request timeout, seconds [12]", 12, 1, 120);
        int maxRetries = integer("Maximum retries [2]", 2, 0, 8);
        long maxTotalTextChars = longInteger("Total text retention budget in characters [10000000]", 10_000_000, 1_000, 200_000_000);
        long bloomCapacity = longInteger("Expected unique URLs for Bloom filter [250000]", 250_000, 1, 50_000_000);
        double bloomFalsePositive = decimal("Bloom false-positive probability [0.01]", 0.01, 0.000001, 0.5);

        CrawlerConfig config = new CrawlerConfig(
                seeds, maxDepth, maxPages, workers, perHostConcurrency, extraHosts, includeSubdomains,
                keyword, outputDirectory, Duration.ofMillis(delayMillis), Duration.ofSeconds(timeoutSeconds),
                maxRetries, 5, 2 * 1024 * 1024, 250_000, maxTotalTextChars, bloomCapacity, bloomFalsePositive,
                true, Path.of("data", "crawler.db"),
                "AdvancedWebCrawler/1.0 (+educational project)", false);
        config = ConfigValidator.validate(config);

        System.out.println("\nConfiguration summary");
        System.out.println("  Seeds: " + config.seedUrls());
        System.out.println("  Depth / scheduled URL cap: " + config.maxDepth() + " / " + config.maxPages());
        System.out.println("  Worker threads: " + config.workerThreads());
        System.out.println("  Per-host concurrent requests: " + config.maxConcurrentPerHost());
        System.out.println("  Allowed hosts: " + config.allowedHosts());
        System.out.println("  Include subdomains: " + config.includeSubdomains());
        System.out.println("  Request delay / timeout: " + delayMillis + " ms / " + timeoutSeconds + " s");
        System.out.println("  Retries: " + config.maxRetries());
        System.out.println("  Total text retention budget: " + config.maxTotalTextChars() + " characters");
        System.out.println("  Bloom filter: capacity=" + config.bloomExpectedInsertions()
                + ", target FPP=" + config.bloomFalsePositiveProbability());
        System.out.println("  Keyword: " + (keyword.isBlank() ? "(disabled)" : keyword));
        System.out.println("  Output: " + config.outputDirectory().toAbsolutePath());
        System.out.println("  SQLite: " + config.sqliteFile().toAbsolutePath());

        if (!prompt("Start crawl? [Y/n]", "y").equalsIgnoreCase("y")) {
            throw new CancellationException("Cancelled by user.");
        }
        return config;
    }

    private String prompt(String label, String fallback) {
        System.out.print(label + ": ");
        String value = input.nextLine().trim();
        return value.isEmpty() ? fallback : value;
    }

    private int integer(String label, int fallback, int minimum, int maximum) {
        return (int) longInteger(label, fallback, minimum, maximum);
    }

    private long longInteger(String label, long fallback, long minimum, long maximum) {
        while (true) {
            String value = prompt(label, Long.toString(fallback));
            try {
                long parsed = Long.parseLong(value);
                if (parsed >= minimum && parsed <= maximum) return parsed;
            } catch (NumberFormatException ignored) {
                // Re-prompt with an actionable range message.
            }
            System.out.println("Please enter a whole number from " + minimum + " to " + maximum + ".");
        }
    }

    private double decimal(String label, double fallback, double minimum, double maximum) {
        while (true) {
            String value = prompt(label, Double.toString(fallback));
            try {
                double parsed = Double.parseDouble(value);
                if (Double.isFinite(parsed) && parsed >= minimum && parsed <= maximum) return parsed;
            } catch (NumberFormatException ignored) {
                // Re-prompt with an actionable range message.
            }
            System.out.println("Please enter a decimal number from " + minimum + " to " + maximum + ".");
        }
    }
}
