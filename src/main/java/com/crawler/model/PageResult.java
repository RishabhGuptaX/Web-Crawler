package com.crawler.model;

import java.net.URI;
import java.time.Instant;
import java.util.List;

/** Immutable result for one scheduled URL, including failed attempts. */
public record PageResult(
        URI url,
        URI finalUrl,
        int depth,
        int statusCode,
        String contentType,
        String title,
        String text,
        List<URI> outgoingLinks,
        long fetchDurationMillis,
        String fingerprint,
        boolean duplicateContent,
        CrawlStatus status,
        int retryCount,
        Instant crawledAt,
        String error) {

    public PageResult {
        outgoingLinks = outgoingLinks == null ? List.of() : List.copyOf(outgoingLinks);
        crawledAt = crawledAt == null ? Instant.now() : crawledAt;
        title = title == null ? "" : title;
        text = text == null ? "" : text;
        status = status == null ? CrawlStatus.FETCH_ERROR : status;
    }

    public boolean successful() {
        return status == CrawlStatus.SUCCESS;
    }
}
