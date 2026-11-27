package com.crawler.config;

import com.crawler.util.UrlNormalizer;
import com.crawler.util.DomainScope;
import java.net.IDN;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class ConfigValidator {
    private ConfigValidator() {}
    public static CrawlerConfig validate(CrawlerConfig c) {
        if (c.seedUrls().isEmpty()) throw new IllegalArgumentException("At least one seed URL is required.");
        if (c.maxDepth()<0 || c.maxDepth()>100) throw new IllegalArgumentException("Maximum depth must be between 0 and 100.");
        if (c.maxPages()<1 || c.maxPages()>1_000_000) throw new IllegalArgumentException("Maximum pages must be between 1 and 1,000,000.");
        if (c.workerThreads() < 1 || c.workerThreads() > 128) {
            throw new IllegalArgumentException("Worker threads must be between 1 and 128.");
        }
        if (c.maxConcurrentPerHost() < 1 || c.maxConcurrentPerHost() > c.workerThreads()) {
            throw new IllegalArgumentException("Per-host concurrency must be between 1 and the worker-thread count.");
        }
        if (c.requestDelay().isNegative() || c.requestDelay().compareTo(java.time.Duration.ofMinutes(5))>0) throw new IllegalArgumentException("Request delay must be between 0 and 5 minutes.");
        if (c.requestTimeout().isNegative() || c.requestTimeout().isZero() || c.requestTimeout().compareTo(java.time.Duration.ofMinutes(2))>0) throw new IllegalArgumentException("Timeout must be >0 and <= 2 minutes.");
        if (c.maxRetries()<0 || c.maxRetries()>8) throw new IllegalArgumentException("Retries must be between 0 and 8.");
        if (c.maxRedirects()<0 || c.maxRedirects()>10) throw new IllegalArgumentException("Redirect limit must be between 0 and 10.");
        if (c.maxResponseBytes()<1024 || c.maxResponseBytes()>50*1024*1024) throw new IllegalArgumentException("Maximum response size must be between 1 KB and 50 MB.");
        if (c.maxTextChars() < 1_000 || c.maxTextChars() > 2_000_000) {
            throw new IllegalArgumentException("Maximum text per page must be between 1,000 and 2,000,000 characters.");
        }
        if (c.maxTotalTextChars() < 1_000 || c.maxTotalTextChars() > 200_000_000) {
            throw new IllegalArgumentException("Total retained text must be between 1,000 and 200,000,000 characters.");
        }
        if (c.bloomExpectedInsertions() < 1 || c.bloomExpectedInsertions() > 50_000_000
                || !(c.bloomFalsePositiveProbability() >= 0.000001
                && c.bloomFalsePositiveProbability() <= 0.5)) {
            throw new IllegalArgumentException("Bloom capacity must be 1–50,000,000 and false-positive probability 0.000001–0.5.");
        }
        Set<String> hosts = new HashSet<>();
        for (String seed : c.seedUrls()) hosts.add(DomainScope.normalizeHostForScope(UrlNormalizer.normalize(seed).getHost()));
        for (String host : c.allowedHosts()) {
            String h = host.trim().toLowerCase(Locale.ROOT);
            if (h.isBlank() || h.contains("/") || h.contains(":") || h.contains(" ") || h.contains("@")) {
                throw new IllegalArgumentException("Allowed hosts must be hostnames only: " + host);
            }
            if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
            try {
                hosts.add(DomainScope.normalizeHostForScope(IDN.toASCII(h).toLowerCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Invalid allowed hostname: " + host, exception);
            }
        }
        return new CrawlerConfig(c.seedUrls(), c.maxDepth(), c.maxPages(), c.workerThreads(),
                c.maxConcurrentPerHost(), hosts, c.includeSubdomains(), c.keyword(), c.outputDirectory(),
                c.requestDelay(), c.requestTimeout(), c.maxRetries(), c.maxRedirects(), c.maxResponseBytes(),
                c.maxTextChars(), c.maxTotalTextChars(), c.bloomExpectedInsertions(), c.bloomFalsePositiveProbability(),
                c.persistToSqlite(), c.sqliteFile(), c.userAgent(), c.allowPrivateAddressesForLocalTests());
    }
}
