package com.crawler.model;

import java.net.URI;

/** Directed hyperlink edge from a source page to a target URL. */
public record CrawlEdge(URI source, URI target) {
    public CrawlEdge {
        if (source == null || target == null) {
            throw new IllegalArgumentException("Edge endpoints are required.");
        }
    }
}
